package com.warmoxygen.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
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
import kotlin.math.atan2
import kotlin.math.roundToInt

data class ImageRecognitionOutcome(
    val parseResult: SmartParseResult,
    val previewBitmap: Bitmap?,
    val photoTimestampUsed: Boolean
)

/**
 * 100% On-device (offline) image recognizer engineered for real WeChat screenshots
 * containing BOTH text messages AND embedded tilted/sideways pulse oximeter photos:
 *
 * 1) Pass 1: Full-res upright ML Kit Chinese+Latin OCR for chat messages & timestamps.
 * 2) Pass 2 (OLED Detector + PCA Deskew + Dark-on-White Polarity Inversion):
 *    - Detects glowing cyan/blue/yellow/red/green OLED oximeter screens against both
 *      pitch-black AND daylight navy-glare oximeter bezels.
 *    - Computes exact PCA principal-axis tilt angle (works for 34°, 44°, 63°, 85°, ANY angle!).
 *    - Snaps each screen dead horizontal across (-θ, -θ+180°, -θ+90°, -θ+270°), generates
 *      high-contrast dark-ink-on-white inverted crops (ML Kit's highest-accuracy domain),
 *      and extracts SpO2 + Heart Rate + a zoomed deskewed crop thumbnail for instant verification!
 */
object ImageOxygenRecognizer {

    private val exifFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    private data class DetectedOledRoi(
        val rect: Rect,
        val pcaAngleDeg: Float,
        val pixelCount: Int
    )

    private data class OledReadResult(
        val spo2: Int?,
        val pulseBpm: Int?,
        val uprightCrop: Bitmap
    )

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
            val isTallScreenshot = (h / w) >= 1.45f

            // Pass 1: Full-res upright OCR for Chinese chat messages & timestamps
            val firstVision = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val pass1Lines = extractNormalizedLines(firstVision, w, h)

            // Detect whether screenshot actually has a phone status bar / WeChat header at top
            val hasTopChrome = isTallScreenshot && detectTopChromeBar(pass1Lines)

            // Pass 2: Locate every oximeter OLED screen (even diagonally tilted 30°-70° or sideways 90°)
            val oledRois = detectOximeterOledRois(bitmap, isTallScreenshot, hasTopChrome)
            val resolvedOledLines = mutableListOf<OcrLineItem>()
            val resolvedOledBoxes = mutableListOf<OcrLineItem>()

            for (roi in oledRois) {
                val normTop = roi.rect.top / h
                val normLeft = roi.rect.left / w
                val normW = roi.rect.width() / w
                // Ignore tiny quoted-reply mini-thumbnails in WeChat (either top-right reply header or small bottom quote box)
                val isTinyQuote = isTallScreenshot && (
                    (hasTopChrome && normTop < 0.16f && normLeft > 0.62f) ||
                        (normW < 0.13f && roi.pixelCount < 115)
                    )
                if (isTinyQuote) continue

                val readResult = readDeskewedOledRoi(recognizer, bitmap, roi)
                val syntheticText = when {
                    readResult.spo2 != null && readResult.pulseBpm != null ->
                        "SpO2 ${readResult.spo2}% PR ${readResult.pulseBpm} bpm"
                    readResult.spo2 != null ->
                        "SpO2 ${readResult.spo2}%"
                    // Even if blurry photo failed digit OCR, emit a needs-confirm oximeter marker with the zoomed crop!
                    roi.pixelCount >= 110 ->
                        "OXIMETER_MANUAL_CHECK"
                    else -> null
                }

                if (syntheticText != null) {
                    val normBox = OcrLineItem(
                        text = syntheticText,
                        left = (roi.rect.left / w).coerceIn(0f, 1f),
                        top = (roi.rect.top / h).coerceIn(0f, 1f),
                        right = (roi.rect.right / w).coerceIn(0f, 1f),
                        bottom = (roi.rect.bottom / h).coerceIn(0f, 1f),
                        cropBitmap = readResult.uprightCrop
                    )
                    resolvedOledLines.add(normBox)
                    resolvedOledBoxes.add(normBox)
                }
            }

            // Suppress noisy raw OCR fragments inside successfully located OLED boxes
            val cleanedPass1 = pass1Lines.filter { line ->
                resolvedOledBoxes.none { box -> iouOrOverlap(line, box) > 0.22f }
            }
            val mergedLines = (cleanedPass1 + resolvedOledLines)
                .sortedWith(compareBy<OcrLineItem>({ it.top }, { it.left }))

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

    private fun detectTopChromeBar(lines: List<OcrLineItem>): Boolean {
        return lines.any {
            it.top < 0.06f && Regex("(?i)(5G|4G|Wi-?Fi|HD|VoLTE|\\d{1,2}:\\d{2}|\\d{2,3}%?)").containsMatchIn(it.text)
        }
    }

    private fun isOledGlowPixel(r: Int, g: Int, b: Int): Boolean {
        val mx = maxOf(r, maxOf(g, b))
        if (mx < 118) return false
        val isCyanBlue = (b >= 135 && b - r >= 26) || (b >= 120 && g >= 130 && r < g - 22)
        val isYellow = (r >= 165 && g >= 140 && b < g - 45)
        val isVividRed = (r >= 190 && g < 80 && b < 80)
        val isVividGreen = (g >= 165 && r < 100 && b < 110)
        return isCyanBlue || isYellow || isVividRed || isVividGreen
    }

    /**
     * Detects glowing pulse oximeter OLED screens (against both pitch-black AND daylight navy-glare bezels)
     * and computes each screen's exact PCA principal-axis tilt angle.
     */
    private fun detectOximeterOledRois(
        bitmap: Bitmap,
        isTallScreenshot: Boolean,
        hasTopChrome: Boolean
    ): List<DetectedOledRoi> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 60 || h < 60) return emptyList()

        val scale = (320f / w).coerceAtMost(1f)
        val sw = (w * scale).toInt().coerceAtLeast(32)
        val sh = (h * scale).toInt().coerceAtLeast(32)
        val small = if (scale < 0.99f) Bitmap.createScaledBitmap(bitmap, sw, sh, true) else bitmap

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        if (small !== bitmap) small.recycle()

        // Only skip top 10% when status bar / WeChat title chrome is actually present;
        // cropped chat screenshots (no status bar) can start with a photo right at y=0!
        val y0 = when {
            !isTallScreenshot -> 0
            hasTopChrome -> (sh * 0.105f).toInt()
            else -> (sh * 0.01f).toInt()
        }
        val y1 = if (isTallScreenshot) (sh * 0.90f).toInt() else sh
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
                if (!isOledGlowPixel(r, g, b)) continue

                // Verify nearby dark OR deep-navy OLED screen background pixel
                var darkOrNavy = 0
                var dy = -6
                while (dy <= 6) {
                    val ny = y + dy
                    if (ny in 0 until sh) {
                        val nRow = ny * sw
                        var dx = -6
                        while (dx <= 6) {
                            val nx = x + dx
                            if (nx in 0 until sw) {
                                val nc = pixels[nRow + nx]
                                val nr = (nc shr 16) and 0xFF
                                val ng = (nc shr 8) and 0xFF
                                val nb = nc and 0xFF
                                val isDark = maxOf(nr, maxOf(ng, nb)) < 82
                                val isNavyScreen = nr < 68 && ng < 125 && nb > nr + 18
                                if (isDark || isNavyScreen) darkOrNavy++
                            }
                            dx += 2
                        }
                    }
                    dy += 2
                }
                if (darkOrNavy >= 2) {
                    mask[rowOff + x] = true
                }
            }
        }

        val visited = BooleanArray(sw * sh)
        val results = mutableListOf<DetectedOledRoi>()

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
                var sumX = 0.0
                var sumY = 0.0
                var sumXX = 0.0
                var sumYY = 0.0
                var sumXY = 0.0

                while (queue.isNotEmpty()) {
                    val idx = queue.removeFirst()
                    val cx = idx % sw
                    val cy = idx / sw
                    count++
                    sumX += cx
                    sumY += cy
                    sumXX += cx.toDouble() * cx
                    sumYY += cy.toDouble() * cy
                    sumXY += cx.toDouble() * cy
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    for (dy in -6..6) {
                        val ny = cy + dy
                        if (ny < y0 || ny >= y1) continue
                        val nRow = ny * sw
                        for (dx in -6..6) {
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

                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                if (count >= 14 && bw >= 4 && bh >= 4 && bw < sw * 0.60f && bh < sh * 0.35f) {
                    val mx = sumX / count
                    val my = sumY / count
                    val varX = sumXX / count - mx * mx
                    val varY = sumYY / count - my * my
                    val covXY = sumXY / count - mx * my
                    val angleDeg = Math.toDegrees(0.5 * atan2(2.0 * covXY, varX - varY)).toFloat()

                    // Square crop centered on OLED cluster so arbitrary diagonal rotation never clips corners
                    val centerX = (mx / scale).roundToInt()
                    val centerY = (my / scale).roundToInt()
                    val half = ((maxOf(bw, bh) * 0.72f) / scale).roundToInt() + 14
                    val rect = Rect(
                        (centerX - half).coerceIn(0, w - 1),
                        (centerY - half).coerceIn(0, h - 1),
                        (centerX + half).coerceIn(1, w),
                        (centerY + half).coerceIn(1, h)
                    )
                    if (rect.width() >= 20 && rect.height() >= 20) {
                        results.add(DetectedOledRoi(rect, angleDeg, count))
                    }
                }
            }
        }

        return results
            .sortedByDescending { it.pixelCount }
            .take(6)
            .sortedBy { it.rect.top }
    }

    /**
     * Deskews a detected OLED ROI using its exact PCA tilt angle across 4 cardinal orientations
     * (-θ, -θ+180°, -θ+90°, -θ+270°), testing BOTH dark-text-on-pure-white inverted crops AND
     * natural upscaled crops so diagonal & sideways oximeter displays read reliably!
     */
    private suspend fun readDeskewedOledRoi(
        recognizer: TextRecognizer,
        source: Bitmap,
        roi: DetectedOledRoi
    ): OledReadResult {
        val crop = runCatching {
            Bitmap.createBitmap(source, roi.rect.left, roi.rect.top, roi.rect.width(), roi.rect.height())
        }.getOrNull() ?: return OledReadResult(null, null, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))

        val baseSide = maxOf(crop.width, crop.height).coerceAtLeast(1)
        val scaleFactor = (360f / baseSide).coerceIn(2.0f, 5.0f)
        val targetSide = (baseSide * scaleFactor).toInt().coerceIn(240, 520)

        // Exact 4 deskewed angles aligned to the OLED rectangle's principal axes
        val baseAngle = -roi.pcaAngleDeg
        val candidateAngles = listOf(
            baseAngle,
            baseAngle + 180f,
            baseAngle + 90f,
            baseAngle + 270f
        )

        data class ScoredCandidate(
            val score: Int,
            val spo2: Int,
            val pulse: Int?,
            val uprightPreview: Bitmap
        )

        var best: ScoredCandidate? = null
        var fallbackPreview: Bitmap? = null

        try {
            for (angle in candidateAngles) {
                val deskewedNatural = renderDeskewedCrop(crop, angle, targetSide)
                if (fallbackPreview == null) {
                    fallbackPreview = deskewedNatural.copy(Bitmap.Config.ARGB_8888, false)
                }

                // Variant 1: Inverted Black-Digits-on-White-Paper (ML Kit's highest-accuracy domain!)
                val darkOnWhite = createDarkDigitsOnWhiteBitmap(deskewedNatural, cyanFocused = false)
                // Variant 2: Cyan/Blue-Channel Black-on-White (strips yellow header clutter & glare!)
                val cyanDarkOnWhite = createDarkDigitsOnWhiteBitmap(deskewedNatural, cyanFocused = true)

                val variants = listOf(darkOnWhite, cyanDarkOnWhite, deskewedNatural)
                var angleMatchedHigh = false

                for (variant in variants) {
                    val vision = recognizer.process(InputImage.fromBitmap(variant, 0)).await()
                    val lines = extractNormalizedLines(vision, variant.width.toFloat(), variant.height.toFloat())
                    if (lines.isEmpty()) continue

                    val draft = SmartOxygenParser.parseOximeterFromLines(lines)
                    if (draft != null) {
                        val rawJoined = lines.joinToString(" ") { it.text }
                        var score = 15
                        if (draft.spo2 in 80..100) score += 18
                        if (draft.pulseBpm != null && draft.pulseBpm in 45..165) score += 30
                        if (Regex("(?i)(sp\\s*[o0]\\s*[2₂]|pr\\s*bpm|\\bpr\\b)").containsMatchIn(rawJoined)) score += 25
                        // Bonus when yellow header is physically above cyan digits (upright orientation on Medisana!)
                        if (isYellowAboveCyan(deskewedNatural)) score += 12

                        if (best == null || score > best!!.score) {
                            best?.uprightPreview?.recycle()
                            best = ScoredCandidate(
                                score = score,
                                spo2 = draft.spo2,
                                pulse = draft.pulseBpm,
                                uprightPreview = deskewedNatural.copy(Bitmap.Config.ARGB_8888, false)
                            )
                        }
                        if (score >= 65) {
                            angleMatchedHigh = true
                            break
                        }
                    }
                }

                darkOnWhite.recycle()
                cyanDarkOnWhite.recycle()
                deskewedNatural.recycle()

                if (angleMatchedHigh) break
            }
        } finally {
            crop.recycle()
        }

        val finalBest = best
        return if (finalBest != null) {
            fallbackPreview?.recycle()
            OledReadResult(
                spo2 = finalBest.spo2,
                pulseBpm = finalBest.pulse,
                uprightCrop = createSmallCropThumb(finalBest.uprightPreview)
            )
        } else {
            val preview = fallbackPreview ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            OledReadResult(
                spo2 = null,
                pulseBpm = null,
                uprightCrop = createSmallCropThumb(preview)
            )
        }
    }

    private fun renderDeskewedCrop(src: Bitmap, angleDeg: Float, targetSide: Int): Bitmap {
        val out = Bitmap.createBitmap(targetSide, targetSide, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        val scale = targetSide.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1)
        val matrix = Matrix().apply {
            postTranslate(-src.width / 2f, -src.height / 2f)
            postRotate(angleDeg)
            postScale(scale, scale)
            postTranslate(targetSide / 2f, targetSide / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, matrix, paint)
        return out
    }

    /**
     * Converts bright glowing OLED digits into crisp BLACK text on a PURE WHITE background
     * using adaptive percentile contrast so ML Kit reads small 7-segment / OLED digits cleanly.
     */
    private fun createDarkDigitsOnWhiteBitmap(src: Bitmap, cyanFocused: Boolean): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val scores = IntArray(w * h)
        var maxScore = 1
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val s = if (cyanFocused) {
                // Boost bright cyan/blue digits while suppressing yellow/brown background
                val cyanStrength = ((b + g) / 2 - (r * 0.45f).toInt()).coerceAtLeast(0)
                val brightBonus = if (b >= 145 && g >= 145) 70 else 0
                (cyanStrength + brightBonus).coerceIn(0, 255)
            } else {
                // Max-RGB luminous projection captures cyan, yellow, red, green, white OLEDs alike
                maxOf(r, maxOf(g, b))
            }
            scores[i] = s
            if (s > maxScore) maxScore = s
        }

        val threshold = (maxScore * (if (cyanFocused) 0.56f else 0.60f)).toInt().coerceIn(70, 210)
        val outPixels = IntArray(w * h)
        for (i in scores.indices) {
            val s = scores[i]
            // Smooth dark-on-white inversion (digit strokes -> black 0, background -> pure white 255)
            val ink = (255 - ((s - (threshold - 28)) * 4.5f).toInt()).coerceIn(0, 255)
            outPixels[i] = (0xFF shl 24) or (ink shl 16) or (ink shl 8) or ink
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Medisana & similar dual-color OLED oximeters place yellow headers (%SpO2 / PRbpm)
     * in the upper half and cyan digits in the middle/lower half when upright.
     */
    private fun isYellowAboveCyan(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        var yellowY = 0.0
        var yellowN = 0
        var cyanY = 0.0
        var cyanN = 0
        val step = (minOf(w, h) / 40).coerceAtLeast(2)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bmp.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r >= 155 && g >= 135 && b < g - 40) {
                    yellowY += y
                    yellowN++
                } else if (b >= 145 && g >= 130 && r < b - 25) {
                    cyanY += y
                    cyanN++
                }
                x += step
            }
            y += step
        }
        return yellowN >= 4 && cyanN >= 8 && (yellowY / yellowN) < (cyanY / cyanN)
    }

    private fun createSmallCropThumb(src: Bitmap): Bitmap {
        val maxSide = 180
        val scale = minOf(maxSide.toFloat() / src.width, maxSide.toFloat() / src.height, 1f)
        if (scale >= 0.99f) return src
        val scaled = Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== src) src.recycle()
        return scaled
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

    private fun iouOrOverlap(a: OcrLineItem, b: OcrLineItem): Float {
        val xOverlap = (minOf(a.right, b.right) - maxOf(a.left, b.left)).coerceAtLeast(0f)
        val yOverlap = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
        val inter = xOverlap * yOverlap
        if (inter <= 0f) return 0f
        val minArea = minOf(a.width * a.height, b.width * b.height).coerceAtLeast(1e-6f)
        return inter / minArea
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
