package feelings.guide.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ReminderConfigDaoTest {
    private lateinit var db: FeelingsDatabase
    private lateinit var questionDao: QuestionDao
    private lateinit var dao: ReminderConfigDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, FeelingsDatabase::class.java).build()
        questionDao = db.questionDao()
        dao = db.reminderConfigDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun upsert_replacesOtherReminderKind() {
        runBlocking {
            val id = questionDao.insert(QuestionEntity(text = "Q", isUser = true))
            dao.upsert(ReminderConfigEntity.from(id, Reminder.Interval(30)))
            dao.upsert(ReminderConfigEntity.from(id, Reminder.Daily(LocalTime.of(8, 5))))

            val all = dao.getAll()
            assertThat(all).hasSize(1)
            assertThat(all.single().intervalMinutes).isNull()
            assertThat(all.single().toReminder()).isEqualTo(Reminder.Daily(LocalTime.of(8, 5)))
        }
    }

    @Test
    fun getActive_excludesDeletedAndHiddenQuestions() {
        runBlocking {
            val visibleId = questionDao.insert(QuestionEntity(text = "Visible", isUser = true))
            val deletedId = questionDao.insert(QuestionEntity(text = "Deleted", isUser = true))
            val hiddenId = questionDao.insert(QuestionEntity(code = "q_x", text = "Hidden", isUser = false))
            for (id in listOf(visibleId, deletedId, hiddenId)) {
                dao.upsert(ReminderConfigEntity.from(id, Reminder.Interval(60)))
            }
            questionDao.softDeleteUserQuestion(deletedId)
            questionDao.hideBuiltIn(hiddenId)

            assertThat(dao.getActive().map { it.questionId }).containsExactly(visibleId)
            assertThat(dao.getAll()).hasSize(3)
        }
    }

    @Test
    fun deleteByQuestionId_removesOnlyThatConfig() {
        runBlocking {
            val a = questionDao.insert(QuestionEntity(text = "A", isUser = true))
            val b = questionDao.insert(QuestionEntity(text = "B", isUser = true))
            dao.upsert(ReminderConfigEntity.from(a, Reminder.Interval(60)))
            dao.upsert(ReminderConfigEntity.from(b, Reminder.Interval(60)))

            dao.deleteByQuestionId(a)

            assertThat(dao.getByQuestionId(a)).isNull()
            assertThat(dao.getByQuestionId(b)).isNotNull()
        }
    }
}
