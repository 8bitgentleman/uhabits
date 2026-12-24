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

import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sync.SyncEngine
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Sends everything in the outbox to the server. A row only leaves the outbox once
 * the server has either stored it or refused it for good. Refusals are recorded
 * separately from failures, so that the user gets to know about them even if
 * everything else goes well.
 */
class SyncRunner(
    private val engine: SyncEngine,
    private val prefs: Preferences,
    private val now: () -> Long = System::currentTimeMillis
) {
    enum class Outcome { DONE, RETRY, STOPPED }

    /** Blocks until the outbox is empty, something fails, or [isCancelled]. */
    fun run(isCancelled: () -> Boolean = { false }): Outcome {
        if (!prefs.isSyncEnabled || !prefs.isSyncConfigured) return Outcome.STOPPED
        if (engine.pendingCount() == 0L) {
            // The server was not contacted, so this is not a success to report
            prefs.lastSyncError = ""
            engine.notifyStatusChanged()
            return Outcome.DONE
        }
        engine.isRunning = true
        try {
            val client = SyncClient(prefs.syncBaseUrl, prefs.syncApiKey)
            while (!isCancelled()) {
                val batch = engine.buildBatch()
                if (batch.isEmpty) break
                for ((id, definition) in batch.definitions) {
                    try {
                        client.pushDefinition(definition)
                    } catch (e: SyncApiException) {
                        if (!e.isRejection) throw e
                        prefs.lastSyncRejection = "${definition.name}: ${e.message}"
                    }
                    engine.markSynced(listOf(id))
                }
                val result = client.pushEntries(batch.entries)
                if (result.failed > 0) {
                    prefs.lastSyncRejection = "${result.failed} × ${result.firstError}"
                }
                engine.markSynced(batch.entryIds)
                prefs.lastSyncTimestamp = now()
                prefs.lastSyncError = ""
            }
            return Outcome.DONE
        } catch (e: Exception) {
            prefs.lastSyncError = describe(e)
            return when {
                e is SyncConfigException -> Outcome.STOPPED
                e is SyncApiException && !e.isTransient -> Outcome.STOPPED
                else -> Outcome.RETRY
            }
        } finally {
            engine.isRunning = false
        }
    }

    companion object {
        fun describe(e: Exception): String = when (e) {
            is SyncConfigException, is SyncApiException, is SyncProtocolException -> e.message!!
            is UnknownHostException -> "Server not found. Check the URL and your connection"
            is ConnectException, is SocketTimeoutException -> "The server cannot be reached"
            is IOException -> e.message ?: "Network error"
            // Its message may contain anything, including the API key
            else -> "Unexpected error (${e.javaClass.simpleName})"
        }
    }
}
