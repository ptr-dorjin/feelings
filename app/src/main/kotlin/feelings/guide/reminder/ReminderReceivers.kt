package feelings.guide.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import feelings.guide.data.ReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun reminderRepository(): ReminderRepository
}

private fun BroadcastReceiver.runAsync(context: Context, block: suspend (ReminderRepository) -> Unit) {
    val repository = EntryPointAccessors.fromApplication(context, ReminderEntryPoint::class.java).reminderRepository()
    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block(repository)
        } finally {
            pendingResult.finish()
        }
    }
}

/** Fired by [ReminderScheduler]'s alarm: shows the notification and schedules the next one. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val questionId = intent.getLongExtra(EXTRA_QUESTION_ID, -1L).takeIf { it >= 0 } ?: return
        runAsync(context) { it.onReminderFired(questionId) }
    }

    companion object {
        const val ACTION_FIRE = "feelings.guide.action.REMINDER_FIRE"
        const val EXTRA_QUESTION_ID = "question_id"
    }
}

/**
 * Alarms don't survive a reboot or an app update, and a pending daily alarm would be off by the
 * offset after a clock or time zone change — so all reminders are rescheduled on these events.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        runAsync(context) { it.rescheduleAll() }
    }

    private companion object {
        val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
