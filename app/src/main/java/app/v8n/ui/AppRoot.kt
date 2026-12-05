package app.v8n.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.v8n.AppViewModel
import app.v8n.Screen

@Composable
fun AppRoot(vm: AppViewModel) {
    val stack by vm.stack.collectAsStateWithLifecycle()
    val courseSet by vm.courseSet.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val voiceStatus by vm.voiceStatus.collectAsStateWithLifecycle()

    BackHandler(enabled = stack.size > 1) { vm.back() }

    AnimatedContent(
        targetState = stack.last(),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "screen",
    ) { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(
                courseSet = courseSet,
                progress = progress,
                voiceStatus = voiceStatus,
                onRecheckVoice = vm::checkVoices,
                onOpenCourse = { vm.open(Screen.Course(it)) },
                onOpenReview = vm::openReview,
                onOpenSettings = { vm.open(Screen.Settings) },
            )

            is Screen.Course -> {
                val course = courseSet.course(screen.courseId)
                if (course != null) {
                    CourseScreen(course, progress, onBack = { vm.back() }, onOpenLesson = vm::openLesson)
                }
            }

            is Screen.Lesson, Screen.Review -> {
                val current = session
                if (current != null) {
                    val lessonId = (screen as? Screen.Lesson)?.lessonId
                    val nextLesson = lessonId?.let { vm.nextLessonId(it) }
                    LessonScreen(
                        session = current,
                        voiceStatus = voiceStatus,
                        targetLanguageName = courseSet.targetLanguageName,
                        mistakeCount = progress.mistakes.size,
                        hasNextLesson = nextLesson != null,
                        onRecheckVoice = vm::checkVoices,
                        onBack = { vm.back() },
                        onNextLesson = { nextLesson?.let(vm::openLesson) },
                        onPractiseMistakes = vm::openReview,
                        onHome = { vm.back() },
                    )
                }
            }

            Screen.Settings -> SettingsScreen(
                settings = settings,
                courseSet = courseSet,
                availablePairs = vm.availablePairs,
                voiceStatus = voiceStatus,
                onUpdate = vm::updateSettings,
                onTestVoice = vm::previewSpeech,
                onResetProgress = vm::resetProgress,
                onBack = { vm.back() },
            )
        }
    }
}
