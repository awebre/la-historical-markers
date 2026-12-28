package com.austinwebre.lahistoricalmarkers.domain

import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerPhotoDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainUtilsTest {
    @Test
    fun distanceFormatterMatchesLegacyRules() {
        assertEquals("Nearby", DistanceFormatter.humanizedDistance(0.0))
        assertEquals("Nearby", DistanceFormatter.humanizedDistance(15.0))
        assertEquals("0.01 miles", DistanceFormatter.humanizedDistance(17.0))
        assertEquals("0.57 miles", DistanceFormatter.humanizedDistance(911.23))
        assertEquals("1.00 miles", DistanceFormatter.humanizedDistance(1609.344))
    }

    @Test
    fun filterTogglePreventsDisablingLastActiveFilter() {
        var filters = MarkerTypeHelpers.defaultFilters()
        assertEquals(2, filters.count { it.isSelected })

        filters = MarkerTypeHelpers.toggleFilter(filters, MarkerType.OTHER)
        assertTrue(filters.first { it.type == MarkerType.OFFICIAL }.isSelected)
        assertFalse(filters.first { it.type == MarkerType.OTHER }.isSelected)

        // Attempting to disable the last remaining active filter is ignored.
        val unchanged = MarkerTypeHelpers.toggleFilter(filters, MarkerType.OFFICIAL)
        assertTrue(unchanged.first { it.type == MarkerType.OFFICIAL }.isSelected)
    }

    @Test
    fun statsCalculatorOrdersBuiltInsBeforeCustomAndDescendingByCount() {
        val markers = listOf(
            SavedMarker(
                id = 1,
                name = "A",
                type = MarkerType.OFFICIAL,
                latitude = 30.0,
                longitude = -91.0,
                categories = listOf(
                    SavedMarkerCategory.VISITED,
                    SavedMarkerCategory.custom("Road Trip"),
                ),
            ),
            SavedMarker(
                id = 2,
                name = "B",
                type = MarkerType.OTHER,
                latitude = 30.1,
                longitude = -91.1,
                categories = listOf(
                    SavedMarkerCategory.VISITED,
                    SavedMarkerCategory.FOR_LATER,
                    SavedMarkerCategory.custom("Road Trip"),
                ),
            ),
            SavedMarker(
                id = 3,
                name = "C",
                type = MarkerType.OFFICIAL,
                latitude = 30.2,
                longitude = -91.2,
                categories = listOf(
                    SavedMarkerCategory.custom("Road Trip"),
                ),
            ),
        )

        val stats = SavedMarkerStatsCalculator.computeStats(markers)
        assertEquals(listOf("Visited", "For Later", "Road Trip"), stats.map { it.label })
        assertEquals(listOf(2, 1, 3), stats.map { it.markerCount })
    }

    @Test
    fun fuzzyMatcherReturnsSortedTopFiveWhenEmptyAndRanksMatches() {
        val options = listOf("Zeta", "Delta", "Alpha", "Charlie", "Bravo", "Echo")
        assertEquals(listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo"), FuzzyMatcher.search("", options))
        assertEquals(listOf("Bravo"), FuzzyMatcher.search("brav", options))
        assertEquals(listOf("Charlie"), FuzzyMatcher.search("har", options))
    }

    @Test
    fun deepLinkParserHandlesAllRoutesAndEncodedOtp() {
        assertIs<DeepLinkDestination.Explore>(DeepLinkParser.parse("lahm://markers/explore"))
        assertIs<DeepLinkDestination.MyMarkers>(DeepLinkParser.parse("lahm://markers/mine"))
        assertIs<DeepLinkDestination.More>(DeepLinkParser.parse("lahm://more"))

        val admin = DeepLinkParser.parse("lahm:///admin/marker/42?otp=abc%2D123")
        assertIs<DeepLinkDestination.AdminEdit>(admin)
        assertEquals(42, admin.markerId)
        assertEquals("abc-123", admin.otp)

        assertNull(DeepLinkParser.parse("https://example.com"))
    }

    @Test
    fun markerPhotoUrlsPreferPhotosArrayAndFallbackToLegacyImageFileName() {
        val withPhotos = MarkerDto(
            id = 1,
            name = "M1",
            description = "D1",
            latitude = 30.0,
            longitude = -91.0,
            imageFileName = "legacy.png",
            photos = listOf(MarkerPhotoDto(fileGuid = "AAA", markerId = 1, fileName = "aaa.png")),
        )
        assertEquals(
            listOf("http://localhost:10000/marker-photos/aaa.png"),
            withPhotos.displayPhotoUrls("http://localhost:10000/marker-photos/"),
        )

        val legacyOnly = withPhotos.copy(photos = emptyList())
        assertEquals(
            listOf("http://localhost:10000/marker-photos/legacy.png"),
            legacyOnly.displayPhotoUrls("http://localhost:10000/marker-photos"),
        )
    }

    @Test
    fun coordinateUtilsFormatsAndValidatesCoordinatesAndPairs() {
        assertEquals("30.4515", CoordinateUtils.format(30.451500))
        assertEquals("-91.1871", CoordinateUtils.format(-91.187100))
        assertEquals("0", CoordinateUtils.format(-0.0000001))
        assertEquals("-0.000001", CoordinateUtils.format(-0.000001))
        assertEquals("30", CoordinateUtils.format(30.0))

        assertEquals(30.4515, CoordinateUtils.parseLatitude(" 30.4515 "))
        assertNull(CoordinateUtils.parseLatitude("95"))
        assertNull(CoordinateUtils.parseLatitude("-90.1"))
        assertNull(CoordinateUtils.parseLatitude(""))
        assertNull(CoordinateUtils.parseLatitude("-"))

        assertEquals(-91.1871, CoordinateUtils.parseLongitude("-91.1871"))
        assertNull(CoordinateUtils.parseLongitude("181"))
        assertNull(CoordinateUtils.parseLongitude("-180.5"))

        val commaPair = CoordinateUtils.parsePair("30.4515, -91.1871")
        assertEquals(30.4515, commaPair?.latitude)
        assertEquals(-91.1871, commaPair?.longitude)

        val wrappedPair = CoordinateUtils.parsePair("(30.4515, -91.1871)")
        assertEquals(30.4515, wrappedPair?.latitude)
        assertEquals(-91.1871, wrappedPair?.longitude)

        val spacePair = CoordinateUtils.parsePair("30.4515 -91.1871")
        assertEquals(30.4515, spacePair?.latitude)
        assertEquals(-91.1871, spacePair?.longitude)

        assertNull(CoordinateUtils.parsePair("95, -91.1871"))
        assertNull(CoordinateUtils.parsePair("30.4515, -91.1871, 10"))
        assertNull(CoordinateUtils.parsePair("30.4515 30.4600, -91.2000"))
        assertNull(CoordinateUtils.parsePair("not coordinates"))
    }
}
