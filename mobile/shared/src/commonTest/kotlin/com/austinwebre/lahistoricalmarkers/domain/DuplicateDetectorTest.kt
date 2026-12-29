package com.austinwebre.lahistoricalmarkers.domain

import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DuplicateDetectorTest {
    private fun marker(
        id: Int,
        name: String,
        description: String,
        lat: Double,
        lng: Double,
    ) = MarkerDto(
        id = id,
        name = name,
        description = description,
        latitude = lat,
        longitude = lng,
        isApproved = true,
        type = MarkerType.OFFICIAL,
    )

    @Test
    fun distanceMetersComputesAccurateHaversineDistance() {
        // ~111 meters north (0.001 degree latitude)
        val meters = DuplicateDetector.distanceMeters(30.4515, -91.1871, 30.4525, -91.1871)
        assertTrue(meters in 105.0..118.0, "Expected ~111m, got $meters")
        assertEquals(0.0, DuplicateDetector.distanceMeters(30.0, -91.0, 30.0, -91.0))
    }

    @Test
    fun findsHighConfidenceDuplicateWhenNearbyAndSimilarOrOcrMatches() {
        val existing = marker(
            id = 10,
            name = "Skirmish of Boutte Station",
            description = "Union train with sixty men ambushed by Confederate force of Louisiana militia on September 4, 1862.",
            lat = 29.9001,
            lng = -90.3881,
        )
        val unrelatedFar = marker(
            id = 20,
            name = "Old State Capitol",
            description = "Gothic revival castle overlooking the Mississippi River in Baton Rouge.",
            lat = 30.4472,
            lng = -91.1890,
        )

        // Submitter wrote garbage description, but photo OCR captured the real sign inscription
        val candidates = DuplicateDetector.findCandidatesForMarker(
            targetId = 99,
            targetName = "Train Ambush",
            targetDescription = "cool old sign by tracks",
            targetLatitude = 29.9003, // ~22m away
            targetLongitude = -90.3881,
            approvedMarkers = listOf(existing, unrelatedFar),
            ocrText = "SKIRMISH OF BOUTTE STATION Union train with sixty men ambushed by Confederate force September 4 1862",
        )

        assertEquals(1, candidates.size)
        assertEquals(10, candidates.first().marker.id)
        assertEquals(DuplicateConfidence.HIGH, candidates.first().confidence)
        assertTrue(candidates.first().reason.contains("Photo text matches plaque"))
    }

    @Test
    fun flagsSameSpotDifferentNameAsCandidateAndExcludesSelf() {
        val self = marker(10, "Bernard Building", "Built in 1902", 30.2241, -92.0198)
        val sameBlock = marker(11, "Downtown Courthouse", "Constructed in 1928", 30.2243, -92.0198)

        val candidates = DuplicateDetector.findCandidatesForMarker(
            targetId = 10,
            targetName = self.name,
            targetDescription = self.description,
            targetLatitude = self.latitude,
            targetLongitude = self.longitude,
            approvedMarkers = listOf(self, sameBlock),
        )

        assertEquals(1, candidates.size)
        assertEquals(11, candidates.first().marker.id)
    }

    @Test
    fun findDuplicatePairsRanksCloseAndExactMatchesFirst() {
        val m1 = marker(1, "Battle of Baton Rouge", "Fought August 5, 1862 between Union and Confederate forces.", 30.4515, -91.1871)
        val m2 = marker(2, "Battle of Baton Rouge", "Fought August 5, 1862 by Union and Confederate troops.", 30.4517, -91.1871)
        val m3 = marker(3, "Shreveport Municipal Auditorium", "Art Deco performance venue where Elvis Presley played Louisiana Hayride.", 32.5135, -93.7540)

        val pairs = DuplicateDetector.findDuplicatePairs(listOf(m1, m2, m3))

        assertEquals(1, pairs.size)
        assertEquals(1, pairs.first().first.id)
        assertEquals(2, pairs.first().second.id)
        assertEquals(DuplicateConfidence.HIGH, pairs.first().confidence)
        assertTrue(pairs.first().reason.contains("Exact same name"))
    }

    @Test
    fun distinguishesOldAndNewStateCapitolAndFoldsFrenchDiacritics() {
        val sim = DuplicateDetector.tokenSimilarity("Old State Capitol", "New State Capitol")
        assertTrue(sim < 0.75, "Expected Old vs New State Capitol similarity < 0.75, got $sim")

        assertTrue(DuplicateDetector.normalizedExactMatch("Église Saint-Jean", "Eglise Saint Jean"))
        assertEquals(1.0, DuplicateDetector.tokenSimilarity("Église Saint-Jean", "Eglise Saint Jean"))
    }

    @Test
    fun unrelatedNearbyMarkerIsMediumAndShortOcrHalfMileAwayMatches() {
        val existing = marker(
            id = 50,
            name = "Old State Capitol",
            description = "Gothic revival castle built in 1847 in Baton Rouge overlooking the Mississippi River.",
            lat = 30.4472,
            lng = -91.1890,
        )

        // Unrelated marker ~33m (109 ft) away should be MEDIUM, not HIGH
        val unrelated = DuplicateDetector.findCandidatesForMarker(
            targetId = 51,
            targetName = "Riverfront Jazz Pavilion",
            targetDescription = "Dedicated to local brass bands.",
            targetLatitude = 30.4475,
            targetLongitude = -91.1890,
            approvedMarkers = listOf(existing),
        )
        assertEquals(1, unrelated.size)
        assertEquals(DuplicateConfidence.MEDIUM, unrelated.first().confidence)

        // Short OCR plaque text ~0.6 mi (~965m) away with a lazy description should still match
        val shortOcr = DuplicateDetector.findCandidatesForMarker(
            targetId = 52,
            targetName = "Cool castle sign",
            targetDescription = "took a pic",
            targetLatitude = 30.4558,
            targetLongitude = -91.1890,
            approvedMarkers = listOf(existing),
            ocrText = "OLD STATE CAPITOL\nBUILT IN 1847 IN BATON ROUGE",
        )
        assertEquals(1, shortOcr.size)
        assertEquals(50, shortOcr.first().marker.id)
        assertTrue(shortOcr.first().confidence != DuplicateConfidence.LOW)
    }
}
