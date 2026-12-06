// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.io.ByteArrayOutputStream

/**
 * Renders a course emoji as square PNG artwork for the notification, the lock screen and
 * Android Auto. Results are cached because media items are rebuilt often.
 */
class EmojiArtwork(private val sizePx: Int = 256) {

    private val cache = mutableMapOf<String, ByteArray?>()

    @Synchronized
    fun png(emoji: String): ByteArray? = cache.getOrPut(emoji) { runCatching { render(emoji) }.getOrNull() }

    private fun render(emoji: String): ByteArray {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx * 0.55f
            textAlign = Paint.Align.CENTER
        }
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(emoji, sizePx / 2f, y, paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private companion object {
        /** Matches the launcher icon background. */
        const val BACKGROUND = 0xFF1E5AA8.toInt()
    }
}
