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
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.core.ui.widgets.TodayWidgetPresenter

/**
 * Widget that lists all active habits, along with their status today. The rows are provided by
 * [TodayWidgetService] and the clicks on them are handled by [TodayWidgetReceiver].
 */
class TodayWidget(context: Context, widgetId: Int) : BaseWidget(context, widgetId, false) {
    override val defaultHeight: Int = 0
    override val defaultWidth: Int = 0

    override fun getOnClickPendingIntent(context: Context): PendingIntent? =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, ListHabitsActivity::class.java),
            FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT
        )

    override fun refreshData(widgetView: View) {
        // unused
    }

    override fun buildView(): View? {
        // unused
        return null
    }

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        val habitList = (context.applicationContext as HabitsApplication).component.habitList
        val state = TodayWidgetPresenter.buildState(habitList, prefs)
        val colors = TodayWidgetColors(context, prefs)
        val views = RemoteViews(context.packageName, R.layout.today_widget)

        colors.setImageColor(views, R.id.todayWidgetBackground) { it.cardBackgroundColor }
        views.setInt(R.id.todayWidgetBackground, "setImageAlpha", preferedBackgroundAlpha)

        val completed = state.completedCount
        val total = state.rows.size
        colors.setTextColor(views, R.id.todayWidgetTitle) { it.highContrastTextColor }
        colors.setTextColor(views, R.id.todayWidgetProgress) { it.secondaryTextColor }
        colors.setTextColor(views, R.id.todayWidgetEmptyView) { it.secondaryTextColor }
        views.setTextViewText(
            R.id.todayWidgetProgress,
            if (total == 0) "" else context.getString(R.string.today_widget_progress, completed, total)
        )
        views.setContentDescription(
            R.id.todayWidgetProgress,
            if (total == 0) {
                ""
            } else {
                context.getString(R.string.today_widget_progress_description, completed, total)
            }
        )

        val openApp = getOnClickPendingIntent(context)
        views.setOnClickPendingIntent(R.id.todayWidgetHeader, openApp)
        views.setOnClickPendingIntent(R.id.todayWidgetEmptyView, openApp)

        val serviceIntent = Intent(context, TodayWidgetService::class.java)
        serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
        views.setRemoteAdapter(R.id.todayWidgetList, serviceIntent)
        views.setEmptyView(R.id.todayWidgetList, R.id.todayWidgetEmptyView)
        views.setPendingIntentTemplate(
            R.id.todayWidgetList,
            TodayWidgetReceiver.getPendingIntentTemplate(context)
        )
        return views
    }
}
