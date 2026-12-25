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
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.countWeekdayOccurrencesInMonth
import org.isoron.platform.time.getToday
import org.isoron.platform.time.getWeekdaySequence
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CHART_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.PAST
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How often a habit was done on each day of the week, with a column for each month. */
class FrequencyWidget(
    context: Context,
    widgetId: Int,
    habit: Habit,
    private val firstWeekday: DayOfWeek,
    stacked: Boolean = false
) : ParityChartWidget(context, widgetId, habit, stacked) {

    override val description: String
        get() = context.getString(
            R.string.today_widget_description,
            habit.name,
            context.getString(R.string.frequency)
        )

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val top = drawTitle() - 2
        val rowHeight = (height - top - 26 * textScale) / 7
        val chartWidth = width - 2 * CHART_MARGIN - 20
        val count = max(1, (chartWidth / (if (isNarrow) 24 else 29)).toInt())
        val columnWidth = chartWidth / count
        val months = generateSequence(getToday().startOfMonth()) { it.minus(1).startOfMonth() }
            .take(count)
            .toList()
        val shares = getShares(months)
        for ((index, month) in months.withIndex()) {
            val x = CHART_MARGIN + (count - 1 - index + 0.5f) * columnWidth
            for ((row, weekday) in getWeekdaySequence(firstWeekday).withIndex()) {
                val y = top + (row + 0.5f) * rowHeight
                // The first element is Saturday
                val share = shares[index][(weekday.daysSinceSunday + 1) % 7]
                if (share <= 0) {
                    drawCircle(Layer.BOX, x, y, 2f)
                } else {
                    // The area of the dot is what stands for the number
                    val radius = max(2f, min(rowHeight, columnWidth) / 2 * 0.9f * sqrt(share))
                    drawCircle(Layer.HABIT, x, y, radius, if (index == 0) 1f else PAST)
                }
            }
            drawText(Layer.SOFT_INK, narrowMonthName(month), x, height - 8, LABEL, Align.CENTER)
        }
        drawWeekdays(firstWeekday, top, rowHeight)
    }

    /** For each month and day of the week, a number between 0 and 1. */
    private fun getShares(months: List<LocalDate>): List<List<Float>> {
        val frequency = habit.originalEntries.computeWeekdayFrequency(habit.isNumerical)
        val values = months.map { month -> frequency[month]?.map { max(0, it) } ?: List(7) { 0 } }
        val highest = max(1, values.maxOf { it.max() })
        return months.zip(values) { month, valuesInMonth ->
            val occurrences = countWeekdayOccurrencesInMonth(month)
            valuesInMonth.mapIndexed { weekday, value ->
                value.toFloat() / if (habit.isNumerical) highest else occurrences[weekday]
            }
        }
    }
}
