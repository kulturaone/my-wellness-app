package com.mywellness.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognizerIntent
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var splashOverlay: LinearLayout? = null
    private var splashDismissed = false
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermissionRequest: PermissionRequest? = null
    private var pendingExportJson: String? = null
    private var pendingExportPngBase64: String? = null
    private var pendingExportWavBase64: String? = null
    private var pendingExportIcs: String? = null
    private val syncHandler = Handler(Looper.getMainLooper())
    private val periodicSyncRunnable = object : Runnable {
        override fun run() {
            syncStateForNotifications()
            syncHandler.postDelayed(this, 15_000L)
        }
    }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            val result = if (uri != null) arrayOf(uri) else null
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
            val payload = pendingExportJson
            pendingExportJson = null
            if (uri != null && payload != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    Toast.makeText(this, "Wellness backup (.json) saved!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not save backup file.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val createImageLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
            val b64 = pendingExportPngBase64
            pendingExportPngBase64 = null
            if (uri != null && b64 != null) {
                try {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                    Toast.makeText(this, "Flex Card PNG saved!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not save image file.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val createAudioWavLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri: Uri? ->
            val b64 = pendingExportWavBase64
            pendingExportWavBase64 = null
            if (uri != null && b64 != null) {
                try {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                    Toast.makeText(this, "Beat Lab WAV saved!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not save WAV audio file.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val createIcsLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri: Uri? ->
            val payload = pendingExportIcs
            pendingExportIcs = null
            if (uri != null && payload != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    Toast.makeText(this, "Calendar (.ics) saved — tap to import!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not save .ics calendar file.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                WellnessNotificationScheduler.scheduleAll(this)
            }
        }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val req = pendingPermissionRequest
            pendingPermissionRequest = null
            if (req != null) {
                if (granted) {
                    req.grant(req.resources)
                } else {
                    req.deny()
                    Toast.makeText(this, "Microphone permission denied in Android settings.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val speechRecognizerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim() ?: ""
            val escaped = org.json.JSONObject.quote(spoken)
            runOnUiThread {
                if (::webView.isInitialized) {
                    webView.evaluateJavascript("window.__onNativeSpeechResult && window.__onNativeSpeechResult($escaped)", null)
                }
            }
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val barColor = Color.parseColor("#000000")
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = barColor
        @Suppress("DEPRECATION")
        window.navigationBarColor = barColor

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val rootContainer = FrameLayout(this).apply {
            setBackgroundColor(barColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        rootContainer.addView(webView)

        // Solid opaque black splash screen that fades cleanly into the app without overlap
        val dp = resources.displayMetrics.density
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding((28 * dp).toInt(), (28 * dp).toInt(), (28 * dp).toInt(), (28 * dp).toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            val titleView = TextView(this@MainActivity).apply {
                text = "My Wellness App"
                setTextColor(Color.parseColor("#FAFAFA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            val subtitleView = TextView(this@MainActivity).apply {
                text = "What Wellness Means To You"
                setTextColor(Color.parseColor("#A1A1AA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(0, (8 * dp).toInt(), 0, (24 * dp).toInt())
            }
            val logoView = ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_splash_logo)
                layoutParams = LinearLayout.LayoutParams((84 * dp).toInt(), (84 * dp).toInt())
                contentDescription = "My Wellness App Logo"
            }
            addView(titleView)
            addView(subtitleView)
            addView(logoView)
            setOnClickListener { dismissSplashOverlay() }
        }
        splashOverlay = splash
        rootContainer.addView(splash)
        syncHandler.postDelayed({ dismissSplashOverlay() }, 1200L)

        setContentView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(rootContainer)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun exportJson(filename: String, jsonContent: String): Boolean {
                val safeName = if (filename.isNotBlank()) filename else "my-wellness-backup.json"
                pendingExportJson = jsonContent
                runOnUiThread {
                    try {
                        createBackupLauncher.launch(safeName)
                    } catch (_: Exception) {
                        pendingExportJson = null
                        Toast.makeText(this@MainActivity, "Unable to open Save dialog.", Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }

            @JavascriptInterface
            fun exportPngImage(filename: String, dataUrl: String): Boolean {
                val safeName = if (filename.isNotBlank()) filename else "wellness-flex-card.png"
                val cleanBase64 = dataUrl.substringAfter(",", dataUrl)
                pendingExportPngBase64 = cleanBase64
                runOnUiThread {
                    try {
                        createImageLauncher.launch(safeName)
                    } catch (_: Exception) {
                        pendingExportPngBase64 = null
                        Toast.makeText(this@MainActivity, "Unable to open Save Image dialog.", Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }

            @JavascriptInterface
            fun exportAudioWav(filename: String, dataUrl: String): Boolean {
                val safeName = if (filename.isNotBlank()) filename else "beat-lab-loop.wav"
                val cleanBase64 = dataUrl.substringAfter(",", dataUrl)
                pendingExportWavBase64 = cleanBase64
                runOnUiThread {
                    try {
                        createAudioWavLauncher.launch(safeName)
                    } catch (_: Exception) {
                        pendingExportWavBase64 = null
                        Toast.makeText(this@MainActivity, "Unable to open Save Audio dialog.", Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }

            @JavascriptInterface
            fun exportIcsCalendar(filename: String, icsContent: String): Boolean {
                val safeName = if (filename.isNotBlank()) filename else "my-wellness-schedule.ics"
                pendingExportIcs = icsContent
                runOnUiThread {
                    try {
                        createIcsLauncher.launch(safeName)
                    } catch (_: Exception) {
                        pendingExportIcs = null
                        Toast.makeText(this@MainActivity, "Unable to open Save Calendar (.ics) dialog.", Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }

            @JavascriptInterface
            fun notifyTimer(title: String, body: String, ongoing: Boolean) {
                runOnUiThread {
                    try {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            return@runOnUiThread
                        }
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return@runOnUiThread
                        val channelId = if (ongoing) "wellness_timer_live" else "wellness_timer_done"
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            val ch = if (ongoing) {
                                NotificationChannel(channelId, "Active Timer Countdown", NotificationManager.IMPORTANCE_LOW).apply {
                                    setSound(null, null)
                                    enableVibration(false)
                                }
                            } else {
                                NotificationChannel(channelId, "Timer Completed Alerts", NotificationManager.IMPORTANCE_HIGH)
                            }
                            nm.createNotificationChannel(ch)
                        }
                        val openIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val pendingIntent = PendingIntent.getActivity(
                            this@MainActivity,
                            if (ongoing) 9101 else 9102,
                            openIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val builder = NotificationCompat.Builder(this@MainActivity, channelId)
                            .setSmallIcon(R.drawable.ic_stat_wellness)
                            .setContentTitle(title.ifBlank { "Focus Timer" })
                            .setContentText(body)
                            .setContentIntent(pendingIntent)
                            .setOngoing(ongoing)
                            .setAutoCancel(!ongoing)
                            .setOnlyAlertOnce(ongoing)
                            .setPriority(if (ongoing) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
                        if (ongoing) {
                            builder.setSilent(true)
                            nm.notify(9101, builder.build())
                        } else {
                            nm.cancel(9101)
                            nm.notify(9102, builder.build())
                        }
                    } catch (_: Exception) {
                        // Ignore notification errors on restricted devices
                    }
                }
            }

            @JavascriptInterface
            fun clearTimerNotification() {
                runOnUiThread {
                    try {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return@runOnUiThread
                        nm.cancel(9101)
                    } catch (_: Exception) {}
                }
            }

            @JavascriptInterface
            fun haptic(kind: String) {
                runOnUiThread {
                    try {
                        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                        } else {
                            @Suppress("DEPRECATION")
                            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                        }
                        if (vibrator == null || !vibrator.hasVibrator()) return@runOnUiThread
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            when (kind) {
                                "tick" -> vibrator.vibrate(VibrationEffect.createOneShot(9L, 70))
                                "switch" -> vibrator.vibrate(VibrationEffect.createOneShot(16L, 145))
                                "heavy" -> vibrator.vibrate(VibrationEffect.createOneShot(32L, 210))
                                "boom" -> vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 70L, 45L, 115L), intArrayOf(0, 235, 0, 255), -1))
                                "timer" -> vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 55L, 65L, 55L, 65L, 120L), intArrayOf(0, 175, 0, 195, 0, 235), -1))
                                else -> vibrator.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            when (kind) {
                                "tick" -> vibrator.vibrate(9L)
                                "switch" -> vibrator.vibrate(16L)
                                "heavy" -> vibrator.vibrate(32L)
                                "boom" -> vibrator.vibrate(longArrayOf(0L, 70L, 45L, 115L), -1)
                                "timer" -> vibrator.vibrate(longArrayOf(0L, 55L, 65L, 55L, 65L, 120L), -1)
                                else -> vibrator.vibrate(12L)
                            }
                        }
                    } catch (_: Exception) {
                        // Ignore devices without vibration hardware
                    }
                }
            }
            @JavascriptInterface
            fun startVoiceToText(): Boolean {
                runOnUiThread {
                    try {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note for Gilbert...")
                        }
                        speechRecognizerLauncher.launch(intent)
                    } catch (_: Exception) {
                        webView.evaluateJavascript("window.__onNativeSpeechResult && window.__onNativeSpeechResult('')", null)
                        Toast.makeText(this@MainActivity, "Voice typing service unavailable on this device.", Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }
        }, "WellnessBackupBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                if (url.host == "appassets.androidplatform.net") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                syncStateForNotifications()
                installSecretGameTrigger()
                syncHandler.postDelayed({ dismissSplashOverlay() }, 180L)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                fileChooserLauncher.launch("*/*")
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                runOnUiThread {
                    val needsAudio = request.resources.any { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                    if (needsAudio) {
                        val hasAudio = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasAudio) {
                            request.grant(request.resources)
                        } else {
                            pendingPermissionRequest?.deny()
                            pendingPermissionRequest = request
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    } else {
                        request.grant(request.resources)
                    }
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("window.__closeSecretConsole ? window.__closeSecretConsole() : false") { closed ->
                    if (closed == "true") return@evaluateJavascript
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        // Set up daily notifications (Yesterday's Recap + Self-Care + Active Gilbert Notes)
        WellnessNotificationScheduler.ensureChannels(this)
        requestNotificationsIfNeeded()
        WellnessNotificationScheduler.scheduleAll(this)

        // Loads your unmodified HTML file verbatim from app/src/main/assets/www/index.html
        webView.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
    }

    private fun dismissSplashOverlay() {
        if (splashDismissed) return
        splashDismissed = true
        val overlay = splashOverlay ?: return
        overlay.animate()
            .alpha(0f)
            .setDuration(240L)
            .withEndAction {
                overlay.visibility = View.GONE
                (overlay.parent as? ViewGroup)?.removeView(overlay)
                splashOverlay = null
            }
            .start()
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun syncStateForNotifications() {
        if (!::webView.isInitialized) return
        webView.evaluateJavascript(
            "(function(){ try { return localStorage.getItem('taper_track_state_v1') || ''; } catch(e) { return ''; } })()"
        ) { rawResult ->
            if (rawResult.isNullOrBlank() || rawResult == "null") return@evaluateJavascript
            try {
                val unwrapped = JSONArray("[$rawResult]").optString(0, "")
                if (unwrapped.startsWith("{")) {
                    WellnessNotificationScheduler.saveStateSnapshot(this, unwrapped)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun installSecretGameTrigger() {
        if (!::webView.isInitialized) return
        val script = "(function(){\n  if (window.__wellnessSecretHooked) return;\n  window.__wellnessSecretHooked = true;\n  var FRAME_ID = '__wellness_secret_console_frame';\n  var ASSET_MAP = {\n    racer: 'https://appassets.androidplatform.net/assets/www/neon-racer.html',\n    gta: 'https://appassets.androidplatform.net/assets/www/secret-gta.html',\n    kombat: 'https://appassets.androidplatform.net/assets/www/secret-kombat.html',\n    pool: 'https://appassets.androidplatform.net/assets/www/secret-pool.html'\n  };\n  function notifySecretState(active) {\n    try { window.postMessage({ type: 'WELLNESS_SECRET_GAME_STATE', active: Boolean(active) }, '*'); } catch (_) {}\n  }\n  function openSecretView(kind) {\n    var src = ASSET_MAP[kind];\n    if (!src) return;\n    var existing = document.getElementById(FRAME_ID);\n    if (existing) {\n      existing.src = src;\n      notifySecretState(true);\n      return;\n    }\n    var f = document.createElement('iframe');\n    f.id = FRAME_ID;\n    f.src = src;\n    f.style.cssText = 'position:fixed;inset:0;width:100%;height:100%;border:0;z-index:2147483647;background:#07060e;';\n    document.body.appendChild(f);\n    notifySecretState(true);\n  }\n  function closeSecretView() {\n    var f = document.getElementById(FRAME_ID);\n    if (f) {\n      f.remove();\n      notifySecretState(false);\n      return true;\n    }\n    return false;\n  }\n  window.__closeSecretKombat = closeSecretView;\n  window.__closeSecretGta = closeSecretView;\n  window.__closeSecretConsole = closeSecretView;\n\n  window.addEventListener('message', function(ev) {\n    if (!ev || !ev.data || !ev.data.type) return;\n    var t = ev.data.type;\n    if (t === 'LAUNCH_SECRET_GAME' && ev.data.game) {\n      openSecretView(ev.data.game);\n    } else if (t === 'BACK_TO_SECRET_CONSOLE' || t === 'CLOSE_SECRET_CONSOLE' || t === 'CLOSE_SECRET_GTA' || t === 'CLOSE_SECRET_KOMBAT' || t === 'CLOSE_SECRET_GAME') {\n      closeSecretView();\n    }\n  });\n})();"
        webView.evaluateJavascript(script, null)
    }

    override fun onResume() {
        super.onResume()
        syncHandler.removeCallbacks(periodicSyncRunnable)
        syncHandler.postDelayed(periodicSyncRunnable, 5_000L)
    }

    override fun onPause() {
        syncHandler.removeCallbacks(periodicSyncRunnable)
        syncStateForNotifications()
        super.onPause()
    }

    override fun onStop() {
        syncStateForNotifications()
        super.onStop()
    }

    override fun onDestroy() {
        syncHandler.removeCallbacks(periodicSyncRunnable)
        webView.destroy()
        super.onDestroy()
    }
}
