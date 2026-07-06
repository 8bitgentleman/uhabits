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
import kotlinx.coroutines.withContext
import org.isoron.uhabits.HabitsApplication
import java.io.IOException

/**
 * Drains the sync outbox: resolves queued rows into payloads against the
 * current habit list and pushes them to the API. Safe to run repeatedly —
 * the server upserts by (habit_uuid, date) and synced rows are deleted from
 * the queue only after the server acknowledges them.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val component = (applicationContext as HabitsApplication).component
        val prefs = component.preferences
        if (!prefs.isSyncEnabled) return Result.success()
        if (prefs.syncBaseUrl.isBlank() || prefs.syncApiKey.isBlank()) {
            prefs.lastSyncError = "Sync is enabled but base URL or API key is not set"
            return Result.failure()
        }

        val engine = component.syncEngine
        val client = SyncClient(prefs.syncBaseUrl, prefs.syncApiKey)

        return withContext(Dispatchers.IO) {
            try {
                // Entries the server rejects individually are still dequeued
                // (retrying the same payload would fail the same way and block
                // the queue forever), but the rejection is surfaced in the UI.
                var rejectionError: String? = null
                while (true) {
                    val batch = engine.buildBatch()
                    if (batch.isEmpty) break
                    for (definition in batch.definitions) client.pushDefinition(definition)
                    val result = client.pushEntries(batch.entries)
                    engine.markSynced(batch.queueIds)
                    if (result.failed > 0) {
                        rejectionError =
                            "${result.failed} entries rejected: ${result.firstError}"
                    }
                }
                prefs.lastSyncTimestamp = System.currentTimeMillis()
                prefs.lastSyncError = rejectionError ?: ""
                Result.success()
            } catch (e: SyncApiException) {
                prefs.lastSyncError = e.message ?: "Server error"
                // 5xx is likely transient; 4xx means the request itself is bad,
                // so retrying the same payload would just fail again.
                if (e.isServerError) Result.retry() else Result.failure()
            } catch (e: IOException) {
                prefs.lastSyncError = e.message ?: "Network error"
                Result.retry()
            }
        }
    }
}
