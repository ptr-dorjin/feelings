package feelings.guide.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import feelings.guide.settings.ThemeMode
import feelings.guide.ui.nav.FeelingsGuideApp
import feelings.guide.ui.settings.SettingsViewModel
import feelings.guide.ui.theme.FeelingsGuideTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** Question to open the answer screen for — set when launched from a reminder notification. */
    private var pendingAnswerQuestionId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // On recreation the launching intent is redelivered, but navigation already happened.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settings by settingsViewModel.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            FeelingsGuideTheme(darkTheme = darkTheme) {
                FeelingsGuideApp(
                    answerQuestionId = pendingAnswerQuestionId,
                    onAnswerQuestionHandled = { pendingAnswerQuestionId = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Deliberately no setIntent(): the extra is consumed once via pendingAnswerQuestionId and
        // getIntent() is never read again. (Replacing it also breaks ActivityScenario, which
        // tracks the activity by its launch intent, in UI tests that tap the notification.)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val questionId = intent?.getLongExtra(EXTRA_ANSWER_QUESTION_ID, -1L) ?: -1L
        if (questionId >= 0) pendingAnswerQuestionId = questionId
    }

    companion object {
        const val EXTRA_ANSWER_QUESTION_ID = "answer_question_id"
    }
}
