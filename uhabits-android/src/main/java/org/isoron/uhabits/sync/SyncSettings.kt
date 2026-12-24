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

import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sync.SyncEngine
import org.isoron.uhabits.core.sync.SyncStatus
import org.isoron.uhabits.core.tasks.Task
import org.isoron.uhabits.core.tasks.TaskRunner

/** The Sync category of the settings screen. */
class SyncSettings(
    private val fragment: PreferenceFragmentCompat,
    private val prefs: Preferences,
    private val engine: SyncEngine,
    private val taskRunner: TaskRunner
) : SyncEngine.StatusListener {

    private val enabled = find<Preference>("pref_sync_enabled")
    private val url = find<EditTextPreference>("pref_sync_base_url")
    private val key = find<EditTextPreference>("pref_sync_key")
    private val test = find<Preference>("syncTestConnection")
    private val status = find<Preference>("syncStatus")
    private val fullHistory = find<Preference>("syncFullHistory")

    private var isEnqueueing = false

    fun onCreate() {
        url.setOnPreferenceChangeListener { _, value -> onUrlChanged(value as String) }
        key.setOnPreferenceChangeListener { _, value -> onKeyChanged(value as String) }
        test.setOnPreferenceClickListener {
            testConnection()
            true
        }
        status.setOnPreferenceClickListener {
            SyncStatusDialog(fragment.requireContext(), engine).show()
            true
        }
        fullHistory.setOnPreferenceClickListener {
            enqueueFullHistory()
            true
        }
    }

    fun onResume() {
        engine.addStatusListener(this)
        update()
    }

    fun onPause() {
        engine.removeStatusListener(this)
    }

    override fun onSyncStatusChanged() {
        fragment.activity?.runOnUiThread { if (fragment.isResumed) update() }
    }

    private fun update() {
        val context = fragment.requireContext()
        val current: SyncStatus = engine.status
        val isConfigured = prefs.isSyncConfigured
        url.summary = prefs.syncBaseUrl.ifBlank {
            context.getString(R.string.pref_sync_base_url_summary)
        }
        key.summary = context.getString(
            if (prefs.syncApiKey.isBlank()) R.string.sync_key_not_set else R.string.sync_key_set
        )
        test.isEnabled = isConfigured
        // Can always be turned off
        enabled.isEnabled = isConfigured || prefs.isSyncEnabled
        status.isVisible = prefs.isSyncEnabled
        status.title = current.title(context)
        status.summary = current.details(context)
        fullHistory.isEnabled = isConfigured && prefs.isSyncEnabled && !isEnqueueing
    }

    private fun onUrlChanged(value: String): Boolean {
        if (value.isBlank()) {
            save(url, "")
            return false
        }
        val parsed = SyncClient.parseUrl(value)
        when {
            parsed == null -> toast(R.string.sync_url_invalid)
            // Android blocks unencrypted connections
            !parsed.isHttps -> toast(R.string.sync_url_not_https)
            else -> save(url, parsed.toString().trimEnd('/'))
        }
        return false
    }

    private fun onKeyChanged(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || SyncClient.isValidKey(trimmed)) {
            save(key, trimmed)
        } else {
            toast(R.string.sync_key_invalid)
        }
        return false
    }

    // Saves a cleaned-up value in place of the one that was typed. The change
    // reaches the engine through SharedPreferencesStorage.
    private fun save(preference: EditTextPreference, value: String) {
        test.summary = null
        preference.text = value
    }

    private fun testConnection() {
        val context = fragment.requireContext().applicationContext
        test.isEnabled = false
        test.summary = context.getString(R.string.sync_test_running)
        taskRunner.execute(object : Task {
            private var result = ""
            override suspend fun doInBackground() {
                result = try {
                    SyncClient(prefs.syncBaseUrl, prefs.syncApiKey).checkConnection()
                    context.getString(R.string.sync_test_ok)
                } catch (e: Exception) {
                    SyncRunner.describe(e)
                }
            }

            override fun onPostExecute() {
                test.summary = result
                test.isEnabled = true
            }
        })
    }

    private fun enqueueFullHistory() {
        isEnqueueing = true
        update()
        taskRunner.execute(object : Task {
            override suspend fun doInBackground() = engine.enqueueAllHistory()

            override fun onPostExecute() {
                isEnqueueing = false
                onSyncStatusChanged()
            }
        })
    }

    private fun toast(message: Int) =
        Toast.makeText(fragment.requireContext(), message, Toast.LENGTH_LONG).show()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Preference> find(key: String): T = fragment.findPreference(key) as T
}
