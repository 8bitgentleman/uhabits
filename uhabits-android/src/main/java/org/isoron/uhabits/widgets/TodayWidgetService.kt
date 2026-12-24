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
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.ui.widgets.TodayWidgetRow
import org.isoron.uhabits.core.ui.widgets.TodayWidgetStatus

class TodayWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return TodayRemoteViewsFactory(applicationContext)
    }
}

/** Builds the rows of [TodayWidget]. */
internal class TodayRemoteViewsFactory(context: Context) :
    TodayRowsFactory(context, R.layout.today_widget_row) {

    private val text = TodayWidgetText(context)

    @Volatile
    private var colors = TodayWidgetColors(context, component.preferences)

    override fun onDataSetChanged() {
        colors = TodayWidgetColors(context, component.preferences)
        super.onDataSetChanged()
    }

    override fun buildRow(row: TodayWidgetRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.today_widget_row)
        val isHighlighted = row.isCompleted || row.status == TodayWidgetStatus.SKIPPED

        views.setViewVisibility(R.id.todayWidgetColor, View.VISIBLE)
        colors.setImageColor(views, R.id.todayWidgetColor) { it.color(row.color) }
        views.setTextViewText(R.id.todayWidgetName, row.name)
        colors.setTextColor(views, R.id.todayWidgetName) { it.highContrastTextColor }

        val icon = getIcon(row.status)
        views.setViewVisibility(R.id.todayWidgetIcon, if (icon == null) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.todayWidgetValue, if (icon == null) View.VISIBLE else View.GONE)
        if (icon != null) {
            views.setImageViewResource(R.id.todayWidgetIcon, icon)
            colors.setImageColor(views, R.id.todayWidgetIcon) {
                if (isHighlighted) it.color(row.color) else it.secondaryTextColor
            }
        }

        val number = row.number
        views.setViewVisibility(R.id.todayWidgetTarget, if (number == null) View.GONE else View.VISIBLE)
        if (number != null) {
            views.setTextViewText(R.id.todayWidgetValue, number.value.toShortString())
            colors.setTextColor(views, R.id.todayWidgetValue) {
                if (isHighlighted) it.color(row.color) else it.secondaryTextColor
            }
            // If the target is not daily, there is not enough space for both the unit and the period
            val isShort = number.frequency.denominator > 1
            views.setTextViewText(R.id.todayWidgetTarget, text.getTarget(number, isShort))
            colors.setTextColor(views, R.id.todayWidgetTarget) { it.secondaryTextColor }
        }

        views.setContentDescription(R.id.todayWidgetMark, text.getDescription(row))
        views.setOnClickFillInIntent(
            R.id.todayWidgetMark,
            TodayWidgetReceiver.getMarkFillInIntent(row.habitId)
        )
        views.setOnClickFillInIntent(
            R.id.todayWidgetHabit,
            TodayWidgetReceiver.getShowHabitFillInIntent(row.habitId)
        )
        return views
    }

    private fun getIcon(status: TodayWidgetStatus): Int? = when (status) {
        TodayWidgetStatus.DONE -> R.drawable.ic_today_widget_done
        TodayWidgetStatus.DONE_AUTOMATICALLY -> R.drawable.ic_today_widget_done_automatically
        TodayWidgetStatus.SKIPPED -> R.drawable.ic_today_widget_skipped
        TodayWidgetStatus.NOT_DONE -> R.drawable.ic_today_widget_not_done
        TodayWidgetStatus.UNKNOWN -> R.drawable.ic_today_widget_unknown
        TodayWidgetStatus.NUMBER -> null
    }
}
