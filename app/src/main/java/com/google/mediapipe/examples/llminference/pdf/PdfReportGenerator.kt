package com.google.mediapipe.examples.llminference.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.google.mediapipe.examples.llminference.data.BenchmarkSet
import com.google.mediapipe.examples.llminference.data.ClaudeAnalysisResult
import com.google.mediapipe.examples.llminference.data.PromptResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a multi-page A4 PDF report from a [ClaudeAnalysisResult] plus the
 * raw per-prompt data and writes it to the device's Downloads folder via
 * MediaStore. Returns the Uri of the saved file, or `null` if writing failed.
 *
 * Layout philosophy: text + tables + simple Paint-drawn bars. No screenshot
 * capture — keeps the file small, the text selectable, and works on any device.
 */
class PdfReportGenerator(private val context: Context) {

    // A4 at 72 DPI
    private val pageW = 595
    private val pageH = 842
    private val margin = 36

    // Brand palette (mirrors Compose theme)
    private val brandBlue   = Color.parseColor("#0E5FE0")
    private val brandPurple = Color.parseColor("#8B5CF6")
    private val brandOrange = Color.parseColor("#F08A4B")
    private val brandLime   = Color.parseColor("#7DA80F")
    private val ink         = Color.parseColor("#1B1F27")
    private val muted       = Color.parseColor("#5B6473")
    private val rule        = Color.parseColor("#D6DCE6")
    private val good        = Color.parseColor("#2E7D32")
    private val bad         = Color.parseColor("#C62828")

    private val palette = listOf(brandBlue, brandOrange, brandPurple,
        good, bad, Color.parseColor("#00838F"))

    fun generate(
        result: ClaudeAnalysisResult,
        perModel: Map<String, List<PromptResult>>
    ): Uri? {
        val doc = PdfDocument()
        return try {
            val ctx = DrawContext(doc)
            try {
                ctx.newPage()
                runCatching { drawHeader(ctx, result, perModel) }
                    .onFailure { android.util.Log.e(TAG, "drawHeader", it) }
                runCatching { drawSummary(ctx, result) }
                    .onFailure { android.util.Log.e(TAG, "drawSummary", it) }
                if (result.charts.isNotEmpty()) {
                    runCatching { drawApiCharts(ctx, result) }
                        .onFailure { android.util.Log.e(TAG, "drawApiCharts", it) }
                }
                if (perModel.size > 1) {
                    runCatching { drawComparison(ctx, perModel) }
                        .onFailure { android.util.Log.e(TAG, "drawComparison", it) }
                }
                perModel.forEach { (name, list) ->
                    runCatching { drawModelDetail(ctx, name, list, result) }
                        .onFailure { android.util.Log.e(TAG, "drawModelDetail($name)", it) }
                }
                runCatching { drawInsights(ctx, result) }
                    .onFailure { android.util.Log.e(TAG, "drawInsights", it) }
            } finally {
                runCatching { ctx.finishCurrentPage() }
            }
            savePdf(doc)
        } catch (e: Throwable) {
            android.util.Log.e(TAG, "PDF generation failed", e)
            null
        } finally {
            runCatching { doc.close() }
        }
    }

    companion object { private const val TAG = "PdfReportGenerator" }

    // ── Sections ─────────────────────────────────────────────────────────────

    private fun drawHeader(
        ctx: DrawContext, result: ClaudeAnalysisResult,
        perModel: Map<String, List<PromptResult>>
    ) {
        // Brand bar
        ctx.canvas.drawRect(
            0f, 0f, pageW.toFloat(), 64f,
            Paint().apply { color = brandBlue }
        )
        ctx.canvas.drawText("CAP-LLMs",
            margin.toFloat(), 44f,
            Paint().apply {
                color = Color.WHITE
                textSize = 26f
                isAntiAlias = true
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            })
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        ctx.canvas.drawText(date,
            pageW - margin - 100f, 44f,
            Paint().apply {
                color = Color.WHITE
                textSize = 11f
                isAntiAlias = true
            })
        ctx.y = 88

        ctx.heading("Analysis Report")
        val sub = if (perModel.size > 1)
            "${perModel.size} model comparison  •  ${perModel.values.sumOf { it.size }} prompt results"
        else
            "Single model: ${perModel.keys.firstOrNull().orEmpty()}  •  ${perModel.values.firstOrNull()?.size ?: 0} prompts"
        ctx.body(sub, color = muted)
        ctx.spacer(10)
    }

    private fun drawSummary(ctx: DrawContext, result: ClaudeAnalysisResult) {
        ctx.section("Summary")
        if (result.summary.bestOverall.isNotBlank() &&
            result.summary.bestOverall != "-" && result.models.size > 1
        ) {
            ctx.body("Best Model: ${result.summary.bestOverall}",
                bold = true, color = brandBlue)
            ctx.spacer(4)
        }
        ctx.wrappedBody(result.summary.recommendation)
        ctx.spacer(8)
    }

    private fun drawApiCharts(ctx: DrawContext, result: ClaudeAnalysisResult) {
        ctx.section("Overall Score Bars")
        result.charts.forEachIndexed { i, chart ->
            ctx.body(chart.title, bold = true)
            chart.data.forEach { entry ->
                ctx.bar(
                    label = entry.label.take(20),
                    value = entry.value.toDouble(),
                    maxValue = chart.data.maxOf { it.value }.toDouble().coerceAtLeast(0.01),
                    suffix = " ${chart.unit}",
                    color = palette[i % palette.size]
                )
            }
            ctx.spacer(4)
        }
    }

    private fun drawComparison(ctx: DrawContext, perModel: Map<String, List<PromptResult>>) {
        ctx.section("Comparison Summary")
        val models = perModel.keys.toList()

        // Win-matrix
        ctx.body("Win-Matrix (leader in each metric starred)", bold = true)
        ctx.spacer(2)

        val rows = mutableListOf<Triple<String, Map<String, Double>, Boolean>>().apply {
            add(Triple("Speed (TPS)",
                perModel.mapValues { it.value.map { p -> p.benchmark.tps }.average() }, true))
            add(Triple("TTFT (ms)",
                perModel.mapValues { it.value.map { p -> p.benchmark.ttftMs.toDouble() }.average() }, false))
            add(Triple("RAM Δ (MB)",
                perModel.mapValues { it.value.map { p -> p.benchmark.ramUsageDeltaMb.toDouble() }.average() }, false))
            add(Triple("Battery (%)",
                perModel.mapValues { it.value.sumOf { p -> p.benchmark.batteryDrop.toDouble() } }, false))
            BenchmarkSet.scorableIds.forEach { ds ->
                add(Triple("$ds (%)",
                    perModel.mapValues { (_, list) ->
                        val filtered = list.filter { it.promptItem.dataset == ds && it.promptItem.expected != null }
                        if (filtered.isEmpty()) 0.0
                        else filtered.count { isPromptCorrect(it) } * 100.0 / filtered.size
                    }, true))
            }
        }

        // Table layout
        val tableLeft = margin
        val tableRight = pageW - margin
        val tableW = tableRight - tableLeft
        val metricColW = (tableW * 0.34f).toInt()
        val modelCols = models.size
        val modelColW = (tableW - metricColW) / modelCols
        ctx.ensureRoom(20 * (rows.size + 2))

        // Header row
        ctx.canvas.drawLine(tableLeft.toFloat(), ctx.y.toFloat(),
            tableRight.toFloat(), ctx.y.toFloat(),
            Paint().apply { color = rule; strokeWidth = 1f })
        ctx.y += 4
        ctx.canvas.drawText("Metric",
            tableLeft.toFloat() + 2, ctx.y.toFloat() + 12,
            Paint().apply {
                color = ink; textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            })
        models.forEachIndexed { i, m ->
            val x = tableLeft + metricColW + i * modelColW + modelColW / 2f
            val p = Paint().apply {
                color = ink; textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
            }
            ctx.canvas.drawText(m.take(14), x, ctx.y.toFloat() + 12, p)
        }
        ctx.y += 18
        ctx.canvas.drawLine(tableLeft.toFloat(), ctx.y.toFloat(),
            tableRight.toFloat(), ctx.y.toFloat(),
            Paint().apply { color = rule; strokeWidth = 1f })

        // Data rows
        rows.forEachIndexed { rowIdx, (metric, values, higherBetter) ->
            ctx.ensureRoom(18)
            val winner = if (higherBetter) values.maxByOrNull { it.value }?.key
                         else values.minByOrNull { it.value }?.key
            if (rowIdx % 2 == 1) {
                ctx.canvas.drawRect(
                    tableLeft.toFloat(), ctx.y.toFloat(),
                    tableRight.toFloat(), (ctx.y + 18).toFloat(),
                    Paint().apply { color = Color.parseColor("#F2F4F8") }
                )
            }
            ctx.canvas.drawText(metric,
                tableLeft.toFloat() + 2, ctx.y.toFloat() + 13,
                Paint().apply { color = ink; textSize = 10f; isAntiAlias = true })
            models.forEachIndexed { i, m ->
                val v = values[m] ?: 0.0
                val isWin = m == winner
                val x = tableLeft + metricColW + i * modelColW + modelColW / 2f
                val text = if (isWin) "★ ${formatMetric(v)}" else formatMetric(v)
                ctx.canvas.drawText(text, x, ctx.y.toFloat() + 13,
                    Paint().apply {
                        color = if (isWin) good else ink
                        textSize = 10f
                        textAlign = Paint.Align.CENTER
                        typeface = if (isWin) Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                   else Typeface.DEFAULT
                        isAntiAlias = true
                    })
            }
            ctx.y += 18
        }
        ctx.canvas.drawLine(tableLeft.toFloat(), ctx.y.toFloat(),
            tableRight.toFloat(), ctx.y.toFloat(),
            Paint().apply { color = rule; strokeWidth = 1f })
        ctx.spacer(12)

        // Pareto-style listing (text)
        ctx.body("Pareto Positions (Speed × Accuracy)", bold = true)
        ctx.spacer(2)
        perModel.entries.forEachIndexed { i, (name, list) ->
            val tps = list.map { it.benchmark.tps }.average()
            val checked = list.filter { it.promptItem.expected != null }
            val acc = if (checked.isEmpty()) 0.0
                      else checked.count { isPromptCorrect(it) } * 100.0 / checked.size
            ctx.body(
                "•  $name —  TPS: %.1f, Accuracy: %.0f%%".format(tps, acc),
                color = palette[i % palette.size]
            )
        }
        ctx.spacer(10)

        // Cumulative battery line chart (recreated)
        if (perModel.values.any { it.any { p -> p.benchmark.batteryDrop > 0 } }) {
            ctx.body("Cumulative Battery Drain", bold = true)
            drawMultiLineChart(ctx, perModel)
        }
        ctx.spacer(8)
    }

    private fun drawModelDetail(
        ctx: DrawContext, modelName: String, list: List<PromptResult>,
        result: ClaudeAnalysisResult
    ) {
        ctx.section("Model: $modelName")
        val analysis = result.models.firstOrNull { it.name == modelName }

        analysis?.let { ma ->
            ctx.keyValueRow(
                "Avg TPS" to "%.1f".format(ma.avgTps),
                "TTFT" to "${ma.avgTtftMs}ms",
                "RAM" to "+${ma.avgRamMb}MB"
            )
            ctx.keyValueRow(
                "Quality" to "%.1f/10".format(ma.qualityScore),
                "Accuracy" to "%.1f/10".format(ma.accuracyScore),
                "Context" to "%.1f/10".format(ma.chainCoherenceScore)
            )
            ctx.spacer(4)
        }

        // Dataset accuracy block
        ctx.body("Dataset Accuracy", bold = true)
        val grouped = list.filter { it.promptItem.expected != null }
            .groupBy { it.promptItem.dataset }
        if (grouped.isEmpty()) {
            ctx.body("No dataset with checkable expected answers", color = muted)
        } else {
            grouped.forEach { (ds, items) ->
                val correct = items.count { isPromptCorrect(it) }
                val pct = correct.toDouble() / items.size
                ctx.bar(
                    label = ds,
                    value = pct * 100.0,
                    maxValue = 100.0,
                    suffix = "%  ($correct/${items.size})",
                    color = ratedColor(pct)
                )
            }
        }
        ctx.spacer(4)

        // Performance numbers
        val avgTps = list.map { it.benchmark.tps }.average()
        val avgTtft = list.map { it.benchmark.ttftMs }.average()
        val totalBattery = list.sumOf { it.benchmark.batteryDrop.toDouble() }
        ctx.body("Performance Summary", bold = true)
        ctx.keyValueRow(
            "Avg TPS" to "%.1f".format(avgTps),
            "Avg TTFT" to "${avgTtft.toInt()}ms",
            "Total battery" to "%.1f%%".format(totalBattery)
        )

        analysis?.let { ma ->
            if (ma.strengths.isNotEmpty()) {
                ctx.spacer(4)
                ctx.body("Strengths", bold = true)
                ma.strengths.forEach { ctx.wrappedBody("✓  $it", color = good) }
            }
            if (ma.weaknesses.isNotEmpty()) {
                ctx.spacer(4)
                ctx.body("Weaknesses", bold = true)
                ma.weaknesses.forEach { ctx.wrappedBody("✗  $it", color = bad) }
            }
        }
        ctx.spacer(10)
    }

    private fun drawInsights(ctx: DrawContext, result: ClaudeAnalysisResult) {
        if (result.insights.isEmpty()) return
        ctx.section("Key Findings")
        result.insights.forEach { ctx.wrappedBody("•  $it") }
    }

    private fun drawFooter(ctx: DrawContext) {
        // Bottom-right page number paint on last page (others get it via ensureRoom)
        ctx.spacer(20)
    }

    // ── Chart helpers ────────────────────────────────────────────────────────

    private fun drawMultiLineChart(ctx: DrawContext, perModel: Map<String, List<PromptResult>>) {
        val height = 110
        ctx.ensureRoom(height + 30)
        val left = margin
        val right = pageW - margin
        val top = ctx.y
        val bottom = top + height
        val w = right - left
        val h = height

        // background
        ctx.canvas.drawRect(
            left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(),
            Paint().apply { color = Color.parseColor("#F2F4F8") }
        )
        // baseline
        ctx.canvas.drawLine(left.toFloat(), bottom.toFloat(),
            right.toFloat(), bottom.toFloat(),
            Paint().apply { color = rule; strokeWidth = 1f })

        val series = perModel.entries.mapIndexed { i, (name, list) ->
            var acc = 0f
            val cum = list.map { acc += it.benchmark.batteryDrop; acc }
            Triple(name, cum, palette[i % palette.size])
        }
        val maxLen = series.maxOf { it.second.size }
        val maxVal = series.maxOf { it.second.lastOrNull() ?: 0f }.coerceAtLeast(0.01f)

        series.forEach { (_, cum, color) ->
            if (cum.size < 2) return@forEach
            val paint = Paint().apply {
                this.color = color; strokeWidth = 2.5f
                isAntiAlias = true
                style = Paint.Style.STROKE
            }
            val path = android.graphics.Path()
            cum.forEachIndexed { i, v ->
                val x = left + (i.toFloat() / (maxLen - 1).coerceAtLeast(1)) * w
                val y = bottom - (v / maxVal) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            ctx.canvas.drawPath(path, paint)
        }
        ctx.y = bottom + 6

        // Legend
        var lx = left
        series.forEach { (name, cum, color) ->
            ctx.canvas.drawRect(
                lx.toFloat(), ctx.y.toFloat() + 2,
                (lx + 12).toFloat(), ctx.y.toFloat() + 6,
                Paint().apply { this.color = color }
            )
            val text = "${name.take(14)} (%.1f%%)".format(cum.lastOrNull() ?: 0f)
            ctx.canvas.drawText(text,
                lx.toFloat() + 16, ctx.y.toFloat() + 9,
                Paint().apply { this.color = ink; textSize = 9f; isAntiAlias = true })
            lx += (text.length * 5) + 28
            if (lx > right - 80) { ctx.y += 12; lx = left }
        }
        ctx.y += 14
    }

    // ── Save to Downloads ────────────────────────────────────────────────────

    private fun savePdf(doc: PdfDocument): Uri? {
        val fileName = "cap-llms-rapor-" +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date()) + ".pdf"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
        ) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out -> doc.writeTo(out) }
        return uri
    }

    // ── Utility ──────────────────────────────────────────────────────────────

    private fun isPromptCorrect(r: PromptResult): Boolean {
        if (r.promptItem.dataset == "human_eval" && r.codeCorrect != null) return r.codeCorrect
        val expected = r.promptItem.expected ?: return false
        return r.output.contains(expected, ignoreCase = true)
    }

    private fun ratedColor(fraction: Double): Int = when {
        fraction >= 0.75 -> good
        fraction >= 0.50 -> brandLime
        fraction >= 0.25 -> brandOrange
        else -> bad
    }

    private fun formatMetric(value: Double): String = when {
        value >= 1000 -> "${value.toInt()}"
        value >= 10 -> "%.1f".format(value)
        else -> "%.2f".format(value)
    }

    /** Drawing state for the current PDF document — tracks page, canvas, y-cursor. */
    private inner class DrawContext(val doc: PdfDocument) {
        private var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas = Canvas() // dummy until newPage()
        var y = margin

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create()
            page = doc.startPage(info)
            canvas = page!!.canvas
            y = margin
            // Page number footer
            canvas.drawText("Page $pageNumber",
                pageW - margin - 30f, pageH - 12f,
                Paint().apply { color = muted; textSize = 9f; isAntiAlias = true })
        }

        fun finishCurrentPage() { page?.let { doc.finishPage(it); page = null } }

        fun ensureRoom(neededHeight: Int) {
            if (y + neededHeight > pageH - margin - 20) newPage()
        }

        fun heading(text: String) {
            ensureRoom(28)
            canvas.drawText(text, margin.toFloat(), y.toFloat() + 20,
                Paint().apply {
                    color = ink; textSize = 18f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    isAntiAlias = true
                })
            y += 26
        }

        fun section(text: String) {
            spacer(6)
            ensureRoom(22)
            canvas.drawText(text, margin.toFloat(), y.toFloat() + 14,
                Paint().apply {
                    color = brandBlue; textSize = 13f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    isAntiAlias = true
                })
            y += 18
            canvas.drawLine(margin.toFloat(), y.toFloat(),
                (pageW - margin).toFloat(), y.toFloat(),
                Paint().apply { color = rule; strokeWidth = 0.6f })
            y += 6
        }

        fun body(text: String, bold: Boolean = false, color: Int = ink) {
            ensureRoom(15)
            canvas.drawText(text, margin.toFloat(), y.toFloat() + 11,
                Paint().apply {
                    this.color = color; textSize = 11f
                    typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                              else Typeface.DEFAULT
                    isAntiAlias = true
                })
            y += 15
        }

        fun wrappedBody(text: String, color: Int = ink) {
            val paint = Paint().apply {
                this.color = color; textSize = 11f; isAntiAlias = true
            }
            val maxW = pageW - 2 * margin
            val words = text.split(" ")
            val line = StringBuilder()
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > maxW) {
                    ensureRoom(14)
                    canvas.drawText(line.toString(), margin.toFloat(),
                        y.toFloat() + 11, paint)
                    y += 14
                    line.clear()
                    line.append(word)
                } else {
                    if (line.isEmpty()) line.append(word) else line.append(' ').append(word)
                }
            }
            if (line.isNotEmpty()) {
                ensureRoom(14)
                canvas.drawText(line.toString(), margin.toFloat(),
                    y.toFloat() + 11, paint)
                y += 14
            }
        }

        fun keyValueRow(vararg pairs: Pair<String, String>) {
            ensureRoom(28)
            val n = pairs.size
            val cellW = (pageW - 2 * margin) / n
            pairs.forEachIndexed { i, (k, v) ->
                val x = margin + i * cellW
                canvas.drawText(k, x.toFloat(), y.toFloat() + 10,
                    Paint().apply { color = muted; textSize = 9f; isAntiAlias = true })
                canvas.drawText(v, x.toFloat(), y.toFloat() + 24,
                    Paint().apply {
                        color = ink; textSize = 13f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        isAntiAlias = true
                    })
            }
            y += 28
        }

        fun bar(label: String, value: Double, maxValue: Double,
                suffix: String = "", color: Int = brandBlue) {
            ensureRoom(22)
            val labelW = 110
            val valueW = 90
            val barLeft = margin + labelW
            val barRight = pageW - margin - valueW
            val barW = barRight - barLeft
            val fraction = (value / maxValue).coerceIn(0.0, 1.0)
            // Label
            canvas.drawText(label, margin.toFloat(), y.toFloat() + 13,
                Paint().apply { this.color = ink; textSize = 10f; isAntiAlias = true })
            // Track
            val track = RectF(barLeft.toFloat(), y.toFloat() + 4,
                barRight.toFloat(), y.toFloat() + 16)
            canvas.drawRoundRect(track, 4f, 4f,
                Paint().apply { this.color = Color.parseColor("#E5ECF6") })
            // Fill
            val fill = RectF(barLeft.toFloat(), y.toFloat() + 4,
                barLeft + (barW * fraction).toFloat(), y.toFloat() + 16)
            canvas.drawRoundRect(fill, 4f, 4f, Paint().apply { this.color = color })
            // Value
            canvas.drawText("%.1f$suffix".format(value),
                (barRight + 4).toFloat(), y.toFloat() + 13,
                Paint().apply { this.color = ink; textSize = 10f; isAntiAlias = true })
            y += 20
        }

        fun spacer(h: Int) { y += h }
    }
}
