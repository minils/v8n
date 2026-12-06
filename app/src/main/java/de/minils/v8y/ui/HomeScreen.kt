// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.minils.v8y.R
import de.minils.v8y.VocabularyState
import de.minils.v8y.data.Course
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.Progress
import de.minils.v8y.tts.VoiceStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    courseSet: CourseSet?,
    progress: Progress,
    vocabulary: VocabularyState?,
    onInstallFile: (Uri) -> Unit,
    onInstallUrl: (String) -> Unit,
    onDismissVocabulary: () -> Unit,
    voiceStatus: VoiceStatus?,
    onRecheckVoice: () -> Unit,
    onOpenCourse: (String) -> Unit,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    VocabularyMessages(vocabulary, snackbar, onDismissVocabulary)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                        if (courseSet != null) {
                            Text(
                                stringResource(R.string.home_subtitle, courseSet.baseLanguageName, courseSet.targetLanguageName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (courseSet == null) {
                item { NoVocabularyCard(vocabulary, onInstallFile, onInstallUrl) }
                return@LazyColumn
            }
            if (voiceStatus != null && !voiceStatus.targetAvailable) {
                item {
                    VoiceMissingCard(courseSet.targetLanguageName, voiceStatus.engine?.label, onRecheckVoice, onOpenSettings)
                }
            }
            item { ReviewCard(progress.mistakes.size, onOpenReview) }
            for ((level, courses) in courseSet.coursesByLevel()) {
                item(key = "level-${level?.id}") {
                    LevelHeader(level?.title ?: stringResource(R.string.courses), courses, progress)
                }
                items(courses, key = { it.id }) { course ->
                    CourseCard(course, progress.completedCount(course)) { onOpenCourse(course.id) }
                }
            }
        }
    }
}

/** Shown until the first vocabulary is installed. */
@Composable
private fun NoVocabularyCard(
    vocabulary: VocabularyState?,
    onInstallFile: (Uri) -> Unit,
    onInstallUrl: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(R.string.home_empty_text), style = MaterialTheme.typography.bodyMedium)
            VocabularyActions(vocabulary, onInstallFile, onInstallUrl, filled = true)
        }
    }
}

@Composable
private fun LevelHeader(title: String, courses: List<Course>, progress: Progress) {
    val words = courses.sumOf { c -> c.lessons.sumOf { it.words.size } }
    val done = courses.sumOf { progress.completedCount(it) }
    val total = courses.sumOf { it.lessons.size }
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.level_summary, words, done, total),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReviewCard(count: Int, onOpenReview: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FitnessCenter, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (count == 0) stringResource(R.string.review_none)
                else pluralStringResource(R.plurals.review_count, count, count),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (count > 0) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenReview) { Text(stringResource(R.string.review_start)) }
            }
        }
    }
}

@Composable
private fun CourseCard(course: Course, completed: Int, onClick: () -> Unit) {
    val total = course.lessons.size
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(course.icon, fontSize = 34.sp, modifier = Modifier.width(52.dp))
            Column(Modifier.weight(1f)) {
                Text(course.title, style = MaterialTheme.typography.titleMedium)
                if (course.description.isNotEmpty()) {
                    Text(
                        course.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else completed.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.course_progress, completed, total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (completed == total && total > 0) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp).size(28.dp),
                )
            }
        }
    }
}
