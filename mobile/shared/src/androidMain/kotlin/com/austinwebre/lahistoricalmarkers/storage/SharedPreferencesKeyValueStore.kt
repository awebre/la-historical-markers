package com.austinwebre.lahistoricalmarkers.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase

class SharedPreferencesKeyValueStore(private val context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("lahm_storage", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_MIGRATED = "LEGACY_RN_ASYNC_STORAGE_MIGRATED_V1"
        private val MIGRATION_KEYS = arrayOf(
            SavedMarkersRepository.KEY_SAVED_MARKERS,
            TermsRepository.KEY_TERMS_ACCEPTED,
        )
    }

    init {
        migrateLegacyReactNativeAsyncStorageIfNeeded()
    }

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    /**
     * One-time non-destructive migration from legacy React Native `@react-native-async-storage/async-storage`
     * SQLite database (`RKStorage` / table `catalystLocalStorage`).
     */
    private fun migrateLegacyReactNativeAsyncStorageIfNeeded() {
        if (prefs.getString(KEY_MIGRATED, null) == "true") return

        val dbFile = listOf("RKStorage", "RKStorage.db")
            .map { context.getDatabasePath(it) }
            .firstOrNull { it != null && it.exists() }

        if (dbFile != null) {
            runCatching {
                SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                ).use { db ->
                    val placeholders = MIGRATION_KEYS.joinToString(",") { "?" }
                    db.rawQuery(
                        "SELECT key, value FROM catalystLocalStorage WHERE key IN ($placeholders)",
                        MIGRATION_KEYS,
                    ).use { cursor ->
                        val editor = prefs.edit()
                        while (cursor.moveToNext()) {
                            val key = cursor.getString(0) ?: continue
                            val value = cursor.getString(1) ?: continue
                            val existing = prefs.getString(key, null)
                            val shouldImport = existing.isNullOrBlank() ||
                                (key == SavedMarkersRepository.KEY_SAVED_MARKERS && existing.trim() == "[]")
                            if (shouldImport && value.isNotBlank()) {
                                editor.putString(key, value)
                            }
                        }
                        editor.apply()
                    }
                }
            }
        }

        prefs.edit().putString(KEY_MIGRATED, "true").apply()
    }
}
