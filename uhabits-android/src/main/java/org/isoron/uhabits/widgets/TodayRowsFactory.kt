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
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.ui.widgets.TodayWidgetPresenter
import org.isoron.uhabits.core.ui.widgets.TodayWidgetRow

/**
 * One row for each active habit, or only for those needed today. Except for [onCreate], methods run on a binder
 * thread, so they only read from an immutable snapshot of the habits, taken when the data set
 * changes.
 */
internal abstract class TodayRowsFactory(
    protected val context: Context,
    private val rowLayout: Int,
    private val onlyNeeded: Boolean = false
) : RemoteViewsService.RemoteViewsFactory {
    protected val component = (context.applicationContext as HabitsApplication).component

    @Volatile
    private var rows: List<TodayWidgetRow> = emptyList()

    protected abstract fun buildRow(row: TodayWidgetRow): RemoteViews

    override fun onCreate() {}

    override fun onDestroy() {}

    override fun onDataSetChanged() {
        rows = TodayWidgetPresenter
            .buildState(component.habitList, component.preferences, onlyNeeded)
            .rows
    }

    override fun getCount(): Int = rows.size

    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.habitId ?: -1

    override fun hasStableIds(): Boolean = true

    override fun getViewTypeCount(): Int = 1

    // Blank row. If null, the system would show the word "Loading" instead.
    override fun getLoadingView() = RemoteViews(context.packageName, rowLayout)

    override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)?.let(::buildRow)
}
