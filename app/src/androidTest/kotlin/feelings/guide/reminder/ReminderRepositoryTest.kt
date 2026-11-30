package feelings.guide.reminder

import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import feelings.guide.R
import feelings.guide.data.QuestionDao
import feelings.guide.data.QuestionEntity
import feelings.guide.data.QuestionRepository
import feelings.guide.data.Reminder
import feelings.guide.data.ReminderConfigDao
import feelings.guide.data.ReminderRepository
import feelings.guide.reminder.ReminderTestUtils.awaitNotification
import feelings.guide.reminder.ReminderTestUtils.awaitReminderAlarms
import feelings.guide.reminder.ReminderTestUtils.findNotification
import feelings.guide.reminder.ReminderTestUtils.fireScheduledAlarm
import feelings.guide.reminder.ReminderTestUtils.hasRootShell
import feelings.guide.reminder.ReminderTestUtils.pendingReminderAlarmTimes
import feelings.guide.reminder.ReminderTestUtils.shell
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Exercises the real AlarmManager, receivers and notifications against the in-memory test DB.
 * Alarm assertions read what's actually registered with the system (`dumpsys alarm`), including
 * each alarm's trigger time.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ReminderRepositoryTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val notificationPermission: GrantPermissionRule = ReminderTestUtils.grantNotificationsRule()

    @Inject lateinit var reminderRepository: ReminderRepository
    @Inject lateinit var questionRepository: QuestionRepository
    @Inject lateinit var questionDao: QuestionDao
    @Inject lateinit var reminderConfigDao: ReminderConfigDao
    @Inject lateinit var scheduler: ReminderScheduler

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val createdIds = mutableListOf<Long>()

    @Before
    fun setUp() {
        hiltRule.inject()
        ReminderTestUtils.cancelAllReminderAlarms()
        ReminderTestUtils.clearNotifications()
    }

    @After
    fun tearDown() = runBlocking {
        createdIds.forEach { reminderRepository.clearReminder(it) }
        // An alarm firing after the test, when its Hilt component is gone, crashes the test process.
        ReminderTestUtils.cancelAllReminderAlarms()
    }

    private suspend fun newQuestion(text: String = "Reminder repo test"): Long =
        questionDao.insert(QuestionEntity(text = text, isUser = true)).also { createdIds += it }

    private fun nowMillis() = System.currentTimeMillis()

    /** Asserts exactly one reminder alarm is registered, due [minutes] after a moment in [from]..[to]. */
    private fun assertSingleAlarmIn(minutes: Long, from: Long, to: Long) {
        val offset = minutes * 60_000
        val times = awaitReminderAlarms { it.size == 1 && it[0] in (from + offset)..(to + offset) }
        assertThat(times).hasSize(1)
        assertThat(times.single()).isIn(com.google.common.collect.Range.closed(from + offset, to + offset))
    }

    private fun assertNoAlarms() {
        assertThat(awaitReminderAlarms { it.isEmpty() }).isEmpty()
    }

    // ---- Scheduling ----

    @Test
    fun setReminder_registersAlarmAtIntervalFromNow_andClearRemovesIt() {
        runBlocking {
            val id = newQuestion()
            val before = nowMillis()
            reminderRepository.setReminder(id, Reminder.Interval(30))
            assertSingleAlarmIn(30, before, nowMillis())

            reminderRepository.clearReminder(id)
            assertNoAlarms()
            assertThat(reminderConfigDao.getByQuestionId(id)).isNull()
        }
    }

    @Test
    fun setDailyReminder_registersAlarmAtNextOccurrenceOfThatTime() {
        runBlocking {
            val id = newQuestion()
            val reminder = Reminder.Daily(LocalTime.of(7, 30))
            val expected = ReminderScheduler.nextTriggerAt(reminder, ZonedDateTime.now()).toInstant().toEpochMilli()

            reminderRepository.setReminder(id, reminder)

            assertThat(awaitReminderAlarms { it == listOf(expected) }).containsExactly(expected)
        }
    }

    @Test
    fun changingReminder_replacesItsAlarm() {
        runBlocking {
            val id = newQuestion()
            reminderRepository.setReminder(id, Reminder.Interval(30))
            val reminder = Reminder.Daily(LocalTime.of(6, 15))
            val expected = ReminderScheduler.nextTriggerAt(reminder, ZonedDateTime.now()).toInstant().toEpochMilli()

            reminderRepository.setReminder(id, reminder)

            assertThat(awaitReminderAlarms { it == listOf(expected) }).containsExactly(expected)
        }
    }

    // ---- Firing ----

    @Test
    fun onReminderFired_showsNotification_andRegistersNextAlarm() {
        runBlocking {
            val id = newQuestion("Fired question")
            reminderRepository.setReminder(id, Reminder.Interval(30))
            Thread.sleep(1500) // so the rescheduled alarm is measurably later than the first one

            val firedAt = nowMillis()
            reminderRepository.onReminderFired(id)

            assertThat(awaitNotification(id)).isTrue()
            assertSingleAlarmIn(30, firedAt, nowMillis())
        }
    }

    /** The full delivery path: the scheduled PendingIntent -> ReminderReceiver -> notification. */
    @Test
    fun scheduledAlarmDelivered_throughReceiver_showsNotification_andRegistersNextAlarm() {
        runBlocking {
            val id = newQuestion("Receiver question")
            reminderRepository.setReminder(id, Reminder.Interval(30))
            Thread.sleep(1500)

            val firedAt = nowMillis()
            fireScheduledAlarm(id)

            assertThat(awaitNotification(id)).isTrue()
            assertSingleAlarmIn(30, firedAt, nowMillis())
        }
    }

    /**
     * Waits for AlarmManager itself to go off — no shortcuts. A 1-minute reminder fires after a
     * minute: exactly on Android < 12; on 12+ within the system's inexact window, which for a
     * 1-minute alarm is 45 s more. So this test takes 1–2 minutes.
     */
    @LargeTest
    @Test
    fun realAlarm_goesOff_showsNotification_andRegistersNextAlarm() {
        runBlocking {
            val id = newQuestion("Real alarm question")
            val setAt = nowMillis()
            reminderRepository.setReminder(id, Reminder.Interval(1))

            assertThat(awaitNotification(id, timeoutMillis = 3 * 60_000L)).isTrue()
            val shownAt = nowMillis()
            assertThat(shownAt - setAt).isAtLeast(60_000L)
            assertSingleAlarmIn(1, setAt + 60_000, shownAt)
        }
    }

    @Test
    fun notification_hasExpectedContent() {
        runBlocking {
            val id = newQuestion("What lifts my mood?")
            reminderRepository.setReminder(id, Reminder.Interval(30))
            fireScheduledAlarm(id)
            assertThat(awaitNotification(id)).isTrue()

            val notification = findNotification(id)!!.notification
            assertThat(notification.extras.getString(Notification.EXTRA_TITLE)).isEqualTo("What lifts my mood?")
            assertThat(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
                .isEqualTo(context.getString(R.string.notification_reminder_text))
            assertThat(notification.channelId).isEqualTo("reminders")
            assertThat(notification.category).isEqualTo(NotificationCompat.CATEGORY_REMINDER)
            assertThat(notification.smallIcon.resId).isEqualTo(android.R.drawable.ic_lock_idle_alarm)
            assertThat(notification.contentIntent).isNotNull()
            assertThat(notification.flags and Notification.FLAG_AUTO_CANCEL).isNotEqualTo(0)
        }
    }

    @Test
    fun onReminderFired_withoutConfig_showsNothing_andRegistersNothing() {
        runBlocking {
            val id = newQuestion()
            reminderRepository.onReminderFired(id)
            assertThat(awaitNotification(id, timeoutMillis = 1000)).isFalse()
            assertThat(pendingReminderAlarmTimes()).isEmpty()
        }
    }

    @Test
    fun receiver_ignoresIntentWithoutQuestionId() {
        runBlocking {
            val id = newQuestion()
            reminderRepository.setReminder(id, Reminder.Interval(30))
            val before = pendingReminderAlarmTimes()

            context.sendBroadcast(
                Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE)
            )

            assertThat(awaitNotification(id, timeoutMillis = 1500)).isFalse()
            assertThat(pendingReminderAlarmTimes()).isEqualTo(before)
        }
    }

    // ---- Question lifecycle ----

    @Test
    fun deleteQuestion_removesConfigAlarmAndNotification() {
        runBlocking {
            val id = newQuestion()
            reminderRepository.setReminder(id, Reminder.Interval(30))
            reminderRepository.onReminderFired(id)
            assertThat(awaitNotification(id)).isTrue()

            questionRepository.deleteQuestion(id, alsoDeleteAnswers = false)

            assertThat(reminderConfigDao.getByQuestionId(id)).isNull()
            assertNoAlarms()
            assertThat(awaitNotification(id, shown = false)).isTrue()
        }
    }

    @Test
    fun hideAndRestore_keepsConfig_andRestoresAlarm() {
        runBlocking {
            val id = questionDao.insert(QuestionEntity(code = "q_test_hidden", text = "Built-in", isUser = false))
                .also { createdIds += it }
            reminderRepository.setReminder(id, Reminder.Interval(30))

            questionRepository.hideQuestion(id)
            assertNoAlarms()
            assertThat(reminderConfigDao.getByQuestionId(id)).isNotNull()
            // Firing for a hidden question (e.g. a stale alarm) must not notify or reschedule.
            reminderRepository.onReminderFired(id)
            assertThat(awaitNotification(id, timeoutMillis = 1000)).isFalse()
            assertThat(pendingReminderAlarmTimes()).isEmpty()

            val before = nowMillis()
            questionRepository.restoreHidden()
            assertSingleAlarmIn(30, before, nowMillis())
        }
    }

    // ---- Reboot, app update, clock and time zone changes ----

    @Test
    fun rescheduleAll_restoresAlarmsWipedByReboot_onlyForVisibleQuestions() {
        runBlocking {
            val visibleId = newQuestion("Visible")
            val hiddenId = questionDao.insert(QuestionEntity(code = "q_test_hidden2", text = "Hidden", isUser = false))
                .also { createdIds += it }
            reminderRepository.setReminder(visibleId, Reminder.Interval(30))
            reminderRepository.setReminder(hiddenId, Reminder.Daily(LocalTime.of(9, 0)))
            questionDao.hideBuiltIn(hiddenId)
            // A reboot drops every alarm.
            scheduler.cancel(visibleId)
            scheduler.cancel(hiddenId)
            assertNoAlarms()

            val before = nowMillis()
            reminderRepository.rescheduleAll()

            // Only the visible question's interval alarm; not the hidden one's 09:00 alarm.
            assertSingleAlarmIn(30, before, nowMillis())
        }
    }

    @Test
    fun rescheduleReceiver_isRegisteredForSystemEvents() {
        val packageManager = context.packageManager
        for (action in RESCHEDULE_ACTIONS) {
            val receivers = packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            assertWithMessage("receivers for $action").that(receivers.map { it.activityInfo.name })
                .contains(ReminderRescheduleReceiver::class.java.name)
        }
    }

    /**
     * Sends the real system broadcasts — reboot, app update, clock and time zone change — to the
     * receiver after wiping the alarms. They're protected (only the system may send them), so
     * this needs a root shell: available on emulator and userdebug images, skipped elsewhere.
     */
    @Test
    fun systemBroadcasts_reregisterWipedAlarms() {
        assumeTrue("Needs `su` to send protected system broadcasts", hasRootShell())
        runBlocking {
            val id = newQuestion("Broadcast question")
            reminderRepository.setReminder(id, Reminder.Interval(30))
            val component = "${context.packageName}/${ReminderRescheduleReceiver::class.java.name}"

            for (action in RESCHEDULE_ACTIONS) {
                scheduler.cancel(id)
                assertNoAlarms()

                val before = nowMillis()
                shell("su 0 am broadcast -a $action -n $component")

                val times = awaitReminderAlarms { it.size == 1 }
                assertWithMessage("alarms after $action").that(times).hasSize(1)
                assertWithMessage("alarm time after $action").that(times.single())
                    .isAtLeast(before + 30 * 60_000)
            }
        }
    }

    private companion object {
        val RESCHEDULE_ACTIONS = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
