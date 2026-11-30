package feelings.guide.data

import feelings.guide.reminder.ReminderNotifier
import feelings.guide.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the `reminder_config` table and keeps the scheduled alarms in sync with it. A config is
 * kept while its question is hidden (so restoring the question restores its reminder) but no
 * alarm is scheduled for it; deleting a question removes its config.
 */
@Singleton
class ReminderRepository @Inject constructor(
    private val reminderConfigDao: ReminderConfigDao,
    private val questionDao: QuestionDao,
    private val scheduler: ReminderScheduler,
    private val notifier: ReminderNotifier,
) {
    /** Reminders keyed by question id. */
    fun observeAll(): Flow<Map<Long, Reminder>> = reminderConfigDao.observeAll().map { configs ->
        configs.mapNotNull { config -> config.toReminder()?.let { config.questionId to it } }.toMap()
    }

    suspend fun setReminder(questionId: Long, reminder: Reminder) {
        reminderConfigDao.upsert(ReminderConfigEntity.from(questionId, reminder))
        scheduler.schedule(questionId, reminder)
    }

    suspend fun clearReminder(questionId: Long) {
        reminderConfigDao.deleteByQuestionId(questionId)
        cancel(questionId)
    }

    /** Stops the alarm and removes any shown notification, keeping the stored config. */
    fun cancel(questionId: Long) {
        scheduler.cancel(questionId)
        notifier.dismiss(questionId)
    }

    suspend fun onReminderFired(questionId: Long) {
        val question = questionDao.getById(questionId)
        val reminder = reminderConfigDao.getByQuestionId(questionId)?.toReminder()
        if (question == null || question.isDeleted || question.isHidden || reminder == null) {
            scheduler.cancel(questionId)
            return
        }
        notifier.show(question)
        scheduler.schedule(questionId, reminder)
    }

    /** Schedules every reminder whose question is visible and cancels the rest. */
    suspend fun rescheduleAll() {
        val active = reminderConfigDao.getActive().associateBy { it.questionId }
        for (config in reminderConfigDao.getAll()) {
            val reminder = active[config.questionId]?.toReminder()
            if (reminder != null) {
                scheduler.schedule(config.questionId, reminder)
            } else {
                scheduler.cancel(config.questionId)
            }
        }
    }
}
