package feelings.guide.ui.questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import feelings.guide.data.QuestionEntity
import feelings.guide.data.QuestionRepository
import feelings.guide.data.QuestionWithStats
import feelings.guide.data.Reminder
import feelings.guide.data.ReminderRepository
import feelings.guide.settings.DEFAULT_TIME_FORMAT
import feelings.guide.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class QuestionListViewModel @Inject constructor(
    private val questionRepository: QuestionRepository,
    private val reminderRepository: ReminderRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val questions: StateFlow<List<QuestionWithStats>> = questionRepository.observeVisibleWithStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timeFormatPattern: StateFlow<String> = settingsRepository.settings.map { it.timeFormatPattern }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DEFAULT_TIME_FORMAT)

    init {
        viewModelScope.launch { questionRepository.relocalizeBuiltInQuestionsIfLocaleChanged() }
    }

    fun createQuestion(text: String) {
        viewModelScope.launch { questionRepository.createQuestion(text.trim()) }
    }

    fun updateQuestion(question: QuestionEntity, text: String) {
        viewModelScope.launch { questionRepository.updateQuestion(question.id, text.trim()) }
    }

    fun deleteQuestion(question: QuestionEntity, alsoDeleteAnswers: Boolean) {
        viewModelScope.launch { questionRepository.deleteQuestion(question.id, alsoDeleteAnswers) }
    }

    fun hideQuestion(question: QuestionEntity) {
        viewModelScope.launch { questionRepository.hideQuestion(question.id) }
    }

    fun setReminder(question: QuestionEntity, reminder: Reminder) {
        viewModelScope.launch { reminderRepository.setReminder(question.id, reminder) }
    }

    fun clearReminder(question: QuestionEntity) {
        viewModelScope.launch { reminderRepository.clearReminder(question.id) }
    }
}
