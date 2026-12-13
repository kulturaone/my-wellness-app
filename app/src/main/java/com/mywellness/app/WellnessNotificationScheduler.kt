package com.mywellness.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

object WellnessNotificationScheduler {

    private const val PREFS_NAME = "wellness_sync_prefs"
    private const val KEY_STATE_JSON = "taper_track_state_v1"
    private const val KEY_NEXT_INPUT_TRIGGER_MS = "next_input_reminder_ms"
    private const val KEY_DR_BURGER_SNOOZE_MS = "dr_burger_snooze_ms"

    const val CHANNEL_RECAP = "wellness_daily_recap"
    const val CHANNEL_DR_BURGER = "wellness_dr_burger"
    const val CHANNEL_SELFCARE = "wellness_self_care"
    const val CHANNEL_NOTES = "wellness_active_notes"
    const val CHANNEL_INPUT_REMINDER = "wellness_input_reminder"
    const val CHANNEL_THEME_SONG = "wellness_theme_song"
    const val CHANNEL_MONTHLY_BACKUP = "wellness_monthly_backup"

    const val EXTRA_SLOT = "extra_notification_slot"
    const val EXTRA_DRB_TITLE = "extra_drb_title"
    const val EXTRA_DRB_BODY = "extra_drb_body"
    const val EXTRA_DRB_SLOT_KEY = "extra_drb_slot_key"
    const val SLOT_RECAP = "recap"
    const val SLOT_DR_BURGER_AM = "dr_burger_am"
    const val SLOT_DR_BURGER_PM = "dr_burger_pm"
    const val SLOT_DR_BURGER_SNOOZE = "dr_burger_snooze"
    const val SLOT_DR_BURGER_USER = "dr_burger_user"
    const val SLOT_SELFCARE_AM = "selfcare_am"
    const val SLOT_SELFCARE_PM = "selfcare_pm"
    const val SLOT_NOTES_AM = "notes_am"
    const val SLOT_NOTES_PM = "notes_pm"
    const val SLOT_INPUT_REMINDER = "input_reminder"
    const val SLOT_THEME_SONG = "theme_song"
    const val SLOT_MONTHLY_BACKUP = "monthly_backup"

    const val ENABLE_RECAP = true
    const val ENABLE_DR_BURGER = true
    const val ENABLE_SELFCARE = true
    const val ENABLE_NOTES = true
    const val ENABLE_INPUT_REMINDER = true
    const val ENABLE_THEME_SONG = true
    const val ENABLE_MONTHLY_BACKUP = true

    const val RECAP_HOUR = 6
    const val RECAP_MINUTE = 0
    const val DR_BURGER_AM_HOUR = 7
    const val DR_BURGER_AM_MINUTE = 0
    const val DR_BURGER_PM_HOUR = 19
    const val DR_BURGER_PM_MINUTE = 0
    const val SELFCARE_AM_HOUR = 8
    const val SELFCARE_AM_MINUTE = 0
    const val SELFCARE_PM_HOUR = 20
    const val SELFCARE_PM_MINUTE = 0
    const val NOTES_AM_HOUR = 9
    const val NOTES_AM_MINUTE = 0
    const val NOTES_PM_HOUR = 21
    const val NOTES_PM_MINUTE = 0
    const val THEME_SONG_HOUR = 0
    const val THEME_SONG_MINUTE = 0
    const val MONTHLY_BACKUP_HOUR = 10
    const val MONTHLY_BACKUP_MINUTE = 0

    const val INPUT_MIN_HOURS = 4
    const val INPUT_MAX_HOURS = 8
    const val QUIET_START_HOUR = 23 // 11:00 PM
    const val QUIET_END_HOUR = 5    // 5:00 AM

    fun isQuietHour(hourOfDay: Int): Boolean {
        return hourOfDay >= QUIET_START_HOUR || hourOfDay < QUIET_END_HOUR
    }

    fun saveStateSnapshot(context: Context, stateJson: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATE_JSON, stateJson)
            .apply()
        syncDrBurgerSchedule(context, stateJson)
    }

    private fun format12h(hour24: Int, minute: Int): String {
        val h12 = if (hour24 % 12 == 0) 12 else hour24 % 12
        val ap = if (hour24 >= 12) "PM" else "AM"
        return String.format(Locale.US, "%d:%02d %s", h12, minute, ap)
    }

    private fun dateKey(cal: Calendar): String {
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private data class DrBurgerCandidate(
        val triggerMs: Long,
        val title: String,
        val body: String,
        val slotKey: String
    )

    fun syncDrBurgerSchedule(context: Context, stateJson: String?, minAfterMs: Long = 0L) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        // Always cancel legacy hardcoded AM/PM slots so Dr. Burger strictly follows user inputs
        cancelSlot(context, SLOT_DR_BURGER_AM, 1002)
        cancelSlot(context, SLOT_DR_BURGER_PM, 1003)

        if (!ENABLE_DR_BURGER || stateJson.isNullOrBlank()) {
            cancelSlot(context, SLOT_DR_BURGER_USER, 1009)
            prefs.edit().remove(KEY_DR_BURGER_SNOOZE_MS).apply()
            return
        }
        try {
            val state = JSONObject(stateJson)
            val enabledPopups = state.optJSONObject("enabledPopups")
            if (enabledPopups != null && enabledPopups.has("drBurger") && !enabledPopups.optBoolean("drBurger", true)) {
                cancelSlot(context, SLOT_DR_BURGER_USER, 1009)
                prefs.edit().remove(KEY_DR_BURGER_SNOOZE_MS).apply()
                return
            }

            val now = System.currentTimeMillis()
            val floorMs = maxOf(now + 4_000L, minAfterMs)
            val dismissedObj = state.optJSONObject("drBurgerDismissed")
            val daysObj = state.optJSONObject("days")
            val candidates = mutableListOf<DrBurgerCandidate>()

            // 1. User's custom countdown timer
            val customTimerUntil = state.optLong("drBurgerCustomTimerUntil", 0L)
            val customMins = state.optInt("drBurgerCustomTimerMins", 0)
            val customTimerKey = "timer_${customTimerUntil}"
            val customDismissed = dismissedObj?.optBoolean(customTimerKey, false) == true
            if (customTimerUntil > floorMs && !customDismissed) {
                val tTitle = if (customMins > 0) "🍔 Dr. Burger — ${customMins}-Min Timer" else "🍔 Dr. Burger — Custom Timer"
                val tBody = if (customMins > 0) {
                    "Your ${customMins}-min timer is up! dont forget your medicine. - Dr Burger"
                } else {
                    "Your custom timer is up! dont forget your medicine. - Dr Burger"
                }
                candidates.add(DrBurgerCandidate(customTimerUntil, tTitle, tBody, customTimerKey))
            }

            // 2. User's custom snooze reminder
            val snoozeUntil = state.optLong("drBurgerSnoozeUntil", 0L)
            val snoozeMins = state.optInt("drBurgerSnoozeMins", 0)
            val snoozeSlot = state.optString("drBurgerSnoozeSlot", "")
            val snoozeDismissed = snoozeSlot.isNotEmpty() && dismissedObj?.optBoolean(snoozeSlot, false) == true
            if (snoozeUntil > floorMs && !snoozeDismissed) {
                val sTitle = if (snoozeMins > 0) "🍔 Dr. Burger — ${snoozeMins}-Min Snooze" else "🍔 Dr. Burger — Snooze Reminder"
                val sBody = if (snoozeMins > 0) {
                    "Your ${snoozeMins}-min snooze is up! dont forget your medicine. - Dr Burger"
                } else {
                    "Your snooze is up! dont forget your medicine. - Dr Burger"
                }
                candidates.add(DrBurgerCandidate(snoozeUntil, sTitle, sBody, snoozeSlot))
            }

            // 3. User's scheduled Medications (name, dose, unit & exact HH:MM time)
            val medsArr = state.optJSONArray("medications")
            if (medsArr != null) {
                for (i in 0 until medsArr.length()) {
                    val med = medsArr.optJSONObject(i) ?: continue
                    if (!med.optBoolean("enabled", true)) continue
                    val medId = med.optString("id", "")
                    val medName = med.optString("name", "").trim().ifEmpty { "Medication" }
                    val timeStr = med.optString("time", "").trim()
                    val parts = timeStr.split(":")
                    if (parts.size != 2) continue
                    val hh = parts[0].toIntOrNull() ?: continue
                    val mm = parts[1].toIntOrNull() ?: continue
                    if (hh !in 0..23 || mm !in 0..59) continue

                    val cal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, hh)
                        set(Calendar.MINUTE, mm)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    var dayStr = dateKey(cal)
                    var slotKey = "${dayStr}_med_${medId}"
                    val takenToday = daysObj?.optJSONObject(dayStr)?.optJSONObject("medsTaken")?.optBoolean(medId, false) == true
                    val dismissedToday = dismissedObj?.optBoolean(slotKey, false) == true
                    if (cal.timeInMillis <= floorMs || takenToday || dismissedToday) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        dayStr = dateKey(cal)
                        slotKey = "${dayStr}_med_${medId}"
                    }
                    val doseVal = med.optDouble("startDose", med.optDouble("dose", 1.0))
                    val doseStr = if (doseVal == doseVal.toInt().toDouble()) doseVal.toInt().toString() else String.format(Locale.US, "%.1f", doseVal)
                    val unitStr = med.optString("unit", "mg").trim().ifEmpty { "dose" }
                    candidates.add(
                        DrBurgerCandidate(
                            triggerMs = cal.timeInMillis,
                            title = "🍔 Dr. Burger • ${format12h(hh, mm)} Meds",
                            body = "Take ${medName} — ${doseStr} ${unitStr}",
                            slotKey = slotKey
                        )
                    )
                }
            }

            // 4. User's custom daily Dr. Burger times (appState.drBurgerTimes)
            val timesArr = state.optJSONArray("drBurgerTimes")
            if (timesArr != null) {
                for (i in 0 until timesArr.length()) {
                    val timeStr = timesArr.optString(i, "").trim()
                    val parts = timeStr.split(":")
                    if (parts.size != 2) continue
                    val hh = parts[0].toIntOrNull() ?: continue
                    val mm = parts[1].toIntOrNull() ?: continue
                    if (hh !in 0..23 || mm !in 0..59) continue

                    val cal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, hh)
                        set(Calendar.MINUTE, mm)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    var dayStr = dateKey(cal)
                    var slotKey = "${dayStr}_t_${timeStr}"
                    val dismissedToday = dismissedObj?.optBoolean(slotKey, false) == true
                    if (cal.timeInMillis <= floorMs || dismissedToday) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        dayStr = dateKey(cal)
                        slotKey = "${dayStr}_t_${timeStr}"
                    }
                    candidates.add(
                        DrBurgerCandidate(
                            triggerMs = cal.timeInMillis,
                            title = "🍔 Dr. Burger • ${format12h(hh, mm)} Reminder",
                            body = "dont forget your medicine. - Dr Burger",
                            slotKey = slotKey
                        )
                    )
                }
            }

            val next = candidates.minByOrNull { it.triggerMs }
            if (next != null) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
                    putExtra(EXTRA_SLOT, SLOT_DR_BURGER_USER)
                    putExtra(EXTRA_DRB_TITLE, next.title)
                    putExtra(EXTRA_DRB_BODY, next.body)
                    putExtra(EXTRA_DRB_SLOT_KEY, next.slotKey)
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    1009,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    next.triggerMs,
                    pendingIntent
                )
                prefs.edit().putLong(KEY_DR_BURGER_SNOOZE_MS, next.triggerMs).apply()
            } else {
                cancelSlot(context, SLOT_DR_BURGER_USER, 1009)
                prefs.edit().remove(KEY_DR_BURGER_SNOOZE_MS).apply()
            }
        } catch (_: Exception) {
            // Ignore malformed state JSON
        }
    }

    fun loadStateSnapshot(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STATE_JSON, null)
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val recapChannel = NotificationChannel(
            CHANNEL_RECAP,
            "Yesterday's Stats Recap",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily morning summary of yesterday's calories, nicotine pouches, mood, and focus blocks."
        }

        val drBurgerChannel = NotificationChannel(
            CHANNEL_DR_BURGER,
            "Dr. Burger Medicine Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Custom medicine, taper schedule, and timer reminders from Dr. Burger."
        }

        val selfCareChannel = NotificationChannel(
            CHANNEL_SELFCARE,
            "Self-Care Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Twice-daily reminders when hair, skin, or custom self-care routines are due."
        }

        val notesChannel = NotificationChannel(
            CHANNEL_NOTES,
            "Gilbert Note Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Twice-daily reminders for active notes guarded by Gilbert within 24 hours."
        }

        val inputChannel = NotificationChannel(
            CHANNEL_INPUT_REMINDER,
            "Log Input Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Periodic reminders every $INPUT_MIN_HOURS–$INPUT_MAX_HOURS hours to log meals, pouches, and check-ins (quiet 11 PM – 5 AM)."
        }

        val themeSongChannel = NotificationChannel(
            CHANNEL_THEME_SONG,
            "Daily Theme Song",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily 12:00 AM notification announcing your new Theme Song for the day."
        }

        val monthlyBackupChannel = NotificationChannel(
            CHANNEL_MONTHLY_BACKUP,
            "Monthly Backup Reminder",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Monthly reminder to export a local JSON backup of your My Wellness App data."
        }

        nm.createNotificationChannel(recapChannel)
        nm.createNotificationChannel(drBurgerChannel)
        nm.createNotificationChannel(selfCareChannel)
        nm.createNotificationChannel(notesChannel)
        nm.createNotificationChannel(inputChannel)
        nm.createNotificationChannel(themeSongChannel)
        nm.createNotificationChannel(monthlyBackupChannel)
    }

    fun scheduleAll(context: Context) {
        ensureChannels(context)
        if (ENABLE_RECAP) {
            scheduleSlot(context, SLOT_RECAP, 1001, RECAP_HOUR, RECAP_MINUTE)
        } else {
            cancelSlot(context, SLOT_RECAP, 1001)
        }

        // Dr. Burger alarms strictly follow the user's configured times, medications & timers
        syncDrBurgerSchedule(context, loadStateSnapshot(context))

        if (ENABLE_SELFCARE) {
            scheduleSlot(context, SLOT_SELFCARE_AM, 1004, SELFCARE_AM_HOUR, SELFCARE_AM_MINUTE)
            scheduleSlot(context, SLOT_SELFCARE_PM, 1005, SELFCARE_PM_HOUR, SELFCARE_PM_MINUTE)
        } else {
            cancelSlot(context, SLOT_SELFCARE_AM, 1004)
            cancelSlot(context, SLOT_SELFCARE_PM, 1005)
        }

        if (ENABLE_NOTES) {
            scheduleSlot(context, SLOT_NOTES_AM, 1006, NOTES_AM_HOUR, NOTES_AM_MINUTE)
            scheduleSlot(context, SLOT_NOTES_PM, 1007, NOTES_PM_HOUR, NOTES_PM_MINUTE)
        } else {
            cancelSlot(context, SLOT_NOTES_AM, 1006)
            cancelSlot(context, SLOT_NOTES_PM, 1007)
        }

        if (ENABLE_THEME_SONG) {
            scheduleSlot(context, SLOT_THEME_SONG, 1010, THEME_SONG_HOUR, THEME_SONG_MINUTE)
        } else {
            cancelSlot(context, SLOT_THEME_SONG, 1010)
        }

        if (ENABLE_MONTHLY_BACKUP) {
            scheduleMonthlyBackup(context, forceNextMonth = false)
        } else {
            cancelSlot(context, SLOT_MONTHLY_BACKUP, 1011)
        }

        scheduleNextInputReminder(context, forceNew = false)
    }

    fun scheduleNextInputReminder(context: Context, forceNew: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!ENABLE_INPUT_REMINDER) {
            cancelSlot(context, SLOT_INPUT_REMINDER, 1008)
            prefs.edit().remove(KEY_NEXT_INPUT_TRIGGER_MS).apply()
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
            putExtra(EXTRA_SLOT, SLOT_INPUT_REMINDER)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1008,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val now = System.currentTimeMillis()
        if (!forceNew) {
            val existingMs = prefs.getLong(KEY_NEXT_INPUT_TRIGGER_MS, 0L)
            if (existingMs > now + 30_000L) {
                val existingCal = Calendar.getInstance().apply { timeInMillis = existingMs }
                if (!isQuietHour(existingCal.get(Calendar.HOUR_OF_DAY))) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        existingMs,
                        pendingIntent
                    )
                    return
                }
            }
        }

        val minMinutes = INPUT_MIN_HOURS * 60
        val maxMinutes = maxOf(minMinutes, INPUT_MAX_HOURS * 60)
        val delayMinutes = if (maxMinutes > minMinutes) {
            Random.nextInt(minMinutes, maxMinutes + 1)
        } else {
            minMinutes
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = now + delayMinutes * 60_000L
        }

        val targetHour = cal.get(Calendar.HOUR_OF_DAY)
        if (targetHour >= QUIET_START_HOUR) {
            // Landed at 11:00 PM or later — defer to next morning after 5:00 AM
            cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.set(Calendar.HOUR_OF_DAY, QUIET_END_HOUR)
            cal.set(Calendar.MINUTE, Random.nextInt(0, 46))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        } else if (targetHour < QUIET_END_HOUR) {
            // Landed between midnight and 4:59 AM — defer to 5:00 AM same morning
            cal.set(Calendar.HOUR_OF_DAY, QUIET_END_HOUR)
            cal.set(Calendar.MINUTE, Random.nextInt(0, 46))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }

        prefs.edit().putLong(KEY_NEXT_INPUT_TRIGGER_MS, cal.timeInMillis).apply()
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            pendingIntent
        )
    }

    fun cancelSlot(context: Context, slot: String, requestCode: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
            putExtra(EXTRA_SLOT, slot)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    fun scheduleSlot(
        context: Context,
        slot: String,
        requestCode: Int,
        hour: Int,
        minute: Int,
        forceTomorrow: Boolean = false
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
            putExtra(EXTRA_SLOT, slot)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceTomorrow || timeInMillis <= System.currentTimeMillis() + 30_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            pendingIntent
        )
    }

    fun scheduleMonthlyBackup(context: Context, forceNextMonth: Boolean = false) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
            putExtra(EXTRA_SLOT, SLOT_MONTHLY_BACKUP)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            1011,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, MONTHLY_BACKUP_HOUR)
            set(Calendar.MINUTE, MONTHLY_BACKUP_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextMonth || timeInMillis <= System.currentTimeMillis() + 30_000L) {
                add(Calendar.MONTH, 1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
        }

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            pendingIntent
        )
    }
}
