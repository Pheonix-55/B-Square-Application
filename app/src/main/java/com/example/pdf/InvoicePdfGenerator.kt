package com.example.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.TaxMode
import com.example.upi.UpiQrGenerator
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class PdfExportOptions(
    val includeBankDetails: Boolean = true,
    val includeUpiQr: Boolean = true,
    val includeSacTaxSummary: Boolean = true,
    val includeSignatoryBlock: Boolean = true
)

private data class SacTaxBucket(
    val sacCode: String,
    val gstPercent: Long,
    val taxablePaise: Long,
    val taxPaise: Long
)

object InvoicePdfGenerator {
    // Standard A4 dimensions at 72 DPI
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 34f
    private const val BOTTOM_SAFE_Y = 790f

    private val colorNavy = Color.parseColor("#0E2439")
    private val colorNavyLight = Color.parseColor("#1A3A57")
    private val colorGold = Color.parseColor("#B8892E")
    private val colorGoldLight = Color.parseColor("#F6ECD4")
    private val colorGoldText = Color.parseColor("#E8CFA0")
    private val colorInk = Color.parseColor("#111C28")
    private val colorMuted = Color.parseColor("#526173")
    private val colorRule = Color.parseColor("#D8D1C2")
    private val colorRowAlt = Color.parseColor("#FAF8F4")
    private val colorPaid = Color.parseColor("#146C43")
    private val colorOverdue = Color.parseColor("#B91C1C")

    fun suggestedFileName(invoice: Invoice): String {
        val safeNumber = invoice.invoiceNumber
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "Invoice" }
        val safeClient = invoice.clientName
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(24)
            .trim('_')
        return if (safeClient.isNotEmpty()) {
            "BSquare_${safeNumber}_${safeClient}.pdf"
        } else {
            "BSquare_${safeNumber}.pdf"
        }
    }

    fun generateInvoicePdf(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        options: PdfExportOptions = PdfExportOptions()
    ): File {
        val logoBitmap = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_bsquare_logo_full)
        }.getOrNull()

        val doc = PdfDocument()
        try {
            renderAllPages(doc, firm, invoice, options, logoBitmap)
            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val outFile = File(dir, suggestedFileName(invoice))
            FileOutputStream(outFile).use { stream ->
                doc.writeTo(stream)
            }
            return outFile
        } finally {
            doc.close()
            logoBitmap?.recycle()
        }
    }

    fun writeInvoicePdfToUri(
        context: Context,
        destinationUri: Uri,
        firm: FirmProfile,
        invoice: Invoice,
        options: PdfExportOptions = PdfExportOptions()
    ): Result<Unit> = runCatching {
        val pdfFile = generateInvoicePdf(context, firm, invoice, options)
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            FileInputStream(pdfFile).use { input ->
                input.copyTo(out)
            }
        } ?: error("Unable to open destination file for writing")
    }

    fun shareInvoicePdf(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        options: PdfExportOptions = PdfExportOptions()
    ): Result<Unit> = runCatching {
        val pdfFile = generateInvoicePdf(context, firm, invoice, options)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                "${invoice.parsedType.pdfHeader} ${invoice.invoiceNumber} — ${firm.firmName.ifBlank { "B Square and Associates" }}"
            )
            putExtra(
                Intent.EXTRA_TEXT,
                buildString {
                    append("Dear ${invoice.clientName},\n\n")
                    append("Please find attached ${invoice.parsedType.label} ")
                    append("${invoice.invoiceNumber} dated ${DateUtils.formatDisplay(invoice.issueDate)} ")
                    append("for ${CurrencyFormatter.formatInr(invoice.grandTotalPaise)}.\n")
                    if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                        append("Due Date: ${DateUtils.formatDisplay(invoice.dueDate)}\n")
                    }
                    append("\nRegards,\n${firm.resolvedSignatoryName()}\n")
                    append("${firm.firmName.ifBlank { "B Square and Associates" }}\n")
                    append("${firm.subtitle.ifBlank { "Tax & Management Services" }}\n")
                    append("Email: ${firm.resolvedHeaderEmail()}")
                }
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share ${invoice.invoiceNumber}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printInvoicePdf(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        options: PdfExportOptions = PdfExportOptions()
    ): Result<Unit> = runCatching {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("Print service unavailable on this device")
        val pdfFile = generateInvoicePdf(context, firm, invoice, options)
        val jobName = "${firm.firmName.ifBlank { "B Square and Associates" }} - ${invoice.invoiceNumber}"

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(suggestedFileName(invoice))
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.localizedMessage)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
    }

    fun renderPdfPagesToBitmaps(pdfFile: File, targetWidthPx: Int = 1080): List<Bitmap> {
        val pages = mutableListOf<Bitmap>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (index in 0 until renderer.pageCount) {
                    renderer.openPage(index).use { page ->
                        val scale = targetWidthPx.toFloat() / page.width.toFloat()
                        val heightPx = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(targetWidthPx, heightPx, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pages.add(bitmap)
                    }
                }
            }
        }
        return pages
    }

    // --- Internal Multi-Page A4 Layout Engine ---

    private fun renderAllPages(
        doc: PdfDocument,
        firm: FirmProfile,
        invoice: Invoice,
        options: PdfExportOptions,
        logoBitmap: Bitmap?
    ) {
        val firmDisplay = firm.firmName.ifBlank { "B Square and Associates" }
        val firmSub = firm.subtitle.ifBlank { "Tax & Management Services" }
        val supportEmail = firm.resolvedHeaderEmail()
        val signatoryName = firm.resolvedSignatoryName()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = colorRule
            strokeWidth = 0.8f
        }
        val sectionLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGold
            textSize = 7.8f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 8.8f
            typeface = Typeface.SANS_SERIF
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 8.1f
            typeface = Typeface.SANS_SERIF
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
        }
        val tdRight = Paint(monoPaint).apply { textAlign = Paint.Align.RIGHT }

        var pageNumber = 1
        var currentPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = currentPage.canvas

        fun drawFooter(c: Canvas, pNum: Int) {
            strokePaint.color = colorGold
            strokePaint.strokeWidth = 0.9f
            c.drawLine(MARGIN, PAGE_HEIGHT - 34f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 34f, strokePaint)
            val leftFoot = Paint(mutedPaint).apply { textSize = 7.5f }
            val rightFoot = Paint(mutedPaint).apply {
                textSize = 7.5f
                textAlign = Paint.Align.RIGHT
            }
            c.drawText(
                "$firmDisplay • $firmSub • Support: $supportEmail",
                MARGIN,
                PAGE_HEIGHT - 20f,
                leftFoot
            )
            c.drawText("Page $pNum", PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 20f, rightFoot)
        }

        fun drawContinuationHeader(c: Canvas): Float {
            fillPaint.color = colorNavy
            c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 54f, fillPaint)
            fillPaint.color = colorGold
            c.drawRect(0f, 54f, PAGE_WIDTH.toFloat(), 57f, fillPaint)
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 13f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            val rightP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorGoldText
                textSize = 9.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            c.drawText("$firmDisplay — $firmSub", MARGIN, 33f, titleP)
            c.drawText("${invoice.invoiceNumber} (Cont.)", PAGE_WIDTH - MARGIN, 33f, rightP)
            return 74f
        }

        fun startNextPage(): Float {
            drawFooter(canvas, pageNumber)
            doc.finishPage(currentPage)
            pageNumber++
            currentPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = currentPage.canvas
            return drawContinuationHeader(canvas)
        }

        // === PAGE 1 EXECUTIVE WHITE STATIONERY LETTERHEAD WITH OFFICIAL LOGO ===
        // Top Heritage Navy & Gold accent bars
        fillPaint.color = colorNavy
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 8f, fillPaint)
        fillPaint.color = colorGold
        canvas.drawRect(0f, 8f, PAGE_WIDTH.toFloat(), 11f, fillPaint)

        // Official B Square Associates Logo (left)
        var headerLeftBottomY = 66f
        if (logoBitmap != null) {
            val logoTargetH = 54f
            val aspect = logoBitmap.width.toFloat() / logoBitmap.height.toFloat().coerceAtLeast(1f)
            val logoTargetW = (logoTargetH * aspect).coerceAtMost(240f)
            val logoRect = RectF(MARGIN, 22f, MARGIN + logoTargetW, 22f + logoTargetH)
            canvas.drawBitmap(
                logoBitmap,
                Rect(0, 0, logoBitmap.width, logoBitmap.height),
                logoRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            headerLeftBottomY = logoRect.bottom + 8f
        } else {
            val firmTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorNavy
                textSize = 18.5f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            canvas.drawText(firmDisplay, MARGIN, 44f, firmTitlePaint)
            headerLeftBottomY = 58f
        }

        val firmSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGold
            textSize = 8.6f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 7.9f
            typeface = Typeface.SANS_SERIF
        }

        canvas.drawText(firmSub.uppercase(), MARGIN, headerLeftBottomY, firmSubPaint)
        var headerMetaY = headerLeftBottomY + 12f

        val regParts = buildList {
            if (firm.frn.isNotBlank()) add("Reg. No.: ${firm.frn}")
            if (firm.gstin.isNotBlank()) add("GSTIN: ${firm.gstin}")
            if (firm.pan.isNotBlank()) add("PAN: ${firm.pan}")
        }.joinToString("  •  ")
        if (regParts.isNotBlank()) {
            canvas.drawText(regParts, MARGIN, headerMetaY, headerMetaPaint)
            headerMetaY += 11f
        }
        if (firm.address.isNotBlank()) {
            canvas.drawText(firm.address.take(86), MARGIN, headerMetaY, headerMetaPaint)
            headerMetaY += 11f
        }
        val contactParts = listOfNotNull(
            firm.phone.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
            "Email: $supportEmail"
        ).joinToString("  |  ")
        if (contactParts.isNotBlank()) {
            canvas.drawText(contactParts, MARGIN, headerMetaY, headerMetaPaint)
            headerMetaY += 10f
        }

        // Right-aligned Invoice Type, Serial & Status Pill
        val docBadgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorNavy
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(invoice.parsedType.pdfHeader, PAGE_WIDTH - MARGIN, 40f, docBadgeText)

        val invNumHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGold
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(invoice.invoiceNumber, PAGE_WIDTH - MARGIN, 56f, invNumHeaderPaint)

        val statusLabel = when {
            invoice.isOverdue() -> "OVERDUE"
            else -> invoice.parsedStatus.label.uppercase()
        }
        val statusColor = when {
            invoice.isOverdue() || invoice.parsedStatus == InvoiceStatus.CANCELLED -> colorOverdue
            invoice.parsedStatus == InvoiceStatus.PAID -> colorPaid
            else -> colorNavy
        }
        val pillW = 76f
        val pillRect = RectF(PAGE_WIDTH - MARGIN - pillW, 65f, PAGE_WIDTH - MARGIN, 83f)
        fillPaint.color = statusColor
        canvas.drawRoundRect(pillRect, 9f, 9f, fillPaint)
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(statusLabel, pillRect.centerX(), pillRect.centerY() + 3f, pillText)

        val letterheadDividerY = maxOf(headerMetaY + 4f, 122f)
        fillPaint.color = colorNavy
        canvas.drawRect(MARGIN, letterheadDividerY, PAGE_WIDTH - MARGIN, letterheadDividerY + 1.5f, fillPaint)
        fillPaint.color = colorGold
        canvas.drawRect(MARGIN, letterheadDividerY + 2.5f, PAGE_WIDTH - MARGIN, letterheadDividerY + 3.5f, fillPaint)

        // === CLIENT DETAILS & INVOICE METADATA CARDS ===
        var leftY = letterheadDividerY + 20f
        canvas.drawText("BILL TO (CLIENT DETAILS)", MARGIN, leftY, sectionLabelPaint)
        leftY += 14f
        canvas.drawText(invoice.clientName, MARGIN, leftY, bodyBoldPaint)
        leftY += 13f
        if (invoice.clientAddress.isNotBlank()) {
            for (line in wrapText(invoice.clientAddress, bodyPaint, 280f).take(3)) {
                canvas.drawText(line, MARGIN, leftY, bodyPaint)
                leftY += 11.5f
            }
        }
        val clientTaxIds = buildList {
            if (invoice.clientGstin.isNotBlank()) add("GSTIN: ${invoice.clientGstin}")
            if (invoice.clientPan.isNotBlank()) add("PAN: ${invoice.clientPan}")
        }.joinToString("   |   ")
        if (clientTaxIds.isNotBlank()) {
            canvas.drawText(clientTaxIds, MARGIN, leftY, monoPaint)
            leftY += 12f
        }
        if (invoice.clientStateName.isNotBlank()) {
            val codePart = if (invoice.clientStateCode.isNotBlank()) " (Code ${invoice.clientStateCode})" else ""
            canvas.drawText("Place of Supply: ${invoice.clientStateName}$codePart", MARGIN, leftY, mutedPaint)
            leftY += 12f
        }

        // Right Metadata Box
        val metaX = PAGE_WIDTH - MARGIN - 204f
        val metaTop = letterheadDividerY + 12f
        val metaBox = RectF(metaX, metaTop, PAGE_WIDTH - MARGIN, metaTop + 90f)
        fillPaint.color = colorRowAlt
        strokePaint.color = colorRule
        strokePaint.strokeWidth = 0.8f
        canvas.drawRoundRect(metaBox, 6f, 6f, fillPaint)
        canvas.drawRoundRect(metaBox, 6f, 6f, strokePaint)

        fun drawMetaRow(idx: Int, label: String, value: String) {
            val ry = metaTop + 17f + (idx * 16.5f)
            canvas.drawText(label, metaX + 10f, ry, mutedPaint)
            val valP = Paint(monoPaint).apply {
                textAlign = Paint.Align.RIGHT
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText(value, PAGE_WIDTH - MARGIN - 10f, ry, valP)
        }
        drawMetaRow(0, "Invoice No.", invoice.invoiceNumber)
        drawMetaRow(1, "Issue Date", DateUtils.formatDisplay(invoice.issueDate))
        drawMetaRow(2, "Due Date", DateUtils.formatDisplay(invoice.dueDate))
        drawMetaRow(3, "Financial Year", invoice.financialYear.ifBlank { "-" })
        val isNonGst = invoice.parsedTaxMode == TaxMode.NON_GST
        drawMetaRow(
            4,
            if (isNonGst) "GST Status" else "Tax Regime",
            when (invoice.parsedTaxMode) {
                TaxMode.INTRA_STATE -> "Intra-State (CGST+SGST)"
                TaxMode.INTER_STATE -> "Inter-State (IGST)"
                TaxMode.NON_GST -> "Non-GST (Unregistered)"
            }
        )

        // === ITEMIZED SERVICES TABLE ===
        var y = maxOf(leftY + 10f, metaBox.bottom + 16f)

        val colSr = MARGIN
        val colDesc = MARGIN + (if (isNonGst) 22f else 18f)
        val colSac = MARGIN + 210f
        val colQty = MARGIN + (if (isNonGst) 312f else 266f)
        val colRate = MARGIN + (if (isNonGst) 378f else 318f)
        val colDisc = MARGIN + (if (isNonGst) 440f else 368f)
        val colTaxable = MARGIN + 422f
        val colGst = MARGIN + 456f
        val colTotal = PAGE_WIDTH - MARGIN

        fun drawServicesTableHeader(c: Canvas, topY: Float): Float {
            fillPaint.color = colorNavy
            c.drawRect(MARGIN, topY, PAGE_WIDTH - MARGIN, topY + 22f, fillPaint)
            val thL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.4f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val thR = Paint(thL).apply { textAlign = Paint.Align.RIGHT }
            val ty = topY + 14.5f
            c.drawText("#", colSr + 4f, ty, thL)
            c.drawText("PARTICULARS OF SERVICES", colDesc, ty, thL)
            if (!isNonGst) {
                c.drawText("SAC", colSac, ty, thL)
            }
            c.drawText("QTY", colQty, ty, thR)
            c.drawText("RATE", colRate, ty, thR)
            c.drawText("DISC", colDisc, ty, thR)
            if (!isNonGst) {
                c.drawText("TAXABLE", colTaxable, ty, thR)
                c.drawText("GST", colGst, ty, thR)
            }
            c.drawText(if (isNonGst) "AMOUNT" else "TOTAL", colTotal - 4f, ty, thR)
            return topY + 22f
        }

        y = drawServicesTableHeader(canvas, y)

        invoice.items.forEachIndexed { idx, item ->
            val descLines = wrapText(item.description, bodyPaint, if (isNonGst) 252f else 182f).take(4)
            val hasPeriod = item.period.isNotBlank()
            val rowHeight = maxOf(24f, descLines.size * 11f + (if (hasPeriod) 11.5f else 0f) + 10f)

            if (y + rowHeight > BOTTOM_SAFE_Y) {
                y = startNextPage()
                y = drawServicesTableHeader(canvas, y)
            }

            if (idx % 2 == 1) {
                fillPaint.color = colorRowAlt
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, fillPaint)
            }

            val baseY = y + 13.5f
            canvas.drawText("${idx + 1}", colSr + 4f, baseY, mutedPaint)
            var dy = baseY
            descLines.forEach { line ->
                canvas.drawText(line, colDesc, dy, bodyPaint)
                dy += 11f
            }
            if (hasPeriod) {
                canvas.drawText("FY / Period: ${item.period}", colDesc, dy, mutedPaint)
            }

            if (!isNonGst) {
                canvas.drawText(item.sacCode.ifBlank { "-" }, colSac, baseY, monoPaint)
            }
            canvas.drawText(item.quantity.toString(), colQty, baseY, tdRight)
            canvas.drawText(CurrencyFormatter.formatInr(item.ratePaise, false), colRate, baseY, tdRight)
            canvas.drawText(
                if (item.discountPaise > 0L) "-${CurrencyFormatter.formatInr(item.discountPaise, false)}" else "-",
                colDisc,
                baseY,
                tdRight
            )
            if (!isNonGst) {
                canvas.drawText(CurrencyFormatter.formatInr(item.taxablePaise, false), colTaxable, baseY, tdRight)
                canvas.drawText("${item.gstPercent}%", colGst, baseY, tdRight)
            }
            canvas.drawText(CurrencyFormatter.formatInr(item.totalPaise), colTotal - 4f, baseY, tdRight)

            y += rowHeight
            strokePaint.color = colorRule
            strokePaint.strokeWidth = 0.6f
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, strokePaint)
        }

        // === REIMBURSEMENT OF EXPENSES TABLE (PURE AGENT — NON-GST / EXCLUDED FROM TURNOVER) ===
        val invReimbursements = invoice.reimbursements
        val invReimbTotal = invoice.effectiveReimbursementPaise()
        if (invReimbursements.isNotEmpty() || invReimbTotal > 0L) {
            if (y + 62f > BOTTOM_SAFE_Y) {
                y = startNextPage()
            }
            y += 14f
            canvas.drawText(
                "REIMBURSEMENT OF EXPENSES (PURE AGENT — NON-TAXABLE / EXCLUDED FROM TURNOVER)",
                MARGIN,
                y,
                sectionLabelPaint
            )
            y += 7f

            val rColSr = MARGIN
            val rColDesc = MARGIN + 22f
            val rColCat = MARGIN + 260f
            val rColRef = MARGIN + 372f
            val rColAmt = PAGE_WIDTH - MARGIN

            fillPaint.color = colorNavyLight
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 19f, fillPaint)
            val rthL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val rthR = Paint(rthL).apply { textAlign = Paint.Align.RIGHT }
            val rty = y + 12.5f
            canvas.drawText("#", rColSr + 4f, rty, rthL)
            canvas.drawText("PARTICULARS (GOVT. / THIRD-PARTY PAYMENT)", rColDesc, rty, rthL)
            canvas.drawText("CATEGORY", rColCat, rty, rthL)
            canvas.drawText("CHALLAN / REF NO.", rColRef, rty, rthL)
            canvas.drawText("AMOUNT", rColAmt - 4f, rty, rthR)
            y += 19f

            if (invReimbursements.isNotEmpty()) {
                invReimbursements.forEachIndexed { idx, rItem ->
                    val descLines = wrapText(rItem.description, bodyPaint, 226f).take(3)
                    val rHeight = maxOf(21f, descLines.size * 11f + 9f)
                    if (y + rHeight > BOTTOM_SAFE_Y) {
                        y = startNextPage()
                    }
                    if (idx % 2 == 1) {
                        fillPaint.color = colorRowAlt
                        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rHeight, fillPaint)
                    }
                    val rBaseY = y + 13f
                    canvas.drawText("${idx + 1}", rColSr + 4f, rBaseY, mutedPaint)
                    var dy = rBaseY
                    descLines.forEach { line ->
                        canvas.drawText(line, rColDesc, dy, bodyPaint)
                        dy += 11f
                    }
                    canvas.drawText(rItem.category.ifBlank { "Statutory Fee" }.take(20), rColCat, rBaseY, mutedPaint)
                    canvas.drawText(rItem.referenceNo.ifBlank { "-" }.take(20), rColRef, rBaseY, monoPaint)
                    canvas.drawText(CurrencyFormatter.formatInr(rItem.amountPaise), rColAmt - 4f, rBaseY, tdRight)
                    y += rHeight
                    strokePaint.color = colorRule
                    strokePaint.strokeWidth = 0.6f
                    canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, strokePaint)
                }
            } else {
                val rHeight = 22f
                canvas.drawText("1", rColSr + 4f, y + 13f, mutedPaint)
                canvas.drawText("Out-of-pocket statutory reimbursements", rColDesc, y + 13f, bodyPaint)
                canvas.drawText("Statutory Fee", rColCat, y + 13f, mutedPaint)
                canvas.drawText("-", rColRef, y + 13f, monoPaint)
                canvas.drawText(CurrencyFormatter.formatInr(invReimbTotal), rColAmt - 4f, y + 13f, tdRight)
                y += rHeight
                strokePaint.color = colorRule
                strokePaint.strokeWidth = 0.6f
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, strokePaint)
            }
        }

        // === TAX SUMMARY & GRAND TOTAL ===
        val effectiveDiscount = invoice.effectiveDiscountPaise()
        val estimatedTotalsHeight = 140f + (if (effectiveDiscount > 0L) 32f else 0f) + (if (invReimbTotal > 0L) 28f else 0f)
        if (y + estimatedTotalsHeight > BOTTOM_SAFE_Y) {
            y = startNextPage()
        }
        y += 14f

        val totalsLeftX = PAGE_WIDTH - MARGIN - 226f
        val totalsRightX = PAGE_WIDTH - MARGIN - 4f
        val wordsMaxWidth = totalsLeftX - MARGIN - 16f

        var leftTotalsY = y
        canvas.drawText("TOTAL AMOUNT IN WORDS", MARGIN, leftTotalsY, sectionLabelPaint)
        leftTotalsY += 13f
        wrapText(CurrencyFormatter.amountInWordsIndian(invoice.grandTotalPaise), bodyBoldPaint, wordsMaxWidth)
            .take(3)
            .forEach { line ->
                canvas.drawText(line, MARGIN, leftTotalsY, bodyBoldPaint)
                leftTotalsY += 12f
            }
        if (isNonGst) {
            leftTotalsY += 4f
            canvas.drawText(
                "Note: Supplier not registered under GST. No GST charged.",
                MARGIN,
                leftTotalsY,
                mutedPaint
            )
            leftTotalsY += 11f
        }
        if (invReimbTotal > 0L) {
            leftTotalsY += 3f
            wrapText(
                "Pure-Agent Note: Reimbursements are direct Govt./third-party payments recovered at actuals; no GST charged and excluded from fee turnover.",
                mutedPaint,
                wordsMaxWidth
            ).take(3).forEach { line ->
                canvas.drawText(line, MARGIN, leftTotalsY, mutedPaint)
                leftTotalsY += 10.5f
            }
        }

        var rightTotalsY = y
        fun drawSummaryRow(label: String, value: String, bold: Boolean = false, highlight: Boolean = false) {
            if (highlight) {
                fillPaint.color = colorGoldLight
                canvas.drawRect(totalsLeftX - 8f, rightTotalsY - 12f, PAGE_WIDTH - MARGIN, rightTotalsY + 6f, fillPaint)
            }
            val lp = if (bold) bodyBoldPaint else mutedPaint
            val vp = Paint(monoPaint).apply {
                textAlign = Paint.Align.RIGHT
                color = if (highlight) colorNavy else colorInk
                typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
                textSize = if (highlight) 10.5f else 8.8f
            }
            canvas.drawText(label, totalsLeftX, rightTotalsY, lp)
            canvas.drawText(value, totalsRightX, rightTotalsY, vp)
            rightTotalsY += if (highlight) 20f else 15f
        }

        if (effectiveDiscount > 0L) {
            drawSummaryRow("Gross Fees", CurrencyFormatter.formatInr(invoice.grossSubtotalPaise()))
            drawSummaryRow("Less: Discount", "-${CurrencyFormatter.formatInr(effectiveDiscount)}")
        }
        when (invoice.parsedTaxMode) {
            TaxMode.INTRA_STATE -> {
                drawSummaryRow("Taxable Value", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                drawSummaryRow("CGST", CurrencyFormatter.formatInr(invoice.cgstPaise))
                drawSummaryRow("SGST", CurrencyFormatter.formatInr(invoice.sgstPaise))
            }
            TaxMode.INTER_STATE -> {
                drawSummaryRow("Taxable Value", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                drawSummaryRow("IGST", CurrencyFormatter.formatInr(invoice.igstPaise))
            }
            TaxMode.NON_GST -> {
                if (effectiveDiscount == 0L || invReimbTotal > 0L) {
                    drawSummaryRow("Professional Fees", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                }
            }
        }
        if (invReimbTotal > 0L) {
            drawSummaryRow("Add: Reimbursements (Non-GST)", CurrencyFormatter.formatInr(invReimbTotal))
        }
        drawSummaryRow("GRAND TOTAL", CurrencyFormatter.formatInr(invoice.grandTotalPaise), bold = true, highlight = true)

        if (invoice.amountPaidPaise > 0L || invoice.tdsDeductedPaise > 0L) {
            if (invoice.amountPaidPaise > 0L) {
                drawSummaryRow("Less: Received", CurrencyFormatter.formatInr(invoice.amountPaidPaise))
            }
            if (invoice.tdsDeductedPaise > 0L) {
                drawSummaryRow("Less: TDS u/s 194J", CurrencyFormatter.formatInr(invoice.tdsDeductedPaise))
            }
            drawSummaryRow("Balance Payable", CurrencyFormatter.formatInr(invoice.balanceDuePaise), bold = true)
        }

        y = maxOf(leftTotalsY, rightTotalsY) + 12f

        // === SAC-WISE GST TAX BREAKDOWN TABLE (STATUTORY RULE 46 SUMMARY) ===
        if (options.includeSacTaxSummary && invoice.parsedTaxMode != TaxMode.NON_GST) {
            val buckets = invoice.items
                .groupBy { Pair(it.sacCode.ifBlank { "998231" }, it.gstPercent) }
                .map { (key, list) ->
                    SacTaxBucket(
                        sacCode = key.first,
                        gstPercent = key.second,
                        taxablePaise = list.sumOf { it.taxablePaise },
                        taxPaise = list.sumOf { it.taxPaise }
                    )
                }

            val sacBlockHeight = 42f + (buckets.size * 18f)
            if (y + sacBlockHeight > BOTTOM_SAFE_Y) {
                y = startNextPage()
            }

            canvas.drawText("SAC-WISE GST TAX BREAKDOWN", MARGIN, y, sectionLabelPaint)
            y += 8f

            fillPaint.color = colorNavyLight
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 18f, fillPaint)
            val shL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.4f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val shR = Paint(shL).apply { textAlign = Paint.Align.RIGHT }
            val shy = y + 12f
            canvas.drawText("SAC CODE", MARGIN + 6f, shy, shL)
            canvas.drawText("TAXABLE VALUE", MARGIN + 170f, shy, shR)
            if (invoice.parsedTaxMode == TaxMode.INTRA_STATE) {
                canvas.drawText("CGST", MARGIN + 295f, shy, shR)
                canvas.drawText("SGST", MARGIN + 415f, shy, shR)
            } else {
                canvas.drawText("IGST RATE", MARGIN + 295f, shy, shR)
                canvas.drawText("IGST AMOUNT", MARGIN + 415f, shy, shR)
            }
            canvas.drawText("TOTAL TAX", PAGE_WIDTH - MARGIN - 6f, shy, shR)
            y += 18f

            buckets.forEachIndexed { idx, bucket ->
                if (idx % 2 == 1) {
                    fillPaint.color = colorRowAlt
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 17f, fillPaint)
                }
                val ry = y + 12f
                canvas.drawText(bucket.sacCode, MARGIN + 6f, ry, monoPaint)
                canvas.drawText(CurrencyFormatter.formatInr(bucket.taxablePaise), MARGIN + 170f, ry, tdRight)
                if (invoice.parsedTaxMode == TaxMode.INTRA_STATE) {
                    val halfRate = bucket.gstPercent / 2.0
                    val halfRateStr = if (bucket.gstPercent % 2L == 0L) "${bucket.gstPercent / 2}%" else "${halfRate}%"
                    val cgst = bucket.taxPaise / 2L
                    val sgst = bucket.taxPaise - cgst
                    canvas.drawText("$halfRateStr (${CurrencyFormatter.formatInr(cgst, false)})", MARGIN + 295f, ry, tdRight)
                    canvas.drawText("$halfRateStr (${CurrencyFormatter.formatInr(sgst, false)})", MARGIN + 415f, ry, tdRight)
                } else {
                    canvas.drawText("${bucket.gstPercent}%", MARGIN + 295f, ry, tdRight)
                    canvas.drawText(CurrencyFormatter.formatInr(bucket.taxPaise), MARGIN + 415f, ry, tdRight)
                }
                canvas.drawText(CurrencyFormatter.formatInr(bucket.taxPaise), PAGE_WIDTH - MARGIN - 6f, ry, tdRight)
                y += 17f
                strokePaint.color = colorRule
                strokePaint.strokeWidth = 0.5f
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, strokePaint)
            }
            y += 14f
        }

        // === BANK & REMITTANCE + DYNAMIC UPI QR + PAYMENT TERMS + AUTHORIZED SIGNATORY ===
        val shouldDrawUpiQr = options.includeUpiQr &&
            UpiQrGenerator.isValidUpiId(firm.upiId) &&
            invoice.balanceDuePaise > 0L &&
            invoice.parsedStatus != InvoiceStatus.CANCELLED

        val footerSectionHeight = if (shouldDrawUpiQr) 148f else 130f
        if (y + footerSectionHeight > BOTTOM_SAFE_Y) {
            y = startNextPage()
        }

        val leftColWidth = if (shouldDrawUpiQr) 236f else 315f
        val blockStartY = y
        var termsY = blockStartY

        if (options.includeBankDetails) {
            val bankRows = buildList {
                if (firm.bankName.isNotBlank()) add("Bank: ${firm.bankName}")
                if (firm.accountNo.isNotBlank()) add("A/c No.: ${firm.accountNo}")
                if (firm.ifscCode.isNotBlank()) add("IFSC: ${firm.ifscCode}")
                if (firm.upiId.isNotBlank()) add("UPI ID: ${firm.upiId}")
            }
            if (bankRows.isNotEmpty()) {
                canvas.drawText("BANK & REMITTANCE DETAILS", MARGIN, termsY, sectionLabelPaint)
                termsY += 12f
                bankRows.forEach { row ->
                    wrapText(row, bodyPaint, leftColWidth).forEach { line ->
                        canvas.drawText(line, MARGIN, termsY, bodyPaint)
                        termsY += 11f
                    }
                }
                termsY += 6f
            }
        }

        val termsText = invoice.notes.ifBlank { firm.defaultPaymentTerms }
            .ifBlank { "Payment due within 15 days of invoice date. Please quote invoice number on remittance." }
        canvas.drawText("PAYMENT TERMS & DECLARATION", MARGIN, termsY, sectionLabelPaint)
        termsY += 12f
        wrapText(termsText, mutedPaint, leftColWidth).take(4).forEach { line ->
            canvas.drawText(line, MARGIN, termsY, mutedPaint)
            termsY += 10.8f
        }

        if (shouldDrawUpiQr) {
            val qrPayload = UpiQrGenerator.buildInvoiceUpiUri(firm, invoice)
            val qrBitmap = UpiQrGenerator.generateQrBitmap(
                payload = qrPayload,
                sizePx = 280,
                foregroundColor = colorNavy,
                backgroundColor = Color.WHITE
            )
            if (qrBitmap != null) {
                try {
                    val qrBoxLeft = 282f
                    val qrBoxRight = 392f
                    val qrBoxTop = blockStartY - 4f
                    val qrBoxBottom = blockStartY + 128f
                    val qrCenterX = (qrBoxLeft + qrBoxRight) / 2f

                    // White bordered UPI card
                    fillPaint.color = Color.WHITE
                    canvas.drawRoundRect(RectF(qrBoxLeft, qrBoxTop, qrBoxRight, qrBoxBottom), 6f, 6f, fillPaint)
                    strokePaint.color = colorGold
                    strokePaint.strokeWidth = 1f
                    canvas.drawRoundRect(RectF(qrBoxLeft, qrBoxTop, qrBoxRight, qrBoxBottom), 6f, 6f, strokePaint)

                    // Top navy header strip
                    fillPaint.color = colorNavy
                    canvas.drawRoundRect(RectF(qrBoxLeft, qrBoxTop, qrBoxRight, qrBoxTop + 16f), 6f, 6f, fillPaint)
                    canvas.drawRect(qrBoxLeft, qrBoxTop + 10f, qrBoxRight, qrBoxTop + 16f, fillPaint)

                    val qrHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 6.6f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                        letterSpacing = 0.06f
                    }
                    canvas.drawText("SCAN TO PAY (UPI)", qrCenterX, qrBoxTop + 11f, qrHeaderPaint)

                    // QR Bitmap (78x78pt)
                    val qrDst = Rect(
                        (qrCenterX - 39f).toInt(),
                        (qrBoxTop + 20f).toInt(),
                        (qrCenterX + 39f).toInt(),
                        (qrBoxTop + 98f).toInt()
                    )
                    canvas.drawBitmap(qrBitmap, null, qrDst, Paint(Paint.FILTER_BITMAP_FLAG))

                    // Exact payable amount
                    val qrAmtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorNavy
                        textSize = 8.4f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    canvas.drawText(
                        CurrencyFormatter.formatInr(invoice.balanceDuePaise),
                        qrCenterX,
                        qrBoxTop + 110f,
                        qrAmtPaint
                    )

                    // UPI VPA label
                    val qrUpiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colorMuted
                        textSize = 6.2f
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                        textAlign = Paint.Align.CENTER
                    }
                    val upiLabel = firm.upiId.trim().let { if (it.length > 23) "${it.take(21)}…" else it }
                    canvas.drawText(upiLabel, qrCenterX, qrBoxTop + 121f, qrUpiPaint)
                } finally {
                    if (!qrBitmap.isRecycled) qrBitmap.recycle()
                }
            }
        }

        if (options.includeSignatoryBlock) {
            val sigRight = PAGE_WIDTH - MARGIN
            val sigTop = blockStartY + 2f
            val sigHeader = Paint(bodyBoldPaint).apply { textAlign = Paint.Align.RIGHT }
            val sigSub = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
            val sigNamePaint = Paint(bodyBoldPaint).apply {
                textAlign = Paint.Align.RIGHT
                color = colorNavy
                textSize = 9.6f
            }

            canvas.drawText("Regards,", sigRight, sigTop, sigSub)
            canvas.drawText("For $firmDisplay", sigRight, sigTop + 12f, sigHeader)
            canvas.drawText(firmSub, sigRight, sigTop + 23f, sigSub)
            if (firm.frn.isNotBlank()) {
                canvas.drawText("Reg. No.: ${firm.frn}", sigRight, sigTop + 34f, sigSub)
            }

            strokePaint.color = colorRule
            strokePaint.strokeWidth = 0.8f
            canvas.drawLine(sigRight - 155f, sigTop + 68f, sigRight, sigTop + 68f, strokePaint)

            val partnerLine = buildList {
                add(signatoryName)
                if (firm.membershipNo.isNotBlank()) add("ID: ${firm.membershipNo}")
            }.joinToString("  •  ")
            canvas.drawText(partnerLine, sigRight, sigTop + 81f, sigNamePaint)
        }

        drawFooter(canvas, pageNumber)
        doc.finishPage(currentPage)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.split("\n")) {
            val words = paragraph.trim().split(Regex("\\s+"))
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) result.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return if (result.isEmpty()) listOf("") else result
    }
}
