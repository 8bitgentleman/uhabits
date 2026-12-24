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

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodayWidgetPresenterTest : BaseUnitTest() {
    private lateinit var preferences: Preferences

    @BeforeTest
    override fun setUp() {
        super.setUp()
        preferences = Preferences(MemoryStorage())
    }

    @Test
    fun testEmptyList() {
        val state = buildState()
        assertEquals(emptyList(), state.rows)
        assertEquals(0, state.completedCount)
    }

    @Test
    fun testOnlyActiveHabitsInListOrder() {
        addHabit("Walk", position = 2)
        addHabit("Read", position = 0)
        addHabit("Archived", position = 1).isArchived = true
        assertEquals(listOf("Read", "Walk"), buildState().rows.map { it.name })

        preferences.defaultPrimaryOrder = HabitList.Order.BY_NAME_DESC
        assertEquals(listOf("Walk", "Read"), buildState().rows.map { it.name })

        // The order of the original list should not be affected
        assertEquals(HabitList.Order.BY_POSITION, habitList.primaryOrder)
    }

    @Test
    fun testBooleanStatus() {
        val habit = addHabit("Meditate")
        assertStatus(TodayWidgetStatus.NOT_DONE, isCompleted = false)
        assertNull(buildState().rows[0].number)

        setValue(habit, Entry.YES_MANUAL)
        assertStatus(TodayWidgetStatus.DONE, isCompleted = true)

        setValue(habit, Entry.SKIP)
        assertStatus(TodayWidgetStatus.SKIPPED, isCompleted = true)

        setValue(habit, Entry.NO)
        assertStatus(TodayWidgetStatus.NOT_DONE, isCompleted = false)
    }

    @Test
    fun testStatusAutomatic() {
        val habit = addHabit("Call home")
        habit.frequency = Frequency.WEEKLY
        habit.originalEntries.add(Entry(getToday().minus(2), Entry.YES_MANUAL))
        habit.recompute()
        assertStatus(TodayWidgetStatus.DONE_AUTOMATICALLY, isCompleted = true)
    }

    @Test
    fun testStatusUnknown() {
        val habit = addHabit("Meditate")
        val numericalHabit = addNumericalHabit(NumericalHabitType.AT_LEAST)
        assertEquals(
            listOf(TodayWidgetStatus.NOT_DONE, TodayWidgetStatus.NUMBER),
            buildState().rows.map { it.status }
        )
        preferences.areQuestionMarksEnabled = true
        assertEquals(
            listOf(TodayWidgetStatus.UNKNOWN, TodayWidgetStatus.UNKNOWN),
            buildState().rows.map { it.status }
        )
        setValue(habit, Entry.NO)
        setValue(numericalHabit, 0)
        assertEquals(
            listOf(TodayWidgetStatus.NOT_DONE, TodayWidgetStatus.NUMBER),
            buildState().rows.map { it.status }
        )
    }

    @Test
    fun testNumericalAtLeast() {
        val habit = addNumericalHabit(NumericalHabitType.AT_LEAST)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = false)
        assertEquals(
            TodayWidgetNumber(0.0, 2.0, NumericalHabitType.AT_LEAST, "miles", Frequency.DAILY),
            buildState().rows[0].number
        )

        setValue(habit, 1500)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = false)
        assertEquals(1.5, buildState().rows[0].number!!.value)

        setValue(habit, 2000)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = true)

        setValue(habit, Entry.SKIP)
        assertStatus(TodayWidgetStatus.SKIPPED, isCompleted = true)
        assertEquals(0.0, buildState().rows[0].number!!.value)
    }

    @Test
    fun testNumericalAtMost() {
        val habit = addNumericalHabit(NumericalHabitType.AT_MOST)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = true)

        setValue(habit, 2000)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = true)

        setValue(habit, 2500)
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = false)
    }

    @Test
    fun testNumericalWeekly() {
        val habit = addNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.frequency = Frequency.WEEKLY
        habit.originalEntries.add(Entry(getToday(), 500))
        habit.recompute()
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = false)
        habit.originalEntries.add(Entry(getToday(), 2000))
        habit.recompute()
        assertStatus(TodayWidgetStatus.NUMBER, isCompleted = true)
        assertEquals(Frequency.WEEKLY, buildState().rows[0].number!!.frequency)
    }

    @Test
    fun testCompletedCountAndDayRollover() {
        setValue(addHabit("Done"), Entry.YES_MANUAL)
        setValue(addHabit("Skipped"), Entry.SKIP)
        addHabit("Not done")
        assertEquals(2, buildState().completedCount)
        assertEquals(3, buildState().rows.size)

        setToday(getToday().plus(1))
        val state = buildState()
        assertEquals(0, state.completedCount)
        assertTrue(state.rows.all { it.status == TodayWidgetStatus.NOT_DONE })
    }

    @Test
    fun testWeek() {
        val habits = listOf("A", "B", "Archived").map { addHabit(it) }
        for (h in habits) h.originalEntries.add(Entry(getToday().minus(6), Entry.YES_MANUAL))
        habits[0].originalEntries.add(Entry(getToday().minus(7), Entry.YES_MANUAL))
        habits[0].originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        habits[1].originalEntries.add(Entry(getToday(), Entry.NO))
        habits[2].isArchived = true
        for (h in habits) h.recompute()

        val week = TodayWidgetPresenter.buildWeek(habitList)
        assertEquals(listOf(2, 0, 0, 0, 0, 0, 1), week.map { it.completedCount })
        assertTrue(week.all { it.totalCount == 2 })
        assertEquals(getToday().minus(6), week.first().date)
        assertEquals(getToday(), week.last().date)
    }

    private fun neededToday() =
        TodayWidgetPresenter.buildState(habitList, preferences, onlyNeeded = true).rows.map { it.name }

    @Test
    fun testNeededOnReminderDays() {
        // As in the reminder settings, starting on Saturday
        fun only(day: DayOfWeek) =
            WeekdayList(BooleanArray(7) { it == (day.daysSinceSunday + 1) % 7 })

        val today = getToday()
        addHabit("Today").reminder = Reminder(8, 0, only(today.dayOfWeek))
        val other = addHabit("Yesterday")
        other.reminder = Reminder(8, 0, only(today.minus(1).dayOfWeek))
        addHabit("No reminder")
        assertEquals(listOf("Today", "No reminder"), neededToday())
        assertEquals(3, buildState().rows.size)

        val week = TodayWidgetPresenter.buildWeek(habitList)
        assertEquals(listOf(1, 1, 1, 1, 1, 2, 2), week.map { it.totalCount })

        // Done regardless
        setValue(other, Entry.YES_MANUAL)
        assertEquals(listOf("Today", "Yesterday", "No reminder"), neededToday())

        setToday(today.plus(6))
        assertEquals(listOf("Yesterday", "No reminder"), neededToday())
    }

    @Test
    fun testNotNeededAfterGoalIsMet() {
        val habit = addHabit("Gym")
        habit.frequency = Frequency(2, 7)
        habit.originalEntries.add(Entry(getToday().minus(2), Entry.YES_MANUAL))
        habit.recompute()
        assertEquals(listOf("Gym"), neededToday())

        // Doing it today does not hide it today, but tomorrow
        setValue(habit, Entry.YES_MANUAL)
        assertEquals(listOf("Gym"), neededToday())
        setToday(getToday().plus(1))
        habit.recompute()
        assertTrue(neededToday().isEmpty())
    }

    @Test
    fun testNumericalNotNeededAfterGoalIsMet() {
        setToday(LocalDate(2015, 1, 21)) // Wednesday
        val atLeast = addNumericalHabit(NumericalHabitType.AT_LEAST)
        val atMost = addNumericalHabit(NumericalHabitType.AT_MOST)
        val daily = addNumericalHabit(NumericalHabitType.AT_LEAST)
        atLeast.name = "At least"
        atMost.name = "At most"
        daily.name = "Daily"
        for (h in listOf(atLeast, atMost)) h.frequency = Frequency.WEEKLY
        for (h in listOf(atLeast, atMost, daily)) {
            h.targetValue = 10.0
            h.originalEntries.add(Entry(getToday().minus(1), 9000))
            // Previous week
            h.originalEntries.add(Entry(getToday().minus(6), 50000))
            h.recompute()
        }
        assertEquals(listOf("At least", "At most", "Daily"), neededToday())

        atLeast.originalEntries.add(Entry(getToday().minus(1), 10000))
        atLeast.recompute()
        assertEquals(listOf("At most", "Daily"), neededToday())

        setToday(getToday().plus(7))
        assertEquals(listOf("At least", "At most", "Daily"), neededToday())
    }

    private fun buildState() = TodayWidgetPresenter.buildState(habitList, preferences)

    private fun assertStatus(status: TodayWidgetStatus, isCompleted: Boolean) {
        val row = buildState().rows.single()
        assertEquals(status, row.status)
        assertEquals(isCompleted, row.isCompleted)
    }

    private fun addHabit(name: String, position: Int = habitList.size()): Habit {
        val habit = fixtures.createEmptyHabit(name = name, position = position)
        habitList.add(habit)
        return habit
    }

    private fun addNumericalHabit(targetType: NumericalHabitType): Habit {
        val habit = fixtures.createEmptyNumericalHabit(targetType)
        habit.position = habitList.size()
        habitList.add(habit)
        habit.recompute()
        return habit
    }

    private fun setValue(habit: Habit, value: Int) {
        habit.originalEntries.add(Entry(getToday(), value))
        habit.recompute()
    }
}
