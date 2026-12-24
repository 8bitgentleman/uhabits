package org.isoron.uhabits.core.sync

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.database.SyncQueueRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sync.SyncEngine.Companion.toIsoString
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncEngineTest : BaseUnitTest() {

    class FakeScheduler : SyncScheduler {
        var drainCount = 0
        var sweepCount = 0
        var cancelCount = 0
        override fun scheduleDrain() {
            drainCount++
        }
        override fun schedulePeriodicSweep() {
            sweepCount++
        }
        override fun cancelPeriodicSweep() {
            cancelCount++
        }
    }

    private lateinit var prefs: Preferences
    private lateinit var scheduler: FakeScheduler
    private lateinit var repository: SyncQueueRepository
    private lateinit var engine: SyncEngine

    @BeforeTest
    override fun setUp() {
        super.setUp()
        prefs = Preferences(MemoryStorage())
        prefs.syncBaseUrl = "https://example.com"
        prefs.syncApiKey = "key"
        prefs.isSyncEnabled = true
        scheduler = FakeScheduler()
    }

    private suspend fun createEngine() {
        repository = SyncQueueRepository(TestDatabaseHelper.createEmptyDatabase())
        engine = SyncEngine(commandRunner, habitList, prefs, repository, scheduler)
        engine.startListening()
    }

    @Test
    fun testCheckmarkEnqueuesEntryAndSchedulesDrain() = runTest {
        createEngine()
        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)

        val today = getToday()
        commandRunner.run(CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, ""))

        val rows = repository.findAll(10)
        assertEquals(1, rows.size)
        assertEquals(habit.uuid, rows[0].habitUuid)
        assertEquals(today.toIsoString(), rows[0].entryDate)
        assertEquals(SyncQueueRepository.OP_ENTRY, rows[0].opType)
        assertEquals(1, scheduler.drainCount)

        val batch = engine.buildBatch()
        assertEquals(1, batch.entries.size)
        assertEquals("completed", batch.entries[0].status)
        assertEquals(habit.name, batch.entries[0].habitName)
        assertNull(batch.entries[0].value)
        assertEquals(false, batch.entries[0].deleted)
    }

    @Test
    fun testNothingEnqueuedWhenSyncDisabled() = runTest {
        prefs.isSyncEnabled = false
        createEngine()
        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)

        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, getToday(), Entry.YES_MANUAL, "")
        )

        assertEquals(0, repository.count())
        assertEquals(0, scheduler.drainCount)
    }

    @Test
    fun testUncheckedEntryResolvesToDeleted() = runTest {
        createEngine()
        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)
        val today = getToday()

        commandRunner.run(CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, ""))
        commandRunner.run(CreateRepetitionCommand(habitList, habit, today, Entry.UNKNOWN, ""))

        // Dedup: still a single queue row, resolved against the latest value.
        assertEquals(1, repository.count())
        val batch = engine.buildBatch()
        assertEquals(1, batch.entries.size)
        assertTrue(batch.entries[0].deleted)
        assertNull(batch.entries[0].status)
    }

    @Test
    fun testSkipResolvesToDeleted() = runTest {
        createEngine()
        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)

        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, getToday(), Entry.SKIP, "")
        )

        val batch = engine.buildBatch()
        assertEquals(1, batch.entries.size)
        assertTrue(batch.entries[0].deleted)
    }

    @Test
    fun testNumericEntryResolvesValue() = runTest {
        createEngine()
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(habit)

        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, getToday(), 5200, "")
        )

        val batch = engine.buildBatch()
        assertEquals(1, batch.entries.size)
        assertEquals("completed", batch.entries[0].status)
        assertEquals(5.2, batch.entries[0].value)
    }

    @Test
    fun testCreateHabitEnqueuesDefinition() = runTest {
        createEngine()
        val model = fixtures.createEmptyHabit()
        model.frequency = Frequency(3, 7)

        commandRunner.run(CreateHabitCommand(modelFactory, habitList, model))

        val rows = repository.findAll(10)
        assertEquals(1, rows.size)
        assertEquals(SyncQueueRepository.OP_DEFINITION, rows[0].opType)

        val batch = engine.buildBatch()
        assertEquals(1, batch.definitions.size)
        assertEquals(model.name, batch.definitions.values.first().name)
        assertEquals(3, batch.definitions.values.first().targetFrequency)
        assertTrue(batch.definitions.values.first().color.startsWith("#"))
        assertEquals(7, batch.definitions.values.first().color.length)
    }

    @Test
    fun testBuildBatchPurgesRowsForMissingHabits() = runTest {
        createEngine()
        repository.enqueueEntryOp("no-such-habit", "2026-07-06", 1)

        val batch = engine.buildBatch()
        assertEquals(1, batch.entryIds.size)
        assertEquals(0, batch.entries.size)

        engine.markSynced(batch.entryIds)
        assertEquals(0, engine.pendingCount())
    }

    @Test
    fun testEnqueueAllHistory() = runTest {
        createEngine()
        val habit = fixtures.createShortHabit()
        habitList.add(habit)

        engine.enqueueAllHistory()

        // 1 definition + 10 known entries (YES and NO days both push state).
        assertEquals(11, repository.count())
        assertEquals(1, scheduler.drainCount)
    }

    @Test
    fun testMarkSyncedDrainsQueue() = runTest {
        createEngine()
        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)
        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, getToday(), Entry.YES_MANUAL, "")
        )
        assertEquals(1, engine.pendingCount())

        val batch = engine.buildBatch()
        engine.markSynced(batch.entryIds)

        assertEquals(0, engine.pendingCount())
        assertTrue(engine.buildBatch().isEmpty)
    }

    @Test
    fun testSyncSettingsToggleSchedulesAndCancels() = runTest {
        createEngine()

        prefs.isSyncEnabled = true
        assertEquals(1, scheduler.sweepCount)
        assertEquals(1, scheduler.drainCount)

        prefs.isSyncEnabled = false
        assertEquals(1, scheduler.cancelCount)
        assertEquals(1, scheduler.drainCount)
    }

    private suspend fun resolveNumerical(
        type: NumericalHabitType,
        target: Double,
        value: Int
    ): SyncEntryPayload {
        val habit = fixtures.createEmptyNumericalHabit(type)
        habit.targetValue = target
        habitList.add(habit)
        commandRunner.run(CreateRepetitionCommand(habitList, habit, getToday(), value, ""))
        return engine.buildBatch().entries.last()
    }

    @Test
    fun testNumericalSkipIsNotACompletion() = runTest {
        createEngine()
        for (type in NumericalHabitType.entries) {
            val entry = resolveNumerical(type, 2.0, Entry.SKIP)
            assertTrue(entry.deleted)
            assertNull(entry.value)
        }
    }

    @Test
    fun testAtMostHabitIsCompletedUpToItsTarget() = runTest {
        createEngine()
        val none = resolveNumerical(NumericalHabitType.AT_MOST, 5.0, 0)
        assertEquals("completed", none.status)
        assertEquals(0.0, none.value)
        assertEquals("completed", resolveNumerical(NumericalHabitType.AT_MOST, 5.0, 5000).status)
        assertTrue(resolveNumerical(NumericalHabitType.AT_MOST, 5.0, 5001).deleted)
    }

    @Test
    fun testAtLeastHabitSendsPartialProgressButNotZero() = runTest {
        createEngine()
        assertEquals(1.0, resolveNumerical(NumericalHabitType.AT_LEAST, 10.0, 1000).value)
        assertTrue(resolveNumerical(NumericalHabitType.AT_LEAST, 10.0, 0).deleted)
    }

    @Test
    fun testImportEnqueuesHistoryOnlyIfSyncIsEnabled() = runTest {
        createEngine()
        habitList.add(fixtures.createShortHabit())

        prefs.isSyncEnabled = false
        engine.onDataImported()
        assertEquals(0, repository.count())

        prefs.isSyncEnabled = true
        engine.onDataImported()
        assertEquals(11, repository.count())
    }

    @Test
    fun testServerSettingsTriggerSyncOnceComplete() = runTest {
        prefs.syncApiKey = ""
        createEngine()
        assertEquals(SyncState.NOT_CONFIGURED, engine.status.state)
        prefs.syncBaseUrl = "https://example.org"
        assertEquals(0, scheduler.drainCount)

        prefs.syncApiKey = "key"
        assertEquals(1, scheduler.drainCount)
        assertEquals(SyncState.SYNCED, engine.status.state)
    }

    @Test
    fun testStatus() = runTest {
        createEngine()
        val seen = mutableListOf<SyncState>()
        val listener = SyncEngine.StatusListener { seen.add(engine.status.state) }
        engine.addStatusListener(listener)

        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)
        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, getToday(), Entry.YES_MANUAL, "")
        )
        engine.isRunning = true
        engine.isRunning = false
        engine.markSynced(engine.buildBatch().entryIds)
        assertEquals(
            listOf(SyncState.PENDING, SyncState.SYNCING, SyncState.PENDING, SyncState.SYNCED),
            seen
        )

        prefs.lastSyncRejection = "Run: name taken"
        assertEquals(SyncState.PROBLEM, engine.status.state)
        engine.requestDrain()
        assertEquals(SyncState.SYNCED, engine.status.state)

        prefs.isSyncEnabled = false
        assertEquals(SyncState.DISABLED, engine.status.state)
        val count = seen.size
        engine.removeStatusListener(listener)
        engine.notifyStatusChanged()
        assertEquals(count, seen.size)
    }
}
