package com.austinwebre.lahistoricalmarkers.android.ml

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.austinwebre.lahistoricalmarkers.domain.DuplicateDetector
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class SemanticVerdictKind(val rawValue: String, val label: String) {
    LIKELY_DUPLICATE("likely_duplicate", "AI: Likely Duplicate"),
    SAME_SITE_DIFFERENT_PLAQUE("same_site_different_plaque", "AI: Different Plaque"),
    DISTINCT("distinct", "AI: Distinct");

    companion object {
        fun fromRaw(raw: String): SemanticVerdictKind? {
            val normalized = raw.trim().lowercase()
            return entries.firstOrNull { normalized.contains(it.rawValue) }
        }
    }
}

data class SemanticDuplicateVerdict(
    val kind: SemanticVerdictKind,
    val reason: String,
)

data class PlaqueOcrResult(
    val rawText: String,
    val suggestedTitle: String,
    val suggestedDescription: String,
)

object OnDeviceIntelligence {

    /**
     * Checks whether Gemini Nano via Android AICore (ML Kit GenAI Prompt API) is ready on this device.
     * Gracefully returns false on emulators and devices without AICore support.
     */
    suspend fun isOnDeviceLlmAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            val client = Generation.getClient()
            try {
                client.checkStatus() == FeatureStatus.AVAILABLE
            } finally {
                runCatching { client.close() }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Downloads (or fetches from Coil cache) the marker photo and runs on-device ML Kit Latin OCR.
     */
    suspend fun extractPlaqueText(
        context: Context,
        imageUrl: String,
    ): PlaqueOcrResult {
        val bitmap = loadSoftwareBitmap(context, imageUrl)
            ?: throw IllegalStateException("Unable to load photo for text scan.")
        return extractPlaqueText(bitmap)
    }

    suspend fun extractPlaqueText(
        context: Context,
        localUri: Uri,
    ): PlaqueOcrResult {
        val inputImage = withContext(Dispatchers.IO) {
            InputImage.fromFilePath(context, localUri)
        }
        return recognizeInputImage(inputImage)
    }

    suspend fun extractPlaqueText(bitmap: Bitmap): PlaqueOcrResult {
        return recognizeInputImage(InputImage.fromBitmap(bitmap, 0))
    }

    private suspend fun recognizeInputImage(inputImage: InputImage): PlaqueOcrResult {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val recognized = try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { exc ->
                        if (cont.isActive) cont.resumeWithException(exc)
                    }
            }
        } finally {
            runCatching { recognizer.close() }
        }

        val lines = recognized.textBlocks
            .flatMap { block -> block.lines }
            .map { line -> line.text.trim() }
            .filter { it.isNotEmpty() }

        val rawText = lines.joinToString("\n")
        val suggestedTitle = lines.firstOrNull().orEmpty()
        val bodyLines = if (lines.size > 1) lines.drop(1) else lines
        val suggestedDescription = joinPlaqueLines(bodyLines)

        return PlaqueOcrResult(
            rawText = rawText,
            suggestedTitle = suggestedTitle,
            suggestedDescription = suggestedDescription,
        )
    }

    /**
     * Uses on-device Gemini Nano (when available) to clean up broken plaque line wraps and OCR noise.
     */
    suspend fun cleanPlaqueOcrText(rawText: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return@withContext null

        try {
            val client = Generation.getClient()
            try {
                if (client.checkStatus() != FeatureStatus.AVAILABLE) return@withContext null
                val prompt = """
                    You clean up OCR text scanned from Louisiana roadside historical marker plaques.
                    Fix broken line wraps, hyphenated word breaks, and obvious OCR typos without inventing facts.
                    Keep dates, names, and historical facts faithful to the plaque text.
                    Respond ONLY in this exact two-line format:
                    TITLE: <concise plaque title in title case>
                    DESCRIPTION: <cleaned prose inscription>

                    Scanned text:
                    ${trimmed.take(2200)}
                """.trimIndent()

                val response = client.generateContent(prompt)
                val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                if (text.isEmpty()) return@withContext null

                val titleMatch = Regex("(?i)^TITLE:\\s*(.+)$", RegexOption.MULTILINE).find(text)
                val descMatch = Regex("(?is)DESCRIPTION:\\s*(.+)$").find(text)
                val title = titleMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val description = descMatch?.groupValues?.getOrNull(1)?.trim()
                    ?: text.trim()
                if (description.isEmpty()) return@withContext null
                title to description
            } finally {
                runCatching { client.close() }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Uses on-device Gemini Nano (when available) to semantically compare two historical markers.
     */
    suspend fun judgeDuplicate(
        nameA: String,
        descriptionA: String,
        ocrTextA: String? = null,
        nameB: String,
        descriptionB: String,
        distanceMeters: Double,
    ): SemanticDuplicateVerdict? = withContext(Dispatchers.IO) {
        try {
            val client = Generation.getClient()
            try {
                if (client.checkStatus() != FeatureStatus.AVAILABLE) return@withContext null
                val distLabel = DuplicateDetector.formatDistanceShort(distanceMeters)
                val ocrSection = ocrTextA?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { "\nMarker A scanned photo text: ${it.take(900)}" }
                    .orEmpty()

                val prompt = """
                    You help moderators detect duplicate Louisiana historical markers.
                    Submitters sometimes write brief or incomplete descriptions, so prioritize matching historical subjects/events and any scanned photo text.
                    Remember that historic districts, courthouses, and plantations often have multiple distinct plaques standing near each other.
                    Classify strictly as one of:
                    - likely_duplicate: both entries refer to the same physical historical plaque/marker.
                    - same_site_different_plaque: near the same place, but clearly different historical plaques/subjects.
                    - distinct: unrelated markers.

                    Respond ONLY in this exact two-line format:
                    VERDICT: <likely_duplicate|same_site_different_plaque|distinct>
                    REASON: <one concise sentence under 18 words>

                    Distance apart: $distLabel
                    Marker A title: $nameA
                    Marker A description: ${descriptionA.take(900)}$ocrSection

                    Marker B title: $nameB
                    Marker B description: ${descriptionB.take(900)}
                """.trimIndent()

                val response = client.generateContent(prompt)
                val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                if (text.isEmpty()) return@withContext null

                val verdictLine = Regex("(?i)^VERDICT:\\s*(.+)$", RegexOption.MULTILINE)
                    .find(text)?.groupValues?.getOrNull(1).orEmpty()
                val kind = SemanticVerdictKind.fromRaw(verdictLine.ifEmpty { text })
                    ?: return@withContext null
                val reasonLine = Regex("(?i)^REASON:\\s*(.+)$", RegexOption.MULTILINE)
                    .find(text)?.groupValues?.getOrNull(1)?.trim()
                    .orEmpty()
                    .ifEmpty { "Compared using on-device AI." }

                SemanticDuplicateVerdict(
                    kind = kind,
                    reason = reasonLine,
                )
            } finally {
                runCatching { client.close() }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadSoftwareBitmap(
        context: Context,
        imageUrl: String,
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context)
                .data(imageUrl)
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            if (result is SuccessResult) {
                result.image.toBitmap()
            } else {
                null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun joinPlaqueLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (line in lines) {
            if (sb.isEmpty()) {
                sb.append(line)
            } else if (sb.endsWith("-")) {
                sb.deleteCharAt(sb.length - 1)
                sb.append(line)
            } else {
                sb.append(' ').append(line)
            }
        }
        return sb.toString()
    }
}
