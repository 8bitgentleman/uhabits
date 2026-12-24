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
package org.isoron.uhabits.core.ui.widgets

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitMatcher
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences

data class TodayWidgetState(val rows: List<TodayWidgetRow>) {
    val completedCount: Int
        get() = rows.count { it.isCompleted }
}

/** How many of the habits that are active now were completed on a given day. */
data class TodayWidgetDay(val date: LocalDate, val completedCount: Int)

data class TodayWidgetRow(
    val habitId: Long,
    val name: String,
    val color: PaletteColor,
    val status: TodayWidgetStatus,
    val isCompleted: Boolean,
    val number: TodayWidgetNumber? = null
)

/**
 * Today's value of a numerical habit. The target covers an entire period, which is one day, one
 * week or one month, according to the frequency of the habit.
 */
data class TodayWidgetNumber(
    val value: Double,
    val target: Double,
    val targetType: NumericalHabitType,
    val unit: String,
    val frequency: Frequency
)

enum class TodayWidgetStatus {
    DONE,
    DONE_AUTOMATICALLY,
    SKIPPED,
    NOT_DONE,
    UNKNOWN,

    /** Numerical habit with a value to display. */
    NUMBER
}

/**
 * Computes the contents of the widget that lists all active habits and their status today. Habits
 * are sorted in the same way as in the main screen.
 */
object TodayWidgetPresenter {
    fun buildState(habitList: HabitList, preferences: Preferences): TodayWidgetState {
        val activeHabits = habitList.getFiltered(HabitMatcher(isArchivedAllowed = false))
        activeHabits.primaryOrder = preferences.defaultPrimaryOrder
        activeHabits.secondaryOrder = preferences.defaultSecondaryOrder
        val areQuestionMarksEnabled = preferences.areQuestionMarksEnabled
        return TodayWidgetState(activeHabits.mapNotNull { buildRow(it, areQuestionMarksEnabled) })
    }

    /** The last seven days, oldest first, ending today. */
    fun buildWeek(habitList: HabitList): List<TodayWidgetDay> {
        val activeHabits = habitList.getFiltered(HabitMatcher(isArchivedAllowed = false))
        val today = getToday()
        return (6 downTo 0).map { daysAgo ->
            val date = today.minus(daysAgo)
            TodayWidgetDay(date, activeHabits.count { it.computedEntries.get(date).completed })
        }
    }

    private fun buildRow(habit: Habit, areQuestionMarksEnabled: Boolean): TodayWidgetRow? {
        val id = habit.id ?: return null
        val entry = habit.computedEntries.get(getToday())
        return TodayWidgetRow(
            habitId = id,
            name = habit.name,
            color = habit.color,
            status = getStatus(entry.value, habit.isNumerical, areQuestionMarksEnabled),
            isCompleted = entry.completed,
            number = if (habit.isNumerical) buildNumber(habit, entry) else null
        )
    }

    private fun buildNumber(habit: Habit, entry: Entry) = TodayWidgetNumber(
        value = if (entry.value == Entry.SKIP) 0.0 else entry.value.coerceAtLeast(0) / 1000.0,
        target = habit.targetValue,
        targetType = habit.targetType,
        unit = habit.unit,
        frequency = habit.frequency
    )

    private fun getStatus(
        value: Int,
        isNumerical: Boolean,
        areQuestionMarksEnabled: Boolean
    ): TodayWidgetStatus = when {
        value == Entry.SKIP -> TodayWidgetStatus.SKIPPED
        value == Entry.UNKNOWN && areQuestionMarksEnabled -> TodayWidgetStatus.UNKNOWN
        isNumerical -> TodayWidgetStatus.NUMBER
        value == Entry.YES_MANUAL -> TodayWidgetStatus.DONE
        value == Entry.YES_AUTO -> TodayWidgetStatus.DONE_AUTOMATICALLY
        else -> TodayWidgetStatus.NOT_DONE
    }
}
