package com.warmoxygen.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ImageRecognitionOutcome(
    val parseResult: SmartParseResult,
    val previewBitmap: Bitmap?,
    val photoTimestampUsed: Boolean
)

/**
 * 100% On-device (offline) image recognizer for:
 * - Photos of pulse oximeters / bedside monitors sent via WeChat
 * - Screenshots of family WeChat conversations
 * Includes EXIF capture-time fallback & high-contrast retry for glowing LED oximeter digits.
 */
object ImageOxygenRecognizer {

    private val exifFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    suspend fun recognizeFromUri(
        context: Context,
        uri: Uri
    ): ImageRecognitionOutcome = withContext(Dispatchers.IO) {
        val (photoDate, photoTime, hasPhotoTs) = extractPhotoDateTime(context, uri)
        val bitmap = decodeOrientedBitmap(context, uri)
            ?: return@withContext ImageRecognitionOutcome(
                parseResult = SmartParseResult("", emptyList(), "图片识别"),
                previewBitmap = null,
                photoTimestampUsed = false
            )

        recognizeBitmap(
            bitmap = bitmap,
            fallbackDate = photoDate,
            fallbackTime = photoTime,
            photoTimestampUsed = hasPhotoTs,
            sourceHint = "图片识别"
        )
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        fallbackDate: LocalDate = LocalDate.now(),
        fallbackTime: LocalTime = LocalTime.now(),
        photoTimestampUsed: Boolean = false,
        sourceHint: String = "拍照识图"
    ): ImageRecognitionOutcome = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        try {
            // Pass 1: Standard image recognition
            val firstText = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val orderedFirst = extractOrderedLines(firstText)
            val firstParsed = SmartOxygenParser.parse(
                rawInput = orderedFirst,
                fallbackDate = fallbackDate,
                fallbackTime = fallbackTime,
                sourceHint = sourceHint
            )
            if (firstParsed.drafts.isNotEmpty()) {
                return@withContext ImageRecognitionOutcome(
                    parseResult = firstParsed,
                    previewBitmap = createThumbnail(bitmap),
                    photoTimestampUsed = photoTimestampUsed
                )
            }

            // Pass 2: High-contrast boost for glowing LED/OLED oximeter digits
            val boosted = boostContrastForLedDigits(bitmap)
            val secondText = recognizer.process(InputImage.fromBitmap(boosted, 0)).await()
            val orderedSecond = extractOrderedLines(secondText)
            val combinedText = if (orderedSecond.isNotBlank()) orderedSecond else orderedFirst
            val secondParsed = SmartOxygenParser.parse(
                rawInput = combinedText,
                fallbackDate = fallbackDate,
                fallbackTime = fallbackTime,
                sourceHint = sourceHint
            )
            if (boosted !== bitmap) boosted.recycle()

            ImageRecognitionOutcome(
                parseResult = secondParsed,
                previewBitmap = createThumbnail(bitmap),
                photoTimestampUsed = photoTimestampUsed
            )
        } finally {
            recognizer.close()
        }
    }

    private fun extractOrderedLines(visionText: Text): String {
        val lines = visionText.textBlocks
            .flatMap { it.lines }
            .sortedWith(
                compareBy<Text.Line>(
                    { (it.boundingBox?.top ?: 0) / 28 }, // group roughly same horizontal row
                    { it.boundingBox?.left ?: 0 }
                )
            )
        return if (lines.isNotEmpty()) {
            lines.joinToString("\n") { it.text.trim() }
        } else {
            visionText.text
        }
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxDim / sampleSize > 1600) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val rotation = readExifRotation(context, uri)
        if (rotation == 0f) return raw

        val matrix = Matrix().apply { postRotate(rotation) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    private fun readExifRotation(context: Context, uri: Uri): Float {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
    }

    private fun extractPhotoDateTime(context: Context, uri: Uri): Triple<LocalDate, LocalTime, Boolean> {
        // 1. Try EXIF DateTimeOriginal / DateTime
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (!rawDate.isNullOrBlank()) {
                    val ldt = LocalDateTime.parse(rawDate.trim(), exifFormatter)
                    return Triple(ldt.toLocalDate(), ldt.toLocalTime(), true)
                }
            }
        }

        // 2. Try MediaStore / Document last_modified timestamp (useful for WeChat saved photos)
        runCatching {
            context.contentResolver.query(uri, arrayOf("last_modified", OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val modIdx = cursor.getColumnIndex("last_modified")
                        if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                            val millis = cursor.getLong(modIdx)
                            if (millis > 1_600_000_000_000L) {
                                val ldt = Instant.ofEpochMilli(millis)
                                    .atZone(ZoneId.systemDefault())
                                    .toLocalDateTime()
                                return Triple(ldt.toLocalDate(), ldt.toLocalTime(), true)
                            }
                        }
                    }
                }
        }

        return Triple(LocalDate.now(), LocalTime.now(), false)
    }

    private fun boostContrastForLedDigits(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val contrast = 1.65f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun createThumbnail(src: Bitmap): Bitmap {
        val maxSide = 480
        val scale = minOf(maxSide.toFloat() / src.width, maxSide.toFloat() / src.height, 1f)
        if (scale >= 0.99f) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }
}
