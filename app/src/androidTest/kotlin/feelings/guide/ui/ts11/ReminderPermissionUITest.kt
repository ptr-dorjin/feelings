package feelings.guide.ui.ts11

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.R
import feelings.guide.reminder.ReminderTestUtils.shell
import feelings.guide.ui.BaseComposeUiTest
import feelings.guide.ui.addUserQuestion
import feelings.guide.ui.openReminderDialog
import feelings.guide.ui.randomAlphanumericString
import feelings.guide.ui.waitUntilTextExists
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * The Android 13+ notification permission prompt shown when a reminder is first saved.
 *
 * Limitation: these need the permission to be *not granted* when they start, and a test can't
 * revoke it — revoking a granted runtime permission kills the app process, which during
 * instrumentation is the test process too. So they run on a fresh install before anything grants
 * it (the deny test first, then allow), and are skipped otherwise, e.g. when other suites using
 * GrantPermissionRule ran earlier in the same run. Run this class on its own to exercise them:
 * `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=feelings.guide.ui.ts11.ReminderPermissionUITest`
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ReminderPermissionUITest : BaseComposeUiTest() {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val packageName: String = instrumentation.targetContext.packageName

    @Before
    fun requireUngrantedPermission() {
        assumeFalse("POST_NOTIFICATIONS is already granted; run this class on a fresh install", isGranted())
        // Not granted, so this doesn't kill the process: it only makes the system willing to ask
        // again after a previous denial.
        shell("pm clear-permission-flags $packageName $PERMISSION user-set user-fixed")
    }

    private fun isGranted() = ContextCompat.checkSelfPermission(
        instrumentation.targetContext, PERMISSION,
    ) == PackageManager.PERMISSION_GRANTED

    /**
     * Saves a new reminder. The system dialog that follows covers the app, hiding it from Compose
     * test APIs, so nothing here waits on the app's UI after tapping Save.
     */
    private fun saveNewReminder() {
        val question = "Permission question ${randomAlphanumericString()}"
        composeRule.addUserQuestion(question)
        composeRule.openReminderDialog(question)
        composeRule.onNodeWithTag("reminderSaveButton").performClick()
    }

    private fun clickPermissionButton(resId: String) {
        val button = device.wait(Until.findObject(By.res(resId)), 10_000)
        assertThat(button).isNotNull()
        button.click()
        device.wait(Until.gone(By.res(resId)), 5_000)
    }

    private fun str(resId: Int) = composeRule.activity.getString(resId)

    @Test
    fun a_savingReminder_asksPermission_andDenyingShowsWarning() {
        saveNewReminder()

        clickPermissionButton(DENY_BUTTON)

        composeRule.waitUntilTextExists(str(R.string.msg_notifications_disabled))
        assertThat(isGranted()).isFalse()
    }

    @Test
    fun b_savingReminder_asksPermission_andAllowingGrantsIt() {
        saveNewReminder()

        clickPermissionButton(ALLOW_BUTTON)

        assertThat(isGranted()).isTrue()
        composeRule.waitForIdle()
        assertThat(
            composeRule.onAllNodes(androidx.compose.ui.test.hasText(str(R.string.msg_notifications_disabled)))
                .fetchSemanticsNodes()
        ).isEmpty()
    }

    private companion object {
        const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS
        const val ALLOW_BUTTON = "com.android.permissioncontroller:id/permission_allow_button"
        const val DENY_BUTTON = "com.android.permissioncontroller:id/permission_deny_button"
    }
}
