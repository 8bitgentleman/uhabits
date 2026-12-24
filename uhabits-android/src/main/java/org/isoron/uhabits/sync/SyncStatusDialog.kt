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
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sync.SyncEngine
import org.isoron.uhabits.core.sync.SyncState

/** Shows what background sync is doing, and keeps up with it while open. */
class SyncStatusDialog(
    context: Context,
    private val engine: SyncEngine
) : AlertDialog(context), SyncEngine.StatusListener {

    init {
        // AlertDialog only creates the views that it has content for
        setTitle(R.string.sync_status)
        setMessage("")
        setButton(BUTTON_POSITIVE, context.getString(R.string.sync_now)) { _, _ -> }
        setButton(BUTTON_NEGATIVE, context.getString(R.string.sync_close)) { _, _ -> }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set here rather than above so that the dialog stays open
        getButton(BUTTON_POSITIVE).setOnClickListener { engine.requestDrain() }
    }

    override fun onStart() {
        super.onStart()
        engine.addStatusListener(this)
        update()
    }

    override fun onStop() {
        engine.removeStatusListener(this)
        super.onStop()
    }

    override fun onSyncStatusChanged() {
        window?.decorView?.post { if (isShowing) update() }
    }

    private fun update() {
        val status = engine.status
        setTitle(status.title(context))
        setMessage(status.details(context))
        val button: Button? = getButton(BUTTON_POSITIVE)
        button?.isEnabled = when (status.state) {
            SyncState.DISABLED, SyncState.NOT_CONFIGURED, SyncState.SYNCING -> false
            else -> true
        }
    }
}
