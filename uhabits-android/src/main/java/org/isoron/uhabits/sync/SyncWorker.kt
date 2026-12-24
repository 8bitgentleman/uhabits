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
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.isoron.uhabits.HabitsApplication

/** Runs [SyncRunner] in the background, and again later if it asks for a retry. */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val component = (applicationContext as HabitsApplication).component
        // The periodic sweep and a drain could otherwise overlap, and an older value
        // could reach the server after a newer one.
        mutex.withLock {
            when (SyncRunner(component.syncEngine, component.preferences).run { !isActive }) {
                SyncRunner.Outcome.DONE -> Result.success()
                SyncRunner.Outcome.RETRY -> Result.retry()
                SyncRunner.Outcome.STOPPED -> Result.failure()
            }
        }
    }

    companion object {
        private val mutex = Mutex()
    }
}
