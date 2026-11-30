package feelings.guide.ui.ts11

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.R
import feelings.guide.ui.BaseComposeUiTest
import feelings.guide.ui.addUserQuestion
import feelings.guide.ui.checkNoReminderSummary
import feelings.guide.ui.checkReminderSummary
import feelings.guide.ui.openReminderDialog
import feelings.guide.ui.randomAlphanumericString
import feelings.guide.ui.setIntervalReminder
import feelings.guide.ui.waitUntilGone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ReminderUITest : BaseComposeUiTest() {

    /** Keeps the system permission prompt (Android 13+) from covering the app after saving. */
    @get:Rule(order = 2)
    val notificationPermission: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GrantPermissionRule.grant()
        }

    private fun str(resId: Int) = composeRule.activity.getString(resId)

    private fun newQuestion(): String =
        "Reminder question ${randomAlphanumericString()}".also { composeRule.addUserQuestion(it) }

    @Test
    fun intervalReminder_inHours_showsSummary() {
        val question = newQuestion()
        composeRule.setIntervalReminder(question, 2, "HOURS")
        composeRule.checkReminderSummary(question, "Every 2 hours")
    }

    @Test
    fun intervalReminder_inMinutes_showsSummary() {
        val question = newQuestion()
        composeRule.setIntervalReminder(question, 45, "MINUTES")
        composeRule.checkReminderSummary(question, "Every 45 minutes")
    }

    @Test
    fun newReminder_defaultsToDaily() {
        val question = newQuestion()
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderType_DAILY").assertIsSelected()
        composeRule.onNodeWithTag("reminderTimePicker").assertExists()
        composeRule.onNodeWithTag("reminderSaveButton").performClick()
        composeRule.waitUntilGone("reminderDialog")
        composeRule.checkReminderSummary(question, "Daily at ", substring = true)
    }

    @Test
    fun existingIntervalReminder_opensOnInterval() {
        val question = newQuestion()
        composeRule.setIntervalReminder(question, 2, "HOURS")
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderType_INTERVAL").assertIsSelected()
    }

    @Test
    fun dailyReminder_replacesIntervalReminder() {
        val question = newQuestion()
        composeRule.setIntervalReminder(question, 2, "HOURS")

        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderType_DAILY").performClick()
        composeRule.onNodeWithTag("reminderTimePicker").assertExists()
        composeRule.onNodeWithTag("reminderSaveButton").performClick()
        composeRule.waitUntilGone("reminderDialog")

        // The time part depends on the time-format setting, which other suites may have changed.
        composeRule.checkReminderSummary(question, "Daily at ", substring = true)
        composeRule.onNode(
            hasTestTag("questionReminderSummary_$question") and hasText("Every", substring = true),
            useUnmergedTree = true,
        ).assertDoesNotExist()
    }

    @Test
    fun turnOff_removesReminder() {
        val question = newQuestion()
        composeRule.setIntervalReminder(question, 1, "HOURS")
        composeRule.checkReminderSummary(question, "Every 1 hour")

        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderTurnOffButton").performClick()
        composeRule.waitUntilGone("reminderDialog")
        composeRule.checkNoReminderSummary(question)
    }

    @Test
    fun newReminder_hasNoTurnOffButton_andCancelSetsNothing() {
        val question = newQuestion()
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderTurnOffButton").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.btn_cancel)).performClick()
        composeRule.waitUntilGone("reminderDialog")
        composeRule.checkNoReminderSummary(question)
    }

    @Test
    fun invalidInterval_disablesSave() {
        val question = newQuestion()
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderType_INTERVAL").performClick()
        composeRule.onNodeWithTag("reminderIntervalField").performTextReplacement("0")
        composeRule.onNodeWithTag("reminderSaveButton").assertIsNotEnabled()
        composeRule.onNodeWithTag("reminderIntervalField").performTextReplacement("")
        composeRule.onNodeWithTag("reminderSaveButton").assertIsNotEnabled()
    }
}
