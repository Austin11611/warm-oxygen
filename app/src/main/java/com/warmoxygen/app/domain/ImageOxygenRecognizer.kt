package com.warmoxygen.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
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
import java.util.ArrayDeque

data class ImageRecognitionOutcome(
    val parseResult: SmartParseResult,
    val previewBitmap: Bitmap?,
    val photoTimestampUsed: Boolean
)

/**
 * 100% On-device (offline) image recognizer engineered for real WeChat screenshots
 * containing BOTH text messages AND embedded sideways/rotated pulse oximeter photos:
 *
 * 1) Pass 1: Full-res upright ML Kit Chinese+Latin OCR for chat messages & timestamps.
 * 2) Pass 2 (OLED Auto-Crop + 4-Way Rotation): Automatically locates glowing dark-bezel
 *    oximeter OLED rectangles (e.g. Medisana / Yuwell / Contec), crops them at full resolution,
 *    upscales 3x-4x, boosts glowing cyan/yellow/red LED digits via Max-RGB projection, and runs
 *    ML Kit across 0/90/180/270 degrees so sideways oximeter screens read SpO2 + PR accurately!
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
            val isTallScreenshot = (h / w) >= 1.50f

            // Pass 1: Standard full-resolution OCR for upright Chinese chat messages & timestamps
            val firstVision = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val pass1Lines = extractNormalizedLines(firstVision, w, h)

            // Pass 2: Automatically detect embedded oximeter OLED screens, upscale & run 4-way rotation OCR!
            val oledRois = detectOximeterOledRois(bitmap, isTallScreenshot)
            val resolvedOledLines = mutableListOf<OcrLineItem>()
            val resolvedOledBoxes = mutableListOf<OcrLineItem>()

            for (roi in oledRois) {
                val readDraft = readRotatedOledRoi(recognizer, bitmap, roi)
                if (readDraft != null) {
                    val normBox = OcrLineItem(
                        text = buildSyntheticOximeterText(readDraft.spo2, readDraft.pulseBpm),
                        left = (roi.left / w).coerceIn(0f, 1f),
                        top = (roi.top / h).coerceIn(0f, 1f),
                        right = (roi.right / w).coerceIn(0f, 1f),
                        bottom = (roi.bottom / h).coerceIn(0f, 1f)
                    )
                    resolvedOledLines.add(normBox)
                    resolvedOledBoxes.add(normBox)
                }
            }

            // Remove noisy upright OCR fragments inside successfully decoded OLED screen boxes, then inject clean OLED readouts
            val cleanedPass1 = pass1Lines.filter { line ->
                resolvedOledBoxes.none { box -> iouOrOverlap(line, box) > 0.25f }
            }
            var mergedLines = (cleanedPass1 + resolvedOledLines)
                .sortedWith(compareBy<OcrLineItem>({ it.top }, { it.left }))

            // Pass 3 fallback: if no OLED ROI yielded a reading, run full-image Max-RGB boost pass
            if (resolvedOledLines.isEmpty()) {
                val ledEnhanced = createMaxRgbLedEnhancedBitmap(bitmap, maxSide = 1400)
                val secondVision = recognizer.process(InputImage.fromBitmap(ledEnhanced, 0)).await()
                val pass2Lines = extractNormalizedLines(
                    secondVision,
                    ledEnhanced.width.toFloat(),
                    ledEnhanced.height.toFloat()
                )
                if (ledEnhanced !== bitmap) ledEnhanced.recycle()
                mergedLines = mergeSpatialOcrPasses(mergedLines, pass2Lines)
            }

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

    /**
     * Detects glowing dark-bezel pulse oximeter OLED rectangles inside either a WeChat screenshot
     * or a direct camera photo. Tested against real Medisana / Yuwell / Contec screenshots.
     */
    private fun detectOximeterOledRois(bitmap: Bitmap, isTallScreenshot: Boolean): List<Rect> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 60 || h < 60) return emptyList()

        val scale = (260f / w).coerceAtMost(1f)
        val sw = (w * scale).toInt().coerceAtLeast(32)
        val sh = (h * scale).toInt().coerceAtLeast(32)
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, sw, sh, true) else bitmap

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()

        val y0 = if (isTallScreenshot) (sh * 0.11f).toInt() else 0
        val y1 = if (isTallScreenshot) (sh * 0.89f).toInt() else sh
        val x0 = if (isTallScreenshot) (sw * 0.14f).toInt() else 0
        val x1 = if (isTallScreenshot) (sw * 0.92f).toInt() else sw

        val mask = BooleanArray(sw * sh)
        for (y in y0 until y1) {
            val rowOff = y * sw
            for (x in x0 until x1) {
                val c = pixels[rowOff + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val mx = maxOf(r, maxOf(g, b))
                val mn = minOf(r, minOf(g, b))
                val sat = if (mx > 0) (mx - mn).toFloat() / mx else 0f

                // Glowing colored OLED digits (cyan, yellow, red, green, blue) OR bright white OLED digits
                val isGlowingDigitPixel = (mx >= 120 && sat >= 0.36f) || (mx >= 215 && mn >= 185)
                if (!isGlowingDigitPixel) continue

                // Verify nearby dark OLED screen background pixels so we ignore bright white chat bubbles!
                var darkCount = 0
                var dy = -4
                while (dy <= 4) {
                    val ny = y + dy
                    if (ny in 0 until sh) {
                        val nRow = ny * sw
                        var dx = -4
                        while (dx <= 4) {
                            val nx = x + dx
                            if (nx in 0 until sw) {
                                val nc = pixels[nRow + nx]
                                val nmx = maxOf((nc shr 16) and 0xFF, maxOf((nc shr 8) and 0xFF, nc and 0xFF))
                                if (nmx < 65) darkCount++
                            }
                            dx += 2
                        }
                    }
                    dy += 2
                }
                if (darkCount >= 2) {
                    mask[rowOff + x] = true
                }
            }
        }

        // Connected-component clustering with 5px neighborhood dilation
        val visited = BooleanArray(sw * sh)
        data class CandidateRoi(val count: Int, val rect: Rect)
        val candidates = mutableListOf<CandidateRoi>()

        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val startIdx = y * sw + x
                if (!mask[startIdx] || visited[startIdx]) continue

                val queue = ArrayDeque<Int>()
                queue.add(startIdx)
                visited[startIdx] = true
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var count = 0

                while (queue.isNotEmpty()) {
                    val idx = queue.removeFirst()
                    val cx = idx % sw
                    val cy = idx / sw
                    count++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (dy in -5..5) {
                        val ny = cy + dy
                        if (ny < y0 || ny >= y1) continue
                        val nRow = ny * sw
                        for (dx in -5..5) {
                            val nx = cx + dx
                            if (nx < x0 || nx >= x1) continue
                            val nIdx = nRow + nx
                            if (mask[nIdx] && !visited[nIdx]) {
                                visited[nIdx] = true
                                queue.add(nIdx)
                            }
                        }
                    }
                }

                val boxW = maxX - minX + 1
                val boxH = maxY - minY + 1
                // Oximeter OLED cluster has meaningful pixel density and reasonable aspect ratio
                val plausibleSize = count >= 10 && boxW >= 4 && boxH >= 4 && boxW < sw * 0.75f && boxH < sh * 0.45f
                if (plausibleSize) {
                    val padX = maxOf(14, ((boxW * 0.50f) / scale).toInt())
                    val padY = maxOf(14, ((boxH * 0.50f) / scale).toInt())
                    val rect = Rect(
                        ((minX / scale).toInt() - padX).coerceIn(0, w - 1),
                        ((minY / scale).toInt() - padY).coerceIn(0, h - 1),
                        ((maxX / scale).toInt() + padX).coerceIn(1, w),
                        ((maxY / scale).toInt() + padY).coerceIn(1, h)
                    )
                    if (rect.width() >= 20 && rect.height() >= 20) {
                        candidates.add(CandidateRoi(count, rect))
                    }
                }
            }
        }

        return candidates
            .sortedByDescending { it.count }
            .take(5)
            .map { it.rect }
            .sortedBy { it.top }
    }

    /**
     * Crops a detected oximeter OLED ROI at full resolution, upscales for tiny chat thumbnails,
     * and tests 0/90/180/270 degree rotations (both natural & Max-RGB enhanced) to accurately
     * read sideways Medisana / Yuwell / Contec pulse oximeter screens!
     */
    private suspend fun readRotatedOledRoi(
        recognizer: TextRecognizer,
        source: Bitmap,
        roi: Rect
    ): ParsedOxygenDraft? {
        val crop = runCatching {
            Bitmap.createBitmap(source, roi.left, roi.top, roi.width(), roi.height())
        }.getOrNull() ?: return null

        // Upscale small thumbnail crops so digits are crisp (~280px+ on shorter side)
        val minDim = minOf(crop.width, crop.height).coerceAtLeast(1)
        val upscaleFactor = (260f / minDim).coerceIn(1.5f, 4.5f)
        val upscaled = Bitmap.createScaledBitmap(
            crop,
            (crop.width * upscaleFactor).toInt().coerceAtLeast(1),
            (crop.height * upscaleFactor).toInt().coerceAtLeast(1),
            true
        )
        if (upscaled !== crop) crop.recycle()

        val enhanced = createMaxRgbLedEnhancedBitmap(upscaled, maxSide = 720)

        data class ScoredRead(val score: Int, val draft: ParsedOxygenDraft)
        var best: ScoredRead? = null

        // Order: 90° CW first if crop is taller than wide (common sideways finger-clip photo!), then 270°, 0°, 180°
        val rotations = if (upscaled.height > upscaled.width) {
            listOf(90, 270, 0, 180)
        } else {
            listOf(0, 90, 270, 180)
        }

        try {
            for (deg in rotations) {
                for (bmp in listOf(enhanced, upscaled)) {
                    val rotated = rotateBitmap(bmp, deg)
                    val vision = recognizer.process(InputImage.fromBitmap(rotated, 0)).await()
                    val lines = extractNormalizedLines(vision, rotated.width.toFloat(), rotated.height.toFloat())
                    if (rotated !== bmp) rotated.recycle()

                    if (lines.isEmpty()) continue
                    val draft = SmartOxygenParser.parseOximeterFromLines(lines)
                    if (draft != null) {
                        val rawJoined = lines.joinToString(" ") { it.text }
                        var score = 10
                        if (draft.spo2 in 82..100) score += 15
                        if (draft.pulseBpm != null && draft.pulseBpm in 45..160) score += 25
                        if (Regex("(?i)(sp\\s*[o0]\\s*[2₂]|pr\\s*bpm|\\bpr\\b)").containsMatchIn(rawJoined)) score += 30
                        if (best == null || score > best!!.score) {
                            best = ScoredRead(score, draft)
                        }
                        // Early exit once we have a high-confidence SpO2 + PR match!
                        if (score >= 50) {
                            return best!!.draft
                        }
                    }
                }
            }
        } finally {
            enhanced.recycle()
            upscaled.recycle()
        }

        return best?.draft
    }

    private fun buildSyntheticOximeterText(spo2: Int, pulseBpm: Int?): String {
        return if (pulseBpm != null) {
            "SpO2 $spo2% PR $pulseBpm bpm"
        } else {
            "SpO2 $spo2%"
        }
    }

    private fun rotateBitmap(src: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return src
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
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

    private fun createMaxRgbLedEnhancedBitmap(src: Bitmap, maxSide: Int): Bitmap {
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
            val boosted = ((maxCh - 85) * 2.0f + 128f).toInt().coerceIn(0, 255)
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
        var sampleSize = 1
        while (maxDim / sampleSize > 2800) {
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
