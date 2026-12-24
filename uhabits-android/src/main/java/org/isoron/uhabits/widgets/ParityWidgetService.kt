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

class ParityWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ParityRemoteViewsFactory(applicationContext, intent.getBooleanExtra(EXTRA_IS_NARROW, false))

    companion object {
        const val EXTRA_IS_NARROW = "isNarrow"
    }
}

/** Builds the rows of [ParityWidget]. */
internal class ParityRemoteViewsFactory(
    context: Context,
    private val isNarrow: Boolean
) : TodayRowsFactory(context, R.layout.parity_widget_row, onlyNeeded = true) {

    private val text = TodayWidgetText(context)

    override fun buildRow(row: TodayWidgetRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.parity_widget_row)
        views.setTextViewText(R.id.parityWidgetName, row.name)
        views.setImageViewResource(R.id.parityWidgetIcon, getIcon(row))
        views.setContentDescription(R.id.parityWidgetMark, text.getDescription(row))

        val number = row.number
        val hasValue = number != null && row.status == TodayWidgetStatus.NUMBER
        val hasTarget = number != null && !isNarrow
        views.setViewVisibility(R.id.parityWidgetNumber, visibleIf(hasValue || hasTarget))
        views.setViewVisibility(R.id.parityWidgetValue, visibleIf(hasValue))
        views.setViewVisibility(R.id.parityWidgetTarget, visibleIf(hasTarget))
        if (number != null) {
            views.setTextViewText(R.id.parityWidgetValue, number.value.toShortString())
            val isShort = number.frequency.denominator > 1
            views.setTextViewText(R.id.parityWidgetTarget, text.getTarget(number, isShort))
        }

        val mark = TodayWidgetReceiver.getMarkFillInIntent(row.habitId)
        views.setOnClickFillInIntent(R.id.parityWidgetMark, mark)
        views.setOnClickFillInIntent(R.id.parityWidgetNumber, mark)
        views.setOnClickFillInIntent(
            R.id.parityWidgetName,
            TodayWidgetReceiver.getShowHabitFillInIntent(row.habitId)
        )
        return views
    }

    private fun getIcon(row: TodayWidgetRow): Int = when {
        row.status == TodayWidgetStatus.SKIPPED -> R.drawable.ic_parity_widget_skipped
        row.status == TodayWidgetStatus.DONE_AUTOMATICALLY -> R.drawable.ic_parity_widget_done_automatically
        row.isCompleted -> R.drawable.ic_parity_widget_done
        row.status == TodayWidgetStatus.UNKNOWN -> R.drawable.ic_parity_widget_unknown
        else -> R.drawable.ic_parity_widget_not_done
    }

    private fun visibleIf(condition: Boolean) = if (condition) View.VISIBLE else View.GONE
}
