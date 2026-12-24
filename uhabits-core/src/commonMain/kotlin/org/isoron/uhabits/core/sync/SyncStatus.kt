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
package org.isoron.uhabits.core.sync

enum class SyncState {
    DISABLED,
    NOT_CONFIGURED,
    SYNCED,
    PENDING,
    SYNCING,
    PROBLEM
}

/** What to tell the user about background sync. */
data class SyncStatus(
    val state: SyncState,
    /** Number of changes waiting to be sent. */
    val pending: Long,
    /** Unix time (millis) when the server last accepted data, or -1 if never. */
    val lastSuccess: Long,
    /** Why the last attempt failed, or empty. Nothing is lost: it will be retried. */
    val error: String,
    /** Data that the server refused and that will not be retried, or empty. */
    val rejection: String
)
