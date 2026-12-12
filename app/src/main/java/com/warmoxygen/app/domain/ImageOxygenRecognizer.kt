package com.warmoxygen.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
 * 100% On-device (offline) image recognizer upgraded for:
 * - Mixed WeChat screenshots containing BOTH chat text bubbles AND embedded oximeter photos
 * - Direct photos of glowing red/blue/yellow LED/OLED pulse oximeters
 *
 * Uses two-pass spatial fusion:
 *   Pass 1: High-res standard ML Kit Chinese+Latin OCR (captures crisp chat text, timestamps, and bright displays)
 *   Pass 2: Max-RGB luminance-projected high-contrast OCR (rescues glowing red/blue LED oximeter digits
 *           that fade in standard grayscale) and merges any missed numeric lines by 2D bounding box!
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
            sourceHint = "截图智能识别"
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
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()
            val isTallScreenshot = (h / w) >= 1.55f

            // Pass 1: Standard full-resolution OCR with exact 2D coordinates
            val firstVision = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val pass1Lines = extractNormalizedLines(firstVision, w, h)

            // Pass 2: Max-RGB LED digit enhancement pass (turns dim red/cyan/yellow oximeter LEDs into crisp white)
            val ledEnhanced = createMaxRgbLedEnhancedBitmap(bitmap)
            val secondVision = recognizer.process(InputImage.fromBitmap(ledEnhanced, 0)).await()
            val pass2Lines = extractNormalizedLines(secondVision, ledEnhanced.width.toFloat(), ledEnhanced.height.toFloat())
            if (ledEnhanced !== bitmap) ledEnhanced.recycle()

            // Fuse Pass 1 (all crisp text) + any newly discovered numeric/oximeter lines from Pass 2
            val mergedLines = mergeSpatialOcrPasses(pass1Lines, pass2Lines)

            val parsed = SmartOxygenParser.parseOcrLayout(
                lines = mergedLines,
                isTallScreenshot = isTallScreenshot,
                fallbackDate = fallbackDate,
                fallbackTime = fallbackTime,
                sourceHint = if (isTallScreenshot) "聊天截图识别" else sourceHint
            )

            ImageRecognitionOutcome(
                parseResult = parsed,
                previewBitmap = createThumbnail(bitmap),
                photoTimestampUsed = photoTimestampUsed
            )
        } finally {
            recognizer.close()
        }
    }

    private fun extractNormalizedLines(visionText: Text, imgW: Float, imgH: Float): List<OcrLineItem> {
        val result = mutableListOf<OcrLineItem>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val txt = line.text.trim()
                if (txt.isBlank()) continue
                val box = line.boundingBox
                if (box != null) {
                    result.add(
                        OcrLineItem(
                            text = txt,
                            left = (box.left / imgW).coerceIn(0f, 1f),
                            top = (box.top / imgH).coerceIn(0f, 1f),
                            right = (box.right / imgW).coerceIn(0f, 1f),
                            bottom = (box.bottom / imgH).coerceIn(0f, 1f)
                        )
                    )
                }
            }
        }
        return result.sortedWith(compareBy<OcrLineItem>({ it.top }, { it.left }))
    }

    /**
     * Merges Pass 1 lines with Pass 2 LED-boosted lines.
     * Pass 2 lines are added ONLY when they contain numeric/oximeter readouts and don't heavily overlap Pass 1 boxes,
     * so clean Chinese chat text from Pass 1 is never corrupted while faint embedded oximeter numbers are rescued!
     */
    private fun mergeSpatialOcrPasses(
        pass1: List<OcrLineItem>,
        pass2: List<OcrLineItem>
    ): List<OcrLineItem> {
        val merged = pass1.toMutableList()
        val numericOrOximeter = Regex("(?i)(\\d{2,3}|sp\\s*[o0]\\s*[2₂]|\\bpr\\b|bpm)")

        for (candidate in pass2) {
            if (!numericOrOximeter.containsMatchIn(candidate.text)) continue
            val overlapsExisting = merged.any { existing ->
                iouOrOverlap(existing, candidate) > 0.35f
            }
            if (!overlapsExisting) {
                merged.add(candidate)
            }
        }
        return merged.sortedWith(compareBy<OcrLineItem>({ it.top }, { it.left }))
    }

    private fun iouOrOverlap(a: OcrLineItem, b: OcrLineItem): Float {
        val xOverlap = (minOf(a.right, b.right) - maxOf(a.left, b.left)).coerceAtLeast(0f)
        val yOverlap = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
        val inter = xOverlap * yOverlap
        if (inter <= 0f) return 0f
        val minArea = minOf(a.width * a.height, b.width * b.height).coerceAtLeast(1e-6f)
        return inter / minArea
    }

    /**
     * Projects each pixel to max(R, G, B) with strong contrast curve:
     * Red LED digits (230, 30, 30) on black OLED look dark in normal grayscale (~70),
     * but max(R, G, B) = 230 makes glowing red, blue, green, yellow, and cyan oximeter digits razor-sharp white!
     */
    private fun createMaxRgbLedEnhancedBitmap(src: Bitmap): Bitmap {
        // Cap enhanced pass at 1400px max side so pixel loop runs in <45ms on-device
        val maxSide = 1400
        val scale = minOf(maxSide.toFloat() / src.width, maxSide.toFloat() / src.height, 1f)
        val working = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            src
        }

        val w = working.width
        val h = working.height
        val pixels = IntArray(w * h)
        working.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val maxCh = maxOf(r, maxOf(g, b))
            // High-contrast S-like stretch around mid-tone so glowing LEDs pop brightly
            val boosted = ((maxCh - 90) * 1.95f + 128f).toInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (boosted shl 16) or (boosted shl 8) or boosted
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        if (working !== src) working.recycle()
        return out
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        // Keep higher resolution (up to 2600px) so embedded oximeter thumbnails inside tall WeChat screenshots stay sharp
        var sampleSize = 1
        while (maxDim / sampleSize > 2600) {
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
