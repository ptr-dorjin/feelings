package feelings.guide.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import feelings.guide.R
import feelings.guide.data.QuestionEntity
import feelings.guide.ui.MainActivity
import javax.inject.Inject
import javax.inject.Singleton

private const val CHANNEL_ID = "reminders"

/** Posts the local notification for a question's reminder. Tapping it opens that question's answer screen. */
@Singleton
class ReminderNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val notificationManager = NotificationManagerCompat.from(context)

    fun show(question: QuestionEntity) {
        // Posting without the POST_NOTIFICATIONS grant (Android 13+) or with notifications turned
        // off is a silent no-op anyway; checking first keeps lint's permission check satisfied.
        if (!notificationManager.areNotificationsEnabled()) return
        ensureChannel()

        val contentIntent = PendingIntent.getActivity(
            context,
            question.id.toInt(),
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_ANSWER_QUESTION_ID, question.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            // Built-in framework icon: notification small icons must be a drawable resource.
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(question.text)
            .setContentText(context.getString(R.string.notification_reminder_text))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            notificationManager.notify(question.id.toInt(), notification)
        } catch (_: SecurityException) {
            // The permission was revoked between the check above and posting.
        }
    }

    fun dismiss(questionId: Long) = notificationManager.cancel(questionId.toInt())

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_reminders),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.notification_channel_reminders_description) }
        // Idempotent; also refreshes the user-visible name after a locale change.
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
