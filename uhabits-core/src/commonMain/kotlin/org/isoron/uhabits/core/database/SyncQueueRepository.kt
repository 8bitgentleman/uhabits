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
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.queryLong

data class SyncQueueData(
    var id: Long? = null,
    var habitUuid: String = "",
    var entryDate: String? = null,
    var opType: Int = 0,
    var createdAt: Long = 0
)

/**
 * Outbox for the background sync feature. Each row is a pending operation:
 * either "push the current state of entry (habit_uuid, entry_date)" or "push
 * the current definition of habit_uuid". Rows store only keys, never values;
 * the current value is resolved against the habit list at drain time, so
 * enqueueing is naturally idempotent and later edits win.
 */
class SyncQueueRepository(private val db: Database) {

    companion object {
        const val OP_ENTRY = 1
        const val OP_DEFINITION = 2
    }

    private val deleteEntryDupStmt by lazy {
        db.prepareStatement(
            "DELETE FROM SyncQueue WHERE habit_uuid = ? AND entry_date = ? AND op_type = $OP_ENTRY"
        )
    }

    private val deleteDefinitionDupStmt by lazy {
        db.prepareStatement(
            "DELETE FROM SyncQueue WHERE habit_uuid = ? AND op_type = $OP_DEFINITION"
        )
    }

    private val insertStmt by lazy {
        db.prepareStatement(
            "INSERT INTO SyncQueue(habit_uuid, entry_date, op_type, created_at) VALUES (?, ?, ?, ?)"
        )
    }

    private val findAllStmt by lazy {
        db.prepareStatement(
            "SELECT id, habit_uuid, entry_date, op_type, created_at FROM SyncQueue ORDER BY id LIMIT ?"
        )
    }

    private val countStmt by lazy {
        db.prepareStatement("SELECT COUNT(*) FROM SyncQueue")
    }

    private val deleteByIdStmt by lazy {
        db.prepareStatement("DELETE FROM SyncQueue WHERE id = ?")
    }

    fun enqueueEntryOp(habitUuid: String, entryDate: String, createdAt: Long): Long {
        deleteEntryDupStmt.reset()
        deleteEntryDupStmt.bindText(1, habitUuid)
        deleteEntryDupStmt.bindText(2, entryDate)
        deleteEntryDupStmt.step()
        return insert(habitUuid, entryDate, OP_ENTRY, createdAt)
    }

    fun enqueueDefinitionOp(habitUuid: String, createdAt: Long): Long {
        deleteDefinitionDupStmt.reset()
        deleteDefinitionDupStmt.bindText(1, habitUuid)
        deleteDefinitionDupStmt.step()
        return insert(habitUuid, null, OP_DEFINITION, createdAt)
    }

    private fun insert(habitUuid: String, entryDate: String?, opType: Int, createdAt: Long): Long {
        insertStmt.reset()
        insertStmt.bindText(1, habitUuid)
        if (entryDate == null) insertStmt.bindNull(2) else insertStmt.bindText(2, entryDate)
        insertStmt.bindInt(3, opType)
        insertStmt.bindLong(4, createdAt)
        insertStmt.step()
        return db.queryLong("SELECT last_insert_rowid()")
    }

    fun findAll(limit: Int): List<SyncQueueData> {
        findAllStmt.reset()
        findAllStmt.bindInt(1, limit)
        val results = mutableListOf<SyncQueueData>()
        while (findAllStmt.step() == StepResult.ROW) {
            results.add(
                SyncQueueData(
                    id = findAllStmt.getLong(0),
                    habitUuid = findAllStmt.getText(1),
                    entryDate = findAllStmt.getTextOrNull(2),
                    opType = findAllStmt.getInt(3),
                    createdAt = findAllStmt.getLong(4)
                )
            )
        }
        return results
    }

    fun count(): Long {
        countStmt.reset()
        countStmt.step()
        val result = countStmt.getLong(0)
        countStmt.reset()
        return result
    }

    fun deleteByIds(ids: List<Long>) {
        for (id in ids) {
            deleteByIdStmt.reset()
            deleteByIdStmt.bindLong(1, id)
            deleteByIdStmt.step()
        }
    }
}
