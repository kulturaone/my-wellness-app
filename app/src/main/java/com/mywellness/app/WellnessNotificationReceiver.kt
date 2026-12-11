package com.mywellness.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

class WellnessNotificationReceiver : BroadcastReceiver() {

    private val noteArchiveMs = 86_400_000L
    private val drBurgerThreats = listOf(
        "Non-compliance forfeits your left clavicle.",
        "Skip this dose and Dr. Burger confiscates your right patella.",
        "Refusal authorizes repossession of your floating twelfth rib.",
        "Warning: Your hyoid bone is currently held as collateral."
    )
    private val defaultThemeSongs = listOf(
        "Smile — Michael Jackson",
        "Scream — Michael Jackson & Janet Jackson",
        "Reminder — The Weeknd",
        "Hurry Up Tomorrow — The Weeknd",
        "Without a Warning — The Weeknd",
        "Timeless — The Weeknd & Playboi Carti",
        "On Our Own — Bobby Brown",
        "This Time Around — Michael Jackson",
        "Starboy — The Weeknd feat. Daft Punk",
        "Unfuckwittable — Kid Cudi",
        "KING — Kanye West",
        "Unbreakable — Michael Jackson",
        "HUMAN MADE — Kid Cudi",
        "Closer — Jon Green",
        "Human Sacrifice — Childish Gambino",
        "Sky's The Limit — The Notorious B.I.G.",
        "The Moment — Tame Impala",
        "Can't Tell Me Nothing — Kanye West"
    )

    override fun onReceive(context: Context, intent: Intent?) {
        val slot = intent?.getStringExtra(WellnessNotificationScheduler.EXTRA_SLOT) ?: return
        WellnessNotificationScheduler.ensureChannels(context)

        // Reschedule the next day's alarm right away
        when (slot) {
            WellnessNotificationScheduler.SLOT_RECAP -> {
                if (WellnessNotificationScheduler.ENABLE_RECAP) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_RECAP,
                        1001,
                        WellnessNotificationScheduler.RECAP_HOUR,
                        WellnessNotificationScheduler.RECAP_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_DR_BURGER_AM -> {
                if (WellnessNotificationScheduler.ENABLE_DR_BURGER) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_DR_BURGER_AM,
                        1002,
                        WellnessNotificationScheduler.DR_BURGER_AM_HOUR,
                        WellnessNotificationScheduler.DR_BURGER_AM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_DR_BURGER_PM -> {
                if (WellnessNotificationScheduler.ENABLE_DR_BURGER) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_DR_BURGER_PM,
                        1003,
                        WellnessNotificationScheduler.DR_BURGER_PM_HOUR,
                        WellnessNotificationScheduler.DR_BURGER_PM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_SELFCARE_AM -> {
                if (WellnessNotificationScheduler.ENABLE_SELFCARE) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_SELFCARE_AM,
                        1004,
                        WellnessNotificationScheduler.SELFCARE_AM_HOUR,
                        WellnessNotificationScheduler.SELFCARE_AM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_SELFCARE_PM -> {
                if (WellnessNotificationScheduler.ENABLE_SELFCARE) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_SELFCARE_PM,
                        1005,
                        WellnessNotificationScheduler.SELFCARE_PM_HOUR,
                        WellnessNotificationScheduler.SELFCARE_PM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_NOTES_AM -> {
                if (WellnessNotificationScheduler.ENABLE_NOTES) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_NOTES_AM,
                        1006,
                        WellnessNotificationScheduler.NOTES_AM_HOUR,
                        WellnessNotificationScheduler.NOTES_AM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_NOTES_PM -> {
                if (WellnessNotificationScheduler.ENABLE_NOTES) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_NOTES_PM,
                        1007,
                        WellnessNotificationScheduler.NOTES_PM_HOUR,
                        WellnessNotificationScheduler.NOTES_PM_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_INPUT_REMINDER -> {
                if (WellnessNotificationScheduler.ENABLE_INPUT_REMINDER) {
                    WellnessNotificationScheduler.scheduleNextInputReminder(context, forceNew = true)
                }
            }
            WellnessNotificationScheduler.SLOT_THEME_SONG -> {
                if (WellnessNotificationScheduler.ENABLE_THEME_SONG) {
                    WellnessNotificationScheduler.scheduleSlot(
                        context,
                        WellnessNotificationScheduler.SLOT_THEME_SONG,
                        1010,
                        WellnessNotificationScheduler.THEME_SONG_HOUR,
                        WellnessNotificationScheduler.THEME_SONG_MINUTE,
                        forceTomorrow = true
                    )
                }
            }
            WellnessNotificationScheduler.SLOT_MONTHLY_BACKUP -> {
                if (WellnessNotificationScheduler.ENABLE_MONTHLY_BACKUP) {
                    WellnessNotificationScheduler.scheduleMonthlyBackup(context, forceNextMonth = true)
                }
            }
        }

        if (!canPostNotifications(context)) return

        val rawJson = WellnessNotificationScheduler.loadStateSnapshot(context)
        val state = if (!rawJson.isNullOrBlank()) {
            try {
                JSONObject(rawJson)
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        when (slot) {
            WellnessNotificationScheduler.SLOT_RECAP -> {
                if (WellnessNotificationScheduler.ENABLE_RECAP && state != null) {
                    postYesterdayRecap(context, state)
                }
            }
            WellnessNotificationScheduler.SLOT_DR_BURGER_AM -> {
                if (WellnessNotificationScheduler.ENABLE_DR_BURGER) {
                    postDrBurgerReminderIfNeeded(context, state, isMorning = true)
                }
            }
            WellnessNotificationScheduler.SLOT_DR_BURGER_PM -> {
                if (WellnessNotificationScheduler.ENABLE_DR_BURGER) {
                    postDrBurgerReminderIfNeeded(context, state, isMorning = false)
                }
            }
            WellnessNotificationScheduler.SLOT_DR_BURGER_SNOOZE -> {
                if (WellnessNotificationScheduler.ENABLE_DR_BURGER) {
                    postDrBurgerSnoozeReminder(context, state)
                }
            }
            WellnessNotificationScheduler.SLOT_SELFCARE_AM,
            WellnessNotificationScheduler.SLOT_SELFCARE_PM -> {
                if (WellnessNotificationScheduler.ENABLE_SELFCARE && state != null) {
                    postSelfCareReminderIfDue(context, state)
                }
            }
            WellnessNotificationScheduler.SLOT_NOTES_AM,
            WellnessNotificationScheduler.SLOT_NOTES_PM -> {
                if (WellnessNotificationScheduler.ENABLE_NOTES && state != null) {
                    postActiveNoteReminderIfPresent(context, state)
                }
            }
            WellnessNotificationScheduler.SLOT_INPUT_REMINDER -> {
                if (WellnessNotificationScheduler.ENABLE_INPUT_REMINDER) {
                    val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    if (!WellnessNotificationScheduler.isQuietHour(nowHour)) {
                        postInputCheckInReminder(context, state)
                    }
                }
            }
            WellnessNotificationScheduler.SLOT_THEME_SONG -> {
                if (WellnessNotificationScheduler.ENABLE_THEME_SONG) {
                    postMidnightThemeSong(context, state)
                }
            }
            WellnessNotificationScheduler.SLOT_MONTHLY_BACKUP -> {
                if (WellnessNotificationScheduler.ENABLE_MONTHLY_BACKUP) {
                    postMonthlyBackupReminder(context)
                }
            }
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun formatDateStr(cal: Calendar): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }

    private fun diffDays(startStr: String, endStr: String): Int {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val d1 = sdf.parse(startStr) ?: return 0
            val d2 = sdf.parse(endStr) ?: return 0
            ((d2.time - d1.time) / 86_400_000.0).roundToInt()
        } catch (_: Exception) {
            0
        }
    }

    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @SuppressLint("MissingPermission")
    private fun postYesterdayRecap(context: Context, state: JSONObject) {
        val yCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayStr = formatDateStr(yCal)
        val todayStr = formatDateStr(Calendar.getInstance())
        val daysObj = state.optJSONObject("days")
        val rec = daysObj?.optJSONObject(yesterdayStr)
        val goldStars = max(0, state.optInt("goldStars", 0))

        val planStart = state.optString("planStartDate", todayStr)
        val elapsed = diffDays(planStart, yesterdayStr)
        val weeks = if (elapsed > 0) floor(elapsed / 7.0).toInt() else 0

        val calGoal = max(
            state.optInt("calTargetLimit", 1500),
            state.optInt("calStartLimit", 1500) - weeks * state.optInt("calWeeklyDrop", 0)
        )
        val baseNicCap = max(
            state.optInt("nicTargetLimit", 0),
            state.optInt("nicStartLimit", 8) - weeks * state.optInt("nicWeeklyDrop", 1)
        )

        val nf = NumberFormat.getIntegerInstance(Locale.US)
        val title = "Yesterday's Wellness Recap"
        val summaryLine: String
        val expandedText: String

        if (rec == null) {
            summaryLine = "Fresh start today · ★ $goldStars Gold Stars"
            expandedText = "No entries were logged yesterday ($yesterdayStr). Ready for a clean day today — you have ★ $goldStars Gold Stars banked."
        } else if (rec.optBoolean("checkedOut", false)) {
            summaryLine = "Checked out yesterday — fresh start today!"
            expandedText = "🤫 We won't talk about yesterday ($yesterdayStr). Fresh start today with ★ $goldStars Gold Stars banked."
        } else {
            val calories = max(0, rec.optInt("calories", 0))
            val pouches = max(0, rec.optInt("pouches", 0))
            val extensions = max(0, rec.optInt("pouchExtensions", 0))
            val nicCap = baseNicCap + extensions

            val checks = rec.optJSONArray("wellnessChecks")
            var moodLine = "Mood: No check-ins"
            if (checks != null && checks.length() > 0) {
                var sum = 0.0
                for (i in 0 until checks.length()) {
                    sum += checks.optJSONObject(i)?.optDouble("score", 3.0) ?: 3.0
                }
                val avg = sum / checks.length()
                moodLine = String.format(Locale.US, "Mood: %.1f/5 avg (%d check-ins)", avg, checks.length())
            }

            val fc = rec.optJSONObject("focusCompleted")
            var focusDone = 0
            if (fc != null) {
                if (fc.optBoolean("music", false)) focusDone++
                if (fc.optBoolean("physical", false)) focusDone++
                if (fc.optBoolean("reading", false)) focusDone++
            }

            val smokeVape = max(0, rec.optInt("smokeVapeCount", 0))
            val drinks = max(0, rec.optInt("drinkCount", 0))
            val caffeineMg = max(0, rec.optInt("caffeineMg", 0))

            val calStatus = if (calories <= calGoal) "On track" else "Over by ${nf.format(calories - calGoal)}"
            val nicStatus = if (pouches <= nicCap) "Within cap" else "Over cap"

            summaryLine = "${nf.format(calories)}/${nf.format(calGoal)} kcal · $pouches/$nicCap pouches · ★ $goldStars"
            expandedText = buildString {
                append("Calories: ${nf.format(calories)} / ${nf.format(calGoal)} kcal ($calStatus)\n")
                append("Nicotine: $pouches / $nicCap pouches (${pouches * 4}mg · $nicStatus)\n")
                if (smokeVape > 0 || drinks > 0 || caffeineMg > 0) {
                    val extras = mutableListOf<String>()
                    if (smokeVape > 0) extras.add("Smoke/Vape: $smokeVape")
                    if (drinks > 0) extras.add("Drinks: $drinks")
                    if (caffeineMg > 0) extras.add("Caffeine: ${caffeineMg}mg")
                    append(extras.joinToString(" · ") + "\n")
                }
                append("$moodLine\n")
                append("Focus Blocks: $focusDone/3 · ★ $goldStars Gold Stars")
            }
        }

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_RECAP)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2001))
            .build()

        NotificationManagerCompat.from(context).notify(3001, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postSelfCareReminderIfDue(context: Context, state: JSONObject) {
        val routines = state.optJSONArray("selfCareRoutines") ?: return
        val todayStr = formatDateStr(Calendar.getInstance())
        val dueNames = mutableListOf<String>()

        for (i in 0 until routines.length()) {
            val item = routines.optJSONObject(i) ?: continue
            val nextDue = item.optString("nextDueDate", "")
            val name = item.optString("name", "").trim()
            if (name.isNotEmpty() && nextDue.length == 10 && nextDue <= todayStr) {
                val emoji = item.optString("emoji", "🧴")
                val status = if (nextDue < todayStr) "(overdue)" else "(due today)"
                dueNames.add("$emoji $name $status")
            }
        }

        if (dueNames.isEmpty()) return

        val title = if (dueNames.size == 1) "Self-Care Due Today" else "Self-Care Due (${dueNames.size} routines)"
        val shortBody = dueNames.joinToString(" · ")
        val fullBody = dueNames.joinToString("\n") + "\nTap to log your self-care routine."

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_SELFCARE)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullBody))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2002))
            .build()

        NotificationManagerCompat.from(context).notify(3002, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postActiveNoteReminderIfPresent(context: Context, state: JSONObject) {
        val notes = state.optJSONArray("notes") ?: return
        val now = System.currentTimeMillis()
        val activeTexts = mutableListOf<String>()

        for (i in 0 until notes.length()) {
            val n = notes.optJSONObject(i) ?: continue
            val createdAt = n.optLong("createdAt", 0L)
            val text = n.optString("text", "").trim()
            if (text.isNotEmpty() && createdAt > 0L && (now - createdAt) < noteArchiveMs) {
                activeTexts.add(text)
            }
        }

        if (activeTexts.isEmpty()) return

        val title = if (activeTexts.size == 1) {
            "🦍 Gilbert Note Reminder"
        } else {
            "🦍 Gilbert Note Reminders (${activeTexts.size} active)"
        }
        val preview = activeTexts.first().let { if (it.length > 90) it.take(87) + "..." else it }
        val expanded = activeTexts.take(3).joinToString("\n• ", prefix = "• ")

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_NOTES)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2003))
            .build()

        NotificationManagerCompat.from(context).notify(3003, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postDrBurgerReminderIfNeeded(context: Context, state: JSONObject?, isMorning: Boolean) {
        val cal = Calendar.getInstance()
        val todayStr = formatDateStr(cal)
        val slotKey = if (isMorning) "${todayStr}_6_10am" else "${todayStr}_8pm_1am"

        val dismissedObj = state?.optJSONObject("drBurgerDismissed")
        if (dismissedObj?.optBoolean(slotKey, false) == true) return

        val savedThreat = state?.optJSONObject("drBurgerThreatsBySlot")?.optString(slotKey, "")?.trim()
        val threatIdx = (cal.get(Calendar.DAY_OF_YEAR) + if (isMorning) 0 else 1) % drBurgerThreats.size
        val threat = if (!savedThreat.isNullOrEmpty()) savedThreat else drBurgerThreats[threatIdx]

        val title = if (isMorning) "🍔 Dr. Burger — Morning Dose" else "🍔 Dr. Burger — Evening Dose"
        val shortText = "dont forget your medicine. - Dr Burger"
        val expandedText = "$shortText\n$threat"

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_DR_BURGER)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, if (isMorning) 2004 else 2005))
            .build()

        NotificationManagerCompat.from(context).notify(3004, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postDrBurgerSnoozeReminder(context: Context, state: JSONObject?) {
        val snoozeSlot = state?.optString("drBurgerSnoozeSlot", "") ?: ""
        if (snoozeSlot.isNotEmpty() &&
            state?.optJSONObject("drBurgerDismissed")?.optBoolean(snoozeSlot, false) == true
        ) {
            return
        }
        val savedThreat = if (snoozeSlot.isNotEmpty()) {
            state?.optJSONObject("drBurgerThreatsBySlot")?.optString(snoozeSlot, "")?.trim()
        } else {
            ""
        }
        val threat = if (!savedThreat.isNullOrEmpty()) savedThreat else drBurgerThreats[0]

        val title = "🍔 Dr. Burger — 1-Hour Reminder"
        val shortText = "Your 1-hour snooze is up! dont forget your medicine. - Dr Burger"
        val expandedText = "$shortText\n$threat"

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_DR_BURGER)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2007))
            .build()

        NotificationManagerCompat.from(context).notify(3004, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postInputCheckInReminder(context: Context, state: JSONObject?) {
        val todayStr = formatDateStr(Calendar.getInstance())
        val rec = state?.optJSONObject("days")?.optJSONObject(todayStr)
        val nf = NumberFormat.getIntegerInstance(Locale.US)

        val title = "Quick Wellness Check-In"
        val shortText: String
        val expandedText: String

        if (state == null || rec == null) {
            shortText = "Tap to log meals, pouches, drinks, or a quick mood check-in."
            expandedText = "Have anything new to log today? Open My Wellness App to record your calories, nicotine pouches, smoke/vape, drinks, or a mood check-in."
        } else {
            val planStart = state.optString("planStartDate", todayStr)
            val elapsed = diffDays(planStart, todayStr)
            val weeks = if (elapsed > 0) floor(elapsed / 7.0).toInt() else 0

            val calGoal = max(
                state.optInt("calTargetLimit", 1500),
                state.optInt("calStartLimit", 1500) - weeks * state.optInt("calWeeklyDrop", 0)
            )
            val baseNicCap = max(
                state.optInt("nicTargetLimit", 0),
                state.optInt("nicStartLimit", 8) - weeks * state.optInt("nicWeeklyDrop", 1)
            )
            val calories = max(0, rec.optInt("calories", 0))
            val pouches = max(0, rec.optInt("pouches", 0))
            val extensions = max(0, rec.optInt("pouchExtensions", 0))
            val nicCap = baseNicCap + extensions
            val smokeVape = max(0, rec.optInt("smokeVapeCount", 0))
            val drinks = max(0, rec.optInt("drinkCount", 0))
            val caffeineMg = max(0, rec.optInt("caffeineMg", 0))
            val checksCount = rec.optJSONArray("wellnessChecks")?.length() ?: 0

            shortText = "Today: ${nf.format(calories)}/${nf.format(calGoal)} kcal · $pouches/$nicCap pouches — tap to log"
            expandedText = buildString {
                append("Time for a quick log update! So far today:\n")
                append("• Calories: ${nf.format(calories)} / ${nf.format(calGoal)} kcal\n")
                append("• Pouches: $pouches / $nicCap")
                if (smokeVape > 0) append(" · Smoke/Vape: $smokeVape")
                if (drinks > 0) append(" · Drinks: $drinks")
                if (caffeineMg > 0) append(" · Caffeine: ${caffeineMg}mg")
                append("\n• Mood check-ins: $checksCount")
            }
        }

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_INPUT_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2006))
            .build()

        NotificationManagerCompat.from(context).notify(3005, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postMidnightThemeSong(context: Context, state: JSONObject?) {
        val songs = mutableListOf<String>()
        songs.addAll(defaultThemeSongs)
        val customArr = state?.optJSONArray("customThemeSongs")
        if (customArr != null) {
            for (i in 0 until customArr.length()) {
                val item = customArr.optJSONObject(i) ?: continue
                val t = item.optString("title", "").trim()
                val a = item.optString("artist", "").trim()
                if (t.isNotEmpty()) {
                    songs.add(if (a.isNotEmpty()) "$t — $a" else t)
                }
            }
        }
        if (songs.isEmpty()) return

        val cal = Calendar.getInstance()
        val todayStr = formatDateStr(cal)
        val daySeed = cal.get(Calendar.YEAR) * 372 + (cal.get(Calendar.MONTH) + 1) * 31 + cal.get(Calendar.DAY_OF_MONTH)
        var nextIdx = ((daySeed % songs.size) + songs.size) % songs.size
        val lastDate = state?.optString("lastThemeSongDate", "") ?: ""
        val savedIdx = state?.optInt("songIndex", -1) ?: -1
        if (lastDate == todayStr && savedIdx >= 0) {
            nextIdx = savedIdx % songs.size
        } else if (songs.size > 1 && savedIdx >= 0 && nextIdx == (savedIdx % songs.size)) {
            nextIdx = (nextIdx + 1) % songs.size
        }

        val songTitle = songs[nextIdx]
        val title = "♫ New Theme Song"
        val shortText = "Today's Theme Song: $songTitle"
        val expandedText = "It's 12:00 AM — your new Theme Song for today is $songTitle. Tap to open My Wellness App and press Play."

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_THEME_SONG)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2008))
            .build()

        NotificationManagerCompat.from(context).notify(3006, notif)
    }

    @SuppressLint("MissingPermission")
    private fun postMonthlyBackupReminder(context: Context) {
        val title = "Monthly Backup Reminder"
        val shortText = "Time to export a fresh local backup of your My Wellness App data."
        val expandedText = "Everything stays 100% on your device. Open Goals → Export JSON Backup to save a fresh monthly copy."

        val notif = NotificationCompat.Builder(context, WellnessNotificationScheduler.CHANNEL_MONTHLY_BACKUP)
            .setSmallIcon(R.drawable.ic_stat_wellness)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, 2009))
            .build()

        NotificationManagerCompat.from(context).notify(3007, notif)
    }
}
