package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageUtils {

    private const val MAX_IMAGE_DIMENSION = 1600

    suspend fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = max(info.size.width, info.size.height)
                    if (maxDim > MAX_IMAGE_DIMENSION) {
                        val scale = MAX_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                decodeScaledBitmapLegacy(context, uri)
            }
            rawBitmap
        }.getOrNull()
    }

    private fun decodeScaledBitmapLegacy(context: Context, uri: Uri): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        var sampleSize = 1
        val maxDim = max(boundsOptions.outWidth, boundsOptions.outHeight)
        while (maxDim / sampleSize > MAX_IMAGE_DIMENSION) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f

        return if (rotationDegrees != 0f) rotateBitmap(decoded, rotationDegrees) else decoded
    }

    fun rotateBitmap(bitmap: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun cropBitmapNormalized(
        bitmap: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {
        val clampedLeft = left.coerceIn(0f, 0.92f)
        val clampedTop = top.coerceIn(0f, 0.92f)
        val clampedRight = right.coerceIn(clampedLeft + 0.08f, 1f)
        val clampedBottom = bottom.coerceIn(clampedTop + 0.08f, 1f)

        val x = (clampedLeft * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val y = (clampedTop * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val w = ((clampedRight - clampedLeft) * bitmap.width).roundToInt()
            .coerceIn(1, bitmap.width - x)
        val h = ((clampedBottom - clampedTop) * bitmap.height).roundToInt()
            .coerceIn(1, bitmap.height - y)

        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    suspend fun saveThumbnail(context: Context, bitmap: Bitmap): String? =
        saveThumbnailToDir(File(context.filesDir, "scan_thumbs"), "thumb_${System.currentTimeMillis()}.jpg", bitmap)

    suspend fun saveThumbnailForScan(filesDir: File, scanId: String, bitmap: Bitmap): String? =
        saveThumbnailToDir(File(filesDir, "scan_thumbs"), "scan_${scanId}.jpg", bitmap)

    fun resolveThumbnailPath(filesDir: File, scanId: String): String? {
        if (scanId.isBlank()) return null
        val file = File(File(filesDir, "scan_thumbs"), "scan_${scanId}.jpg")
        return if (file.exists()) file.absolutePath else null
    }

    fun deleteThumbnailQuietly(path: String?) {
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
    }

    private suspend fun saveThumbnailToDir(dir: File, fileName: String, bitmap: Bitmap): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                dir.mkdirs()
                val maxThumb = 420
                val scale = (maxThumb.toFloat() / max(bitmap.width, bitmap.height).toFloat()).coerceAtMost(1f)
                val thumb = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                        (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bitmap
                }
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                file.absolutePath
            }.getOrNull()
        }
}
