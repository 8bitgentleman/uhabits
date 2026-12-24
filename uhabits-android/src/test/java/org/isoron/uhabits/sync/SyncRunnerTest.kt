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

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.isoron.platform.io.JavaDatabaseOpener
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.database.SyncQueueRepository
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.memory.MemoryModelFactory
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sync.SyncEngine
import org.isoron.uhabits.core.sync.SyncScheduler
import org.isoron.uhabits.core.sync.SyncState
import org.isoron.uhabits.core.tasks.CoroutineTaskRunner
import org.isoron.uhabits.core.test.HabitFixtures
import org.isoron.uhabits.sync.SyncRunner.Outcome
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SyncRunnerTest {
    private val server = MockWebServer()
    private val prefs = Preferences(MemoryStorage())
    private val modelFactory = MemoryModelFactory()
    private val habitList = modelFactory.buildHabitList()
    private val fixtures = HabitFixtures(modelFactory, habitList)
    private val stored = mutableListOf<String>()
    private lateinit var engine: SyncEngine
    private lateinit var runner: SyncRunner

    /** If this returns null, the request is handled like the real API does. */
    private var intercept: (RecordedRequest) -> MockResponse? = { null }

    @Before
    fun setUp() {
        setToday(LocalDate(2015, 1, 25))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = intercept(request) ?: accept(request)
        }
        server.start()
        prefs.syncBaseUrl = server.url("/").toString()
        prefs.syncApiKey = "key"
        prefs.isSyncEnabled = true
        val dispatcher = UnconfinedTestDispatcher()
        engine = SyncEngine(
            CommandRunner(CoroutineTaskRunner(dispatcher, dispatcher)),
            habitList,
            prefs,
            SyncQueueRepository(JavaDatabaseOpener().open(":memory:")),
            object : SyncScheduler {
                override fun scheduleDrain() {}
                override fun schedulePeriodicSweep() {}
                override fun cancelPeriodicSweep() {}
            }
        )
        runner = SyncRunner(engine, prefs) { 1234 }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun accept(request: RecordedRequest): MockResponse {
        if (request.method == "POST") return MockResponse().setBody("""{"status":"success"}""")
        val entries = JSONObject(request.body.readUtf8()).getJSONArray("entries")
        for (i in 0 until entries.length()) {
            stored += entries.getJSONObject(i).run { getString("habit_uuid") + getString("date") }
        }
        return MockResponse().setBody(
            """{"status":"success","data":{"upserted":${entries.length()},"deleted":0,"failed":0}}"""
        )
    }

    private fun addHabit(name: String): Habit {
        val habit = fixtures.createShortHabit()
        habit.name = name
        habitList.add(habit)
        return habit
    }

    private fun respond(code: Int, body: String = "") =
        MockResponse().setResponseCode(code).setBody(body)

    @Test
    fun testSendsEverything() {
        repeat(15) { addHabit("Habit $it") }
        engine.enqueueAllHistory()

        assertEquals(Outcome.DONE, runner.run())

        assertEquals(150, stored.distinct().size)
        assertEquals(0, engine.pendingCount())
        assertEquals(SyncState.SYNCED, engine.status.state)
        assertEquals(1234, prefs.lastSyncTimestamp)
    }

    @Test
    fun testFailuresKeepTheDataAndSayWhy() {
        addHabit("Run")
        engine.enqueueAllHistory()
        val pending = engine.pendingCount()
        val cases = listOf(
            respond(200, "<html>Log in</html>") to Outcome.RETRY,
            respond(302).setHeader("Location", "https://example.com/login") to Outcome.RETRY,
            respond(429) to Outcome.RETRY,
            respond(500) to Outcome.RETRY,
            respond(401) to Outcome.STOPPED,
            respond(404) to Outcome.STOPPED,
            respond(400, "from a proxy") to Outcome.STOPPED
        )
        for ((response, outcome) in cases) {
            prefs.lastSyncError = ""
            intercept = { response }
            assertEquals(outcome, runner.run())
            assertEquals(pending, engine.pendingCount())
            assertEquals(SyncState.PROBLEM, engine.status.state)
            assertTrue(prefs.lastSyncError.isNotEmpty())
        }
        assertEquals(-1, prefs.lastSyncTimestamp)

        intercept = { null }
        assertEquals(Outcome.DONE, runner.run())
        assertEquals(10, stored.size)
        assertEquals(SyncState.SYNCED, engine.status.state)
    }

    @Test
    fun testRefusedHabitDoesNotBlockTheOthers() {
        addHabit("Bad")
        addHabit("Good")
        engine.enqueueAllHistory()
        intercept = {
            // Peeks, because accept() still has to read the body
            if (it.method == "POST" && "Bad" in it.body.peek().readUtf8()) {
                respond(409, """{"status":"error","message":"Name taken"}""")
            } else {
                null
            }
        }

        assertEquals(Outcome.DONE, runner.run())

        assertEquals(20, stored.size)
        assertEquals(0, engine.pendingCount())
        assertEquals("Bad: Name taken (HTTP 409)", engine.status.rejection)
        assertEquals(SyncState.PROBLEM, engine.status.state)
    }

    @Test
    fun testRefusalStaysVisibleUntilTheUserActs() {
        addHabit("Run")
        engine.enqueueAllHistory()
        intercept = {
            if (it.method == "PUT") {
                respond(
                    200,
                    """{"status":"success","data":{"upserted":0,"deleted":0,"failed":10,
                        "errors":[{"error":"habit_name is required"}]}}"""
                )
            } else {
                null
            }
        }
        runner.run()
        runner.run()
        assertEquals("10 × habit_name is required", engine.status.rejection)
        assertEquals(SyncState.PROBLEM, engine.status.state)

        engine.requestDrain()
        assertEquals(SyncState.SYNCED, engine.status.state)
    }

    @Test
    fun testUnusableSettingsAreReported() {
        addHabit("Run")
        engine.enqueueAllHistory()
        prefs.syncBaseUrl = "not a url"
        assertEquals(Outcome.STOPPED, runner.run())
        assertEquals("The server URL is not valid", prefs.lastSyncError)

        prefs.syncApiKey = ""
        assertEquals(Outcome.STOPPED, runner.run())
        assertEquals(SyncState.NOT_CONFIGURED, engine.status.state)
    }

    @Test
    fun testServerThatIsDown() {
        addHabit("Run")
        engine.enqueueAllHistory()
        server.shutdown()
        assertEquals(Outcome.RETRY, runner.run())
        assertEquals("The server cannot be reached", prefs.lastSyncError)
        assertEquals(11, engine.pendingCount())
    }

    @Test
    fun testCancellationStopsBetweenBatches() {
        repeat(15) { addHabit("Habit $it") }
        engine.enqueueAllHistory()
        var checks = 0
        assertEquals(Outcome.DONE, runner.run { checks++ > 0 })
        assertEquals(65, engine.pendingCount())
    }

    @Test
    fun testEditDuringUploadIsSentAgain() {
        val habit = addHabit("Run")
        engine.enqueueAllHistory()
        var edits = 0
        intercept = {
            if (it.method == "PUT" && edits++ == 0) {
                val date = habit.originalEntries.getKnown().first().date
                engine.onCommandFinished(
                    CreateRepetitionCommand(habitList, habit, date, Entry.NO, "")
                )
            }
            null
        }
        assertEquals(Outcome.DONE, runner.run())
        assertEquals(11, stored.size)
        assertEquals(10, stored.distinct().size)
        assertEquals(0, engine.pendingCount())
    }
}
