package feelings.guide.ui.ts11

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.R
import feelings.guide.data.QuestionDao
import feelings.guide.reminder.ReminderTestUtils
import feelings.guide.reminder.ReminderTestUtils.awaitNotification
import feelings.guide.reminder.ReminderTestUtils.fireScheduledAlarm
import feelings.guide.ui.BaseComposeUiTest
import feelings.guide.ui.addUserQuestion
import feelings.guide.ui.randomAlphanumericString
import feelings.guide.ui.setIntervalReminder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * End-to-end through the system UI: a reminder set in the app goes off, its notification appears
 * in the notification shade, and tapping it opens that question's answer screen. UI Automator
 * drives the shade, which is outside the app and invisible to Compose test APIs.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ReminderNotificationUITest : BaseComposeUiTest() {

    @get:Rule(order = 2)
    val notificationPermission: GrantPermissionRule = ReminderTestUtils.grantNotificationsRule()

    @Inject lateinit var questionDao: QuestionDao

    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @After
    fun closeShade() {
        // Leaves the device clean for the next test if an assertion failed with the shade open.
        device.pressBack()
    }

    /** Sets a reminder through the UI, fires its alarm and returns the question's id. */
    private fun setReminderAndFire(question: String): Long {
        composeRule.addUserQuestion(question)
        composeRule.setIntervalReminder(question, 30, "MINUTES")
        val id = runBlocking { questionDao.getAllAsList().single { it.text == question }.id }
        fireScheduledAlarm(id)
        assertThat(awaitNotification(id)).isTrue()
        return id
    }

    private fun tapNotificationInShade(question: String) {
        val title = By.text(question)
        device.openNotification()
        assertThat(device.wait(Until.hasObject(title), 10_000)).isTrue()
        assertThat(device.wait(Until.hasObject(By.text(str(R.string.notification_reminder_text))), 5_000)).isTrue()
        // The shade can rebuild its rows while it opens or regroups notifications, making a title
        // that was just found stale. That's thrown before anything is tapped, so it's safe to find
        // the title again and retry.
        val tapped = ReminderTestUtils.await(10_000) {
            try {
                device.findObject(title)?.run { click(); true } ?: false
            } catch (_: StaleObjectException) {
                false
            }
        }
        assertThat(tapped).isTrue()
    }

    private fun waitUntilAnswerScreenFor(question: String) {
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasTestTag("answerQuestionHeadline") and hasText(question))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun str(resId: Int) = composeRule.activity.getString(resId)

    @Test
    fun notification_appearsInShade_andTapOpensAnswerScreen() {
        val question = "Shade question ${randomAlphanumericString()}"
        val id = setReminderAndFire(question)

        tapNotificationInShade(question)

        waitUntilAnswerScreenFor(question)
        // Auto-cancelled once tapped.
        assertThat(awaitNotification(id, shown = false)).isTrue()
    }

    @Test
    fun notificationTap_whileAppInBackground_bringsAppBackOnAnswerScreen() {
        val question = "Background question ${randomAlphanumericString()}"
        setReminderAndFire(question)
        device.pressHome()
        device.waitForIdle()

        tapNotificationInShade(question)

        assertThat(device.wait(Until.hasObject(By.pkg(composeRule.activity.packageName).depth(0)), 10_000)).isTrue()
        waitUntilAnswerScreenFor(question)
    }
}
