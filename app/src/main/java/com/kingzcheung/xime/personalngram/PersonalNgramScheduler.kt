package com.kingzcheung.xime.personalngram

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import com.kingzcheung.xime.util.FileLogger
import java.util.Calendar
import java.util.TimeZone

object PersonalNgramScheduler {
    const val ACTION = "com.kingzcheung.xime.action.PERSONAL_NGRAM_TRAIN"
    private const val TAG = "PersonalNgramScheduler"
    private const val REQUEST_CODE = 0x4E47

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, PersonalNgramAlarmReceiver::class.java).setAction(ACTION)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun enable(context: Context, hour: Int, minute: Int) {
        PersonalNgramPreferences.setSchedule(context, true, hour, minute)
        scheduleNext(context)
    }

    fun disable(context: Context) {
        PersonalNgramPreferences.setSchedule(
            context,
            false,
            PersonalNgramPreferences.scheduleHour(context),
            PersonalNgramPreferences.scheduleMinute(context),
        )
        val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        alarmManager?.cancel(pendingIntent(context))
    }

    fun rescheduleIfNeeded(context: Context) {
        if (PersonalNgramPreferences.isScheduleEnabled(context)) scheduleNext(context)
    }

    fun scheduleNext(context: Context) {
        val app = context.applicationContext
        val hour = PersonalNgramPreferences.scheduleHour(app)
        val minute = PersonalNgramPreferences.scheduleMinute(app)
        val triggerAt = nextTriggerMillis(System.currentTimeMillis(), hour, minute)
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            val pi = pendingIntent(app)
            val exact = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure { FileLogger.w(TAG, "schedule personal ngram failed: ${it.message}") }
    }

    fun nextTriggerMillis(
        nowMillis: Long,
        hour: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }
}

class PersonalNgramAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != PersonalNgramScheduler.ACTION) return
        val app = context.applicationContext
        val pending = goAsync()
        val wakeLock = runCatching {
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xime:personal-ngram-train")?.apply {
                acquire(60_000L)
            }
        }.getOrNull()
        Thread({
            try {
                PersonalNgramTrainer.train(app, PersonalNgramTrigger.DAILY)
            } catch (_: Throwable) {
                // 接收器不崩溃；下次手动或定时重试
            } finally {
                if (PersonalNgramPreferences.isScheduleEnabled(app)) {
                    runCatching { PersonalNgramScheduler.scheduleNext(app) }
                }
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                runCatching { pending.finish() }
            }
        }, "personal-ngram-daily").start()
    }
}

class PersonalNgramBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            runCatching { PersonalNgramScheduler.rescheduleIfNeeded(context.applicationContext) }
        }
    }
}
