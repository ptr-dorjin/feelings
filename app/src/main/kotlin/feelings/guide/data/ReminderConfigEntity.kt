package feelings.guide.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import java.time.LocalTime

enum class ReminderType { INTERVAL, DAILY }

/**
 * One row per question that has a reminder; no row means no reminder. The two reminder kinds are
 * mutually exclusive, so [type] picks which of the config columns is meaningful:
 * - [ReminderType.INTERVAL]: [intervalMinutes] — fire every N minutes.
 * - [ReminderType.DAILY]: [timeOfDayMinutes] — fire daily at that local time (minutes since midnight).
 */
@Entity(
    tableName = "reminder_config",
    foreignKeys = [
        ForeignKey(
            entity = QuestionEntity::class,
            parentColumns = ["_id"],
            childColumns = ["question_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReminderConfigEntity(
    @PrimaryKey
    @ColumnInfo(name = "question_id")
    val questionId: Long,
    @ColumnInfo(name = "type")
    val type: ReminderType,
    @ColumnInfo(name = "interval_minutes")
    val intervalMinutes: Int? = null,
    @ColumnInfo(name = "time_of_day_minutes")
    val timeOfDayMinutes: Int? = null,
) {
    /** Null if the row is inconsistent (the column [type] calls for is missing or invalid). */
    fun toReminder(): Reminder? = when (type) {
        ReminderType.INTERVAL -> intervalMinutes?.takeIf { it > 0 }?.let { Reminder.Interval(it) }
        ReminderType.DAILY -> timeOfDayMinutes?.takeIf { it in 0 until MINUTES_PER_DAY }
            ?.let { Reminder.Daily(LocalTime.of(it / 60, it % 60)) }
    }

    companion object {
        fun from(questionId: Long, reminder: Reminder): ReminderConfigEntity = when (reminder) {
            is Reminder.Interval -> ReminderConfigEntity(
                questionId = questionId,
                type = ReminderType.INTERVAL,
                intervalMinutes = reminder.minutes,
            )
            is Reminder.Daily -> ReminderConfigEntity(
                questionId = questionId,
                type = ReminderType.DAILY,
                timeOfDayMinutes = reminder.time.hour * 60 + reminder.time.minute,
            )
        }
    }
}

private const val MINUTES_PER_DAY = 24 * 60

/** Domain view of a question's reminder. */
sealed interface Reminder {
    data class Interval(val minutes: Int) : Reminder
    data class Daily(val time: LocalTime) : Reminder
}
