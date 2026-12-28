package com.austinwebre.lahistoricalmarkers.photos

/**
 * Decodes raw image bytes (JPEG, HEIC, PNG, etc.), applies orientation metadata,
 * scales down so the longest edge is at most [maxDimension], and encodes as PNG.
 *
 * Intended to be called off the main thread.
 */
expect fun normalizeImageToPng(rawBytes: ByteArray, maxDimension: Int = 1280): ByteArray
