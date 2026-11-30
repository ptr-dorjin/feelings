package feelings.guide.ui

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.reminder.ReminderTestUtils
import org.junit.After
import org.junit.Before
import org.junit.Rule

/**
 * Base for Compose UI tests running against the Hilt test app, an in-memory Room DB
 * (TestDatabaseModule) and a scratch DataStore (TestDataStoreModule) — see QuestionListSmokeTest
 * for the minimal version of this harness.
 */
@HiltAndroidTest
abstract class BaseComposeUiTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUpHilt() {
        hiltRule.inject()
    }

    /**
     * Reminders set during a test would otherwise stay registered with AlarmManager; one going off
     * after the test, when its Hilt component is gone, would crash the test process.
     */
    @After
    fun cancelReminderAlarms() {
        ReminderTestUtils.cancelAllReminderAlarms()
    }
}
