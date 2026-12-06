// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF1E5AA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF555F71),
    tertiary = Color(0xFF8E4A00),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF003064),
    primaryContainer = Color(0xFF00468C),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBDC7DC),
    tertiary = Color(0xFFFFB77C),
)

/** Colours for right and wrong answers, readable in light and dark mode. */
@Immutable
data class AnswerColors(
    val correct: Color,
    val onCorrect: Color,
    val wrong: Color,
    val onWrong: Color,
)

private val LightAnswers = AnswerColors(
    correct = Color(0xFFC8F0CF), onCorrect = Color(0xFF0B3D16),
    wrong = Color(0xFFFFD9D6), onWrong = Color(0xFF5C0D0A),
)
private val DarkAnswers = AnswerColors(
    correct = Color(0xFF1F5129), onCorrect = Color(0xFFC8F0CF),
    wrong = Color(0xFF6E1E19), onWrong = Color(0xFFFFD9D6),
)

val LocalAnswerColors = staticCompositionLocalOf { LightAnswers }

@Composable
fun V8yTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors: ColorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAnswerColors provides if (dark) DarkAnswers else LightAnswers,
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
