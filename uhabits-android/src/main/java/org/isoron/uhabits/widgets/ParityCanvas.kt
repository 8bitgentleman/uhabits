/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Paint.Align
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.IdRes
import org.isoron.uhabits.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Drawing surface for the body of a Parity card. All sizes are in dp.
 *
 * Every color has its own bitmap, which only holds transparency. The launcher adds the colors, so
 * that they follow the light or dark mode of the phone without having to update the widget.
 */
class ParityCanvas(
    context: Context,
    widthInPixels: Int,
    heightInPixels: Int,
    private val layoutCount: Int = 2
) {
    enum class Layer(@IdRes val viewId: Int) {
        BOX(R.id.parityWidgetBoxLayer),
        HABIT(R.id.parityWidgetHabitLayer),

        /** Text on top of the color of the habit */
        ON_HABIT(R.id.parityWidgetOnHabitLayer),
        SOFT_INK(R.id.parityWidgetSoftInkLayer),
        INK(R.id.parityWidgetInkLayer)
    }

    /** Text that does not fit shrinks down to [minSize], and is cut off after that. */
    class TextStyle(val size: Float, val weight: Int, val minSize: Float = size)

    private val metrics = context.resources.displayMetrics
    private val scale = getScale(widthInPixels, heightInPixels)
    private val bitmapWidth = max(1, (widthInPixels * scale).toInt())
    private val bitmapHeight = max(1, (heightInPixels * scale).toInt())
    private val bitmaps = mutableMapOf<Layer, Bitmap>()
    private val canvases = mutableMapOf<Layer, Canvas>()

    val width = widthInPixels / metrics.density
    val height = heightInPixels / metrics.density

    /** Parity cards are either half as wide as the screen, or as wide as the screen. */
    val isNarrow = width < 200
    val isShort = height < 150

    /** Limited, because the charts need the space too. */
    val textScale = context.resources.configuration.fontScale.coerceIn(0.85f, 1.3f)

    fun getBitmap(layer: Layer): Bitmap? = bitmaps[layer]

    fun drawRoundRect(
        layer: Layer,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        alpha: Float = 1f
    ) {
        val r = min(radius, min(width, height) / 2)
        getCanvas(layer).drawRoundRect(x, y, x + width, y + height, r, r, fillPaint(alpha))
    }

    fun drawCircle(layer: Layer, x: Float, y: Float, radius: Float, alpha: Float = 1f) {
        getCanvas(layer).drawCircle(x, y, radius, fillPaint(alpha))
    }

    /** Part of a ring, starting at the top. [diameter] is measured on the outside. */
    fun drawRing(layer: Layer, x: Float, y: Float, diameter: Float, stroke: Float, fraction: Float) {
        val r = (diameter - stroke) / 2
        getCanvas(layer)
            .drawArc(x - r, y - r, x + r, y + r, -90f, 360 * fraction, false, strokePaint(stroke))
    }

    fun drawLines(layer: Layer, stroke: Float, vararg points: Pair<Float, Float>) {
        val path = Path()
        for ((index, point) in points.withIndex()) {
            if (index == 0) path.moveTo(point.first, point.second) else path.lineTo(point.first, point.second)
        }
        getCanvas(layer).drawPath(path, strokePaint(stroke))
    }

    fun drawText(
        layer: Layer,
        text: String,
        x: Float,
        baseline: Float,
        style: TextStyle,
        align: Align = Align.LEFT,
        maxWidth: Float = Float.MAX_VALUE
    ) {
        if (maxWidth <= 0) return
        val paint = textPaint(style)
        val textWidth = paint.measureText(text)
        if (textWidth > maxWidth) {
            paint.textSize = max(style.minSize * textScale, paint.textSize * maxWidth / textWidth)
        }
        val fittingText = TextUtils.ellipsize(text, paint, maxWidth + 0.5f, TextUtils.TruncateAt.END)
        paint.textAlign = align
        getCanvas(layer).drawText(fittingText.toString(), x, baseline, paint)
    }

    fun measureText(text: String, style: TextStyle): Float = textPaint(style).measureText(text)

    private fun getCanvas(layer: Layer): Canvas = canvases.getOrPut(layer) {
        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ALPHA_8)
        bitmaps[layer] = bitmap
        Canvas(bitmap).also { it.scale(bitmapWidth / width, bitmapHeight / height) }
    }

    /**
     * Android rejects widgets whose bitmaps need more memory than 1.5 screens with 4 bytes per
     * pixel. There are up to 5 layers of 1 byte per pixel, for each of the [layoutCount] sizes.
     */
    private fun getScale(width: Int, height: Int): Float {
        val maxPixels = 1f / layoutCount * metrics.widthPixels * metrics.heightPixels
        return min(1f, sqrt(maxPixels / max(1, width * height)))
    }

    private fun fillPaint(alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.alpha = (255 * alpha).toInt()
    }

    private fun strokePaint(stroke: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun textPaint(style: TextStyle) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, style.weight, false)
            textSize = style.size * textScale
            fontFeatureSettings = "tnum"
        }

    companion object {
        /** Opacity of everything in the color of the habit that is not the current value. */
        const val PAST = 0.4f

        /** Between the edge of the card and the charts, and the text. */
        const val CHART_MARGIN = 12f
        const val TEXT_MARGIN = 16f

        val TITLE = TextStyle(20f, 900, minSize = 14f)
        val NAME = TextStyle(16f, 700, minSize = 14f)
        val CAPTION = TextStyle(14f, 500, minSize = 12f)
        val LABEL = TextStyle(12f, 800, minSize = 10f)
    }
}
