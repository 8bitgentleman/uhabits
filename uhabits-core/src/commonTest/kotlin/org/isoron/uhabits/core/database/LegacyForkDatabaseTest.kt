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

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.queryInt
import org.isoron.platform.io.setVersion
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The fixture 026-fork.db was written by the first schema of this fork: version 26,
 * no category column, and a SyncQueue table with three pending operations.
 */
class LegacyForkDatabaseTest : BaseUnitTest() {

    private suspend fun openLegacyDatabase() = openDatabaseResource("databases/026-fork.db")

    private suspend fun openEmptyDatabase(): Database = databaseOpener().open(":memory:")

    private suspend fun Database.migrate(targetVersion: Int = DATABASE_VERSION) =
        migrateTo(targetVersion) { v ->
            if (v <= DATABASE_VERSION) TestDatabaseHelper.loadMigrationSQL(v) else FUTURE_MIGRATION
        }

    private fun Database.hasSyncQueue(): Boolean =
        queryInt("SELECT COUNT(*) FROM sqlite_master WHERE name = 'SyncQueue'") > 0

    @Test
    fun testLegacyDatabaseIsUpgraded() = runTest {
        val db = openLegacyDatabase()
        assertEquals(26, db.getVersion())
        assertTrue(LegacyForkDatabase.rewindIfNeeded(db))
        db.migrate()

        assertEquals(DATABASE_VERSION, db.getVersion())
        val habits = HabitRepository(db).findAll()
        assertEquals(9, habits.size)
        assertTrue(habits.all { it.category == "" })
        assertEquals(164, db.queryInt("SELECT COUNT(*) FROM Repetitions"))

        assertFalse(LegacyForkDatabase.rewindIfNeeded(db))
        db.close()
    }

    @Test
    fun testLegacyDatabaseIsUpgradedPastVersion26() = runTest {
        val db = openLegacyDatabase()
        assertTrue(LegacyForkDatabase.rewindIfNeeded(db))
        db.migrate(DATABASE_VERSION + 1)
        assertEquals(DATABASE_VERSION + 1, db.getVersion())
        assertEquals(9, HabitRepository(db).findAll().size)
        assertEquals(9, db.queryInt("SELECT COUNT(*) FROM Habits WHERE future = 1"))
        db.close()
    }

    @Test
    fun testOtherDatabasesAreNotRewound() = runTest {
        val db = openEmptyDatabase()
        assertFalse(LegacyForkDatabase.rewindIfNeeded(db))
        db.setVersion(8)
        for (version in 9..DATABASE_VERSION) {
            db.migrate(version)
            assertFalse(LegacyForkDatabase.rewindIfNeeded(db))
            assertEquals(version, db.getVersion())
        }
        db.close()
    }

    @Test
    fun testMainDatabaseHasNoForkTables() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        assertFalse(db.hasSyncQueue())
        db.close()
    }

    @Test
    fun testPendingOperationsAreMovedToSyncDatabase() = runTest {
        val db = openLegacyDatabase()
        LegacyForkDatabase.rewindIfNeeded(db)
        db.migrate()
        val expected = SyncQueueRepository(db).findAll(10)
        assertEquals(3, expected.size)

        val syncDb = openEmptyDatabase()
        val repository = SyncQueueRepository(syncDb)
        repository.importLegacyQueue(db)
        assertEquals(expected, repository.findAll(10))
        assertFalse(db.hasSyncQueue())

        repository.importLegacyQueue(db)
        assertEquals(3, repository.count())
        syncDb.close()
        db.close()
    }

    @Test
    fun testInterruptedMoveIsRepeatable() = runTest {
        val db = openLegacyDatabase()
        val syncDb = openEmptyDatabase()
        val repository = SyncQueueRepository(syncDb)
        for (op in SyncQueueRepository(db).findAll(10)) {
            if (op.opType == SyncQueueRepository.OP_ENTRY) {
                repository.enqueueEntryOp(op.habitUuid, op.entryDate!!, op.createdAt)
            } else {
                repository.enqueueDefinitionOp(op.habitUuid, op.createdAt)
            }
        }
        repository.importLegacyQueue(db)
        assertEquals(3, repository.count())
        syncDb.close()
        db.close()
    }

    @Test
    fun testSyncDatabaseCanBeReopened() = runTest {
        val syncDb = openEmptyDatabase()
        SyncQueueRepository(syncDb).enqueueDefinitionOp("uuid-1", 1)
        assertEquals(1, SyncQueueRepository(syncDb).count())
        syncDb.close()
    }

    companion object {
        private const val FUTURE_MIGRATION =
            "alter table Habits add column future integer not null default 1"
    }
}
