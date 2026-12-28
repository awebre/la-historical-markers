package com.austinwebre.lahistoricalmarkers.auth

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.network.AuthApiClient
import com.austinwebre.lahistoricalmarkers.storage.InMemorySecureTokenStorage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthSessionManagerTest {
    private val config = AppConfig(
        apiUrl = "http://localhost:5295",
        photosUrl = "http://localhost:10000/devstoreaccount1/marker-photos",
    )

    private fun tokenJson(
        accessToken: String,
        refreshToken: String,
        expiresInSeconds: Int = 900,
        roles: String = """["Admin"]""",
    ) = """
        {
          "accessToken": "$accessToken",
          "refreshToken": "$refreshToken",
          "expiresInSeconds": $expiresInSeconds,
          "user": {
            "id": "11111111-1111-1111-1111-111111111111",
            "userName": "local-admin",
            "displayName": "Local Dev Admin",
            "roles": $roles
          }
        }
    """.trimIndent()

    @Test
    fun restoreSessionRefreshesStoredTokenAndUpdatesState() = runTest {
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-initial")
        }
        val engine = MockEngine { request ->
            assertEquals("/api/auth/sessions/refresh", request.url.encodedPath)
            respond(
                content = tokenJson("at-1", "rt-rotated"),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        assertTrue(session.state.value.isRestoring)

        session.restoreSession()

        val snapshot = session.state.value
        assertFalse(snapshot.isRestoring)
        assertTrue(snapshot.isSignedIn)
        assertEquals("at-1", snapshot.accessToken)
        assertEquals("rt-rotated", storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
        assertTrue(snapshot.user?.isAdmin == true)
        assertTrue(snapshot.isModerator)
    }

    @Test
    fun restoreSessionClearsStorageOnUnauthorizedWithoutThrowing() = runTest {
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-expired")
        }
        val engine = MockEngine {
            respond(content = "", status = HttpStatusCode.Unauthorized)
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        session.restoreSession()

        assertFalse(session.state.value.isRestoring)
        assertFalse(session.state.value.isSignedIn)
        assertNull(session.state.value.user)
        assertNull(storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
    }

    @Test
    fun getValidAccessTokenAutoRefreshesWithin60SecondsAndSerializesConcurrentRefreshes() = runTest {
        var now = 1_000_000L
        var refreshCalls = 0
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-1")
        }
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/auth/sessions/refresh") {
                refreshCalls++
                delay(50)
                respond(
                    content = tokenJson("at-refreshed-$refreshCalls", "rt-${refreshCalls + 1}", expiresInSeconds = 900),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage, nowMs = { now })

        // Multiple concurrent callers when access token is missing should trigger ONLY ONE refresh
        val tokens = (1..5).map { async { session.getValidAccessToken() } }.awaitAll()
        assertEquals(1, refreshCalls)
        assertTrue(tokens.all { it == "at-refreshed-1" })

        // Still fresh (500s elapsed out of 900s) -> no refresh
        now += 500_000L
        assertEquals("at-refreshed-1", session.getValidAccessToken())
        assertEquals(1, refreshCalls)

        // Within 60s of expiry (850s elapsed out of 900s) -> refreshes once
        now += 350_000L
        val refreshedTokens = (1..3).map { async { session.getValidAccessToken() } }.awaitAll()
        assertEquals(2, refreshCalls)
        assertTrue(refreshedTokens.all { it == "at-refreshed-2" })
    }

    @Test
    fun devSignInAndSignOutUpdateStorageAndState() = runTest {
        var logoutCalled = false
        val storage = InMemorySecureTokenStorage()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/auth/dev-login" -> respond(
                    content = tokenJson("at-dev", "rt-dev", roles = """["Moderator"]"""),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/auth/sessions/logout" -> {
                    logoutCalled = true
                    respond(content = "", status = HttpStatusCode.OK)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        session.devSignIn(role = "Moderator")

        assertTrue(session.state.value.isSignedIn)
        assertFalse(session.state.value.isAdmin)
        assertTrue(session.state.value.isModerator)
        assertEquals("rt-dev", storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))

        session.signOut()

        assertTrue(logoutCalled)
        assertFalse(session.state.value.isSignedIn)
        assertNull(storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
    }

    @Test
    fun withValidTokenRetriesOnceOn401() = runTest {
        var passkeyAttempts = 0
        var refreshCalls = 0
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-1")
        }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/auth/sessions/refresh" -> {
                    refreshCalls++
                    respond(
                        content = tokenJson("at-$refreshCalls", "rt-${refreshCalls + 1}"),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/auth/passkeys" -> {
                    passkeyAttempts++
                    val authHeader = request.headers[HttpHeaders.Authorization]
                    if (authHeader == "Bearer at-1") {
                        respond(content = "", status = HttpStatusCode.Unauthorized)
                    } else {
                        respond(
                            content = """[{"credentialIdBase64Url":"cred-1","name":"iPhone","createdAt":"2026-01-01T00:00:00Z","isBackedUp":true,"transports":["internal"]}]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        val passkeys = session.getPasskeys()

        assertEquals(2, passkeyAttempts)
        assertEquals(2, refreshCalls)
        assertEquals(1, passkeys.size)
        assertEquals("cred-1", passkeys.first().credentialIdBase64Url)
    }

    @Test
    fun restoreSessionPreservesRefreshTokenOnTransientServerOrNetworkFailure() = runTest {
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-keep-me")
        }
        val engine = MockEngine {
            respond(content = "Service Unavailable", status = HttpStatusCode.ServiceUnavailable)
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        session.restoreSession()

        assertFalse(session.state.value.isRestoring)
        assertEquals("rt-keep-me", storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
    }

    @Test
    fun cancelledRefreshStillPersistsRotatedToken() = runTest {
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-before-cancel")
        }
        val engine = MockEngine {
            delay(50)
            respond(
                content = tokenJson("at-new", "rt-after-cancel"),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        val job = async { session.restoreSession() }
        delay(10)
        job.cancel()
        job.join()

        // NonCancellable block completes persistence so server's rotated token is never lost
        assertEquals("rt-after-cancel", storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
    }

    @Test
    fun signOutAllDevicesCallsRevokeAllAndClearsLocalSession() = runTest {
        var revokeAllCalled = false
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-1")
        }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/auth/sessions/refresh" -> respond(
                    content = tokenJson("at-1", "rt-2"),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/auth/sessions/revoke-all" -> {
                    revokeAllCalled = true
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        session.signOutAllDevices()

        assertTrue(revokeAllCalled)
        assertFalse(session.state.value.isSignedIn)
        assertNull(storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
    }

    @Test
    fun completePasskeyLoginRevokesPreviousRefreshToken() = runTest {
        var revokedTokenBody: String? = null
        val storage = InMemorySecureTokenStorage().apply {
            write(AuthSessionManager.KEY_REFRESH_TOKEN, "rt-old-session")
        }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/auth/passkeys/login/verify" -> respond(
                    content = tokenJson("at-stepup", "rt-stepup-session"),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/auth/sessions/logout" -> {
                    revokedTokenBody = (request.body as? TextContent)?.text
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val session = AuthSessionManager(AuthApiClient(config, engine), storage)
        session.completePasskeyLogin(
            challengeId = "ch-1",
            credentialJson = """{"id":"cred-1"}""",
            deviceLabel = "Test Phone",
        )

        assertEquals("rt-stepup-session", storage.read(AuthSessionManager.KEY_REFRESH_TOKEN))
        assertTrue(revokedTokenBody?.contains("rt-old-session") == true)
    }
}
