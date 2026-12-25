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
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.views.HistoryChart.Square
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CHART_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.PAST
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Calendar with a column for each week and a square for each day. */
class HistoryWidget(
    context: Context,
    id: Int,
    habit: Habit,
    stacked: Boolean = false
) : ParityChartWidget(context, id, habit, stacked) {

    override val description: String
        get() = context.getString(
            R.string.today_widget_description,
            habit.name,
            context.getString(R.string.history)
        )

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val state = HistoryCardPresenter.buildState(habit, prefs.firstWeekday, LightTheme())
        val today = state.today
        val top = drawTitle()
        val hasWeekdays = width >= 100
        val hasMonths = !isShort
        val gap = if (isShort) 2f else 3f
        val chartWidth = width - 2 * CHART_MARGIN - if (hasWeekdays) 18 else 0
        val chartHeight = height - top - if (hasMonths) 28 * textScale else 10f
        // On tall cards, the width is the limit
        val maxPitch = max(gap + 2, min((chartHeight + gap) / 7, (chartWidth + gap) / 4))
        val columns = ceil((chartWidth + gap) / maxPitch - 0.01f).toInt()
        // Slightly smaller squares, so that the columns take up the whole width
        val pitch = min(maxPitch, (chartWidth + gap) / columns)
        val square = pitch - gap
        val todayRow = (today.dayOfWeek.daysSinceSunday - state.firstWeekday.daysSinceSunday + 7) % 7
        val firstDate = today.minus((columns - 1) * 7 + todayRow)

        for (daysAgo in 0..firstDate.daysUntil(today)) {
            val index = firstDate.daysUntil(today) - daysAgo
            drawSquare(
                state.series.getOrElse(daysAgo) { state.defaultSquare },
                state.notesIndicators.getOrElse(daysAgo) { false },
                CHART_MARGIN + index / 7 * pitch,
                top + index % 7 * pitch,
                square
            )
        }

        if (hasWeekdays) drawWeekdays(state.firstWeekday, top - gap / 2, pitch)
        if (!hasMonths) return@with
        val formatter = JavaLocalDateFormatter(Locale.getDefault())
        val baseline = min(height - 10, top + 7 * pitch + 14 * textScale)
        var nextFreeX = 0f
        for (column in 0 until columns) {
            val date = firstDate.plus(column * 7)
            if (date.month == date.minus(7).month) continue
            val name = formatter.shortMonthName(date)
            val x = CHART_MARGIN + column * pitch
            val end = x + measureText(name, LABEL)
            if (x < nextFreeX || end > width - 4) continue
            drawText(Layer.SOFT_INK, name, x, baseline, LABEL)
            nextFreeX = end + 6
        }
    }

    private fun ParityCanvas.drawSquare(square: Square, hasNotes: Boolean, x: Float, y: Float, size: Float) {
        val radius = min(5f, size / 4)
        val centerX = x + size / 2
        val centerY = y + size / 2
        when (square) {
            Square.ON -> drawRoundRect(Layer.HABIT, x, y, size, size, radius)
            Square.DIMMED -> drawRoundRect(Layer.HABIT, x, y, size, size, radius, PAST)
            else -> drawRoundRect(Layer.BOX, x, y, size, size, radius)
        }
        // Something was done, but less than the target
        if (square == Square.GREY) drawCircle(Layer.HABIT, centerX, centerY, size * 0.2f)
        if (square == Square.HATCHED) {
            val r = size * 0.22f
            drawLines(Layer.SOFT_INK, size * 0.1f, centerX - r to centerY, centerX + r to centerY)
        }
        if (hasNotes) drawCircle(Layer.INK, x + size * 0.8f, y + size * 0.2f, size * 0.1f)
    }
}
