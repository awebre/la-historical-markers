package com.austinwebre.lahistoricalmarkers.photos

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.autoreleasepool
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy
import kotlin.math.max
import kotlin.math.round

@OptIn(ExperimentalForeignApi::class)
fun nsDataToByteArray(data: NSData): ByteArray {
    val length = data.length.toInt()
    if (length <= 0) return ByteArray(0)
    val bytes = ByteArray(length)
    val src = data.bytes ?: return ByteArray(0)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, data.length)
    }
    return bytes
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
fun byteArrayToNSData(bytes: ByteArray): NSData {
    if (bytes.isEmpty()) return NSData()
    return bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.convert())
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun normalizeImageToPng(rawBytes: ByteArray, maxDimension: Int): ByteArray = autoreleasepool {
    val nsData = byteArrayToNSData(rawBytes)
    val image = UIImage.imageWithData(nsData)
        ?: error("Unable to decode UIImage from ${rawBytes.size} bytes")

    val (width, height) = image.size.useContents { width to height }
    val longest = max(width, height)
    val scaleFactor = if (maxDimension > 0 && longest > maxDimension.toDouble()) {
        maxDimension.toDouble() / longest
    } else {
        1.0
    }

    val targetWidth = max(1.0, round(width * scaleFactor))
    val targetHeight = max(1.0, round(height * scaleFactor))

    val format = UIGraphicsImageRendererFormat.defaultFormat()
    format.scale = 1.0
    val renderer = UIGraphicsImageRenderer(
        size = CGSizeMake(targetWidth, targetHeight),
        format = format,
    )
    // UIImage.drawInRect automatically bakes UIImage.imageOrientation into upright pixels.
    val normalized = renderer.imageWithActions { _ ->
        image.drawInRect(CGRectMake(0.0, 0.0, targetWidth, targetHeight))
    }

    val pngData = UIImagePNGRepresentation(normalized)
        ?: error("Failed to encode UIImage to PNG")
    nsDataToByteArray(pngData)
}

/**
 * Convenience bridge for Swift callers: passes [NSData] directly without a Swift byte loop,
 * performing the `memcpy` + PNG normalization off the main thread inside [PhotoUploadManager].
 */
object IosPhotoBridge {
    fun addPhotoData(
        manager: PhotoUploadManager,
        id: String,
        localIdentifier: String,
        data: NSData,
    ) {
        manager.addPhoto(id = id, localIdentifier = localIdentifier) {
            nsDataToByteArray(data)
        }
    }
}
