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

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.gui.Color
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.commands.ChangeHabitColorCommand
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.database.SyncQueueRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.math.roundToInt

/**
 * Platform hook invoked whenever the outbox gains rows. The Android
 * implementation enqueues a WorkManager one-shot that drains the queue.
 */
interface SyncScheduler {
    fun scheduleDrain()
    fun schedulePeriodicSweep()
    fun cancelPeriodicSweep()
}

data class SyncEntryPayload(
    val habitUuid: String,
    val habitName: String,
    val date: String,
    val status: String? = null,
    val value: Double? = null,
    val deleted: Boolean = false
)

data class SyncDefinitionPayload(
    val uuid: String,
    val name: String,
    val color: String,
    val targetFrequency: Int
)

data class SyncBatch(
    val queueIds: List<Long>,
    val entries: List<SyncEntryPayload>,
    val definitions: List<SyncDefinitionPayload>
) {
    val isEmpty: Boolean
        get() = queueIds.isEmpty()
}

/**
 * Translates executed commands into outbox rows (push-only sync, app is the
 * source of truth). The outbox stores keys, not values: at drain time each row
 * is resolved against the current habit list, so re-sends and retries always
 * push the latest state and are idempotent on the server, which upserts by
 * (habit_uuid, date).
 */
@AppScope
@Inject
open class SyncEngine(
    private val commandRunner: CommandRunner,
    private val habitList: HabitList,
    private val preferences: Preferences,
    private val repository: SyncQueueRepository,
    private val scheduler: SyncScheduler
) : CommandRunner.Listener, Preferences.Listener {

    private val theme = LightTheme()

    open fun startListening() {
        commandRunner.addListener(this)
        preferences.addListener(this)
    }

    open fun stopListening() {
        commandRunner.removeListener(this)
        preferences.removeListener(this)
    }

    override fun onCommandFinished(command: Command) {
        if (!preferences.isSyncEnabled) return
        val now = getToday().unixTime
        when (command) {
            is CreateRepetitionCommand -> {
                val uuid = command.habit.uuid ?: return
                repository.enqueueEntryOp(uuid, command.date.toIsoString(), now)
            }
            is CreateHabitCommand -> {
                val uuid = command.model.uuid ?: return
                repository.enqueueDefinitionOp(uuid, now)
            }
            is EditHabitCommand -> {
                val uuid = command.modified.uuid ?: return
                repository.enqueueDefinitionOp(uuid, now)
            }
            is ChangeHabitColorCommand -> {
                for (habit in command.selected) {
                    repository.enqueueDefinitionOp(habit.uuid ?: continue, now)
                }
            }
            // Deletes and archiving do not propagate in v1: the server keeps
            // its historical rows, and archived habits simply stop updating.
            else -> return
        }
        scheduler.scheduleDrain()
    }

    override fun onSyncSettingsChanged() {
        if (preferences.isSyncEnabled) {
            scheduler.schedulePeriodicSweep()
            scheduler.scheduleDrain()
        } else {
            scheduler.cancelPeriodicSweep()
        }
    }

    /**
     * Enqueues every habit definition and every known entry. Combined with the
     * server-side upsert this makes a full backfill safe to run repeatedly.
     */
    open fun enqueueAllHistory() {
        val now = getToday().unixTime
        for (habit in habitList) {
            val uuid = habit.uuid ?: continue
            repository.enqueueDefinitionOp(uuid, now)
            for (entry in habit.originalEntries.getKnown()) {
                if (entry.value == Entry.UNKNOWN) continue
                repository.enqueueEntryOp(uuid, entry.date.toIsoString(), now)
            }
        }
        scheduler.scheduleDrain()
    }

    /**
     * Resolves up to [limit] outbox rows against the current habit list.
     * Rows whose habit no longer exists are included in [SyncBatch.queueIds]
     * (so they get purged after the drain) but produce no payload.
     */
    open fun buildBatch(limit: Int = DEFAULT_BATCH_SIZE): SyncBatch {
        val rows = repository.findAll(limit)
        val ids = mutableListOf<Long>()
        val entries = mutableListOf<SyncEntryPayload>()
        val definitions = mutableListOf<SyncDefinitionPayload>()
        for (row in rows) {
            ids.add(row.id!!)
            val habit = habitList.getByUUID(row.habitUuid) ?: continue
            when (row.opType) {
                SyncQueueRepository.OP_ENTRY ->
                    entries.add(resolveEntry(habit, row.habitUuid, row.entryDate!!))
                SyncQueueRepository.OP_DEFINITION ->
                    definitions.add(resolveDefinition(habit, row.habitUuid))
            }
        }
        return SyncBatch(ids, entries, definitions)
    }

    open fun markSynced(queueIds: List<Long>) = repository.deleteByIds(queueIds)

    /** Manually kicks off a drain, e.g. from the toolbar indicator. */
    open fun requestDrain() = scheduler.scheduleDrain()

    open fun pendingCount(): Long = repository.count()

    private fun resolveEntry(habit: Habit, uuid: String, dateString: String): SyncEntryPayload {
        val entry = habit.originalEntries.get(parseIsoDate(dateString))
        val completed =
            if (habit.isNumerical) {
                entry.value > 0
            } else {
                entry.value == Entry.YES_MANUAL || entry.value == Entry.YES_AUTO
            }
        return if (completed) {
            SyncEntryPayload(
                habitUuid = uuid,
                habitName = habit.name,
                date = dateString,
                status = STATUS_COMPLETED,
                value = if (habit.isNumerical) entry.value / 1000.0 else null
            )
        } else {
            // NO, UNKNOWN and SKIP all map to "day absent on the server":
            // the API cannot represent skips, and a delete correctly clears a
            // previously synced completion that was later changed.
            SyncEntryPayload(
                habitUuid = uuid,
                habitName = habit.name,
                date = dateString,
                deleted = true
            )
        }
    }

    private fun resolveDefinition(habit: Habit, uuid: String): SyncDefinitionPayload {
        val timesPerWeek = habit.frequency.numerator * 7.0 / habit.frequency.denominator
        return SyncDefinitionPayload(
            uuid = uuid,
            name = habit.name,
            color = theme.color(habit.color).toHexString(),
            targetFrequency = timesPerWeek.roundToInt().coerceAtLeast(1)
        )
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 100
        const val STATUS_COMPLETED = "completed"

        fun LocalDate.toIsoString(): String = toCSVString()

        fun parseIsoDate(value: String): LocalDate {
            val (y, m, d) = value.split("-").map { it.toInt() }
            return LocalDate(y, m, d)
        }

        fun Color.toHexString(): String {
            fun channel(v: Double): String =
                (v * 255).roundToInt().coerceIn(0, 255)
                    .toString(16).padStart(2, '0').uppercase()
            return "#${channel(red)}${channel(green)}${channel(blue)}"
        }
    }
}
