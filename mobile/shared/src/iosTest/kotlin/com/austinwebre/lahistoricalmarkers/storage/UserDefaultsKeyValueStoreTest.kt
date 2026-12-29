package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.writeToFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserDefaultsKeyValueStoreTest {

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun recoversLargeLegacySavedMarkersStoredInExternalMd5FileAfterBrokenV1Migration() {
        val suiteName = "lahm.test.${NSUUID().UUIDString}"
        val defaults = NSUserDefaults(suiteName = suiteName)!!
        val fm = NSFileManager.defaultManager
        val tempDir = "${NSTemporaryDirectory()}lahm_async_test_${NSUUID().UUIDString}/RCTAsyncLocalStorage_V1"

        try {
            assertTrue(
                fm.createDirectoryAtPath(
                    path = tempDir,
                    withIntermediateDirectories = true,
                    attributes = null,
                    error = null,
                ),
            )

            // Simulate what v1 RN AsyncStorage writes when SAVED_MARKERS > 1024 bytes:
            // manifest.json has {"SAVED_MARKERS": null, "TERMS_ACCEPTED": "true"} and
            // the full JSON array sits in file named md5("SAVED_MARKERS") = fd022c6189305efd05c594306595fd14
            val manifestJson = """{"SAVED_MARKERS":null,"TERMS_ACCEPTED":"true"}"""
            val legacyMarkersJson = buildString {
                append('[')
                for (i in 1..20) {
                    if (i > 1) append(',')
                    append(
                        """{"id":$i,"name":"Historic Marker Number $i in Baton Rouge","type":0,"latitude":30.45$i,"longitude":-91.18$i,"categories":[{"type":"Visited"},{"type":"Custom","value":"Road Trip"}]}""",
                    )
                }
                append(']')
            }
            assertTrue(legacyMarkersJson.length > 1024)

            (manifestJson as NSString).writeToFile(
                path = "$tempDir/manifest.json",
                atomically = true,
                encoding = NSUTF8StringEncoding,
                error = null,
            )
            (legacyMarkersJson as NSString).writeToFile(
                path = "$tempDir/fd022c6189305efd05c594306595fd14",
                atomically = true,
                encoding = NSUTF8StringEncoding,
                error = null,
            )

            // Simulate the EXACT broken state left on a user's iPhone after updating to build 49 (V1 bug):
            // V1 set SAVED_MARKERS = "null" and LEGACY_RN_ASYNC_STORAGE_MIGRATED_V1 = "true"
            defaults.setObject("null", forKey = SavedMarkersRepository.KEY_SAVED_MARKERS)
            defaults.setObject("true", forKey = "LEGACY_RN_ASYNC_STORAGE_MIGRATED_V1")

            val store = UserDefaultsKeyValueStore(
                defaults = defaults,
                extraCandidateStorageDirs = listOf(tempDir),
            )
            val repo = SavedMarkersRepository(store)

            assertEquals(20, repo.savedMarkers.value.size)
            assertEquals("Historic Marker Number 1 in Baton Rouge", repo.savedMarkers.value.first().name)
            assertEquals("Historic Marker Number 20 in Baton Rouge", repo.savedMarkers.value.last().name)
            assertEquals("true", store.getString(TermsRepository.KEY_TERMS_ACCEPTED))
            assertEquals("true", store.getString(UserDefaultsKeyValueStore.KEY_MIGRATED))
        } finally {
            defaults.removePersistentDomainForName(suiteName)
            fm.removeItemAtPath(tempDir, error = null)
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun mergesLegacySavedMarkersWithAnyNewlySavedMarkersOnV2() {
        val suiteName = "lahm.test.${NSUUID().UUIDString}"
        val defaults = NSUserDefaults(suiteName = suiteName)!!
        val fm = NSFileManager.defaultManager
        val tempDir = "${NSTemporaryDirectory()}lahm_async_merge_${NSUUID().UUIDString}/RCTAsyncLocalStorage_V1"

        try {
            assertTrue(
                fm.createDirectoryAtPath(
                    path = tempDir,
                    withIntermediateDirectories = true,
                    attributes = null,
                    error = null,
                ),
            )

            val manifestJson = """{"SAVED_MARKERS":null}"""
            val legacyJson = """[{"id":10,"name":"Old Saved","type":0,"latitude":30.45,"longitude":-91.18,"categories":[{"type":"Visited"}]},{"id":20,"name":"Overlap Legacy","type":0,"latitude":30.46,"longitude":-91.19,"categories":[{"type":"For Later"}]}]"""
            (manifestJson as NSString).writeToFile("$tempDir/manifest.json", true, NSUTF8StringEncoding, null)
            (legacyJson as NSString).writeToFile("$tempDir/fd022c6189305efd05c594306595fd14", true, NSUTF8StringEncoding, null)

            // User already re-saved marker 20 and a new marker 30 after the broken V1 update
            val preExisting = """[{"id":20,"name":"Overlap Updated","type":0,"latitude":30.46,"longitude":-91.19,"categories":[{"type":"Visited"}]},{"id":30,"name":"New Today","type":1,"latitude":30.50,"longitude":-91.20,"categories":[{"type":"For Later"}]}]"""
            defaults.setObject(preExisting, forKey = SavedMarkersRepository.KEY_SAVED_MARKERS)

            val store = UserDefaultsKeyValueStore(
                defaults = defaults,
                extraCandidateStorageDirs = listOf(tempDir),
            )
            val repo = SavedMarkersRepository(store)
            val byId = repo.savedMarkers.value.associateBy { it.id }

            assertEquals(3, byId.size)
            assertEquals("Old Saved", byId[10]?.name)
            assertEquals("Overlap Updated", byId[20]?.name)
            assertEquals(MarkerType.OTHER, byId[30]?.type)
            assertEquals(listOf(SavedMarkerCategory.FOR_LATER), byId[30]?.categories)
        } finally {
            defaults.removePersistentDomainForName(suiteName)
            fm.removeItemAtPath(tempDir, error = null)
        }
    }
}
