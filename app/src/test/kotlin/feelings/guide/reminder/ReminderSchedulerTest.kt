package feelings.guide.reminder

import com.google.common.truth.Truth.assertThat
import feelings.guide.data.Reminder
import feelings.guide.data.ReminderConfigEntity
import feelings.guide.data.ReminderType
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderSchedulerTest {

    private val zone = ZoneId.of("Europe/Belgrade")
    private fun at(mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(2026, mo, d, h, mi, 0, 0, zone)

    @Test
    fun interval_firesAfterInterval() {
        val now = at(11, 26, 10, 15)
        assertThat(ReminderScheduler.nextTriggerAt(Reminder.Interval(90), now)).isEqualTo(at(11, 26, 11, 45))
    }

    @Test
    fun daily_laterToday_firesToday() {
        val now = at(11, 26, 10, 15)
        assertThat(ReminderScheduler.nextTriggerAt(Reminder.Daily(LocalTime.of(20, 0)), now))
            .isEqualTo(at(11, 26, 20, 0))
    }

    @Test
    fun daily_alreadyPassedOrNow_firesTomorrow() {
        val reminder = Reminder.Daily(LocalTime.of(9, 0))
        assertThat(ReminderScheduler.nextTriggerAt(reminder, at(11, 26, 10, 15)))
            .isEqualTo(at(11, 27, 9, 0))
        // Exactly at the reminder time (i.e. when the alarm itself fires) must not re-fire today.
        assertThat(ReminderScheduler.nextTriggerAt(reminder, at(11, 26, 9, 0)))
            .isEqualTo(at(11, 27, 9, 0))
    }

    @Test
    fun daily_keepsWallClockTimeAcrossDstChange() {
        // Clocks go back on 2026-10-25 in Europe/Belgrade.
        val next = ReminderScheduler.nextTriggerAt(Reminder.Daily(LocalTime.of(9, 0)), at(10, 24, 12, 0))
        assertThat(next.toLocalDateTime()).isEqualTo(at(10, 25, 9, 0).toLocalDateTime())
    }

    @Test
    fun daily_inDstGap_shiftsForwardInsteadOfSkipping() {
        // 02:30 doesn't exist on 2026-03-29 in Europe/Belgrade (02:00 -> 03:00).
        val next = ReminderScheduler.nextTriggerAt(Reminder.Daily(LocalTime.of(2, 30)), at(3, 28, 12, 0))
        assertThat(next.toLocalDate()).isEqualTo(at(3, 29, 0, 0).toLocalDate())
        assertThat(next.toLocalTime()).isEqualTo(LocalTime.of(3, 30))
    }

    @Test
    fun configEntity_roundTripsBothKinds() {
        val interval = Reminder.Interval(120)
        val daily = Reminder.Daily(LocalTime.of(21, 45))
        assertThat(ReminderConfigEntity.from(1, interval).toReminder()).isEqualTo(interval)
        assertThat(ReminderConfigEntity.from(1, daily).toReminder()).isEqualTo(daily)
        assertThat(ReminderConfigEntity.from(1, daily).timeOfDayMinutes).isEqualTo(21 * 60 + 45)
    }

    @Test
    fun configEntity_inconsistentRow_isNoReminder() {
        assertThat(ReminderConfigEntity(1, ReminderType.INTERVAL, intervalMinutes = null).toReminder()).isNull()
        assertThat(ReminderConfigEntity(1, ReminderType.DAILY, timeOfDayMinutes = 24 * 60).toReminder()).isNull()
    }
}
