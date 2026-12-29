package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import platform.CoreCrypto.CC_MD5
import platform.CoreCrypto.CC_MD5_DIGEST_LENGTH
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile

class UserDefaultsKeyValueStore internal constructor(
    private val defaults: NSUserDefaults,
    private val extraCandidateStorageDirs: List<String>?,
) : KeyValueStore {

    constructor(
        defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
    ) : this(defaults, null)

    companion object {
        // V2 fixes a V1 bug where JsonNull (used by RN AsyncStorage for values > 1024 bytes stored
        // in external MD5 files) matched `is JsonPrimitive` first and stored literal "null".
        internal const val KEY_MIGRATED = "LEGACY_RN_ASYNC_STORAGE_MIGRATED_V2"
        private val STORAGE_DIR_NAMES = listOf(
            "RCTAsyncLocalStorage_V1",
            "RNCAsyncLocalStorage_V1",
            "RCTAsyncLocalStorage",
        )
        private val MIGRATION_KEYS = listOf(
            SavedMarkersRepository.KEY_SAVED_MARKERS,
            TermsRepository.KEY_TERMS_ACCEPTED,
        )
        private val lenientJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }

    init {
        migrateLegacyReactNativeAsyncStorageIfNeeded()
    }

    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun putString(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }

    override fun remove(key: String) {
        defaults.removeObjectForKey(key)
    }

    /**
     * One-time non-destructive migration from legacy React Native `@react-native-async-storage/async-storage`
     * (`RCTAsyncLocalStorage_V1/manifest.json` + MD5 external files for values > 1024 bytes).
     */
    @OptIn(ExperimentalForeignApi::class)
    private fun migrateLegacyReactNativeAsyncStorageIfNeeded() {
        if (defaults.stringForKey(KEY_MIGRATED) == "true") return

        val fileManager = NSFileManager.defaultManager
        val candidateDirs = extraCandidateStorageDirs ?: buildCandidateStorageDirs(fileManager)
        val importedKeys = mutableSetOf<String>()

        for (dirPath in candidateDirs) {
            val manifestPath = "$dirPath/manifest.json"
            val manifest: JsonObject? = if (fileManager.fileExistsAtPath(manifestPath)) {
                readUtf8File(manifestPath)?.let { rawManifest ->
                    runCatching { Json.parseToJsonElement(rawManifest) as? JsonObject }.getOrNull()
                }
            } else {
                null
            }

            for (key in MIGRATION_KEYS) {
                if (key in importedKeys) continue

                val value = readLegacyValue(
                    fileManager = fileManager,
                    dirPath = dirPath,
                    manifest = manifest,
                    key = key,
                ) ?: continue

                if (value.isBlank() || value.trim() == "null") continue

                if (key == SavedMarkersRepository.KEY_SAVED_MARKERS) {
                    val merged = mergeSavedMarkersJson(
                        existingRaw = defaults.stringForKey(key),
                        legacyRaw = value,
                    )
                    if (merged != null) {
                        defaults.setObject(merged, forKey = key)
                        importedKeys.add(key)
                    }
                } else {
                    val existing = defaults.stringForKey(key)
                    if (existing.isNullOrBlank() || existing.trim() == "null") {
                        defaults.setObject(value, forKey = key)
                        importedKeys.add(key)
                    }
                }
            }

            if (importedKeys.size == MIGRATION_KEYS.size) break
        }

        // Clean up any stray literal "null" left behind by V1 migration even if no legacy file exists
        val currentSaved = defaults.stringForKey(SavedMarkersRepository.KEY_SAVED_MARKERS)
        if (currentSaved != null && currentSaved.trim() == "null") {
            defaults.removeObjectForKey(SavedMarkersRepository.KEY_SAVED_MARKERS)
        }

        defaults.setObject("true", forKey = KEY_MIGRATED)
    }

    private fun readLegacyValue(
        fileManager: NSFileManager,
        dirPath: String,
        manifest: JsonObject?,
        key: String,
    ): String? {
        val md5Path = "$dirPath/${md5Hex(key)}"
        val entry = manifest?.get(key)
        return when (entry) {
            // IMPORTANT: JsonNull is a subtype of JsonPrimitive in kotlinx.serialization,
            // so `is JsonNull` MUST come before `is JsonPrimitive`!
            is JsonNull -> {
                if (fileManager.fileExistsAtPath(md5Path)) readUtf8File(md5Path) else null
            }
            is JsonPrimitive -> {
                if (entry.isString) entry.content else entry.toString()
            }
            null -> {
                // Fallback if external MD5 file exists directly on disk even without manifest entry
                if (fileManager.fileExistsAtPath(md5Path)) readUtf8File(md5Path) else null
            }
            else -> null
        }
    }

    private fun mergeSavedMarkersJson(
        existingRaw: String?,
        legacyRaw: String,
    ): String? {
        val legacyMarkers = parseSavedMarkers(legacyRaw)
        if (legacyMarkers.isEmpty()) return null

        val trimmedExisting = existingRaw?.trim()
        if (trimmedExisting.isNullOrEmpty() || trimmedExisting == "null" || trimmedExisting == "[]") {
            return lenientJson.encodeToString(legacyMarkers)
        }

        val existingMarkers = parseSavedMarkers(trimmedExisting)
        if (existingMarkers.isEmpty()) {
            return lenientJson.encodeToString(legacyMarkers)
        }

        val existingIds = existingMarkers.map { it.id }.toHashSet()
        val combined = existingMarkers + legacyMarkers.filter { it.id !in existingIds }
        return lenientJson.encodeToString(combined)
    }

    private fun parseSavedMarkers(raw: String): List<SavedMarker> =
        runCatching {
            val array = lenientJson.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
            array.mapNotNull { element ->
                if (element !is JsonObject) return@mapNotNull null
                runCatching { lenientJson.decodeFromJsonElement<SavedMarker>(element) }.getOrNull()
            }
        }.getOrDefault(emptyList())

    private fun buildCandidateStorageDirs(fileManager: NSFileManager): List<String> {
        val dirs = mutableListOf<String>()
        val bundleId = NSBundle.mainBundle.bundleIdentifier

        val appSupportUrl = fileManager.URLsForDirectory(
            NSApplicationSupportDirectory,
            inDomains = NSUserDomainMask,
        ).firstOrNull() as? NSURL
        val appSupportPath = appSupportUrl?.path
        if (appSupportPath != null) {
            if (!bundleId.isNullOrBlank()) {
                for (name in STORAGE_DIR_NAMES) {
                    dirs.add("$appSupportPath/$bundleId/$name")
                }
            }
            for (name in STORAGE_DIR_NAMES) {
                dirs.add("$appSupportPath/$name")
            }
        }

        val documentsUrl = fileManager.URLsForDirectory(
            NSDocumentDirectory,
            inDomains = NSUserDomainMask,
        ).firstOrNull() as? NSURL
        val documentsPath = documentsUrl?.path
        if (documentsPath != null) {
            for (name in STORAGE_DIR_NAMES) {
                dirs.add("$documentsPath/$name")
            }
        }
        return dirs
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun readUtf8File(path: String): String? = runCatching {
        NSString.stringWithContentsOfFile(
            path = path,
            encoding = NSUTF8StringEncoding,
            error = null,
        )
    }.getOrNull()

    @OptIn(ExperimentalForeignApi::class)
    internal fun md5Hex(input: String): String {
        val bytes = input.encodeToByteArray()
        val digest = UByteArray(CC_MD5_DIGEST_LENGTH)
        bytes.usePinned { inputPinned ->
            digest.usePinned { digestPinned ->
                CC_MD5(
                    inputPinned.addressOf(0),
                    bytes.size.convert(),
                    digestPinned.addressOf(0),
                )
            }
        }
        return digest.joinToString("") { byte ->
            byte.toInt().toString(16).padStart(2, '0')
        }
    }
}
