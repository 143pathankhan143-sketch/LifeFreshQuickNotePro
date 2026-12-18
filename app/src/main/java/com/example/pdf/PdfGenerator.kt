package com.example.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.database.LeadEntity
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.R

object PdfGenerator {

    // Sans-serif keeps Latin metrics sane and lets the platform text stack do
    // full shaping/fallback (incl. Indic and Arabic scripts) for embedded fonts.
    private val BODY_TYPEFACE: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    private val BOLD_TYPEFACE: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    /**
     * Generates a structural CRM Report PDF and stores it in the app's cache directory.
     * Returns the generated file handle.
     */
    fun generateCrmReport(context: Context, leads: List<LeadEntity>): File {
        val file = com.example.data.backup.SecureExportFiles.newShareFile(context, "pdf", "LifeFresh_CRM_Report_${System.currentTimeMillis()}.pdf")
        var temp: File? = null
        return try {
            val output = File.createTempFile("report_", ".tmp", file.parentFile)
            temp = output
            render(context, reportLeads(leads), output)
            if (output.length() <= 4L) throw IOException("Empty report")
            if (!output.renameTo(file)) throw IOException("Cannot publish report")
            file
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            temp?.delete()
        }
    }

    internal fun reportLeads(leads: List<LeadEntity>): List<LeadEntity> = leads.filter { !it.archived && !it.isDraft }

    private fun render(context: Context, leads: List<LeadEntity>, file: File) {
        val pdfDocument = PdfDocument()
        lateinit var page: PdfDocument.Page
        var pageOpen = false
        try {

        // Page sizes: standard A4 (595 x 842 pixels / postscript points)
        val pageWidth = 595
        val pageHeight = 842

        // List categories
        val pendingLeads = leads.filter { !it.status.equals("Complete", ignoreCase = true) }
        val completeLeads = leads.filter { it.status.equals("Complete", ignoreCase = true) }

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        page = pdfDocument.startPage(pageInfo)
        pageOpen = true
        var canvas = page.canvas

        // LifeFresh Theme Palette
        val lifeFreshGreen = Color.rgb(46, 125, 50) // #2E7D32 Primary LifeFresh Green
        val pendingAmberOrange = Color.rgb(217, 119, 6) // #D97706 Professional Amber/Orange
        val lifeFreshDarkText = Color.rgb(25, 29, 25) // #191D19 Dark legible onBackground text
        val lifeFreshMeta = Color.rgb(85, 105, 85) // Slate-forest neutral for secondary info
        val lifeFreshBorder = Color.rgb(220, 232, 222) // Subtle soft green/gray border
        val lifeFreshZebra = Color.rgb(246, 251, 246) // #F6FBF6 Subtle light green tint row

        // Paint preparations
        val titlePaint = Paint().apply {
            color = lifeFreshGreen
            textSize = 20f
            isAntiAlias = true
            isFakeBoldText = true
            typeface = BOLD_TYPEFACE
        }

        val metaPaint = Paint().apply {
            color = lifeFreshMeta
            textSize = 10f
            isAntiAlias = true
            typeface = BODY_TYPEFACE
        }

        val sectionPaint = Paint().apply {
            color = lifeFreshGreen
            textSize = 14f
            isAntiAlias = true
            isFakeBoldText = true
            typeface = BOLD_TYPEFACE
        }

        val headBgPaint = Paint().apply {
            color = lifeFreshGreen
            style = Paint.Style.FILL
        }

        val headTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9f
            isAntiAlias = true
            isFakeBoldText = true
            typeface = BOLD_TYPEFACE
        }

        val rowTextPaint = Paint().apply {
            color = lifeFreshDarkText
            textSize = 9f
            isAntiAlias = true
            typeface = BODY_TYPEFACE
        }

        val borderPaint = Paint().apply {
            color = lifeFreshBorder
            style = Paint.Style.STROKE
            strokeWidth = 0.5f
        }

        val zebraPaint = Paint().apply {
            color = lifeFreshZebra
            style = Paint.Style.FILL
        }

        var yPos = 40f
        val xName = 30f
        val xMobile = 150f
        val xRelation = 270f
        val xDiseases = 390f
        val rowHeight = 24f

        fun drawHeader(canvas: Canvas, pageNum: Int) {
            canvas.drawText(context.getString(R.string.pdf_report_title), 30f, 35f, titlePaint)
            val sdf = SimpleDateFormat("dd-MMM-yyyy HH:mm:ss", Locale.getDefault())
            canvas.drawText(context.getString(R.string.pdf_generated_on, sdf.format(Date())), 30f, 50f, metaPaint)
            val activeCount = leads.size
            canvas.drawText(context.getString(R.string.pdf_total_leads, activeCount), 30f, 62f, metaPaint)
            canvas.drawLine(30f, 75f, 565f, 75f, borderPaint)
        }

        fun drawFooter(canvas: Canvas, pageNum: Int) {
            val footerPaint = Paint().apply {
                color = Color.rgb(130, 150, 132)
                textSize = 8f
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
                typeface = BODY_TYPEFACE
            }
            canvas.drawText(context.getString(R.string.pdf_page, pageNum), (pageWidth / 2).toFloat(), (pageHeight - 20).toFloat(), footerPaint)
        }

        // Initialize first page header
        drawHeader(canvas, pageNumber)
        yPos = 95f

        fun checkNewPage(neededHeight: Float = rowHeight, isInsideTable: Boolean = false, headerColor: Int = lifeFreshGreen) {
            if (yPos + neededHeight > pageHeight - 40f) {
                drawFooter(canvas, pageNumber)
                pdfDocument.finishPage(page)
                pageOpen = false

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = pdfDocument.startPage(pageInfo)
                pageOpen = true
                canvas = page.canvas

                drawHeader(canvas, pageNumber)
                yPos = 95f

                if (isInsideTable) {
                    headBgPaint.color = headerColor
                    canvas.drawRect(30f, yPos, 565f, yPos + rowHeight, headBgPaint)
                    canvas.drawText(context.getString(R.string.pdf_name), xName + 6f, yPos + 16f, headTextPaint)
                    canvas.drawText(context.getString(R.string.pdf_mobile), xMobile + 6f, yPos + 16f, headTextPaint)
                    canvas.drawText(context.getString(R.string.pdf_relation), xRelation + 6f, yPos + 16f, headTextPaint)
                    canvas.drawText(context.getString(R.string.pdf_disease_issues), xDiseases + 6f, yPos + 16f, headTextPaint)
                    yPos += rowHeight
                }
            }
        }

        fun drawRows(rows: List<LeadEntity>, headerColor: Int) {
            val lineSpacing = 11.5f
            val padding = 12f
            val bottom = (pageHeight - 40).toFloat()
            rows.forEachIndexed { idx, lead ->
                val relText = if (lead.relation.equals("Other", true)) "Other (${lead.otherRelation})" else lead.relation
                val columns = listOf(
                    wrapText(lead.name, rowTextPaint, 108f),
                    wrapText(lead.mobile, rowTextPaint, 108f),
                    wrapText(relText, rowTextPaint, 108f),
                    wrapText(diseaseLabels(lead.diseases, lead.otherDisease).ifEmpty { "-" }, rowTextPaint, 163f)
                )
                val totalLines = columns.maxOf { it.size }
                var offset = 0
                while (offset < totalLines) {
                    var count = rowChunkLines(totalLines - offset, bottom - yPos, rowHeight, lineSpacing, padding)
                    if (count == 0) {
                        checkNewPage(rowHeight, isInsideTable = true, headerColor = headerColor)
                        count = rowChunkLines(totalLines - offset, bottom - yPos, rowHeight, lineSpacing, padding).coerceAtLeast(1)
                    }
                    val chunkHeight = maxOf(rowHeight, count * lineSpacing + padding)
                    if (idx % 2 == 1) canvas.drawRect(30f, yPos, 565f, yPos + chunkHeight, zebraPaint)
                    canvas.drawRect(30f, yPos, 565f, yPos + chunkHeight, borderPaint)
                    canvas.drawLine(xMobile, yPos, xMobile, yPos + chunkHeight, borderPaint)
                    canvas.drawLine(xRelation, yPos, xRelation, yPos + chunkHeight, borderPaint)
                    canvas.drawLine(xDiseases, yPos, xDiseases, yPos + chunkHeight, borderPaint)
                    val xPositions = listOf(xName, xMobile, xRelation, xDiseases)
                    columns.forEachIndexed { columnIndex, lines ->
                        lines.drop(offset).take(count).forEachIndexed { lineIndex, text ->
                            canvas.drawText(text, xPositions[columnIndex] + 6f, yPos + 15f + lineIndex * lineSpacing, rowTextPaint)
                        }
                    }
                    yPos += chunkHeight
                    offset += count
                }
            }
        }

        if (leads.isEmpty()) {
            canvas.drawText(context.getString(R.string.reports_no_leads), 30f, yPos, sectionPaint)
        }

        // Draw Pending section
        if (pendingLeads.isNotEmpty()) {
            checkNewPage(50f)
            sectionPaint.color = pendingAmberOrange
            val label = if (pendingLeads.any { !it.status.equals("Pending", true) }) R.string.pdf_pending_other_customers else R.string.pdf_pending_customers
            canvas.drawText(context.getString(label), 30f, yPos, sectionPaint)
            yPos += 10f

            checkNewPage(rowHeight)
            // Table Header block
            headBgPaint.color = pendingAmberOrange
            canvas.drawRect(30f, yPos, 565f, yPos + rowHeight, headBgPaint)
            canvas.drawText(context.getString(R.string.pdf_name), xName + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_mobile), xMobile + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_relation), xRelation + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_disease_issues), xDiseases + 6f, yPos + 16f, headTextPaint)
            yPos += rowHeight

            drawRows(pendingLeads, pendingAmberOrange)
            yPos += 20f // space between blocks
        }

        // Draw Complete section
        if (completeLeads.isNotEmpty()) {
            checkNewPage(50f)
            sectionPaint.color = lifeFreshGreen
            canvas.drawText(context.getString(R.string.pdf_complete_customers), 30f, yPos, sectionPaint)
            yPos += 10f

            checkNewPage(rowHeight)
            // Table Header block
            headBgPaint.color = lifeFreshGreen
            canvas.drawRect(30f, yPos, 565f, yPos + rowHeight, headBgPaint)
            canvas.drawText(context.getString(R.string.pdf_name), xName + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_mobile), xMobile + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_relation), xRelation + 6f, yPos + 16f, headTextPaint)
            canvas.drawText(context.getString(R.string.pdf_disease_issues), xDiseases + 6f, yPos + 16f, headTextPaint)
            yPos += rowHeight

            drawRows(completeLeads, lifeFreshGreen)
        }

        // Draw last page footer and finish
        drawFooter(canvas, pageNumber)
        pdfDocument.finishPage(page)
        pageOpen = false

        FileOutputStream(file).use { out -> pdfDocument.writeTo(out); out.fd.sync() }
        } finally {
            if (pageOpen) runCatching { pdfDocument.finishPage(page) }
            pdfDocument.close()
        }
    }

    /** Returns how many text lines fit in the current page; zero requests a new page. */
    internal fun rowChunkLines(totalLines: Int, availableHeight: Float, minRowHeight: Float, lineSpacing: Float, padding: Float): Int {
        if (totalLines <= 0 || availableHeight < minRowHeight || lineSpacing <= 0f) return 0
        val capacity = ((availableHeight - padding) / lineSpacing).toInt().coerceAtLeast(1)
        return minOf(totalLines, capacity)
    }

    internal fun diseaseLabels(raw: String, other: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val values = if (trimmed.startsWith("[")) {
            try {
                val array = JSONArray(trimmed)
                (0 until array.length()).mapNotNull { index -> array.opt(index) as? String }
            } catch (_: Exception) {
                // Malformed legacy array: strip brackets/quotes per token rather than crash.
                trimmed.removePrefix("[").removeSuffix("]")
                    .split(',')
                    .map { token -> token.trim().trim('"', '[', ']', ' ') }
                    .filter { it.isNotEmpty() }
            }
        } else trimmed.split(',')
        return values.map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString(", ") { if (it.equals("Other", true) && other.isNotBlank()) other else it }
    }

    /** True for Unicode combining/enclosing marks (e.g. Indic vowel signs, Arabic diacritics). */
    internal fun isCombiningMark(ch: Char): Boolean {
        val type = Character.getType(ch)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return listOf("-")

        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            if (word.isEmpty()) continue
            val testLine = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (paint.measureText(testLine) <= maxWidth) {
                if (currentLine.isNotEmpty()) currentLine.append(" ")
                currentLine.append(word)
            } else {
                if (currentLine.isNotEmpty()) {
                    lines.add(currentLine.toString())
                    currentLine = StringBuilder()
                }
                if (paint.measureText(word) <= maxWidth) {
                    currentLine.append(word)
                } else {
                    // Break long words if necessary
                    var remaining = word
                    val measured = FloatArray(1)
                    while (remaining.isNotEmpty()) {
                        var count = paint.breakText(remaining, true, maxWidth, measured)
                        if (count <= 0) count = 1
                        if (count < remaining.length && Character.isHighSurrogate(remaining[count - 1]) && Character.isLowSurrogate(remaining[count])) count = if (count > 1) count - 1 else 2
                        // Never split between a base character and its combining marks.
                        while (count > 1 && count < remaining.length && isCombiningMark(remaining[count])) {
                            count -= 1
                        }
                        val chunk = remaining.substring(0, count)
                        remaining = remaining.substring(count)
                        if (remaining.isNotEmpty()) {
                            lines.add(chunk)
                        } else {
                            currentLine.append(chunk)
                        }
                    }
                }
            }
        }
        if (currentLine.isNotEmpty()) {
            lines.add(currentLine.toString())
        }
        return if (lines.isEmpty()) listOf("-") else lines
    }

}

