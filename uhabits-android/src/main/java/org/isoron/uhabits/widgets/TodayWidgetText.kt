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
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.models.NumericalHabitType.AT_LEAST
import org.isoron.uhabits.core.models.NumericalHabitType.AT_MOST
import org.isoron.uhabits.core.ui.widgets.TodayWidgetNumber
import org.isoron.uhabits.core.ui.widgets.TodayWidgetRow
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus

/** Texts shared by the widgets that list the habits of today. */
internal class TodayWidgetText(private val context: Context) {
    fun getTarget(number: TodayWidgetNumber, isShort: Boolean): String {
        val target = number.target.toShortString()
        val amount = if (isShort) target else "$target ${number.unit}".trim()
        val denominator = number.frequency.denominator
        val amountPerPeriod = when {
            denominator <= 1 -> amount
            denominator <= 7 -> context.getString(R.string.today_widget_per_week, amount)
            else -> context.getString(R.string.today_widget_per_month, amount)
        }
        return when (number.targetType) {
            AT_LEAST -> context.getString(R.string.today_widget_target_at_least, amountPerPeriod)
            AT_MOST -> context.getString(R.string.today_widget_target_at_most, amountPerPeriod)
        }
    }

    fun getDescription(row: TodayWidgetRow): String {
        val status = context.getString(
            when {
                row.status == TodayWidgetStatus.SKIPPED -> R.string.today_widget_skipped
                row.isCompleted -> R.string.today_widget_done
                row.status == TodayWidgetStatus.UNKNOWN -> R.string.today_widget_unknown
                else -> R.string.today_widget_not_done
            }
        )
        val number = row.number
        if (number == null || row.status != TodayWidgetStatus.NUMBER) {
            return context.getString(R.string.today_widget_description, row.name, status)
        }
        return context.getString(
            R.string.today_widget_number_description,
            row.name,
            number.value.toShortString(),
            getTarget(number, isShort = false),
            status
        )
    }
}
