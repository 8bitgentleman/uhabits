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

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.isoron.uhabits.core.sync.SyncDefinitionPayload
import org.isoron.uhabits.core.sync.SyncEntryPayload
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SyncClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: SyncClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        // trimEnd('/') in the client must tolerate MockWebServer's trailing slash
        client = SyncClient(server.url("/").toString(), "test-key")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun testPushEntriesSendsExpectedRequest() {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"success","data":{"upserted":2,"deleted":1,"failed":0,"errors":[]}}"""
            )
        )

        val result = client.pushEntries(
            listOf(
                SyncEntryPayload("uuid-1", "Run", "2026-07-06", "completed", 5.2),
                SyncEntryPayload("uuid-2", "Meditate", "2026-07-06", "completed"),
                SyncEntryPayload("uuid-3", "Read", "2026-07-05", deleted = true)
            )
        )

        assertEquals(2, result.upserted)
        assertEquals(1, result.deleted)
        assertEquals(0, result.failed)
        assertNull(result.firstError)

        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/habits/entries/sync", request.path)
        assertEquals("test-key", request.getHeader(SyncClient.API_KEY_HEADER))

        val entries = JSONObject(request.body.readUtf8()).getJSONArray("entries")
        assertEquals(3, entries.length())
        val numeric = entries.getJSONObject(0)
        assertEquals("uuid-1", numeric.getString("habit_uuid"))
        assertEquals("Run", numeric.getString("habit_name"))
        assertEquals("2026-07-06", numeric.getString("date"))
        assertEquals("completed", numeric.getString("status"))
        assertEquals(5.2, numeric.getDouble("value"), 0.001)
        assertFalse(numeric.has("deleted"))
        val boolean = entries.getJSONObject(1)
        assertFalse(boolean.has("value"))
        val deletion = entries.getJSONObject(2)
        assertTrue(deletion.getBoolean("deleted"))
        assertFalse(deletion.has("status"))
    }

    @Test
    fun testPushEntriesReportsFirstError() {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"success","data":{"upserted":0,"deleted":0,"failed":1,"errors":["bad date"]}}"""
            )
        )

        val result = client.pushEntries(
            listOf(SyncEntryPayload("uuid-1", "Run", "not-a-date", "completed"))
        )

        assertEquals(1, result.failed)
        assertEquals("bad date", result.firstError)
    }

    @Test
    fun testPushEntriesSkipsRequestWhenEmpty() {
        val result = client.pushEntries(emptyList())
        assertEquals(0, result.upserted)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun testPushDefinitionSendsExpectedRequest() {
        server.enqueue(MockResponse().setBody("""{"status":"success"}"""))

        client.pushDefinition(SyncDefinitionPayload("uuid-1", "Run", "#FF5722", 3))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/habits/api/definitions", request.path)
        assertEquals("test-key", request.getHeader(SyncClient.API_KEY_HEADER))

        val body = JSONObject(request.body.readUtf8())
        assertEquals("Run", body.getString("name"))
        assertEquals("uuid-1", body.getString("uuid"))
        assertEquals("#FF5722", body.getString("color"))
        assertEquals(3, body.getInt("target_frequency"))
    }

    @Test
    fun testServerErrorThrowsRetryableException() {
        server.enqueue(MockResponse().setResponseCode(503).setBody("down"))
        try {
            client.pushEntries(listOf(SyncEntryPayload("u", "n", "2026-07-06", "completed")))
            fail("expected SyncApiException")
        } catch (e: SyncApiException) {
            assertEquals(503, e.code)
            assertTrue(e.isServerError)
        }
    }

    @Test
    fun testClientErrorThrowsNonRetryableException() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("bad key"))
        try {
            client.pushDefinition(SyncDefinitionPayload("u", "n", "#000000", 1))
            fail("expected SyncApiException")
        } catch (e: SyncApiException) {
            assertEquals(401, e.code)
            assertFalse(e.isServerError)
        }
    }
}
