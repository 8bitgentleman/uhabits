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

/** Everything there is to say, one fact per line. */
fun SyncStatus.details(context: Context, now: Long = System.currentTimeMillis()): String {
    val lines = mutableListOf<String>()
    if (error.isNotEmpty()) lines += error
    if (rejection.isNotEmpty()) lines += context.getString(R.string.sync_rejected, rejection)
    if (pending > 0) {
        lines += context.resources.getQuantityString(
            R.plurals.sync_pending_changes,
            pending.toInt(),
            pending.toInt()
        )
    }
    lines += if (lastSuccess <= 0) {
        context.getString(R.string.sync_never)
    } else {
        val time = DateUtils.getRelativeTimeSpanString(
            lastSuccess.coerceAtMost(now),
            now,
            DateUtils.MINUTE_IN_MILLIS
        )
        context.getString(R.string.sync_last_success, time)
    }
    return lines.joinToString("\n\n")
}
