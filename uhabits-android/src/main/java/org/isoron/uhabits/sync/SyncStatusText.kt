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
package org.isoron.uhabits.sync

import android.content.Context
import android.text.format.DateUtils
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sync.SyncState
import org.isoron.uhabits.core.sync.SyncStatus

/** One or two words, for example for the toolbar icon. */
fun SyncStatus.title(context: Context): String = context.getString(
    when (state) {
        SyncState.DISABLED -> R.string.sync_status_disabled
        SyncState.NOT_CONFIGURED -> R.string.sync_status_not_configured
        SyncState.SYNCED -> R.string.sync_status_synced
        SyncState.PENDING -> R.string.sync_status_pending
        SyncState.SYNCING -> R.string.sync_status_syncing
        SyncState.PROBLEM -> R.string.sync_status_error
    }
)

/** The most important facts, short enough for the settings screen. */
fun SyncStatus.summary(context: Context): String {
    val problem = error.ifEmpty { rejection }
    return listOf(problem.ifEmpty { pendingText(context) }, lastSuccessText(context))
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

/** Everything there is to say. */
fun SyncStatus.details(context: Context): String {
    val rejectionText =
        if (rejection.isEmpty()) "" else context.getString(R.string.sync_rejected, rejection)
    return listOf(error, rejectionText, pendingText(context), lastSuccessText(context))
        .filter { it.isNotEmpty() }
        .joinToString("\n\n")
}

private fun SyncStatus.pendingText(context: Context): String {
    if (pending == 0L) return ""
    val count = pending.toInt()
    return context.resources.getQuantityString(R.plurals.sync_pending_changes, count, count)
}

private fun SyncStatus.lastSuccessText(context: Context): String {
    if (lastSuccess <= 0) return context.getString(R.string.sync_never)
    val now = System.currentTimeMillis()
    val time = DateUtils.getRelativeTimeSpanString(
        lastSuccess.coerceAtMost(now),
        now,
        DateUtils.MINUTE_IN_MILLIS
    )
    return context.getString(R.string.sync_last_success, time)
}
