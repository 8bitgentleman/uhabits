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
import android.app.PendingIntent.FLAG_MUTABLE
import android.app.PendingIntent.FLAG_UPDATE_CURRENT
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.TaskStackBuilder
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.intents.IntentFactory

/**
 * Receives the clicks on the rows of [TodayWidget].
 *
 * All rows of a list share a single PendingIntent, which must be either a broadcast or an activity.
 * Since rows need both, clicks are first sent here and then forwarded to the same destinations used
 * by [CheckmarkWidget]. Android allows this receiver to start activities because the broadcast is
 * sent by the home screen, while it is visible.
 */
class TodayWidgetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val component = (context.applicationContext as HabitsApplication).component
        val habit = try {
            component.intentParser.parseCheckmarkIntent(intent).habit
        } catch (e: IllegalArgumentException) {
            Log.w("TodayWidgetReceiver", "could not process intent", e)
            return
        }
        when (intent.action) {
            ACTION_SHOW_HABIT -> showHabit(context, habit)
            ACTION_MARK_HABIT -> if (habit.isNumerical) {
                val fillIn = component.pendingIntentFactory.showNumberPickerFillIn(habit, getToday())
                showNumberPicker(context, fillIn)
            } else {
                component.pendingIntentFactory.toggleCheckmark(habit, null).send()
            }
        }
    }

    private fun showHabit(context: Context, habit: Habit) {
        TaskStackBuilder
            .create(context)
            .addNextIntentWithParentStack(
                IntentFactory().startShowHabitActivity(context, habit.id!!)
            )
            .startActivities()
    }

    private fun showNumberPicker(context: Context, fillIn: Intent) {
        context.startActivity(
            Intent(context, ListHabitsActivity::class.java).apply {
                action = ListHabitsActivity.ACTION_EDIT
                fillIn(fillIn, 0)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    companion object {
        private const val ACTION_MARK_HABIT = "org.isoron.uhabits.ACTION_TODAY_WIDGET_MARK_HABIT"
        private const val ACTION_SHOW_HABIT = "org.isoron.uhabits.ACTION_TODAY_WIDGET_SHOW_HABIT"

        fun getPendingIntentTemplate(context: Context): PendingIntent {
            // Must be mutable, so that each row can fill in its own action and habit
            var flags = FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or FLAG_MUTABLE
            return PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, TodayWidgetReceiver::class.java),
                flags
            )
        }

        fun getMarkFillInIntent(habitId: Long) = getFillInIntent(ACTION_MARK_HABIT, habitId)

        fun getShowHabitFillInIntent(habitId: Long) = getFillInIntent(ACTION_SHOW_HABIT, habitId)

        private fun getFillInIntent(action: String, habitId: Long) = Intent(action).apply {
            data = Uri.parse("content://org.isoron.uhabits/habit/$habitId")
        }
    }
}
