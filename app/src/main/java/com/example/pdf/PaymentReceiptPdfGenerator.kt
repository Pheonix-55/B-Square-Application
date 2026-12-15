package com.example.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.PaymentRecord
import com.example.mail.WhatsAppShareManager
import java.io.File
import java.io.FileOutputStream

object PaymentReceiptPdfGenerator {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    private val colorNavy = Color.parseColor("#0E2439")
    private val colorGold = Color.parseColor("#B8892E")
    private val colorGoldLight = Color.parseColor("#F6ECD4")
    private val colorInk = Color.parseColor("#111C28")
    private val colorMuted = Color.parseColor("#526173")
    private val colorRule = Color.parseColor("#D8D1C2")
    private val colorPaid = Color.parseColor("#146C43")
    private val colorPaidLight = Color.parseColor("#E6F4EC")

    fun buildReceiptNumber(payment: PaymentRecord, invoice: Invoice): String {
        val shortId = payment.id.takeLast(6).uppercase().ifBlank { "001" }
        val invSuffix = invoice.invoiceNumber.takeLast(4).replace(Regex("[^A-Za-z0-9]"), "")
        return "RCP-$invSuffix-$shortId"
    }

    fun suggestedFileName(payment: PaymentRecord, invoice: Invoice): String {
        val rcp = buildReceiptNumber(payment, invoice)
        val safeClient = invoice.clientName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(22).trim('_')
        return if (safeClient.isNotEmpty()) "BSquare_${rcp}_${safeClient}.pdf" else "BSquare_${rcp}.pdf"
    }

    fun generateReceiptPdf(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        payment: PaymentRecord
    ): File {
        val logoBitmap = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_bsquare_logo_full)
        }.getOrNull()

        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            drawReceipt(canvas, firm, invoice, payment, logoBitmap)
            doc.finishPage(page)

            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val outFile = File(dir, suggestedFileName(payment, invoice))
            FileOutputStream(outFile).use { stream -> doc.writeTo(stream) }
            return outFile
        } finally {
            doc.close()
            logoBitmap?.recycle()
        }
    }

    fun shareReceiptPdf(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        payment: PaymentRecord
    ): Result<Unit> = runCatching {
        val pdfFile = generateReceiptPdf(context, firm, invoice, payment)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val receiptNo = buildReceiptNumber(payment, invoice)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Payment Receipt $receiptNo — Invoice ${invoice.invoiceNumber}")
            putExtra(
                Intent.EXTRA_TEXT,
                WhatsAppShareManager.buildPaymentReceiptWhatsAppText(firm, invoice, payment)
                    .replace("*", "")
                    .replace("`", "")
            )
            clipData = ClipData.newRawUri(pdfFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Payment Receipt — $receiptNo")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun shareReceiptViaWhatsApp(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        client: Client?,
        payment: PaymentRecord
    ): Result<Unit> = runCatching {
        val pdfFile = generateReceiptPdf(context, firm, invoice, payment)
        val caption = WhatsAppShareManager.buildPaymentReceiptWhatsAppText(firm, invoice, payment)
        WhatsAppShareManager.sharePdfFileViaWhatsApp(
            context = context,
            pdfFile = pdfFile,
            caption = caption,
            phone = client?.phone,
            chooserTitle = "Share Payment Receipt via WhatsApp"
        ).getOrThrow()
    }

    private fun drawReceipt(
        canvas: Canvas,
        firm: FirmProfile,
        invoice: Invoice,
        payment: PaymentRecord,
        logoBitmap: android.graphics.Bitmap?
    ) {
        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)

        val navyPaint = Paint().apply { color = colorNavy }
        val goldPaint = Paint().apply { color = colorGold }
        val rulePaint = Paint().apply {
            color = colorRule
            strokeWidth = 1f
        }

        // Top Navy Header Band
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 112f, navyPaint)
        canvas.drawRect(0f, 112f, PAGE_WIDTH.toFloat(), 116f, goldPaint)

        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val subtitle = firm.subtitle.ifBlank { "Tax & Management Services" }
        val headerEmail = firm.resolvedHeaderEmail()
        val signatory = firm.resolvedSignatoryName()
        val receiptNo = buildReceiptNumber(payment, invoice)

        // Logo Box on Left
        var textStartX = MARGIN
        if (logoBitmap != null) {
            val logoRect = RectF(MARGIN, 20f, MARGIN + 126f, 64f)
            val whiteCard = Paint().apply { color = Color.WHITE; isAntiAlias = true }
            canvas.drawRoundRect(logoRect, 8f, 8f, whiteCard)
            val dst = Rect(
                (logoRect.left + 6).toInt(),
                (logoRect.top + 4).toInt(),
                (logoRect.right - 6).toInt(),
                (logoRect.bottom - 4).toInt()
            )
            canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            textStartX = MARGIN
        }

        val headerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8CFA0")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D6DFEA")
            textSize = 8.5f
            typeface = Typeface.SANS_SERIF
        }

        if (logoBitmap == null) {
            canvas.drawText(firmName, textStartX, 42f, headerTitlePaint)
            canvas.drawText(subtitle.uppercase(), textStartX, 58f, headerSubPaint)
        } else {
            canvas.drawText(subtitle.uppercase(), textStartX, 82f, headerSubPaint)
        }
        val contactLine = listOfNotNull(
            firm.phone.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
            "Email: $headerEmail",
            firm.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" }
        ).joinToString("  |  ")
        canvas.drawText(contactLine, textStartX, 98f, headerMetaPaint)

        // Right Badge: PAYMENT RECEIPT
        val rightX = PAGE_WIDTH - MARGIN
        val badgeTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val badgeSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8CFA0")
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("PAYMENT RECEIPT", rightX, 46f, badgeTitlePaint)
        canvas.drawText(receiptNo, rightX, 66f, badgeSubPaint)
        canvas.drawText("Date: ${DateUtils.formatDisplay(payment.paymentDate)}", rightX, 84f, headerMetaPaint.apply { textAlign = Paint.Align.RIGHT })

        var y = 148f

        // Received Confirmation Banner
        val bannerRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 64f)
        canvas.drawRoundRect(bannerRect, 10f, 10f, Paint().apply { color = colorPaidLight; isAntiAlias = true })
        canvas.drawRoundRect(bannerRect, 10f, 10f, Paint().apply {
            color = colorPaid
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            isAntiAlias = true
        })

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 10.5f
            typeface = Typeface.SANS_SERIF
        }
        val amountHeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPaid
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawText("PAYMENT ACKNOWLEDGEMENT", MARGIN + 16f, y + 23f, Paint(labelPaint).apply { color = colorPaid })
        canvas.drawText("Received with thanks from ${invoice.clientName}", MARGIN + 16f, y + 44f, bodyBoldPaint)
        canvas.drawText(CurrencyFormatter.formatInr(payment.totalSettledPaise), PAGE_WIDTH - MARGIN - 16f, y + 40f, amountHeroPaint)

        y += 88f

        // Details Box (2 columns)
        val colMid = PAGE_WIDTH / 2f + 10f
        canvas.drawText("RECEIVED FROM", MARGIN, y, Paint(labelPaint).apply { color = colorGold })
        canvas.drawText("AGAINST INVOICE", colMid, y, Paint(labelPaint).apply { color = colorGold })
        y += 18f

        canvas.drawText(invoice.clientName, MARGIN, y, bodyBoldPaint)
        canvas.drawText("Invoice No.: ${invoice.invoiceNumber}", colMid, y, bodyBoldPaint)
        y += 16f

        if (invoice.clientGstin.isNotBlank()) {
            canvas.drawText("GSTIN: ${invoice.clientGstin}", MARGIN, y, bodyPaint)
        } else if (invoice.clientPan.isNotBlank()) {
            canvas.drawText("PAN: ${invoice.clientPan}", MARGIN, y, bodyPaint)
        } else {
            canvas.drawText("Client State: ${invoice.clientStateName.ifBlank { "India" }}", MARGIN, y, bodyPaint)
        }
        canvas.drawText("Invoice Date: ${DateUtils.formatDisplay(invoice.issueDate)}", colMid, y, bodyPaint)
        y += 16f

        if (invoice.clientAddress.isNotBlank()) {
            canvas.drawText(invoice.clientAddress.take(44), MARGIN, y, Paint(bodyPaint).apply { color = colorMuted; textSize = 9.5f })
        }
        canvas.drawText("Financial Year: ${invoice.financialYear}", colMid, y, bodyPaint)

        y += 30f
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rulePaint)
        y += 22f

        // Breakdown Table
        val tableHeaderRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 26f)
        canvas.drawRect(tableHeaderRect, navyPaint)
        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("PARTICULARS", MARGIN + 12f, y + 17f, thPaint)
        canvas.drawText("AMOUNT (INR)", PAGE_WIDTH - MARGIN - 12f, y + 17f, Paint(thPaint).apply { textAlign = Paint.Align.RIGHT })
        y += 26f

        val rows = mutableListOf(
            "Amount Received (${payment.parsedMode.label})" to CurrencyFormatter.formatInr(payment.amountReceivedPaise)
        )
        if (payment.tdsDeductedPaise > 0L) {
            rows.add("TDS Deducted u/s 194J" to CurrencyFormatter.formatInr(payment.tdsDeductedPaise))
        }
        rows.add("Total Settled Against ${invoice.invoiceNumber}" to CurrencyFormatter.formatInr(payment.totalSettledPaise))

        val monoRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        rows.forEachIndexed { idx, (desc, amt) ->
            val isTotal = idx == rows.lastIndex
            val rowH = 30f
            val rowRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowH)
            if (isTotal) {
                canvas.drawRect(rowRect, Paint().apply { color = colorGoldLight })
            }
            canvas.drawText(desc, MARGIN + 12f, y + 19f, if (isTotal) bodyBoldPaint else bodyPaint)
            canvas.drawText(amt, PAGE_WIDTH - MARGIN - 12f, y + 19f, monoRightPaint)
            y += rowH
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rulePaint)
        }

        y += 18f
        canvas.drawText("Amount in Words:", MARGIN, y, labelPaint)
        y += 15f
        canvas.drawText(CurrencyFormatter.amountInWordsIndian(payment.totalSettledPaise), MARGIN, y, bodyBoldPaint)

        y += 28f
        // Payment Metadata & Invoice Balance Summary Box
        val summaryBox = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 104f)
        canvas.drawRoundRect(summaryBox, 8f, 8f, Paint().apply { color = Color.parseColor("#FAF8F4") })
        canvas.drawRoundRect(summaryBox, 8f, 8f, Paint().apply { color = colorRule; style = Paint.Style.STROKE; strokeWidth = 1f })

        var sy = y + 20f
        canvas.drawText("Payment Mode: ${payment.parsedMode.label}", MARGIN + 14f, sy, bodyPaint)
        canvas.drawText("Invoice Total: ${CurrencyFormatter.formatInr(invoice.grandTotalPaise)}", colMid, sy, bodyPaint)
        sy += 20f
        canvas.drawText(
            "Reference / UTR: ${payment.referenceNo.ifBlank { "—" }}",
            MARGIN + 14f,
            sy,
            bodyPaint
        )
        canvas.drawText("Total Paid to Date: ${CurrencyFormatter.formatInr(invoice.settledPaise)}", colMid, sy, bodyPaint)
        sy += 20f
        canvas.drawText(
            "Receipt Date: ${DateUtils.formatDisplay(payment.paymentDate)}",
            MARGIN + 14f,
            sy,
            bodyPaint
        )
        canvas.drawText(
            "Balance Remaining: ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)}",
            colMid,
            sy,
            Paint(bodyBoldPaint).apply { color = if (invoice.balanceDuePaise > 0L) colorGold else colorPaid }
        )
        sy += 22f
        if (payment.notes.isNotBlank()) {
            canvas.drawText("Narration: ${payment.notes.take(72)}", MARGIN + 14f, sy, Paint(bodyPaint).apply { color = colorMuted; textSize = 9.5f })
        }

        // Signature Block at bottom
        val sigY = PAGE_HEIGHT - 130f
        canvas.drawLine(MARGIN, sigY - 14f, PAGE_WIDTH - MARGIN, sigY - 14f, rulePaint)
        val sigRight = PAGE_WIDTH - MARGIN
        canvas.drawText("Regards,", sigRight, sigY + 6f, Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT; color = colorMuted })
        canvas.drawText(signatory, sigRight, sigY + 26f, Paint(bodyBoldPaint).apply { textAlign = Paint.Align.RIGHT; color = colorNavy; textSize = 13f })
        canvas.drawText("For $firmName", sigRight, sigY + 42f, Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT; color = colorMuted })
        canvas.drawText(headerEmail, sigRight, sigY + 56f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT; color = colorGold })

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 8f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Computer-generated Payment Receipt • $firmName ($subtitle) • Support: $headerEmail",
            PAGE_WIDTH / 2f,
            PAGE_HEIGHT - 28f,
            footerPaint
        )
    }
}
