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

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.isoron.uhabits.core.sync.SyncDefinitionPayload
import org.isoron.uhabits.core.sync.SyncEntryPayload
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Thrown when the server answers with a non-2xx status. */
class SyncApiException(val code: Int, message: String) : IOException(message) {
    val isServerError: Boolean
        get() = code >= 500
}

/**
 * Result of a batch entry push. The server upserts what it can and reports
 * per-entry failures instead of failing the whole request.
 */
data class SyncPushResult(
    val upserted: Int,
    val deleted: Int,
    val failed: Int,
    val firstError: String?
)

/**
 * Thin blocking HTTP client for the private habits API. Paths are rooted at
 * the server base URL (e.g. `https://example.com`); the habits blueprint
 * lives under `/habits`.
 */
class SyncClient(
    baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = defaultClient()
) {
    private val root = baseUrl.trimEnd('/')

    /** PUT /habits/entries/sync — idempotent batch upsert by (uuid, date). */
    fun pushEntries(entries: List<SyncEntryPayload>): SyncPushResult {
        if (entries.isEmpty()) return SyncPushResult(0, 0, 0, null)
        val body = JSONObject().put(
            "entries",
            JSONArray().apply {
                for (e in entries) {
                    put(
                        JSONObject().apply {
                            put("habit_uuid", e.habitUuid)
                            put("habit_name", e.habitName)
                            put("date", e.date)
                            e.status?.let { put("status", it) }
                            e.value?.let { put("value", it) }
                            if (e.deleted) put("deleted", true)
                        }
                    )
                }
            }
        )
        val responseBody = execute(
            Request.Builder()
                .url("$root/habits/entries/sync")
                .put(body.toRequestBody())
                .header(API_KEY_HEADER, apiKey)
                .build()
        )
        return parsePushResult(responseBody)
    }

    /** POST /habits/api/definitions — name-keyed metadata upsert. */
    fun pushDefinition(definition: SyncDefinitionPayload) {
        val body = JSONObject().apply {
            put("name", definition.name)
            put("uuid", definition.uuid)
            put("color", definition.color)
            put("target_frequency", definition.targetFrequency)
        }
        execute(
            Request.Builder()
                .url("$root/habits/api/definitions")
                .post(body.toRequestBody())
                .header(API_KEY_HEADER, apiKey)
                .build()
        )
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SyncApiException(response.code, "HTTP ${response.code}: ${body.take(200)}")
            }
            return body
        }
    }

    private fun parsePushResult(body: String): SyncPushResult {
        return try {
            val data = JSONObject(body).optJSONObject("data") ?: JSONObject()
            val errors = data.optJSONArray("errors")
            SyncPushResult(
                upserted = data.optInt("upserted"),
                deleted = data.optInt("deleted"),
                failed = data.optInt("failed"),
                firstError = if (errors != null && errors.length() > 0) {
                    errors.get(0).toString()
                } else {
                    null
                }
            )
        } catch (e: Exception) {
            SyncPushResult(0, 0, 0, null)
        }
    }

    companion object {
        const val API_KEY_HEADER = "X-API-Key"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun JSONObject.toRequestBody(): RequestBody =
            toString().toRequestBody(JSON)

        private fun defaultClient() = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
