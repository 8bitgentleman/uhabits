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

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.isoron.uhabits.core.sync.SyncDefinitionPayload
import org.isoron.uhabits.core.sync.SyncEntryPayload
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The URL or the key cannot be used at all, so there is no point in retrying. */
class SyncConfigException(message: String) : Exception(message)

/** Something answered, but not the way the habits API does. */
class SyncProtocolException(message: String) : IOException(message)

/** The server answered with an error status. */
class SyncApiException(
    val code: Int,
    message: String,
    /** Whether the error came from the API itself, rather than from a proxy in front. */
    private val isFromApi: Boolean
) : IOException(message) {

    /** The same request may work later. */
    val isTransient: Boolean
        get() = code >= 500 || code == 408 || code == 425 || code == 429

    /** The API understood the request and refused this data. Sending it again is useless. */
    val isRejection: Boolean
        get() = isFromApi && (code == 400 || code == 409 || code == 422)
}

/**
 * Result of a PUT /habits/entries/sync call. Individual entries may be
 * rejected (e.g. malformed payloads) without failing the whole batch.
 */
data class SyncPushResult(
    val upserted: Int,
    val deleted: Int,
    val failed: Int,
    val firstError: String?
)

/**
 * Thin blocking HTTP client for the private habits API. Must be called from
 * a background thread. Every method returns only if the API confirmed that it
 * did what was asked: the caller forgets the data afterwards.
 */
class SyncClient(
    baseUrl: String,
    private val apiKey: String,
    private val client: OkHttpClient = defaultClient
) {
    private val root = parseUrl(baseUrl)
        ?: throw SyncConfigException("The server URL is not valid")

    init {
        // OkHttp would throw an exception that has the key in its message
        if (!isValidKey(apiKey)) {
            throw SyncConfigException("The API key has characters that cannot be sent")
        }
    }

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
        val response = execute(request("entries/sync").put(body.toRequestBody()))
        val data = response.optJSONObject("data") ?: throw unexpectedAnswer()
        val errors = data.optJSONArray("errors")
        val result = SyncPushResult(
            upserted = data.optInt("upserted"),
            deleted = data.optInt("deleted"),
            failed = data.optInt("failed"),
            firstError = if (errors != null && errors.length() > 0) describe(errors.get(0)) else null
        )
        if (result.upserted + result.deleted + result.failed != entries.size) {
            throw unexpectedAnswer()
        }
        return result
    }

    /** POST /habits/api/definitions — metadata upsert, by uuid. */
    fun pushDefinition(definition: SyncDefinitionPayload) {
        val body = JSONObject().apply {
            put("name", definition.name)
            put("uuid", definition.uuid)
            put("color", definition.color)
            put("target_frequency", definition.targetFrequency)
        }
        execute(request("api/definitions").post(body.toRequestBody()))
    }

    /** Checks the URL and the key without changing anything on the server. */
    fun checkConnection() {
        execute(request("api/definitions").get())
    }

    private fun request(path: String) = Request.Builder()
        .url(root.newBuilder().addPathSegment("habits").addPathSegments(path).build())
        .header(API_KEY_HEADER, apiKey)

    private fun execute(request: Request.Builder): JSONObject {
        client.newCall(request.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                null
            }
            if (response.isRedirect) {
                throw SyncProtocolException(
                    "The server redirects to ${response.header("Location")}. Check the server URL"
                )
            }
            if (!response.isSuccessful) {
                val message = json?.optString("message").orEmpty()
                throw SyncApiException(
                    code = response.code,
                    message = when {
                        message.isNotEmpty() -> "$message (HTTP ${response.code})"
                        response.code == 401 -> "The server did not accept the API key (HTTP 401)"
                        response.code == 404 -> "No habits API at this URL (HTTP 404)"
                        else -> "The server answered with an error (HTTP ${response.code})"
                    },
                    isFromApi = json?.optString("status") == "error"
                )
            }
            if (json?.optString("status") != "success") throw unexpectedAnswer()
            return json
        }
    }

    private fun unexpectedAnswer() =
        SyncProtocolException("This does not look like the habits API. Check the server URL")

    private fun describe(error: Any): String =
        (error as? JSONObject)?.optString("error")?.ifEmpty { null } ?: error.toString()

    companion object {
        const val API_KEY_HEADER = "X-API-Key"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun JSONObject.toRequestBody(): RequestBody =
            toString().toRequestBody(JSON)

        // Redirects are never followed. OkHttp turns a redirected PUT into a GET,
        // which sends no data but can still succeed, and passes the API key on to
        // whichever host it was redirected to.
        private val defaultClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        /** Accepts what people type: no scheme, spaces around, or the /habits page itself. */
        fun parseUrl(text: String): HttpUrl? {
            val trimmed = text.trim()
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return withScheme.trimEnd('/').removeSuffix("/habits").toHttpUrlOrNull()
        }

        fun isValidKey(key: String) = key.isNotEmpty() && key.all { it in '!'..'~' }
    }
}
