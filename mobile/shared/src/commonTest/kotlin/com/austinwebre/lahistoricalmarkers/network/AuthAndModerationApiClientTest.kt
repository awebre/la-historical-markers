package com.austinwebre.lahistoricalmarkers.network

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.model.EditMarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AuthAndModerationApiClientTest {
    private val configWithTrailingApi = AppConfig(
        apiUrl = "http://localhost:5295/api/",
        photosUrl = "http://localhost:10000/devstoreaccount1/marker-photos",
    )

    @Test
    fun authApiClientHandlesTrailingApiInConfigAndBearerHeaders() = runTest {
        val seenPaths = mutableListOf<String>()
        val engine = MockEngine { request ->
            seenPaths += "${request.method.value} ${request.url.encodedPath}"
            when (request.url.encodedPath) {
                "/api/auth/passkeys/register/options" -> {
                    assertEquals("Bearer tok-1", request.headers[HttpHeaders.Authorization])
                    respond(
                        content = """{"challengeId":"cid-1","optionsJson":"{\"challenge\":\"abc\"}"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/auth/invites" -> {
                    assertEquals("Bearer tok-1", request.headers[HttpHeaders.Authorization])
                    if (request.method == HttpMethod.Post) {
                        respond(
                            content = """{"id":"inv-1","email":"mod@example.com","targetRole":"Moderator","createdAt":"2026-01-01T00:00:00Z","status":"Pending"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else {
                        respond(
                            content = """[]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
                "/api/auth/passkeys/device-link-code" -> respond(
                    content = """{"code":"LINK-1234","expiresAt":"2026-01-01T00:15:00Z"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val authApi = AuthApiClient(configWithTrailingApi, engine)
        val options = authApi.requestPasskeyRegisterOptions(accessToken = "tok-1")
        assertEquals("cid-1", options.challengeId)

        val invite = authApi.createInvite("tok-1", "mod@example.com", "Moderator")
        assertEquals("inv-1", invite.id)

        val linkCode = authApi.createDeviceLinkCode("tok-1")
        assertEquals("LINK-1234", linkCode.code)

        assertTrue(seenPaths.all { !it.contains("/api/api/") })
    }

    @Test
    fun moderationApiClientRetriesOnceOn401AndCoversAllEndpoints() = runTest {
        var forcedRefreshCount = 0
        var pendingCalls = 0
        val engine = MockEngine { request ->
            val auth = request.headers[HttpHeaders.Authorization]
            when (request.url.encodedPath) {
                "/api/moderation/markers/pending" -> {
                    pendingCalls++
                    if (auth == "Bearer stale-token") {
                        respond(content = "", status = HttpStatusCode.Unauthorized)
                    } else {
                        respond(
                            content = """[{"id":42,"name":"Pending Marker","description":"Desc","latitude":30.4,"longitude":-91.1,"isApproved":false,"type":0}]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
                "/api/markers/42" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    assertEquals("Bearer fresh-token", auth)
                    respond(content = "", status = HttpStatusCode.OK)
                }
                "/api/markers/42/approval/true" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    respond(
                        content = "\"The submission was approved.\"",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/moderation/markers/42" -> {
                    assertEquals(HttpMethod.Delete, request.method)
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                "/api/moderation/reports" -> {
                    assertEquals("true", request.url.parameters["includeResolved"])
                    respond(
                        content = """[{"id":7,"markerId":42,"markerName":"Pending Marker","reportText":"Typo","createdAt":"2026-01-01T00:00:00Z"}]""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/moderation/reports/7/resolve" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respond(content = "", status = HttpStatusCode.OK)
                }
                "/api/moderation/feedback" -> {
                    assertEquals("false", request.url.parameters["includeReviewed"])
                    respond(
                        content = """[{"id":9,"email":"user@example.com","feedbackText":"Great app","createdAt":"2026-01-01T00:00:00Z","isReviewed":false}]""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/moderation/feedback/9/review" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    respond(content = "", status = HttpStatusCode.OK)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        var currentToken = "stale-token"
        val moderationApi = ModerationApiClient(
            config = configWithTrailingApi,
            getValidAccessToken = { forceRefresh ->
                if (forceRefresh) {
                    forcedRefreshCount++
                    currentToken = "fresh-token"
                }
                currentToken
            },
            engine = engine,
        )

        val pending = moderationApi.getPendingMarkers()
        assertEquals(2, pendingCalls)
        assertEquals(1, forcedRefreshCount)
        assertEquals(1, pending.size)
        assertEquals(42, pending.first().id)

        moderationApi.editMarkerAsModerator(
            markerId = 42,
            request = EditMarkerDto(
                name = "Edited",
                description = "Updated",
                latitude = 30.4,
                longitude = -91.1,
                isApproved = true,
                type = MarkerType.OFFICIAL,
            ),
        )
        assertEquals(
            "The submission was approved.",
            moderationApi.approveOrRejectMarkerAsModerator(42, true),
        )
        moderationApi.deleteMarker(42)

        val reports = moderationApi.getReports(includeResolved = true)
        assertEquals(1, reports.size)
        moderationApi.resolveReport(7)

        val feedback = moderationApi.getFeedback(includeReviewed = false)
        assertEquals(1, feedback.size)
        moderationApi.markFeedbackReviewed(9)
    }
}
