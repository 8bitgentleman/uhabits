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
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.screens.habits.show.views.ScoreCardPresenter
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CHART_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.PAST
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** The strength of a habit today, and a bar for each of the past days, weeks, months or years. */
class ScoreWidget(
    context: Context,
    id: Int,
    habit: Habit,
    stacked: Boolean = false
) : ParityChartWidget(context, id, habit, stacked) {

    private val formatter = JavaLocalDateFormatter(Locale.getDefault())

    private val strength: String
        get() = "${(habit.scores[getToday()].value * 100).roundToInt()}%"

    override val description: String
        get() = context.getString(
            R.string.today_widget_number_description,
            habit.name,
            context.getString(R.string.habit_strength),
            strength,
            context.getString(R.string.today)
        )

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val state = ScoreCardPresenter.buildState(
            habit = habit,
            firstWeekday = prefs.firstWeekdayInt,
            spinnerPosition = prefs.scoreCardSpinnerPosition,
            theme = LightTheme()
        )
        val top = drawHero(strength, habit.name)
        val maxBarHeight = height - top - 28 * textScale
        if (maxBarHeight < MIN_CHART_HEIGHT) return@with
        val chartWidth = width - 2 * CHART_MARGIN
        val count = max(1, (chartWidth / (if (isNarrow) 28 else 33)).toInt())
        val slotWidth = chartWidth / count
        val scores = state.scores.take(count)
        for ((index, score) in scores.withIndex()) {
            val x = CHART_MARGIN + (count - 1 - index) * slotWidth
            val barHeight = max(4f, maxBarHeight * score.value.toFloat())
            drawRoundRect(
                Layer.HABIT,
                x + 4,
                top + maxBarHeight - barHeight,
                slotWidth - 8,
                barHeight,
                8f,
                if (index == 0) 1f else PAST
            )
            drawText(
                Layer.SOFT_INK,
                getLabel(score.date, scores.getOrNull(index + 1)?.date, state.bucketSize),
                x + slotWidth / 2,
                height - 10,
                LABEL,
                Align.CENTER,
                slotWidth
            )
        }
    }

    private fun getLabel(date: LocalDate, previousDate: LocalDate?, bucketSize: Int): String =
        when (bucketSize) {
            1 -> formatter.narrowWeekdayName(date)
            7 -> if (date.month == previousDate?.month) "${date.day}" else formatter.shortMonthName(date)
            31 -> narrowMonthName(date)
            92 -> formatter.shortMonthName(date)
            else -> "${date.year}"
        }

    companion object {
        private const val MIN_CHART_HEIGHT = 16
    }
}
