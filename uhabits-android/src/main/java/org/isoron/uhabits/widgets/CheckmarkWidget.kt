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

import android.app.PendingIntent
import android.content.Context
import android.graphics.Paint.Align
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.widgets.TodayWidgetPresenter
import org.isoron.uhabits.core.ui.widgets.TodayWidgetRow
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.DONE
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.DONE_AUTOMATICALLY
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.NOT_DONE
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.NUMBER
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.SKIPPED
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus.UNKNOWN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CAPTION
import org.isoron.uhabits.widgets.ParityCanvas.Companion.NAME
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import org.isoron.uhabits.widgets.ParityCanvas.TextStyle
import kotlin.math.min

/** The strength of a habit as a ring, with the status today in the middle. */
class CheckmarkWidget(
    context: Context,
    widgetId: Int,
    habit: Habit,
    stacked: Boolean = false
) : ParityChartWidget(context, widgetId, habit, stacked) {

    private val text = TodayWidgetText(context)

    private val row: TodayWidgetRow
        get() = checkNotNull(TodayWidgetPresenter.buildRow(habit, prefs.areQuestionMarksEnabled))

    override val description: String
        get() = text.getDescription(row)

    override fun getOnClickPendingIntent(context: Context): PendingIntent? {
        return if (habit.isNumerical) {
            pendingIntentFactory.showNumberPicker(habit, getToday())
        } else {
            pendingIntentFactory.toggleCheckmark(habit, null)
        }
    }

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val row = row
        val isTextBeside = width >= 200 || (width >= 140 && height < 88)
        if (isTextBeside) {
            val diameter = min(MAX_DIAMETER, height - 16)
            val margin = min(20f, (height - diameter) / 2)
            drawRing(margin + diameter / 2, height / 2, diameter, row)
            val left = margin + diameter + 16
            val maxWidth = width - left - 12
            drawText(Layer.INK, habit.name, left, height / 2 - 4, NAME, maxWidth = maxWidth)
            drawText(
                Layer.SOFT_INK,
                getStatus(row),
                left,
                height / 2 + 17 * textScale,
                CAPTION,
                maxWidth = maxWidth
            )
            return@with
        }
        val lineHeight = 20 * textScale
        val lines = when {
            width < 72 -> 0
            height >= MIN_DIAMETER_WITH_STATUS + 2 * lineHeight + 16 -> 2
            height >= 88 -> 1
            else -> 0
        }
        val gap = if (lines == 0) 0f else 4f
        val textHeight = gap + lines * lineHeight
        val diameter = min(MAX_DIAMETER, min(width - 12, height - 12 - textHeight))
        val top = (height - diameter - textHeight) / 2
        drawRing(width / 2, top + diameter / 2, diameter, row)
        val baseline = top + diameter + gap + 16 * textScale
        val maxWidth = width - 16
        if (lines >= 1) {
            drawText(Layer.INK, habit.name, width / 2, baseline, NAME, Align.CENTER, maxWidth)
        }
        if (lines >= 2) {
            drawText(
                Layer.SOFT_INK,
                getStatus(row),
                width / 2,
                baseline + lineHeight,
                CAPTION,
                Align.CENTER,
                maxWidth
            )
        }
    }

    private fun ParityCanvas.drawRing(x: Float, y: Float, diameter: Float, row: TodayWidgetRow) {
        val scale = diameter / MAX_DIAMETER
        val stroke = 8 * scale
        drawRing(Layer.BOX, x, y, diameter, stroke, 1f)
        val strength = habit.scores[getToday()].value.toFloat()
        // The round ends of the line would make a strength of zero visible
        if (strength > 0.005f) drawRing(Layer.HABIT, x, y, diameter, stroke, strength)
        when (row.status) {
            DONE, DONE_AUTOMATICALLY -> drawLines(
                if (row.status == DONE) Layer.INK else Layer.SOFT_INK,
                4 * scale,
                x - 10 * scale to y + scale,
                x - 3 * scale to y + 8 * scale,
                x + 10 * scale to y - 6 * scale
            )
            SKIPPED -> drawLines(Layer.SOFT_INK, 4 * scale, x - 9 * scale to y, x + 9 * scale to y)
            NOT_DONE -> {}
            UNKNOWN -> drawMiddleText("?", x, y, diameter)
            NUMBER -> drawMiddleText(row.number!!.value.toShortString(), x, y, diameter)
        }
    }

    private fun ParityCanvas.drawMiddleText(text: String, x: Float, y: Float, diameter: Float) {
        val size = 20 * diameter / MAX_DIAMETER / textScale
        val style = TextStyle(size, 900, minSize = size / 2)
        drawText(Layer.INK, text, x, y + size * textScale * 0.35f, style, Align.CENTER, diameter * 0.66f)
    }

    private fun getStatus(row: TodayWidgetRow): String = when (row.status) {
        DONE -> context.getString(R.string.parity_widget_done_today)
        DONE_AUTOMATICALLY -> context.getString(R.string.parity_widget_not_needed_today)
        SKIPPED -> context.getString(R.string.parity_widget_skipped_today)
        NOT_DONE -> context.getString(R.string.parity_widget_not_done_today)
        UNKNOWN -> context.getString(R.string.parity_widget_unknown_today)
        NUMBER -> row.number!!.let {
            "${it.value.toShortString()} ${text.getTarget(it, isShort = false)}"
        }
    }

    companion object {
        private const val MAX_DIAMETER = 72f
        private const val MIN_DIAMETER_WITH_STATUS = 52f
    }
}
