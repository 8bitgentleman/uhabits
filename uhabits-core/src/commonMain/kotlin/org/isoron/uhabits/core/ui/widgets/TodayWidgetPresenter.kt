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
import org.isoron.platform.time.getFirstWeekday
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

/** How many of the habits that were needed on a given day were completed. */
data class TodayWidgetDay(val date: LocalDate, val completedCount: Int, val totalCount: Int)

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
    /** If [onlyNeeded] is set, leaves out habits that ask for nothing today. See [isNeededOn]. */
    fun buildState(
        habitList: HabitList,
        preferences: Preferences,
        onlyNeeded: Boolean = false
    ): TodayWidgetState {
        val activeHabits = habitList.getFiltered(HabitMatcher(isArchivedAllowed = false))
        activeHabits.primaryOrder = preferences.defaultPrimaryOrder
        activeHabits.secondaryOrder = preferences.defaultSecondaryOrder
        val areQuestionMarksEnabled = preferences.areQuestionMarksEnabled
        val today = getToday()
        return TodayWidgetState(
            activeHabits
                .filter { !onlyNeeded || isNeededOn(it, today) }
                .mapNotNull { buildRow(it, areQuestionMarksEnabled) }
        )
    }

    /** The last seven days, oldest first, ending today. */
    fun buildWeek(habitList: HabitList): List<TodayWidgetDay> {
        val activeHabits = habitList.getFiltered(HabitMatcher(isArchivedAllowed = false))
        val today = getToday()
        return (6 downTo 0).map { daysAgo ->
            val date = today.minus(daysAgo)
            val needed = activeHabits.filter { isNeededOn(it, date) }
            TodayWidgetDay(date, needed.count { it.isCompletedOn(date) }, needed.size)
        }
    }

    /**
     * Whether there is something to do for a habit on a given day. There is not if its reminder is
     * for other days of the week, or if its weekly or monthly goal has already been met. A habit
     * that was done anyway always counts. Without a reminder, every day is suitable.
     */
    fun isNeededOn(habit: Habit, date: LocalDate): Boolean {
        val value = habit.originalEntries.get(date).value
        val isDone = if (habit.isNumerical) value > 0 && value != Entry.SKIP else value == Entry.YES_MANUAL
        return isDone || (isReminderDay(habit, date) && !isGoalMetBefore(habit, date))
    }

    private fun isReminderDay(habit: Habit, date: LocalDate): Boolean {
        val days = habit.reminder?.days ?: return true
        // The first element is Saturday
        return days.toArray()[(date.dayOfWeek.daysSinceSunday + 1) % 7]
    }

    private fun isGoalMetBefore(habit: Habit, date: LocalDate): Boolean {
        if (!habit.isNumerical) return habit.computedEntries.get(date).value == Entry.YES_AUTO
        val denominator = habit.frequency.denominator
        if (denominator <= 1 || habit.targetType != NumericalHabitType.AT_LEAST) return false
        // Same periods as in EntryList.recomputeCompletion
        val isWeekly = denominator <= 7
        val start = if (isWeekly) date.startOfWeek(getFirstWeekday()) else date.startOfMonth()
        if (start == date) return false
        val entries = habit.originalEntries.getByInterval(start, date.minus(1))
        val skippedDays = entries.count { it.value == Entry.SKIP }
        val target = habit.targetValue / denominator * ((if (isWeekly) 7 else 30) - skippedDays)
        val sum = entries.filter { it.value > 0 && it.value != Entry.SKIP }.sumOf { it.value / 1000.0 }
        return sum >= target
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
