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
import android.widget.RemoteViews
import org.isoron.uhabits.R

/** Card without contents, shown in a stack while a habit is loading. */
class EmptyWidget(
    context: Context,
    widgetId: Int
) : BaseWidget(context, widgetId, true) {
    override fun getOnClickPendingIntent(context: Context): PendingIntent? = null

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.parity_chart_widget)
        views.setImageViewResource(R.id.parityWidgetGround, R.drawable.parity_widget_stack_ground)
        return views
    }
}
