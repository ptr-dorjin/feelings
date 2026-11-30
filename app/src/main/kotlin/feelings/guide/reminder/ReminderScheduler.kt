package feelings.guide.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.AlarmManagerCompat
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import feelings.guide.data.Reminder
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules on-device reminder alarms with [AlarmManager] — one pending alarm per question, keyed
 * by its id. Each alarm is a one-shot; [ReminderReceiver] schedules the next one when it fires, so
 * daily reminders follow wall-clock time across DST changes and interval reminders restart from
 * the moment they last fired.
 *
 * Exact alarms are used when the system allows them without a special permission (pre-Android
 * 12, or when the user granted "Alarms & reminders"); otherwise the alarm is inexact and Doze may
 * defer it by some minutes, which is acceptable for a gentle reminder.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val alarmManager: AlarmManager = checkNotNull(context.getSystemService())

    fun schedule(questionId: Long, reminder: Reminder, now: ZonedDateTime = ZonedDateTime.now()) {
        val triggerAtMillis = nextTriggerAt(reminder, now).toInstant().toEpochMilli()
        val pendingIntent = pendingIntent(questionId, PendingIntent.FLAG_UPDATE_CURRENT)!!
        if (AlarmManagerCompat.canScheduleExactAlarms(alarmManager)) {
            AlarmManagerCompat.setExactAndAllowWhileIdle(
                alarmManager, AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent,
            )
        } else {
            AlarmManagerCompat.setAndAllowWhileIdle(
                alarmManager, AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent,
            )
        }
    }

    fun cancel(questionId: Long) {
        pendingIntent(questionId, PendingIntent.FLAG_NO_CREATE)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun pendingIntent(questionId: Long, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            questionId.toInt(),
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_FIRE)
                .putExtra(ReminderReceiver.EXTRA_QUESTION_ID, questionId),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        /** The next moment strictly after [now] that [reminder] should fire. */
        fun nextTriggerAt(reminder: Reminder, now: ZonedDateTime): ZonedDateTime = when (reminder) {
            is Reminder.Interval -> now.plusMinutes(reminder.minutes.toLong())
            is Reminder.Daily -> {
                // ZonedDateTime.of shifts a time that falls in a DST gap forward, so the
                // reminder still fires that day rather than being skipped.
                val today = ZonedDateTime.of(now.toLocalDate(), reminder.time, now.zone)
                if (today.isAfter(now)) today else ZonedDateTime.of(now.toLocalDate().plusDays(1), reminder.time, now.zone)
            }
        }
    }
}
