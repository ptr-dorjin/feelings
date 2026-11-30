package feelings.guide.reminder

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule

/** Shared helpers for tests that inspect real alarms and notifications on the device. */
object ReminderTestUtils {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val notificationManager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    /** Grants POST_NOTIFICATIONS on Android 13+; a no-op below, where it isn't a runtime permission. */
    fun grantNotificationsRule(): GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GrantPermissionRule.grant()
        }

    /**
     * The exact PendingIntent [ReminderScheduler] registers with AlarmManager for [questionId],
     * or null if no alarm is pending. Extras don't take part in PendingIntent matching.
     */
    fun alarmPendingIntent(questionId: Long): PendingIntent? = PendingIntent.getBroadcast(
        context,
        questionId.toInt(),
        Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Delivers the scheduled alarm now, exactly as AlarmManager would when it goes off: the
     * system sends the same PendingIntent to [ReminderReceiver].
     */
    fun fireScheduledAlarm(questionId: Long) {
        checkNotNull(alarmPendingIntent(questionId)) { "No alarm scheduled for question $questionId" }.send()
    }

    fun findNotification(questionId: Long): StatusBarNotification? =
        notificationManager.activeNotifications.firstOrNull { it.id == questionId.toInt() }

    /** Polls because posting and cancelling are applied by the system server asynchronously. */
    fun awaitNotification(questionId: Long, shown: Boolean = true, timeoutMillis: Long = 5000): Boolean =
        await(timeoutMillis) { (findNotification(questionId) != null) == shown }

    /**
     * Removes this app's notifications and waits until they're gone. Cancelling is asynchronous and
     * question ids are reused across tests' fresh databases, so a notification still being removed
     * after one test could otherwise be mistaken for the next test's.
     */
    fun clearNotifications() {
        notificationManager.cancelAll()
        check(await(5000) { notificationManager.activeNotifications.isEmpty() }) {
            "Notifications from an earlier test weren't removed"
        }
    }

    /** Deadlines use elapsed time: emulators can jump the wall clock while syncing after boot. */
    fun await(timeoutMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }

    /**
     * Trigger times (epoch millis) of this app's reminder alarms actually registered with
     * AlarmManager, read from `dumpsys alarm`. Unlike checking for the PendingIntent — which can
     * outlive the alarm that used it — this sees exactly what the system will fire, and when.
     * The dump doesn't say which question an alarm belongs to; tests tell them apart by time
     * after [cancelAllReminderAlarms] clears leftovers from earlier tests.
     */
    fun pendingReminderAlarmTimes(): List<Long> {
        val lines = shell("dumpsys alarm").lines()
        // API 26-30: "Alarm{… type 0 when 1795916378984 feelings.guide}"; 31+: "… origWhen …".
        val alarmLine = Regex("""Alarm\{\S+ type \d+ (?:origWhen|when) (\d+) .*\b${Regex.escape(context.packageName)}\}""")
        return lines.indices.mapNotNull { i ->
            val match = alarmLine.find(lines[i]) ?: return@mapNotNull null
            val isReminder = lines.subList(i + 1, minOf(i + 4, lines.size))
                .any { it.contains(ReminderReceiver.ACTION_FIRE) }
            if (isReminder) match.groupValues[1].toLong() else null
        }.distinct()
    }

    /** Polls until the registered reminder alarms satisfy [condition]; returns the last reading. */
    fun awaitReminderAlarms(timeoutMillis: Long = 5000, condition: (List<Long>) -> Boolean): List<Long> {
        var times = pendingReminderAlarmTimes()
        await(timeoutMillis) { pendingReminderAlarmTimes().also { times = it }.let(condition) }
        return times
    }

    /**
     * Cancels reminder alarms left behind by earlier tests (e.g. UI tests whose in-memory DB is
     * gone), so [pendingReminderAlarmTimes] only sees the current test's. Question ids in tests
     * are small, sequential and reused across tests' fresh databases.
     */
    fun cancelAllReminderAlarms(maxQuestionId: Long = 500) {
        val alarmManager = context.getSystemService(android.app.AlarmManager::class.java)
        for (id in 0..maxQuestionId) {
            alarmPendingIntent(id)?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
    }

    /**
     * Flips the app's "Show notifications" switch in system Settings, as a user would, then
     * returns to the app. Only for Android 8–12: there the switch is a notification setting; on
     * 13+ it revokes POST_NOTIFICATIONS, which kills the app (and the test) process.
     * Returns false if the switch couldn't be found on this Settings version.
     */
    fun setAppNotificationsEnabledViaSettings(enabled: Boolean): Boolean {
        check(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
        val manager = androidx.core.app.NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled() == enabled) return true
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        // The app-level switch is the first Switch on the page on every Settings version since 8.0.
        val switch = device.wait(
            androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.clazz("android.widget.Switch")),
            10_000,
        )
        val toggled = switch != null && run {
            switch.click()
            await(5000) { manager.areNotificationsEnabled() == enabled }
        }
        device.pressBack()
        device.waitForIdle()
        return toggled
    }

    fun shell(command: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    /** True on emulator/userdebug images, where `su` lets a test send system-only broadcasts. */
    fun hasRootShell(): Boolean = shell("su 0 id").contains("uid=0")
}
