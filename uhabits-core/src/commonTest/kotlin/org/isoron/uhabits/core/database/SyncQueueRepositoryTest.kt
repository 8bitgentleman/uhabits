package org.isoron.uhabits.core.database

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncQueueRepositoryTest {
    @Test
    fun testEnqueueEntryOpAndFindAll() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val repo = SyncQueueRepository(db)

        assertEquals(0, repo.count())

        val id = repo.enqueueEntryOp("uuid-1", "2026-07-06", 100)
        val all = repo.findAll(10)
        assertEquals(1, all.size)
        assertEquals(id, all[0].id)
        assertEquals("uuid-1", all[0].habitUuid)
        assertEquals("2026-07-06", all[0].entryDate)
        assertEquals(SyncQueueRepository.OP_ENTRY, all[0].opType)
        assertEquals(100, all[0].createdAt)

        db.close()
    }

    @Test
    fun testEnqueueEntryOpDeduplicates() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val repo = SyncQueueRepository(db)

        repo.enqueueEntryOp("uuid-1", "2026-07-06", 100)
        repo.enqueueEntryOp("uuid-1", "2026-07-06", 200)
        repo.enqueueEntryOp("uuid-1", "2026-07-07", 300)
        repo.enqueueEntryOp("uuid-2", "2026-07-06", 400)

        val all = repo.findAll(10)
        assertEquals(3, all.size)
        // The re-enqueued (uuid-1, 2026-07-06) row replaced the original.
        assertEquals(200, all[0].createdAt)

        db.close()
    }

    @Test
    fun testEnqueueDefinitionOpDeduplicates() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val repo = SyncQueueRepository(db)

        repo.enqueueDefinitionOp("uuid-1", 100)
        repo.enqueueDefinitionOp("uuid-1", 200)
        repo.enqueueDefinitionOp("uuid-2", 300)
        // A definition op must not clobber an entry op for the same habit.
        repo.enqueueEntryOp("uuid-1", "2026-07-06", 400)
        repo.enqueueDefinitionOp("uuid-1", 500)

        val all = repo.findAll(10)
        assertEquals(3, all.size)
        val definitions = all.filter { it.opType == SyncQueueRepository.OP_DEFINITION }
        assertEquals(2, definitions.size)
        assertNull(definitions[0].entryDate)
        assertEquals(1, all.count { it.opType == SyncQueueRepository.OP_ENTRY })

        db.close()
    }

    @Test
    fun testFindAllRespectsLimitAndOrder() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val repo = SyncQueueRepository(db)

        for (day in 1..5) repo.enqueueEntryOp("uuid-1", "2026-07-0$day", day.toLong())

        val page = repo.findAll(3)
        assertEquals(3, page.size)
        assertEquals("2026-07-01", page[0].entryDate)
        assertEquals("2026-07-03", page[2].entryDate)
        assertEquals(5, repo.count())

        db.close()
    }

    @Test
    fun testDeleteByIds() = runTest {
        val db = TestDatabaseHelper.createEmptyDatabase()
        val repo = SyncQueueRepository(db)

        val id1 = repo.enqueueEntryOp("uuid-1", "2026-07-01", 1)
        val id2 = repo.enqueueEntryOp("uuid-1", "2026-07-02", 2)
        val id3 = repo.enqueueDefinitionOp("uuid-1", 3)

        repo.deleteByIds(listOf(id1, id3))

        val remaining = repo.findAll(10)
        assertEquals(1, remaining.size)
        assertEquals(id2, remaining[0].id)

        db.close()
    }
}
