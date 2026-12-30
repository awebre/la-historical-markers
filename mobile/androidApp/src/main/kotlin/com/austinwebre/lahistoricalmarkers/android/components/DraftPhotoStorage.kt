package com.austinwebre.lahistoricalmarkers.android.components

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Persists local photo copies for offline marker drafts inside app-private filesDir
 * so picked gallery/camera URIs survive process death and permission expiration.
 */
object DraftPhotoStorage {
    private const val DIR_NAME = "draft-photos"

    private fun directory(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    fun fileFor(context: Context, fileName: String): File {
        val safeName = File(fileName).name
        return File(directory(context), safeName)
    }

    fun uriFor(context: Context, fileName: String): Uri? {
        val file = fileFor(context, fileName)
        return if (file.exists()) Uri.fromFile(file) else null
    }

    fun copyFromUri(context: Context, sourceUri: Uri, preferredId: String): String? {
        val cleanId = preferredId.trim().replace('/', '_')
        val fileName = if (cleanId.isEmpty()) "${UUID.randomUUID()}.img" else "$cleanId.img"
        val dest = fileFor(context, fileName)
        return runCatching {
            val bytes = if (sourceUri.scheme == "file") {
                File(sourceUri.path ?: error("Missing path")).readBytes()
            } else {
                context.applicationContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                    ?: error("Unable to open input stream for $sourceUri")
            }
            dest.writeBytes(bytes)
            fileName
        }.getOrNull()
    }

    fun deleteFile(context: Context, fileName: String) {
        if (fileName.isBlank()) return
        runCatching { fileFor(context, fileName).delete() }
    }

    fun deleteFiles(context: Context, fileNames: List<String>) {
        fileNames.forEach { deleteFile(context, it) }
    }
}
