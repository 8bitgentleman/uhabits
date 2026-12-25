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
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.activities.habits.show.views.TargetCardView.Companion.intervalToLabel
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.NumericalHabitType.AT_LEAST
import org.isoron.uhabits.core.models.NumericalHabitType.AT_MOST
import org.isoron.uhabits.core.ui.screens.habits.show.views.TargetCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.TargetCardState
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CHART_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.PAST
import org.isoron.uhabits.widgets.ParityCanvas.Companion.TEXT_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Layer

/** The value of a numerical habit in the current day, week, month, quarter and year. */
class TargetWidget(
    context: Context,
    id: Int,
    habit: Habit,
    stacked: Boolean = false
) : ParityChartWidget(context, id, habit, stacked) {

    private val state: TargetCardState
        get() = TargetCardPresenter.buildState(habit, prefs.firstWeekdayInt, LightTheme())

    override val description: String
        get() = state.let {
            context.getString(
                R.string.today_widget_number_description,
                habit.name,
                formatValue(it, 0),
                habit.unit,
                intervalToLabel(context.resources, it.intervals[0])
            )
        }

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val state = state
        val value = formatValue(state, 0)
        val top = drawHero(if (isNarrow) value else "$value ${habit.unit}".trim(), habit.name)
        val labelHeight = 18 * textScale
        val pitch = labelHeight + 18
        val count = ((height - top + 4) / pitch).toInt().coerceIn(0, state.values.size)
        val barWidth = width - 2 * CHART_MARGIN
        for (index in 0 until count) {
            val y = top + index * pitch
            val isCurrent = index == 0
            val text = formatValue(state, index)
            val textWidth = measureText(text, LABEL)
            drawText(
                if (isCurrent) Layer.INK else Layer.SOFT_INK,
                text,
                width - TEXT_MARGIN,
                y + 10 * textScale,
                LABEL,
                Align.RIGHT,
                width - 2 * TEXT_MARGIN
            )
            drawText(
                Layer.SOFT_INK,
                intervalToLabel(context.resources, state.intervals[index]),
                TEXT_MARGIN,
                y + 10 * textScale,
                LABEL,
                maxWidth = width - 2 * TEXT_MARGIN - textWidth - 8
            )
            drawRoundRect(Layer.BOX, CHART_MARGIN, y + labelHeight, barWidth, 8f, 4f)
            val progress = getProgress(state, index)
            if (progress > 0) {
                drawRoundRect(
                    Layer.HABIT,
                    CHART_MARGIN,
                    y + labelHeight,
                    // Shorter bars would not look round
                    (barWidth * progress).coerceAtLeast(8f),
                    8f,
                    4f,
                    if (isCurrent) 1f else PAST
                )
            }
        }
    }

    private fun formatValue(state: TargetCardState, index: Int): String {
        val value = state.values[index].toShortString()
        val target = state.targets[index].toShortString()
        return when (habit.targetType) {
            AT_LEAST -> context.getString(R.string.parity_widget_value_of_target, value, target)
            AT_MOST -> "$value ${context.getString(R.string.today_widget_target_at_most, target)}"
        }
    }

    /** The target is zero if all days were skipped. */
    private fun getProgress(state: TargetCardState, index: Int): Float {
        val value = state.values[index]
        val target = state.targets[index]
        return if (target > 0) (value / target).toFloat().coerceIn(0f, 1f) else if (value > 0) 1f else 0f
    }
}
