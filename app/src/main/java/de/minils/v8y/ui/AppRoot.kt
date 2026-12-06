// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.minils.v8y.AppViewModel
import de.minils.v8y.Screen

@Composable
fun AppRoot(vm: AppViewModel) {
    val stack by vm.stack.collectAsStateWithLifecycle()
    val courseSet by vm.courseSet.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val voiceStatus by vm.voiceStatus.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()

    BackHandler(enabled = stack.size > 1) { vm.back() }

    // Lesson screens have their own player controls; elsewhere a mini player shows background audio.
    val top = stack.last()
    val miniPlayer = nowPlaying.takeIf { top !is Screen.Lesson && top !is Screen.Review }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .then(if (miniPlayer != null) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) {
            Screens(vm, stack.last(), courseSet, progress, settings, session, voiceStatus)
        }
        if (miniPlayer != null) {
            NowPlayingBar(
                player = miniPlayer,
                onOpen = vm::showPlaying,
                onTogglePlay = vm::toggleNowPlaying,
                onClose = vm::stopNowPlaying,
            )
        }
    }
}

@Composable
private fun Screens(
    vm: AppViewModel,
    current: Screen,
    courseSet: de.minils.v8y.data.CourseSet?,
    progress: de.minils.v8y.data.Progress,
    settings: de.minils.v8y.data.Settings,
    session: de.minils.v8y.lesson.LessonSession?,
    voiceStatus: de.minils.v8y.tts.VoiceStatus?,
) {
    AnimatedContent(
        targetState = current,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "screen",
    ) { screen ->
        val vocabulary by vm.vocabulary.collectAsStateWithLifecycle()
        when (screen) {
            Screen.Home -> HomeScreen(
                courseSet = courseSet,
                progress = progress,
                vocabulary = vocabulary,
                onInstallFile = vm::installFromFile,
                onInstallUrl = vm::installFromUrl,
                onDismissVocabulary = vm::dismissVocabulary,
                voiceStatus = voiceStatus,
                onRecheckVoice = vm::checkVoices,
                onOpenCourse = { vm.open(Screen.Course(it)) },
                onOpenReview = vm::openReview,
                onOpenSettings = { vm.open(Screen.Settings) },
            )

            is Screen.Course -> {
                val course = courseSet?.course(screen.courseId)
                if (course != null) {
                    CourseScreen(course, progress, onBack = { vm.back() }, onOpenLesson = vm::openLesson)
                }
            }

            is Screen.Lesson, Screen.Review -> {
                val current = session
                if (current != null && courseSet != null) {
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

            Screen.Settings -> {
                val backup by vm.backup.collectAsStateWithLifecycle()
                val installed by vm.installed.collectAsStateWithLifecycle()
                SettingsScreen(
                    settings = settings,
                    courseSet = courseSet,
                    installed = installed,
                    vocabulary = vocabulary,
                    onInstallFile = vm::installFromFile,
                    onInstallUrl = vm::installFromUrl,
                    onUpdateVocabulary = vm::updateVocabulary,
                    onDeleteVocabulary = vm::deleteVocabulary,
                    onDismissVocabulary = vm::dismissVocabulary,
                    voiceStatus = voiceStatus,
                    onUpdate = vm::updateSettings,
                    onTestVoice = vm::previewSpeech,
                    onResetProgress = vm::resetProgress,
                    backup = backup,
                    onExport = vm::exportProgress,
                    onImport = vm::readImport,
                    onConfirmImport = vm::confirmImport,
                    onDismissBackup = vm::dismissBackup,
                    onBack = { vm.back() },
                )
            }
        }
    }
}
