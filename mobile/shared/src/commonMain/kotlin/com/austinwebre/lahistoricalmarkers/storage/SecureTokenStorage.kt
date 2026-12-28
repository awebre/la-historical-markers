package com.austinwebre.lahistoricalmarkers.storage

interface SecureTokenStorage {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun delete(key: String)
}

class InMemorySecureTokenStorage : SecureTokenStorage {
    private val map = mutableMapOf<String, String>()

    override fun read(key: String): String? = map[key]

    override fun write(key: String, value: String) {
        map[key] = value
    }

    override fun delete(key: String) {
        map.remove(key)
    }
}
