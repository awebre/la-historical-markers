package com.austinwebre.lahistoricalmarkers.network

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.model.EditMarkerOutcome
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.SubmitMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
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
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MarkersApiClientTest {
    private val config = AppConfig(
        apiUrl = "http://localhost:5295",
        photosUrl = "http://localhost:10000/devstoreaccount1/marker-photos",
    )

    @Test
    fun getMarkersByRegionEncodesJsonQueryParamsAndParsesDtos() = runTest {
        var capturedUrl = ""
        val engine = MockEngine { request ->
            capturedUrl = request.url.toString()
            assertEquals(HttpMethod.Get, request.method)
            respond(
                content = """
                    [
                      {
                        "id": 1,
                        "name": "Old State Capitol",
                        "description": "Gothic Revival castle",
                        "latitude": 30.4474,
                        "longitude": -91.189,
                        "imageFileName": "1111.png",
                        "isApproved": true,
                        "createdTimestamp": "2024-01-15T12:00:00+00:00",
                        "distance": 911.23,
                        "type": 0,
                        "photos": [{"fileGuid": "1111", "markerId": 1, "fileName": "1111.png"}]
                      }
                    ]
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val api = MarkersApiClient(config, engine)
        val markers = api.getMarkersByRegion(
            region = RegionDto(30.45, -91.18, 5.0, 5.0),
            userLocation = UserLocationDto(30.45, -91.18),
            typeFilters = listOf(MarkerType.OFFICIAL, MarkerType.OTHER),
        )

        assertTrue(capturedUrl.contains("/api/markers?"))
        assertTrue(capturedUrl.contains("region="))
        assertTrue(capturedUrl.contains("userLocation="))
        assertTrue(capturedUrl.contains("typeFilters="))
        assertEquals(1, markers.size)
        assertEquals(MarkerType.OFFICIAL, markers.first().type)
        assertEquals("1111.png", markers.first().photos.first().fileName)
    }

    @Test
    fun submitMarkerHandlesStringTypeInPendingSubmissionResponse() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/markers", request.url.encodedPath)
            respond(
                content = """
                    {
                      "id": 99,
                      "name": "New Sign",
                      "description": "History here",
                      "latitude": 30.1,
                      "longitude": -91.2,
                      "imageFileName": null,
                      "type": "Other",
                      "deepLinkBaseUrl": "lahm:///admin/marker/"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val api = MarkersApiClient(config, engine)
        val pending = api.submitMarker(
            SubmitMarkerRequestDto(
                name = "New Sign",
                description = "History here",
                latitude = 30.1,
                longitude = -91.2,
                type = MarkerType.OTHER,
                imageGuids = emptyList(),
                deepLinkBaseUrl = config.deepLinkBaseUrl,
            ),
        )

        assertEquals(99, pending.id)
        assertEquals(MarkerType.OTHER, pending.toMarkerDto().type)
    }

    @Test
    fun editMarkerMaps200And401Outcomes() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Put, request.method)
            val otp = request.url.parameters["otp"]
            val status = if (otp == "valid-otp") HttpStatusCode.OK else HttpStatusCode.Unauthorized
            respond(content = "", status = status)
        }

        val api = MarkersApiClient(config, engine)
        val body = EditMarkerRequestDto(
            name = "Updated",
            description = "Desc",
            latitude = 30.45,
            longitude = -91.18,
            isApproved = true,
            type = MarkerType.OFFICIAL,
        )

        assertIs<EditMarkerOutcome.Success>(api.editMarker(5, "valid-otp", body))
        assertIs<EditMarkerOutcome.Unauthorized>(api.editMarker(5, "bad-otp", body))
    }

    @Test
    fun getRequestsAutomaticallyRetryOnceOnTransient5xx() = runTest {
        var attempts = 0
        val engine = MockEngine { _ ->
            attempts++
            if (attempts == 1) {
                respond(content = "Cold start error", status = HttpStatusCode.ServiceUnavailable)
            } else {
                respond(
                    content = "[]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        }

        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val result = api.getMarkersByRegion(
            region = RegionDto(30.45, -91.18, 5.0, 5.0),
            userLocation = null,
            typeFilters = emptyList(),
        )

        assertEquals(2, attempts)
        assertTrue(result.isEmpty())
    }

    @Test
    fun getRequestsDoNotRetryOn4xxClientErrors() = runTest {
        var attempts = 0
        val engine = MockEngine { _ ->
            attempts++
            respond(content = "Not found", status = HttpStatusCode.NotFound)
        }

        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val thrown = runCatching { api.getMarkerById(9999) }.exceptionOrNull()

        assertEquals(1, attempts)
        assertIs<ApiException>(thrown)
        assertEquals(404, thrown.statusCode)
    }
}
