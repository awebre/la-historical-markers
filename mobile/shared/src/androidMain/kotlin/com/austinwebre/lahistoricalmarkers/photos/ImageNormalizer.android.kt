package com.austinwebre.lahistoricalmarkers.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

actual fun normalizeImageToPng(rawBytes: ByteArray, maxDimension: Int): ByteArray {
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(rawBytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)

    var sampleSize = 1
    val maxOrig = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
    while (maxOrig > 0 && maxOrig / sampleSize > maxDimension) {
        sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
        ?: error("Unable to decode image bytes (${rawBytes.size} bytes)")

    val matrix = Matrix()
    var needsTransform = false

    val longestDecoded = maxOf(decoded.width, decoded.height)
    if (longestDecoded > maxDimension && maxDimension > 0) {
        val scale = maxDimension.toFloat() / longestDecoded.toFloat()
        matrix.postScale(scale, scale)
        needsTransform = true
    }

    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> {
            matrix.postRotate(90f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_ROTATE_180 -> {
            matrix.postRotate(180f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> {
            matrix.postRotate(270f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
            matrix.postScale(-1f, 1f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            matrix.postScale(1f, -1f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
            needsTransform = true
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
            needsTransform = true
        }
    }

    val finalBitmap = if (needsTransform) {
        val transformed = Bitmap.createBitmap(
            decoded,
            0,
            0,
            decoded.width,
            decoded.height,
            matrix,
            true,
        )
        if (transformed !== decoded) {
            decoded.recycle()
        }
        transformed
    } else {
        decoded
    }

    val out = ByteArrayOutputStream()
    finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    finalBitmap.recycle()
    return out.toByteArray()
}
