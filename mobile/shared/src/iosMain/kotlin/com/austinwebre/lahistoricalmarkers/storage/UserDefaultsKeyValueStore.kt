package com.austinwebre.lahistoricalmarkers.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

class UserDefaultsKeyValueStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : KeyValueStore {

    companion object {
        private const val KEY_MIGRATED = "LEGACY_RN_ASYNC_STORAGE_MIGRATED_V1"
        private val MIGRATION_KEYS = listOf(
            SavedMarkersRepository.KEY_SAVED_MARKERS,
            TermsRepository.KEY_TERMS_ACCEPTED,
        )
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
        val candidateDirs = buildCandidateStorageDirs(fileManager)
        var migratedAny = false

        for (dirPath in candidateDirs) {
            val manifestPath = "$dirPath/manifest.json"
            if (!fileManager.fileExistsAtPath(manifestPath)) continue

            val rawManifest = readUtf8File(manifestPath) ?: continue
            val manifest = runCatching {
                Json.parseToJsonElement(rawManifest) as? JsonObject
            }.getOrNull() ?: continue

            for (key in MIGRATION_KEYS) {
                if (!manifest.containsKey(key)) continue
                val existing = defaults.stringForKey(key)
                val shouldImport = existing.isNullOrBlank() ||
                    (key == SavedMarkersRepository.KEY_SAVED_MARKERS && existing.trim() == "[]")
                if (!shouldImport) continue

                val value: String? = when (val entry = manifest[key]) {
                    is JsonPrimitive -> if (entry.isString) entry.content else entry.toString()
                    is JsonNull -> {
                        // AsyncStorage stores values larger than 1024 bytes in a file named md5(key).
                        val md5Path = "$dirPath/${md5Hex(key)}"
                        if (fileManager.fileExistsAtPath(md5Path)) readUtf8File(md5Path) else null
                    }
                    else -> null
                }

                if (!value.isNullOrBlank()) {
                    defaults.setObject(value, forKey = key)
                    migratedAny = true
                }
            }

            if (migratedAny) break
        }

        defaults.setObject("true", forKey = KEY_MIGRATED)
    }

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
                dirs.add("$appSupportPath/$bundleId/RCTAsyncLocalStorage_V1")
            }
            dirs.add("$appSupportPath/RCTAsyncLocalStorage_V1")
        }

        val documentsUrl = fileManager.URLsForDirectory(
            NSDocumentDirectory,
            inDomains = NSUserDomainMask,
        ).firstOrNull() as? NSURL
        val documentsPath = documentsUrl?.path
        if (documentsPath != null) {
            dirs.add("$documentsPath/RCTAsyncLocalStorage_V1")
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
    private fun md5Hex(input: String): String {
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
