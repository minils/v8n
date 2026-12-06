// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.minils.v8y.R
import de.minils.v8y.data.Progress
import de.minils.v8y.data.Word
import de.minils.v8y.lesson.LessonSession
import de.minils.v8y.lesson.ListenPlayer
import de.minils.v8y.lesson.Phase
import de.minils.v8y.lesson.QuizSession
import de.minils.v8y.lesson.QuizState
import de.minils.v8y.lesson.Segment
import de.minils.v8y.tts.VoiceStatus

@Composable
fun LessonScreen(
    session: LessonSession,
    voiceStatus: VoiceStatus?,
    targetLanguageName: String,
    mistakeCount: Int,
    hasNextLesson: Boolean,
    onRecheckVoice: () -> Unit,
    onBack: () -> Unit,
    onNextLesson: () -> Unit,
    onPractiseMistakes: () -> Unit,
    onHome: () -> Unit,
) {
    val phase by session.phase.collectAsStateWithLifecycle()
    val isReview = session.kind == LessonSession.Kind.REVIEW
    val title = if (isReview) stringResource(R.string.review_header) else session.title

    Scaffold(topBar = { BackTopBar(title, onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!isReview) {
                val selected = when (phase) {
                    Phase.LISTEN -> 0
                    Phase.QUIZ -> 1
                    Phase.RESULT -> 2
                }
                SecondaryTabRow(selectedTabIndex = selected) {
                    Tab(selected = selected == 0, onClick = { session.backToListening() }, text = { Text(stringResource(R.string.phase_listen)) })
                    Tab(selected = selected == 1, onClick = { if (phase == Phase.LISTEN) session.startQuiz() }, text = { Text(stringResource(R.string.phase_quiz)) })
                    Tab(selected = selected == 2, enabled = phase == Phase.RESULT, onClick = {}, text = { Text(stringResource(R.string.phase_result)) })
                }
            }
            if (voiceStatus != null && !voiceStatus.targetAvailable) {
                VoiceMissingCard(targetLanguageName, voiceStatus.engine?.label, onRecheckVoice, null, Modifier.padding(16.dp))
            }
            when (phase) {
                Phase.LISTEN -> session.player?.let { ListenContent(it, onStartQuiz = session::startQuiz) }
                Phase.QUIZ -> {
                    val quiz by session.quiz.collectAsStateWithLifecycle()
                    quiz?.let { QuizContent(it) }
                }
                Phase.RESULT -> {
                    val result by session.result.collectAsStateWithLifecycle()
                    result?.let {
                        ResultContent(
                            result = it,
                            isReview = isReview,
                            mistakeCount = mistakeCount,
                            hasNextLesson = hasNextLesson,
                            onRepeatLesson = { if (isReview) session.startQuiz() else session.backToListening() },
                            onRepeatQuiz = session::startQuiz,
                            onNextLesson = onNextLesson,
                            onPractiseMistakes = onPractiseMistakes,
                            onBack = if (isReview) onHome else onBack,
                        )
                    }
                }
            }
        }
    }
}

// --- Part 1: listening ---------------------------------------------------------------

@Composable
private fun ListenContent(player: ListenPlayer, onStartQuiz: () -> Unit) {
    val state by player.state.collectAsStateWithLifecycle()
    val words = player.words
    val word = words[state.index]
    val listState = rememberLazyListState()

    // Keep the word that is currently read aloud visible in the word list.
    LaunchedEffect(state.index) {
        val visible = listState.layoutInfo.visibleItemsInfo.map { it.index }
        if (state.index !in visible.dropLast(1)) listState.animateScrollToItem(maxOf(0, state.index - 1))
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LinearProgressIndicator(
                progress = { (state.index + if (state.atEnd) 1 else 0).toFloat() / words.size },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.word_of, state.index + 1, words.size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
            }
            WordCard(word, state.segment)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = player::previous, enabled = state.index > 0) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = stringResource(R.string.previous), modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(16.dp))
                FilledIconButton(onClick = player::togglePlay, modifier = Modifier.size(64.dp)) {
                    Icon(
                        if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (state.playing) R.string.pause else R.string.play),
                        modifier = Modifier.size(36.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = player::next, enabled = state.index < words.lastIndex) {
                    Icon(Icons.Filled.SkipNext, contentDescription = stringResource(R.string.next_word), modifier = Modifier.size(32.dp))
                }
            }
            if (state.finished) {
                Button(onClick = onStartQuiz, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.to_quiz)) }
            } else {
                OutlinedButton(onClick = onStartQuiz, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.to_quiz)) }
            }
            Text(
                if (state.finished) stringResource(R.string.all_words) else stringResource(R.string.listen_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            itemsIndexed(words, key = { _, w -> w.id }) { i, w ->
                val current = i == state.index
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().clickable { player.jumpTo(i) },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.", modifier = Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(w.targetDisplay, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(w.base, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun WordCard(word: Word, segment: Segment?) {
    val active = MaterialTheme.colorScheme.primary
    val normal = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                word.targetDisplay,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = if (segment == Segment.WORD_TARGET) active else normal,
            )
            Text(
                word.base,
                style = MaterialTheme.typography.titleLarge,
                color = if (segment == Segment.WORD_BASE) active else muted,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                word.exampleTarget,
                style = MaterialTheme.typography.titleMedium,
                color = if (segment == Segment.EXAMPLE_TARGET) active else normal,
            )
            Text(
                word.exampleBase,
                style = MaterialTheme.typography.bodyLarge,
                color = if (segment == Segment.EXAMPLE_BASE) active else muted,
            )
        }
    }
}

// --- Part 2: quiz --------------------------------------------------------------------

@Composable
private fun QuizContent(quiz: QuizSession) {
    val state by quiz.state.collectAsStateWithLifecycle()
    val question = state.current ?: return
    val colors = LocalAnswerColors.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LinearProgressIndicator(
            progress = { (state.index + if (state.answered) 1 else 0).toFloat() / state.total },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.question_of, state.index + 1, state.total), style = MaterialTheme.typography.labelLarge)
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(question.word.targetDisplay, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.choose_translation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = quiz::speakWord) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.speak))
                }
            }
        }

        question.options.forEachIndexed { i, option ->
            val isCorrect = i == question.correctIndex
            val isSelected = i == state.selected
            val (container, content) = when {
                state.answered && isCorrect -> colors.correct to colors.onCorrect
                state.answered && isSelected -> colors.wrong to colors.onWrong
                else -> MaterialTheme.colorScheme.surface to MaterialTheme.colorScheme.onSurface
            }
            OutlinedButton(
                onClick = { quiz.select(i) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (state.answered && (isCorrect || isSelected)) content.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    containerColor = container,
                    contentColor = content,
                    disabledContainerColor = container,
                    disabledContentColor = content,
                ),
                enabled = !state.answered,
            ) {
                Text(option.base, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }

        AnimatedVisibility(visible = state.answered) {
            val correct = state.selected == question.correctIndex
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (correct) stringResource(R.string.correct)
                    else stringResource(R.string.wrong, question.word.base),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (correct) colors.onCorrect else colors.onWrong,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(question.word.exampleTarget, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(question.word.exampleBase, style = MaterialTheme.typography.bodyLarge)
                        }
                        IconButton(onClick = quiz::speakExample) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.speak))
                        }
                    }
                }
                Button(onClick = quiz::next, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (state.index + 1 >= state.total) R.string.finish else R.string.next))
                }
            }
        }
    }
}

// --- Result --------------------------------------------------------------------------

@Composable
private fun ResultContent(
    result: QuizState,
    isReview: Boolean,
    mistakeCount: Int,
    hasNextLesson: Boolean,
    onRepeatLesson: () -> Unit,
    onRepeatQuiz: () -> Unit,
    onNextLesson: () -> Unit,
    onPractiseMistakes: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.result_score, result.correctCount, result.total),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        val ratio = if (result.total == 0) 1f else result.correctCount.toFloat() / result.total
        Text(
            stringResource(
                when {
                    ratio >= 1f -> R.string.result_perfect
                    ratio >= 0.7f -> R.string.result_good
                    else -> R.string.result_more
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (result.wrongWords.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.result_wrong_words), style = MaterialTheme.typography.titleMedium)
                    result.wrongWords.forEach { w ->
                        Row {
                            Text(w.targetDisplay, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(w.base, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                    Text(
                        stringResource(R.string.result_review_progress, Progress.REQUIRED_STREAK),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!isReview && hasNextLesson) {
            Button(onClick = onNextLesson, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.next_lesson)) }
        }
        if (mistakeCount > 0) {
            val practise = @Composable { Text(stringResource(R.string.practise_mistakes)) }
            if (isReview || !hasNextLesson) Button(onClick = onPractiseMistakes, modifier = Modifier.fillMaxWidth()) { practise() }
            else OutlinedButton(onClick = onPractiseMistakes, modifier = Modifier.fillMaxWidth()) { practise() }
        }
        if (!isReview) {
            OutlinedButton(onClick = onRepeatLesson, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.repeat_lesson)) }
            OutlinedButton(onClick = onRepeatQuiz, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.repeat_quiz)) }
        }
        TextButton(onClick = onBack) {
            Text(stringResource(if (isReview) R.string.back_to_home else R.string.back_to_course))
        }
    }
}
