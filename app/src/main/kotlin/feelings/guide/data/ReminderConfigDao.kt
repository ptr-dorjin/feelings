package feelings.guide.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderConfigDao {

    @Query("SELECT * FROM reminder_config")
    fun observeAll(): Flow<List<ReminderConfigEntity>>

    @Query("SELECT * FROM reminder_config")
    suspend fun getAll(): List<ReminderConfigEntity>

    /** Configs whose question is currently shown in the list — the only ones that should fire. */
    @Query(
        """SELECT rc.* FROM reminder_config rc
           JOIN question q ON q._id = rc.question_id
           WHERE q.is_deleted = 0 AND q.is_hidden = 0"""
    )
    suspend fun getActive(): List<ReminderConfigEntity>

    @Query("SELECT * FROM reminder_config WHERE question_id = :questionId")
    suspend fun getByQuestionId(questionId: Long): ReminderConfigEntity?

    @Upsert
    suspend fun upsert(config: ReminderConfigEntity)

    @Query("DELETE FROM reminder_config WHERE question_id = :questionId")
    suspend fun deleteByQuestionId(questionId: Long)
}
