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
    const val SLOT_RECAP = "recap"
    const val SLOT_DR_BURGER_AM = "dr_burger_am"
    const val SLOT_DR_BURGER_PM = "dr_burger_pm"
    const val SLOT_DR_BURGER_SNOOZE = "dr_burger_snooze"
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
        syncDrBurgerSnooze(context, stateJson)
    }

    fun syncDrBurgerSnooze(context: Context, stateJson: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!ENABLE_DR_BURGER || stateJson.isNullOrBlank()) {
            cancelSlot(context, SLOT_DR_BURGER_SNOOZE, 1009)
            prefs.edit().remove(KEY_DR_BURGER_SNOOZE_MS).apply()
            return
        }
        try {
            val state = JSONObject(stateJson)
            val snoozeUntil = state.optLong("drBurgerSnoozeUntil", 0L)
            val snoozeSlot = state.optString("drBurgerSnoozeSlot", "")
            val dismissed = snoozeSlot.isNotEmpty() &&
                state.optJSONObject("drBurgerDismissed")?.optBoolean(snoozeSlot, false) == true
            val now = System.currentTimeMillis()
            if (snoozeUntil > now + 5_000L && !dismissed) {
                val lastScheduled = prefs.getLong(KEY_DR_BURGER_SNOOZE_MS, 0L)
                if (lastScheduled != snoozeUntil) {
                    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                    val intent = Intent(context, WellnessNotificationReceiver::class.java).apply {
                        putExtra(EXTRA_SLOT, SLOT_DR_BURGER_SNOOZE)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        1009,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        snoozeUntil,
                        pendingIntent
                    )
                    prefs.edit().putLong(KEY_DR_BURGER_SNOOZE_MS, snoozeUntil).apply()
                }
            } else {
                cancelSlot(context, SLOT_DR_BURGER_SNOOZE, 1009)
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
            description = "Twice-daily AM and PM medicine reminders from Dr. Burger."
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

        if (ENABLE_DR_BURGER) {
            scheduleSlot(context, SLOT_DR_BURGER_AM, 1002, DR_BURGER_AM_HOUR, DR_BURGER_AM_MINUTE)
            scheduleSlot(context, SLOT_DR_BURGER_PM, 1003, DR_BURGER_PM_HOUR, DR_BURGER_PM_MINUTE)
        } else {
            cancelSlot(context, SLOT_DR_BURGER_AM, 1002)
            cancelSlot(context, SLOT_DR_BURGER_PM, 1003)
        }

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
        syncDrBurgerSnooze(context, loadStateSnapshot(context))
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
