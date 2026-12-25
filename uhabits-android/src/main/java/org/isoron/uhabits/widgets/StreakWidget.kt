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
import android.text.format.DateFormat
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CHART_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.PAST
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import org.isoron.uhabits.widgets.ParityCanvas.TextStyle
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

/** The longest streaks of a habit, and the day when each one ended. */
class StreakWidget(
    context: Context,
    id: Int,
    habit: Habit,
    stacked: Boolean = false
) : ParityChartWidget(context, id, habit, stacked) {

    private val longest: String
        get() {
            val days = habit.streaks.getBest(1).firstOrNull()?.length ?: 0
            return context.resources.getQuantityString(R.plurals.parity_widget_days, days, days)
        }

    override val description: String
        get() = context.getString(
            R.string.today_widget_description,
            context.getString(R.string.parity_widget_longest_streak, habit.name),
            longest
        )

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun draw(canvas: ParityCanvas) = with(canvas) {
        val caption =
            if (isNarrow) R.string.parity_widget_best_streak else R.string.parity_widget_longest_streak
        val top = drawHero(longest, context.getString(caption, habit.name))
        val barHeight = 24 * textScale
        val pitch = barHeight + 8
        val count = ((height - top + 4) / pitch).toInt()
        if (count <= 0) return@with

        // These are the longest ones, but sorted by date
        val streaks = habit.streaks.getBest(count).sortedByDescending { it.length }
        val dateWidth = if (width >= 120) 62 * textScale else 0f
        val maxBarWidth = width - 2 * CHART_MARGIN - dateWidth
        for ((index, streak) in streaks.withIndex()) {
            val y = top + index * pitch
            val length = "${streak.length}"
            val barWidth = max(
                measureText(length, LENGTH) + 20,
                maxBarWidth * streak.length / streaks.first().length
            )
            val isLongest = index == 0
            val alpha = if (isLongest) 1f else PAST
            drawRoundRect(Layer.HABIT, CHART_MARGIN, y, barWidth, barHeight, 8f, alpha)
            drawText(
                if (isLongest) Layer.ON_HABIT else Layer.INK,
                length,
                CHART_MARGIN + 10,
                y + 17 * textScale,
                LENGTH
            )
            if (dateWidth > 0) {
                drawText(
                    Layer.SOFT_INK,
                    formatDate(streak.end),
                    width - 14,
                    y + 17 * textScale,
                    LABEL,
                    Align.RIGHT,
                    dateWidth - 4
                )
            }
        }
    }

    private fun formatDate(date: LocalDate): String {
        val locale = Locale.getDefault()
        val skeleton = if (date.year == getToday().year) "MMMd" else "MMMyyyy"
        return java.time.LocalDate.of(date.year, date.month, date.day)
            .format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    }

    companion object {
        private val LENGTH = TextStyle(13f, 800)
    }
}
