package feelings.guide.ui.ts11

import android.os.Build
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.NotificationManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.R
import feelings.guide.data.QuestionDao
import feelings.guide.reminder.ReminderTestUtils
import feelings.guide.reminder.ReminderTestUtils.awaitNotification
import feelings.guide.reminder.ReminderTestUtils.awaitReminderAlarms
import feelings.guide.reminder.ReminderTestUtils.fireScheduledAlarm
import feelings.guide.ui.BaseComposeUiTest
import feelings.guide.ui.addUserQuestion
import feelings.guide.ui.openReminderDialog
import feelings.guide.ui.randomAlphanumericString
import feelings.guide.ui.setIntervalReminder
import feelings.guide.ui.waitUntilGone
import feelings.guide.ui.waitUntilTextExists
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import kotlinx.coroutines.runBlocking

/**
 * Notifications turned off for the app in system Settings — the test flips the real switch with
 * UI Automator. Android 8–12 only: on 13+ that switch *is* the POST_NOTIFICATIONS permission,
 * and revoking it kills the app process (the test process too); the Android 13+ equivalent is
 * covered by ReminderPermissionUITest's deny flow.
 */
@SdkSuppress(maxSdkVersion = Build.VERSION_CODES.S_V2)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ReminderNotificationsOffUITest : BaseComposeUiTest() {

    @get:Rule(order = 2)
    val notificationPermission: GrantPermissionRule = ReminderTestUtils.grantNotificationsRule()

    @Inject lateinit var questionDao: QuestionDao

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun notificationsEnabled() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    @Before
    fun turnNotificationsOff() {
        assumeTrue(
            "Couldn't find the notifications switch in this Settings version",
            ReminderTestUtils.setAppNotificationsEnabledViaSettings(false),
        )
        assertThat(notificationsEnabled()).isFalse()
    }

    @After
    fun turnNotificationsOn() {
        // Other suites need notifications; fail loudly rather than leave them off.
        assertThat(ReminderTestUtils.setAppNotificationsEnabledViaSettings(true)).isTrue()
    }

    private fun str(resId: Int) = composeRule.activity.getString(resId)

    @Test
    fun savingReminder_warnsThatRemindersWontBeShown() {
        val question = "Notifications off ${randomAlphanumericString()}"
        composeRule.addUserQuestion(question)
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderSaveButton").performClick()
        composeRule.waitUntilGone("reminderDialog")

        composeRule.waitUntilTextExists(str(R.string.msg_notifications_disabled))
    }

    @Test
    fun firedReminder_postsNothing_butKeepsSchedule() {
        val question = "Notifications off fire ${randomAlphanumericString()}"
        composeRule.addUserQuestion(question)
        // An interval, so the rescheduled alarm is distinguishable from the original by time.
        composeRule.setIntervalReminder(question, 30, "MINUTES")
        val id = runBlocking { questionDao.getAllAsList().single { it.text == question }.id }

        Thread.sleep(1500) // so the rescheduled alarm is measurably later than the first one
        val firedAt = System.currentTimeMillis()
        fireScheduledAlarm(id)

        assertThat(awaitNotification(id, timeoutMillis = 2000)).isFalse()
        // The next reminder is still registered, so reminders resume once notifications are back on.
        val times = awaitReminderAlarms { it.size == 1 && it[0] >= firedAt + INTERVAL_MILLIS }
        assertThat(times).hasSize(1)
        assertThat(times.single()).isAtLeast(firedAt + INTERVAL_MILLIS)
    }

    private companion object {
        const val INTERVAL_MILLIS = 30 * 60_000L
    }
}
