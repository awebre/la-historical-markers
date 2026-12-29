package com.austinwebre.lahistoricalmarkers.domain

import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class DuplicateConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

data class DuplicateCandidate(
    val marker: MarkerDto,
    val distanceMeters: Double,
    val nameSimilarity: Double,
    val textSimilarity: Double,
    val confidence: DuplicateConfidence,
    val reason: String,
)

data class DuplicatePair(
    val first: MarkerDto,
    val second: MarkerDto,
    val distanceMeters: Double,
    val nameSimilarity: Double,
    val descriptionSimilarity: Double,
    val confidence: DuplicateConfidence,
    val reason: String,
)

object DuplicateDetector {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val METERS_PER_FOOT = 0.3048
    private const val METERS_PER_MILE = 1609.344

    // Stopwords common on Louisiana historical marker plaques that should not inflate similarity.
    // Deliberately excludes differentiating words like "old", "new", and "state" ("Old State Capitol" vs "New State Capitol").
    private val STOPWORDS = setOf(
        "the", "and", "for", "with", "from", "that", "this", "was", "were", "are", "been",
        "here", "near", "site", "marker", "historical", "historic", "louisiana",
        "parish", "highway", "road", "street", "avenue", "built", "erected",
        "dedicated", "placed", "department", "culture", "recreation", "tourism", "inc",
        "its", "his", "her", "their", "into", "over", "under", "about", "after", "before",
    )

    private fun foldDiacritics(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text.lowercase()) {
            when (ch) {
                'à', 'á', 'â', 'ã', 'ä', 'å' -> sb.append('a')
                'ç' -> sb.append('c')
                'è', 'é', 'ê', 'ë' -> sb.append('e')
                'ì', 'í', 'î', 'ï' -> sb.append('i')
                'ñ' -> sb.append('n')
                'ò', 'ó', 'ô', 'õ', 'ö' -> sb.append('o')
                'ù', 'ú', 'û', 'ü' -> sb.append('u')
                'ý', 'ÿ' -> sb.append('y')
                'œ' -> sb.append("oe")
                'æ' -> sb.append("ae")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun distanceMeters(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double,
    ): Double {
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLng = (lng2 - lng1) * PI / 180.0
        val rLat1 = lat1 * PI / 180.0
        val rLat2 = lat2 * PI / 180.0

        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLng * sinLng
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun formatDistanceShort(meters: Double): String {
        if (!meters.isFinite() || meters < 0.0) return "Nearby"
        val feet = meters / METERS_PER_FOOT
        if (feet < 10.0) return "Same spot"
        if (feet < 1000.0) return "${feet.roundToInt()} ft away"
        val miles = meters / METERS_PER_MILE
        val tenths = (miles * 10.0).roundToInt() / 10.0
        return if (tenths < 10.0) {
            "$tenths mi away"
        } else {
            "${miles.roundToInt()} mi away"
        }
    }

    fun normalizeTokens(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        return foldDiacritics(text)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in STOPWORDS }
            .toSet()
    }

    fun tokenSimilarity(a: String, b: String): Double {
        val ta = normalizeTokens(a)
        val tb = normalizeTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val intersection = ta.intersect(tb).size.toDouble()
        if (intersection == 0.0) return 0.0
        val union = ta.union(tb).size.toDouble()
        val jaccard = intersection / union
        // Containment bonus when a shorter user-typed title/description or OCR snippet is a subset of the full plaque
        val minSize = minOf(ta.size, tb.size).toDouble()
        val containment = if (minSize >= 2.0) (intersection / minSize) * 0.85 else 0.0
        return maxOf(jaccard, containment).coerceIn(0.0, 1.0)
    }

    fun normalizedExactMatch(a: String, b: String): Boolean {
        val na = foldDiacritics(a).replace(Regex("[^a-z0-9]"), "")
        val nb = foldDiacritics(b).replace(Regex("[^a-z0-9]"), "")
        return na.length >= 4 && na == nb
    }

    /**
     * Find suspected duplicate approved markers for a marker currently being reviewed in AdminScreen.
     * Supports optional [ocrText] extracted on-device from the marker's photo so lazy/garbage
     * user-typed descriptions still match existing plaques.
     */
    fun findCandidatesForMarker(
        targetId: Int,
        targetName: String,
        targetDescription: String,
        targetLatitude: Double,
        targetLongitude: Double,
        approvedMarkers: List<MarkerDto>,
        ocrText: String? = null,
        maxProximityMeters: Double = 300.0,
        maxResults: Int = 6,
    ): List<DuplicateCandidate> {
        val combinedTargetText = buildString {
            append(targetName)
            append(' ')
            append(targetDescription)
            if (!ocrText.isNullOrBlank()) {
                append(' ')
                append(ocrText)
            }
        }
        val hasOcr = !ocrText.isNullOrBlank()

        val candidates = mutableListOf<DuplicateCandidate>()

        for (existing in approvedMarkers) {
            if (existing.id == targetId) continue

            val dist = distanceMeters(
                targetLatitude,
                targetLongitude,
                existing.latitude,
                existing.longitude,
            )
            val exactName = normalizedExactMatch(targetName, existing.name)
            val nameSim = if (exactName) 1.0 else tokenSimilarity(targetName, existing.name)
            val existingCombined = "${existing.name} ${existing.description}"
            val textSim = tokenSimilarity(combinedTargetText, existingCombined)
            val ocrSim = if (ocrText != null && ocrText.isNotBlank()) tokenSimilarity(ocrText, existingCombined) else 0.0

            val confidence: DuplicateConfidence? = when {
                dist <= 75.0 && (nameSim >= 0.45 || textSim >= 0.40 || ocrSim >= 0.35) ->
                    DuplicateConfidence.HIGH
                exactName && dist <= 5_000.0 ->
                    DuplicateConfidence.HIGH
                ocrSim >= 0.50 && dist <= 2_500.0 ->
                    DuplicateConfidence.HIGH
                dist <= 25.0 ->
                    DuplicateConfidence.HIGH
                dist <= 180.0 && (nameSim >= 0.35 || textSim >= 0.30 || ocrSim >= 0.30) ->
                    DuplicateConfidence.MEDIUM
                ocrSim >= 0.35 && dist <= 2_500.0 ->
                    DuplicateConfidence.MEDIUM
                dist <= 60.0 ->
                    DuplicateConfidence.MEDIUM
                nameSim >= 0.72 && dist <= 10_000.0 ->
                    DuplicateConfidence.MEDIUM
                ocrSim >= 0.45 && dist <= 10_000.0 ->
                    DuplicateConfidence.MEDIUM
                dist <= maxProximityMeters ->
                    DuplicateConfidence.LOW
                else -> null
            }

            if (confidence != null) {
                val reasons = mutableListOf<String>()
                reasons.add(formatDistanceShort(dist))
                if (exactName) {
                    reasons.add("Exact same name")
                } else if (nameSim >= 0.45) {
                    reasons.add("Similar title")
                }
                if (ocrSim >= 0.35) {
                    reasons.add("Photo text matches plaque")
                } else if (textSim >= 0.40 && !exactName && nameSim < 0.45) {
                    reasons.add("Matching inscription text")
                }
                candidates.add(
                    DuplicateCandidate(
                        marker = existing,
                        distanceMeters = dist,
                        nameSimilarity = nameSim,
                        textSimilarity = maxOf(textSim, ocrSim),
                        confidence = confidence,
                        reason = reasons.joinToString(" • "),
                    ),
                )
            }
        }

        return candidates
            .sortedWith(
                compareBy<DuplicateCandidate> { it.confidence.ordinal }
                    .thenBy { it.distanceMeters },
            )
            .take(maxResults)
    }

    /**
     * Scans all approved markers to identify suspected existing duplicate pairs for after-the-fact cleanup.
     */
    fun findDuplicatePairs(
        approvedMarkers: List<MarkerDto>,
        maxProximityMeters: Double = 200.0,
        maxResults: Int = 50,
    ): List<DuplicatePair> {
        if (approvedMarkers.size < 2) return emptyList()

        // Precompute normalized tokens once so O(N^2) across ~500 markers runs in a few milliseconds.
        val nameTokens = approvedMarkers.map { normalizeTokens(it.name) }
        val descTokens = approvedMarkers.map { normalizeTokens("${it.name} ${it.description}") }
        val exactNames = approvedMarkers.map { foldDiacritics(it.name).replace(Regex("[^a-z0-9]"), "") }

        fun fastSim(ta: Set<String>, tb: Set<String>): Double {
            if (ta.isEmpty() || tb.isEmpty()) return 0.0
            var inter = 0
            for (t in ta) {
                if (t in tb) inter++
            }
            if (inter == 0) return 0.0
            val union = ta.size + tb.size - inter
            val jaccard = inter.toDouble() / union.toDouble()
            val minSize = minOf(ta.size, tb.size)
            val containment = if (minSize >= 2) (inter.toDouble() / minSize.toDouble()) * 0.85 else 0.0
            return maxOf(jaccard, containment).coerceIn(0.0, 1.0)
        }

        val pairs = mutableListOf<DuplicatePair>()
        for (i in approvedMarkers.indices) {
            val a = approvedMarkers[i]
            for (j in i + 1 until approvedMarkers.size) {
                val b = approvedMarkers[j]
                if (a.id == b.id) continue

                val dist = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
                val exactName = exactNames[i].length >= 4 && exactNames[i] == exactNames[j]
                val nameSim = if (exactName) 1.0 else fastSim(nameTokens[i], nameTokens[j])

                // Quick reject when far apart and titles don't resemble each other
                if (dist > maxProximityMeters && !exactName && nameSim < 0.65) {
                    continue
                }

                val descSim = fastSim(descTokens[i], descTokens[j])

                val confidence: DuplicateConfidence? = when {
                    dist <= 75.0 && (exactName || nameSim >= 0.45 || descSim >= 0.45) ->
                        DuplicateConfidence.HIGH
                    exactName && dist <= 5_000.0 ->
                        DuplicateConfidence.HIGH
                    descSim >= 0.65 && dist <= 2_500.0 ->
                        DuplicateConfidence.HIGH
                    dist <= 25.0 ->
                        DuplicateConfidence.HIGH
                    dist <= maxProximityMeters && (nameSim >= 0.35 || descSim >= 0.35) ->
                        DuplicateConfidence.MEDIUM
                    dist <= 50.0 ->
                        DuplicateConfidence.MEDIUM
                    nameSim >= 0.75 && dist <= 10_000.0 ->
                        DuplicateConfidence.MEDIUM
                    dist <= 120.0 ->
                        DuplicateConfidence.LOW
                    else -> null
                }

                if (confidence != null) {
                    val reasons = mutableListOf<String>()
                    reasons.add(formatDistanceShort(dist))
                    if (exactName) {
                        reasons.add("Exact same name")
                    } else if (nameSim >= 0.45) {
                        reasons.add("Similar title")
                    }
                    if (descSim >= 0.45) {
                        reasons.add("Matching plaque text")
                    }
                    pairs.add(
                        DuplicatePair(
                            first = a,
                            second = b,
                            distanceMeters = dist,
                            nameSimilarity = nameSim,
                            descriptionSimilarity = descSim,
                            confidence = confidence,
                            reason = reasons.joinToString(" • "),
                        ),
                    )
                }
            }
        }

        return pairs
            .sortedWith(
                compareBy<DuplicatePair> { it.confidence.ordinal }
                    .thenBy { it.distanceMeters },
            )
            .take(maxResults)
    }
}
