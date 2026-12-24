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

import org.isoron.platform.Synchronized
import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.begin
import org.isoron.platform.io.commit
import org.isoron.platform.io.query
import org.isoron.platform.io.queryInt
import org.isoron.platform.io.queryLong
import org.isoron.platform.io.run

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
 *
 * The outbox is stored in its own database file rather than in the main one, so
 * that the schema and version of the main database always match upstream, and
 * backups remain interchangeable with the official app.
 *
 * Commands enqueue from the main thread while the worker reads from its own, and
 * both share the prepared statements below, so every public method is synchronized.
 */
class SyncQueueRepository(private val db: Database) {

    companion object {
        const val OP_ENTRY = 1
        const val OP_DEFINITION = 2
    }

    init {
        db.run(
            """CREATE TABLE IF NOT EXISTS SyncQueue(
               id INTEGER PRIMARY KEY AUTOINCREMENT,
               habit_uuid TEXT NOT NULL,
               entry_date TEXT,
               op_type INTEGER NOT NULL,
               created_at INTEGER NOT NULL)"""
        )
        db.run(
            "CREATE INDEX IF NOT EXISTS idx_sync_queue_uuid ON SyncQueue(habit_uuid, entry_date)"
        )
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

    @Synchronized
    fun enqueueEntryOp(habitUuid: String, entryDate: String, createdAt: Long): Long {
        deleteEntryDupStmt.reset()
        deleteEntryDupStmt.bindText(1, habitUuid)
        deleteEntryDupStmt.bindText(2, entryDate)
        deleteEntryDupStmt.step()
        return insert(habitUuid, entryDate, OP_ENTRY, createdAt)
    }

    @Synchronized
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

    @Synchronized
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

    @Synchronized
    fun count(): Long {
        countStmt.reset()
        countStmt.step()
        val result = countStmt.getLong(0)
        countStmt.reset()
        return result
    }

    @Synchronized
    fun deleteByIds(ids: List<Long>) = transaction {
        for (id in ids) {
            deleteByIdStmt.reset()
            deleteByIdStmt.bindLong(1, id)
            deleteByIdStmt.step()
        }
    }

    /** Enqueues the definition of a habit and many of its entries at once. */
    @Synchronized
    fun enqueueHabit(habitUuid: String, entryDates: List<String>, createdAt: Long) = transaction {
        enqueueDefinitionOp(habitUuid, createdAt)
        for (date in entryDates) enqueueEntryOp(habitUuid, date, createdAt)
    }

    // Without a transaction, each statement waits for the disk on its own.
    private inline fun transaction(block: () -> Unit) {
        db.begin()
        try {
            block()
        } catch (e: Throwable) {
            db.run("ROLLBACK")
            throw e
        }
        db.commit()
    }

    /**
     * Moves pending operations out of the main database, where old builds of the
     * fork used to store them. Safe to repeat if interrupted, since enqueueing is
     * idempotent and the old table is only dropped after its rows are committed.
     */
    @Synchronized
    fun importLegacyQueue(mainDb: Database) {
        val count = mainDb.queryInt(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'SyncQueue'"
        )
        if (count == 0) return
        db.begin()
        mainDb.query(
            "SELECT habit_uuid, entry_date, op_type, created_at FROM SyncQueue ORDER BY id"
        ) { stmt ->
            val habitUuid = stmt.getText(0)
            val entryDate = stmt.getTextOrNull(1)
            val createdAt = stmt.getLong(3)
            when (stmt.getInt(2)) {
                OP_ENTRY -> if (entryDate != null) enqueueEntryOp(habitUuid, entryDate, createdAt)
                OP_DEFINITION -> enqueueDefinitionOp(habitUuid, createdAt)
            }
        }
        db.commit()
        mainDb.run("DROP TABLE SyncQueue")
    }
}
