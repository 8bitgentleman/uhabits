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
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.core.ui.widgets.TodayWidgetDay
import org.isoron.uhabits.core.ui.widgets.TodayWidgetPresenter
import java.util.Locale
import kotlin.math.max

/**
 * The habits that need something today, in the visual style of the Parity launcher. Parity draws a card with a
 * title around every widget and rounds its corners, so this widget is only the body of a card.
 *
 * Colors are resources, which the launcher resolves by itself. They follow the light or dark
 * mode and the wallpaper colors of the phone without having to update the widget.
 */
class ParityWidget(context: Context, widgetId: Int) : BaseWidget(context, widgetId, false) {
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
        val state = TodayWidgetPresenter.buildState(habitList, prefs, onlyNeeded = true)
        val total = state.rows.size
        val density = context.resources.displayMetrics.density
        // Zero if the launcher does not tell
        val isNarrow = width > 0 && width / density < MIN_WIDTH_FOR_TARGETS
        val isShort = height > 0 && height / density < MIN_HEIGHT_FOR_WEEK

        val views = RemoteViews(context.packageName, R.layout.parity_widget)
        views.setViewVisibility(R.id.parityWidgetHeader, if (total == 0) View.GONE else View.VISIBLE)
        views.setTextViewText(
            R.id.parityWidgetHero,
            context.resources.getQuantityString(
                R.plurals.parity_widget_hero,
                total,
                state.completedCount,
                total
            )
        )
        views.setContentDescription(
            R.id.parityWidgetHero,
            context.getString(R.string.today_widget_progress_description, state.completedCount, total)
        )
        views.setViewVisibility(R.id.parityWidgetWeek, if (isShort) View.GONE else View.VISIBLE)
        if (!isShort) addWeek(views, TodayWidgetPresenter.buildWeek(habitList))

        val openApp = getOnClickPendingIntent(context)
        views.setOnClickPendingIntent(R.id.parityWidgetHeader, openApp)
        views.setOnClickPendingIntent(R.id.parityWidgetEmptyView, openApp)

        val serviceIntent = Intent(context, ParityWidgetService::class.java)
        serviceIntent.putExtra(ParityWidgetService.EXTRA_IS_NARROW, isNarrow)
        // Extras are ignored when the system compares intents
        serviceIntent.data = Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME))
        views.setRemoteAdapter(R.id.parityWidgetList, serviceIntent)
        views.setEmptyView(R.id.parityWidgetList, R.id.parityWidgetEmptyView)
        views.setPendingIntentTemplate(
            R.id.parityWidgetList,
            TodayWidgetReceiver.getPendingIntentTemplate(context)
        )
        return views
    }

    private fun addWeek(views: RemoteViews, week: List<TodayWidgetDay>) {
        val formatter = JavaLocalDateFormatter(Locale.getDefault())
        views.removeAllViews(R.id.parityWidgetWeek)
        for ((index, day) in week.withIndex()) {
            val isToday = index == week.lastIndex
            val dayViews = RemoteViews(context.packageName, R.layout.parity_widget_day)
            dayViews.setImageViewResource(
                R.id.parityWidgetBar,
                if (isToday) R.drawable.parity_widget_bar_today else R.drawable.parity_widget_bar
            )
            val level = getLevel(day)
            dayViews.setInt(R.id.parityWidgetBar, "setImageLevel", level)
            // Past bars are translucent, so the baseline would be visible behind them
            dayViews.setInt(
                R.id.parityWidgetBar,
                "setBackgroundResource",
                if (level == 0) R.drawable.parity_widget_baseline else 0
            )
            dayViews.setTextViewText(R.id.parityWidgetDay, formatter.narrowWeekdayName(day.date))
            views.addView(R.id.parityWidgetWeek, dayViews)
        }
        views.setContentDescription(
            R.id.parityWidgetWeek,
            context.getString(
                R.string.parity_widget_week_description,
                week.joinToString {
                    context.getString(R.string.today_widget_progress, it.completedCount, it.totalCount)
                }
            )
        )
    }

    /** Height of a bar, as the level of a ScaleDrawable. Shorter bars would not look round. */
    private fun getLevel(day: TodayWidgetDay): Int =
        if (day.completedCount == 0) {
            0
        } else {
            max(1500, MAX_LEVEL * day.completedCount / day.totalCount)
        }

    companion object {
        private const val MAX_LEVEL = 10000
        private const val MIN_WIDTH_FOR_TARGETS = 280
        private const val MIN_HEIGHT_FOR_WEEK = 240
    }
}
