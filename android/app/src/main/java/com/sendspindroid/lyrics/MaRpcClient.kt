package com.sendspindroid.lyrics

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Where Music Assistant lives and how to authenticate to it.
 *
 * Both values come from Settings and are kept in the app's default
 * SharedPreferences (see UserSettings.maBaseUrl / UserSettings.maToken): the
 * long-lived token is stored in plain text on purpose, as the feature was
 * specified, so that it can be read back and shown to the user. The token
 * grants full control of the Music Assistant instance, so this is a local
 * network feature, not something to point at an instance exposed to the
 * internet.
 */
data class MaSettings(val baseUrl: String, val token: String) {

    /** True when an address has been entered; the token may be empty on an unsecured instance. */
    val isConfigured: Boolean get() = baseUrl.isNotBlank()

    /**
     * The JSON-RPC endpoint: `{base}/api`.
     *
     * The address is normalised here rather than at every call site: a missing
     * scheme ("192.168.1.10:8095"), a trailing slash and an address that
     * already carries `/api` all end up at the same URL.
     */
    fun endpoint(): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "http://$trimmed"
        }
        return if (withScheme.endsWith("/api", ignoreCase = true)) withScheme else "$withScheme/api"
    }
}

/** A Music Assistant error response, or a transport failure worth showing inline. */
class MaRpcException(message: String) : IOException(message)

/** The JSON parser settings every call uses: extra fields must not break it. */
internal val maJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * The `result` of one Music Assistant reply.
 *
 * Two shapes reach this function. The HTTP endpoint answers with the bare
 * result -- an array for `player_queues/all`, an object for
 * `get_active_queue` -- while a JSON-RPC envelope (`{"message_id", "result",
 * "error_code"}`) is still accepted, because that is what an error path or a
 * proxy in front of the server may produce. An envelope, and only an envelope,
 * carries `error_code`, which becomes a [MaRpcException].
 */
/** Reads a string from a JSON primitive, "" when the value is not a string. */
internal fun JsonPrimitive.contentOrNullSafe(): String? =
    if (isString) content else content.takeIf { it != "null" }

internal fun unwrapRpcResult(payload: String, command: String = ""): JsonElement {
    val element = try {
        maJson.parseToJsonElement(payload)
    } catch (e: Exception) {
        throw MaRpcException(
            if (command.isBlank()) "Music Assistant sent a response that is not JSON"
            else "Music Assistant sent a response that is not JSON ($command)"
        )
    }
    val root = element as? JsonObject
    if (root == null || (!root.containsKey("result") && !root.containsKey("error_code"))) {
        return element
    }
    val errorCode = root["error_code"]
    if (errorCode != null && errorCode !is JsonNull) {
        val details = (root["details"] as? JsonPrimitive)?.contentOrNullSafe().orEmpty()
        throw MaRpcException(details.ifBlank { "Music Assistant rejected ${command.ifBlank { "the request" }}" })
    }
    return root["result"] ?: JsonNull
}

/**
 * Minimal Music Assistant client over its HTTP JSON-RPC endpoint.
 *
 * Every request is `POST {base}/api` with `Authorization: Bearer <token>` and
 *
 * ```json
 * {"message_id": "1", "command": "...", "args": {...}}
 * ```
 *
 * and every response carries the same `message_id` with either `result` or
 * `error_code` + `details`. This client only needs that much of the protocol,
 * so it does not pull in a JSON-RPC library: OkHttp and kotlinx.serialization
 * are already dependencies of the app module.
 *
 * Calls are blocking and must run off the main thread; the ViewModel does that
 * with Dispatchers.IO.
 */
class MaRpcClient(private val settings: MaSettings) {

    companion object {
        private const val TAG = "MaRpcClient"

        /** One client for the process: each one owns a connection pool and threads. */
        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        private val mediaType = "application/json; charset=utf-8".toMediaType()

        /** Message ids only have to be unique per session; a counter is enough. */
        private val idLock = Any()
        private var nextMessageId = 0L
    }

    /**
     * Sends [command] and returns its `result`.
     *
     * @throws MaRpcException on a transport failure, a non-2xx status or an
     *   `error_code` in the response. The message is user-presentable: the
     *   sheet shows it verbatim rather than a generic failure.
     */
    fun call(command: String, args: JsonObject = buildJsonObject { }): JsonElement {
        val endpoint = settings.endpoint()
        if (endpoint.isEmpty()) throw MaRpcException("Music Assistant address is not set")

        val messageId = synchronized(idLock) { (++nextMessageId).toString() }
        val body = buildJsonObject {
            put("message_id", messageId)
            put("command", command)
            put("args", args)
        }.toString()

        // OkHttp throws IllegalArgumentException on an address it cannot parse,
        // and a half-typed address in Settings must not take the app down.
        val request = try {
            Request.Builder()
                .url(endpoint)
                .post(body.toRequestBody(mediaType))
                .apply {
                    if (settings.token.isNotBlank()) {
                        header("Authorization", "Bearer ${settings.token}")
                    }
                }
                .build()
        } catch (e: IllegalArgumentException) {
            throw MaRpcException("Music Assistant address is not valid: $endpoint")
        }

        var payload = ""
        var code = -1
        var contentType = ""
        try {
            httpClient.newCall(request).execute().use { response ->
                code = response.code
                contentType = response.header("Content-Type").orEmpty()
                payload = response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw MaRpcException(e.message ?: "Cannot reach Music Assistant at $endpoint")
        }

        if (code !in 200..299) {
            // A refusal is often a plain sentence rather than JSON ("Track is
            // missing artist(s)"); showing it says what to do, where the status
            // code alone says only that something went wrong.
            val detail = payload.trim().take(160)
            throw MaRpcException(detail.ifBlank { "Music Assistant returned HTTP $code" })
        }

        val element = try {
            unwrapRpcResult(payload, command)
        } catch (e: MaRpcException) {
            // The payload of a failed parse is the only evidence of what the
            // server actually sent, so the first bytes go to the log.
            android.util.Log.w(
                TAG,
                "Unparseable body for '$command' (len=${payload.length}, " +
                    "code=$code, type=$contentType): ${payload.take(120)}"
            )
            throw e
        }
        return element
    }

    /** `result` as an array of objects, or empty when it is not one. */
    fun callArray(command: String, args: JsonObject = buildJsonObject { }): List<JsonObject> =
        (call(command, args) as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?: emptyList()

}
