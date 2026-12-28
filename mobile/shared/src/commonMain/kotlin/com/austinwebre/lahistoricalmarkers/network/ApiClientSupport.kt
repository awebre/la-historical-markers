package com.austinwebre.lahistoricalmarkers.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal val sharedApiJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

internal fun createApiHttpClient(
    engine: HttpClientEngine? = null,
    json: Json = sharedApiJson,
): HttpClient = if (engine != null) {
    HttpClient(engine) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = MarkersApiClient.CONNECT_TIMEOUT_MILLIS
            requestTimeoutMillis = MarkersApiClient.REQUEST_TIMEOUT_MILLIS
            socketTimeoutMillis = MarkersApiClient.SOCKET_TIMEOUT_MILLIS
        }
    }
} else {
    HttpClient {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = MarkersApiClient.CONNECT_TIMEOUT_MILLIS
            requestTimeoutMillis = MarkersApiClient.REQUEST_TIMEOUT_MILLIS
            socketTimeoutMillis = MarkersApiClient.SOCKET_TIMEOUT_MILLIS
        }
    }
}

internal fun resolveApiBaseUrl(rawApiUrl: String): String {
    val trimmed = rawApiUrl.trimEnd('/')
    return if (trimmed.endsWith("/api", ignoreCase = true)) {
        trimmed
    } else {
        "$trimmed/api"
    }
}

internal suspend fun extractApiErrorMessage(response: HttpResponse, fallback: String): String {
    val raw = runCatching { response.bodyAsText() }.getOrNull()?.trim().orEmpty()
    if (raw.isEmpty()) return fallback

    val parsed = runCatching { sharedApiJson.parseToJsonElement(raw) }.getOrNull()
    if (parsed is JsonObject) {
        val errorsObj = parsed["errors"] as? JsonObject
        if (errorsObj != null) {
            for (value in errorsObj.values) {
                if (value is JsonArray) {
                    val firstMsg = value.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
                    if (!firstMsg.isNullOrBlank()) return firstMsg
                } else if (value is JsonPrimitive && !value.contentOrNull.isNullOrBlank()) {
                    return value.content
                }
            }
        }
        val detail = (parsed["detail"] as? JsonPrimitive)?.contentOrNull
        if (!detail.isNullOrBlank()) return detail
        val message = (parsed["message"] as? JsonPrimitive)?.contentOrNull
        if (!message.isNullOrBlank()) return message
        val title = (parsed["title"] as? JsonPrimitive)?.contentOrNull
        if (!title.isNullOrBlank()) return title
    }

    return if (raw.length <= 240 && !raw.startsWith("<")) raw else fallback
}
