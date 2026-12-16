package com.warmoxygen.app.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Generates a warm, editorial-grade high-resolution PNG report containing BOTH:
 * 1) SpO2 Trend Curve Chart (Pre- vs Post-Oxygen + warm gain ribbon + comfort band + medication markers)
 * 2) Heart Rate Trend Curve Chart (Pre- vs Post-Oxygen + 60-100 resting band)
 * Ready for one-tap sharing to WeChat family groups or saving to the phone gallery.
 */
object ChartReportExporter {

    private val colCanvas = Color.parseColor("#FAF5EF")
    private val colCard = Color.parseColor("#FFFDF9")
    private val colSurfaceSoft = Color.parseColor("#F4EAE0")
    private val colBorder = Color.parseColor("#EBDED0")
    private val colDivider = Color.parseColor("#EFE4D7")
    private val colInkPrimary = Color.parseColor("#2E241E")
    private val colInkSecondary = Color.parseColor("#6B5A4F")
    private val colInkMuted = Color.parseColor("#8C7B70")
    private val colPre = Color.parseColor("#6E8077")
    private val colPost = Color.parseColor("#C85F42")
    private val colPostBright = Color.parseColor("#D97254")
    private val colPulse = Color.parseColor("#B34436")
    private val colPositive = Color.parseColor("#3E6F50")
    private val colPositiveSoft = Color.parseColor("#E9F3EC")
    private val colComfortBand = Color.parseColor("#183E6F50")
    private val colRibbonTop = Color.parseColor("#47E5A46A")
    private val colRibbonBottom = Color.parseColor("#14D97254")

    fun renderCombinedCurvesBitmap(
        summaries: List<DailyOxygenSummary>,
        rangeLabel: String
    ): Bitmap {
        val w = 1080
        val h = 1780
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colCanvas)

        val pad = 48f
        val contentW = w - pad * 2f

        // 1. Warm Header
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38D97254") }
        canvas.drawCircle(pad + 28f, 88f, 28f, orbPaint)
        orbPaint.color = colPost
        canvas.drawCircle(pad + 28f, 88f, 14f, orbPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkPrimary
            textSize = 42f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("暖氧手记 · 血氧与心率趋势", pad + 72f, 92f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkSecondary
            textSize = 24f
        }
        val dateSpan = if (summaries.isNotEmpty()) {
            "${summaries.first().fullDateLabel} – ${summaries.last().fullDateLabel}"
        } else {
            "暂无记录"
        }
        val totalReadings = summaries.sumOf { it.totalCount }
        canvas.drawText("$rangeLabel · $dateSpan · 共记录 $totalReadings 次", pad + 72f, 130f, subPaint)

        // 2. Four-Metric Summary Strip
        val stripTop = 166f
        val stripRect = RectF(pad, stripTop, w - pad, stripTop + 132f)
        drawRoundedCard(canvas, stripRect, 28f)

        val allPreSpo2 = summaries.mapNotNull { it.avgPreSpo2 }
        val allPostSpo2 = summaries.mapNotNull { it.avgPostSpo2 }
        val allPrePulse = summaries.mapNotNull { it.avgPrePulse }
        val allPostPulse = summaries.mapNotNull { it.avgPostPulse }

        val metrics = listOf(
            Triple("吸氧前血氧", allPreSpo2.takeIf { it.isNotEmpty() }?.average()?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--", colPre),
            Triple("吸氧后血氧", allPostSpo2.takeIf { it.isNotEmpty() }?.average()?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--", colPost),
            Triple("吸氧前心率", allPrePulse.takeIf { it.isNotEmpty() }?.average()?.let { "${it.roundToInt()} 次" } ?: "--", colPre),
            Triple("吸氧后心率", allPostPulse.takeIf { it.isNotEmpty() }?.average()?.let { "${it.roundToInt()} 次" } ?: "--", colPulse)
        )
        val colW = contentW / 4f
        val metricLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkSecondary
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val metricValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colDivider
            strokeWidth = 2f
        }
        metrics.forEachIndexed { idx, (lbl, v, col) ->
            val cx = pad + colW * idx + colW / 2f
            canvas.drawText(lbl, cx, stripTop + 48f, metricLblPaint)
            metricValPaint.color = col
            canvas.drawText(v, cx, stripTop + 98f, metricValPaint)
            if (idx > 0) {
                val dx = pad + colW * idx
                canvas.drawLine(dx, stripTop + 30f, dx, stripTop + 104f, divPaint)
            }
        }

        // 3. Card 1: SpO2 Dual-Curve Chart
        val spo2CardRect = RectF(pad, 330f, w - pad, 990f)
        drawCurveCard(
            canvas = canvas,
            cardRect = spo2CardRect,
            summaries = summaries,
            isPulse = false
        )

        // 4. Card 2: Heart Rate Dual-Curve Chart
        val pulseCardRect = RectF(pad, 1024f, w - pad, 1684f)
        drawCurveCard(
            canvas = canvas,
            cardRect = pulseCardRect,
            summaries = summaries,
            isPulse = true
        )

        // 5. Warm Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkMuted
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"))
        canvas.drawText("愿每一次呼吸都轻盈温暖 · 暖氧手记生成于 $stamp", w / 2f, 1742f, footerPaint)

        return bitmap
    }

    private fun drawRoundedCard(canvas: Canvas, rect: RectF, radius: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colCard }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colBorder
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(rect, radius, radius, fill)
        canvas.drawRoundRect(rect, radius, radius, border)
    }

    private fun drawCurveCard(
        canvas: Canvas,
        cardRect: RectF,
        summaries: List<DailyOxygenSummary>,
        isPulse: Boolean
    ) {
        drawRoundedCard(canvas, cardRect, 34f)

        val innerPad = 38f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkPrimary
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkSecondary
            textSize = 22f
        }

        val title = if (isPulse) "心率变化曲线（次/分）" else "血氧变化曲线（SpO₂ %）"
        val subtitle = if (isPulse) "静息舒适参考区 60–100 次/分" else "血氧舒适参考区 95%–100% · 暖色色带为吸氧回升幅度"
        canvas.drawText(title, cardRect.left + innerPad, cardRect.top + 56f, titlePaint)
        canvas.drawText(subtitle, cardRect.left + innerPad, cardRect.top + 90f, subPaint)

        val preVals = summaries.mapNotNull { if (isPulse) it.avgPrePulse else it.avgPreSpo2 }
        val postVals = summaries.mapNotNull { if (isPulse) it.avgPostPulse else it.avgPostSpo2 }
        val allVals = preVals + postVals

        val plotLeft = cardRect.left + innerPad + 68f
        val plotRight = cardRect.right - innerPad - 16f
        val plotTop = cardRect.top + 132f
        val plotBottom = cardRect.bottom - 98f
        val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)

        if (summaries.isEmpty() || allVals.isEmpty()) {
            val emptyBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colSurfaceSoft }
            canvas.drawRoundRect(RectF(cardRect.left + innerPad, plotTop, cardRect.right - innerPad, plotBottom), 22f, 22f, emptyBg)
            val emptyTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colInkSecondary
                textSize = 26f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                if (isPulse) "补录或识图记入心率后，这里将自动呈现心率曲线" else "暂无血氧数据",
                cardRect.centerX(),
                (plotTop + plotBottom) / 2f + 8f,
                emptyTxt
            )
            return
        }

        val minVal = if (isPulse) {
            max(45f, floor(((allVals.minOrNull() ?: 65f) - 8f) / 10f) * 10f)
        } else {
            max(75f, floor(((allVals.minOrNull() ?: 88f) - 3f) / 2f) * 2f)
        }
        val maxVal = if (isPulse) {
            min(165f, ceil(((allVals.maxOrNull() ?: 110f) + 8f) / 10f) * 10f).coerceAtLeast(110f)
        } else {
            100f
        }
        val ySpan = (maxVal - minVal).coerceAtLeast(8f)

        fun xFor(idx: Int): Float =
            if (summaries.size <= 1) plotLeft + plotW / 2f
            else plotLeft + (idx.toFloat() / (summaries.size - 1)) * plotW

        fun yFor(v: Float): Float {
            val norm = ((v - minVal) / ySpan).coerceIn(0f, 1f)
            return plotTop + plotH * (1f - norm)
        }

        // 1. Comfort zone band
        val comfortTop = yFor(if (isPulse) 100f.coerceAtMost(maxVal) else 100f)
        val comfortBottom = yFor(if (isPulse) 60f.coerceAtLeast(minVal) else 95f.coerceAtLeast(minVal))
        if (comfortBottom > comfortTop) {
            val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colComfortBand }
            canvas.drawRect(plotLeft, comfortTop, plotRight, comfortBottom, bandPaint)
        }

        // 2. Horizontal grid & Y ticks
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colDivider
            strokeWidth = 2f
        }
        val dashGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44B34436")
            strokeWidth = 2.2f
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkMuted
            textSize = 21f
            textAlign = Paint.Align.RIGHT
        }
        val ticks = if (isPulse) {
            listOf(150, 130, 110, 100, 90, 80, 60).filter { it.toFloat() in minVal..maxVal }
        } else {
            listOf(100, 95, 90, 85, 80).filter { it >= minVal.toInt() }
        }
        ticks.forEach { t ->
            val y = yFor(t.toFloat())
            val isRef = (!isPulse && t == 90) || (isPulse && t == 100)
            canvas.drawLine(plotLeft, y, plotRight, y, if (isRef) dashGridPaint else gridPaint)
            canvas.drawText(if (isPulse) "$t" else "$t%", plotLeft - 14f, y + 7f, axisPaint)
        }

        // 3. Medication adjustment vertical markers
        val medLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#70C85F42")
            strokeWidth = 2.4f
            pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
        }
        val medLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colPost
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        summaries.forEachIndexed { idx, day ->
            if (day.hasMedicationAdjusted) {
                val mx = xFor(idx)
                canvas.drawLine(mx, plotTop, mx, plotBottom, medLinePaint)
                canvas.drawText("调药", mx, plotTop - 8f, medLabelPaint)
            }
        }

        // 4. Warm gain ribbon (SpO2 chart)
        if (!isPulse) {
            val topPts = mutableListOf<Pair<Float, Float>>()
            val botPts = mutableListOf<Pair<Float, Float>>()
            summaries.forEachIndexed { idx, d ->
                if (d.avgPreSpo2 != null && d.avgPostSpo2 != null) {
                    topPts.add(xFor(idx) to yFor(d.avgPostSpo2))
                    botPts.add(xFor(idx) to yFor(d.avgPreSpo2))
                }
            }
            if (topPts.size >= 2) {
                val ribbon = buildRibbonPath(topPts, botPts)
                val ribPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, plotTop, 0f, plotBottom, colRibbonTop, colRibbonBottom, Shader.TileMode.CLAMP)
                }
                canvas.drawPath(ribbon, ribPaint)
            }
        }

        // 5. Smooth curves
        val prePts = summaries.mapIndexedNotNull { idx, d ->
            (if (isPulse) d.avgPrePulse else d.avgPreSpo2)?.let { xFor(idx) to yFor(it) }
        }
        val postPts = summaries.mapIndexedNotNull { idx, d ->
            (if (isPulse) d.avgPostPulse else d.avgPostSpo2)?.let { xFor(idx) to yFor(it) }
        }

        val postColor = if (isPulse) colPulse else colPost

        if (prePts.size >= 2) {
            val prePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colPre
                style = Paint.Style.STROKE
                strokeWidth = 5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                pathEffect = DashPathEffect(floatArrayOf(16f, 10f), 0f)
            }
            canvas.drawPath(buildSplinePath(prePts), prePaint)
        }

        if (postPts.size >= 2) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(46, Color.red(postColor), Color.green(postColor), Color.blue(postColor))
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val postPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = postColor
                style = Paint.Style.STROKE
                strokeWidth = 6.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val postPath = buildSplinePath(postPts)
            canvas.drawPath(postPath, glowPaint)
            canvas.drawPath(postPath, postPaint)
        }

        // 6. Data dots + crisp value annotations on spaced points
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colCard }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val valLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val labelStep = max(1, (summaries.size + 5) / 6)

        summaries.forEachIndexed { idx, day ->
            val x = xFor(idx)
            val showVal = summaries.size <= 8 || idx == 0 || idx == summaries.lastIndex || idx % labelStep == 0
            val preV = if (isPulse) day.avgPrePulse else day.avgPreSpo2
            val postV = if (isPulse) day.avgPostPulse else day.avgPostSpo2

            preV?.let { v ->
                val y = yFor(v)
                canvas.drawCircle(x, y, 10f, ringPaint)
                dotPaint.color = colPre
                canvas.drawCircle(x, y, 7f, dotPaint)
                if (showVal) {
                    valLabelPaint.color = colPre
                    canvas.drawText("${v.roundToInt()}", x, y + 26f, valLabelPaint)
                }
            }

            postV?.let { v ->
                val y = yFor(v)
                canvas.drawCircle(x, y, 11f, ringPaint)
                dotPaint.color = postColor
                canvas.drawCircle(x, y, 8f, dotPaint)
                if (showVal) {
                    valLabelPaint.color = postColor
                    canvas.drawText("${v.roundToInt()}", x, y - 14f, valLabelPaint)
                }
            }
        }

        // 7. X-Axis date labels
        val xLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkSecondary
            textSize = 21f
            textAlign = Paint.Align.CENTER
        }
        val xStep = max(1, (summaries.size + 4) / 5)
        summaries.forEachIndexed { idx, day ->
            if (idx == 0 || idx == summaries.lastIndex || idx % xStep == 0) {
                val x = xFor(idx).coerceIn(plotLeft + 24f, plotRight - 24f)
                canvas.drawText(day.shortDateLabel, x, plotBottom + 36f, xLblPaint)
            }
        }

        // 8. Legend row at bottom of card
        val legendY = cardRect.bottom - 26f
        val legPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colInkSecondary
            textSize = 21f
        }
        val startX = cardRect.centerX() - 250f
        dotPaint.color = colPre
        canvas.drawCircle(startX, legendY - 7f, 7f, dotPaint)
        canvas.drawText(if (isPulse) "吸氧前心率" else "吸氧前血氧", startX + 16f, legendY, legPaint)

        dotPaint.color = postColor
        canvas.drawCircle(startX + 180f, legendY - 7f, 7f, dotPaint)
        canvas.drawText(if (isPulse) "吸氧后心率" else "吸氧后血氧", startX + 196f, legendY, legPaint)

        dotPaint.color = colPositiveSoft
        canvas.drawRoundRect(RectF(startX + 360f, legendY - 15f, startX + 384f, legendY + 1f), 4f, 4f, dotPaint)
        canvas.drawText(if (isPulse) "静息 60–100" else "舒适区 95%+", startX + 394f, legendY, legPaint)
    }

    private fun buildSplinePath(pts: List<Pair<Float, Float>>): Path {
        val path = Path()
        if (pts.isEmpty()) return path
        path.moveTo(pts[0].first, pts[0].second)
        for (i in 0 until pts.lastIndex) {
            val (x0, y0) = pts[i]
            val (x1, y1) = pts[i + 1]
            val mx = (x0 + x1) / 2f
            path.cubicTo(mx, y0, mx, y1, x1, y1)
        }
        return path
    }

    private fun buildRibbonPath(topPts: List<Pair<Float, Float>>, botPts: List<Pair<Float, Float>>): Path {
        val path = Path()
        if (topPts.size < 2 || topPts.size != botPts.size) return path
        path.moveTo(topPts[0].first, topPts[0].second)
        for (i in 0 until topPts.lastIndex) {
            val (x0, y0) = topPts[i]
            val (x1, y1) = topPts[i + 1]
            val mx = (x0 + x1) / 2f
            path.cubicTo(mx, y0, mx, y1, x1, y1)
        }
        path.lineTo(botPts.last().first, botPts.last().second)
        for (i in botPts.lastIndex downTo 1) {
            val (x0, y0) = botPts[i]
            val (x1, y1) = botPts[i - 1]
            val mx = (x0 + x1) / 2f
            path.cubicTo(mx, y0, mx, y1, x1, y1)
        }
        path.close()
        return path
    }

    /**
     * Generates the combined SpO2 + Heart Rate curve report PNG and launches Android Share Sheet
     * (so user can tap WeChat directly to share with family!).
     */
    suspend fun shareCurvesImage(
        context: Context,
        summaries: List<DailyOxygenSummary>,
        rangeLabel: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = renderCombinedCurvesBitmap(summaries, rangeLabel)
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val outFile = File(exportDir, "暖氧趋势图_$stamp.png")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            bmp.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "暖氧手记 · 血氧与心率变化曲线")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(shareIntent, "分享血氧与心率趋势图给家人"))
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Saves the combined SpO2 + Heart Rate curve report PNG directly to the device gallery
     * (`Pictures/暖氧手记/`), no storage permission popup needed on Android 10–15.
     */
    suspend fun saveCurvesImageToGallery(
        context: Context,
        summaries: List<DailyOxygenSummary>,
        rangeLabel: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = renderCombinedCurvesBitmap(summaries, rangeLabel)
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val fileName = "暖氧手记_血氧心率趋势_$stamp.png"

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/暖氧手记")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false

            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            bmp.recycle()
            true
        }.getOrDefault(false)
    }
}
