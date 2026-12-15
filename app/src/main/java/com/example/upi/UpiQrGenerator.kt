package com.example.upi

import android.content.ClipData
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
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates NPCI-compliant Dynamic UPI Payment URIs, offline QR code Bitmaps,
 * and shareable B Square branded payment QR cards.
 */
object UpiQrGenerator {

    private val upiIdRegex = Regex("^[a-zA-Z0-9._\\-]{2,256}@[a-zA-Z0-9]{2,64}$")

    private val colorNavy = Color.parseColor("#0E2439")
    private val colorNavyLight = Color.parseColor("#1A3A57")
    private val colorGold = Color.parseColor("#B8892E")
    private val colorGoldLight = Color.parseColor("#F6ECD4")
    private val colorInk = Color.parseColor("#111C28")
    private val colorMuted = Color.parseColor("#526173")
    private val colorRule = Color.parseColor("#D8D1C2")
    private val colorBg = Color.parseColor("#FBF9F5")

    fun isValidUpiId(upiId: String): Boolean {
        val trimmed = upiId.trim()
        return trimmed.isNotEmpty() && upiIdRegex.matches(trimmed)
    }

    /**
     * Builds an NPCI-compliant UPI payment URI:
     * upi://pay?pa=<VPA>&pn=<PayeeName>&am=<Rupees.Paise>&cu=INR&tr=<Ref>&tn=<Note>
     *
     * When [amountPaise] is positive, the QR is a Dynamic QR locked to the exact amount.
     * When [amountPaise] is null or <= 0, the payer enters the amount in their UPI app.
     */
    fun buildUpiPaymentUri(
        upiId: String,
        payeeName: String,
        amountPaise: Long? = null,
        transactionRef: String = "",
        transactionNote: String = ""
    ): String {
        val cleanPa = upiId.trim()
        val cleanPn = payeeName.trim().ifEmpty { "B Square and Associates" }.take(60)
        val builder = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", cleanPa)
            .appendQueryParameter("pn", cleanPn)
            .appendQueryParameter("cu", "INR")

        if (amountPaise != null && amountPaise > 0L) {
            val formattedAmount = String.format(Locale.US, "%.2f", amountPaise / 100.0)
            builder.appendQueryParameter("am", formattedAmount)
        }

        val cleanRef = transactionRef
            .trim()
            .replace(Regex("[^a-zA-Z0-9._\\-/]"), "")
            .take(35)
        if (cleanRef.isNotEmpty()) {
            builder.appendQueryParameter("tr", cleanRef)
        }

        val cleanNote = transactionNote.trim().take(80)
        if (cleanNote.isNotEmpty()) {
            builder.appendQueryParameter("tn", cleanNote)
        }

        return builder.build().toString()
    }

    fun buildInvoiceUpiUri(
        firm: FirmProfile,
        invoice: Invoice,
        overrideAmountPaise: Long? = null
    ): String {
        val payablePaise = (overrideAmountPaise ?: invoice.balanceDuePaise).coerceAtLeast(0L)
        return buildUpiPaymentUri(
            upiId = firm.upiId,
            payeeName = firm.firmName.ifBlank { "B Square and Associates" },
            amountPaise = payablePaise.takeIf { it > 0L },
            transactionRef = invoice.invoiceNumber,
            transactionNote = "Invoice ${invoice.invoiceNumber} - ${invoice.clientName}"
        )
    }

    /**
     * Encodes [payload] into a crisp QR code [Bitmap] completely offline using ZXing.
     */
    fun generateQrBitmap(
        payload: String,
        sizePx: Int = 512,
        foregroundColor: Int = colorNavy,
        backgroundColor: Int = Color.WHITE
    ): Bitmap? {
        if (payload.isBlank() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) foregroundColor else backgroundColor
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }

    /**
     * Renders a branded 1080x1380 executive B Square payment QR card PNG into cacheDir/upi_qr/
     * for clean WhatsApp, Email, or Telegram sharing.
     */
    fun createBrandedQrShareImage(
        context: Context,
        firm: FirmProfile,
        amountPaise: Long?,
        referenceLabel: String = "",
        clientName: String = "",
        note: String = ""
    ): File {
        val width = 1080
        val height = 1380
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val subtitle = firm.subtitle.ifBlank { "Tax & Management Services" }
        val upiId = firm.upiId.trim()
        val upiUri = buildUpiPaymentUri(
            upiId = upiId,
            payeeName = firmName,
            amountPaise = amountPaise?.takeIf { it > 0L },
            transactionRef = referenceLabel,
            transactionNote = note.ifBlank {
                if (referenceLabel.isNotBlank()) "Payment for $referenceLabel" else "Professional Fee Payment"
            }
        )

        val qrBitmap = generateQrBitmap(upiUri, sizePx = 640, foregroundColor = colorNavy, backgroundColor = Color.WHITE)
        val logoBitmap = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_bsquare_mark)
        }.getOrNull()

        try {
            // Background
            canvas.drawColor(colorBg)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

            // Outer executive card frame
            val cardRect = RectF(44f, 44f, width - 44f, height - 44f)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(cardRect, 36f, 36f, fillPaint)
            strokePaint.color = colorRule
            strokePaint.strokeWidth = 3f
            canvas.drawRoundRect(cardRect, 36f, 36f, strokePaint)

            // Navy Header Strip
            val headerRect = RectF(44f, 44f, width - 44f, 250f)
            fillPaint.color = colorNavy
            canvas.drawRoundRect(headerRect, 36f, 36f, fillPaint)
            // Square bottom corners of header
            canvas.drawRect(44f, 200f, width - 44f, 250f, fillPaint)

            // Gold accent bar
            fillPaint.color = colorGold
            canvas.drawRect(44f, 250f, width - 44f, 260f, fillPaint)

            // Logo badge inside header
            val logoBox = RectF(92f, 88f, 204f, 200f)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(logoBox, 22f, 22f, fillPaint)
            strokePaint.color = colorGold
            strokePaint.strokeWidth = 3f
            canvas.drawRoundRect(logoBox, 22f, 22f, strokePaint)
            if (logoBitmap != null) {
                val dst = Rect(104, 100, 192, 188)
                canvas.drawBitmap(logoBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            }

            // Firm Name & Tagline
            val firmTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 42f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            val firmSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorGoldLight
                textSize = 24f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                letterSpacing = 0.08f
            }
            canvas.drawText(firmName.take(28), 232f, 138f, firmTitlePaint)
            canvas.drawText(subtitle.uppercase(Locale.US).take(38), 232f, 178f, firmSubPaint)

            // Dynamic Badge & Amount Section
            val centerAlign = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
            }
            val badgeText = if (amountPaise != null && amountPaise > 0L) {
                "DYNAMIC UPI PAYMENT QR"
            } else {
                "SCAN & PAY VIA UPI"
            }
            centerAlign.color = colorGold
            centerAlign.textSize = 24f
            centerAlign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            centerAlign.letterSpacing = 0.12f
            canvas.drawText(badgeText, width / 2f, 326f, centerAlign)

            val amountPillRect = RectF(160f, 354f, width - 160f, 456f)
            fillPaint.color = colorGoldLight
            canvas.drawRoundRect(amountPillRect, 24f, 24f, fillPaint)
            strokePaint.color = colorGold
            strokePaint.strokeWidth = 2.5f
            canvas.drawRoundRect(amountPillRect, 24f, 24f, strokePaint)

            val amountLabel = if (amountPaise != null && amountPaise > 0L) {
                CurrencyFormatter.formatInr(amountPaise)
            } else {
                "Enter Amount in UPI App"
            }
            centerAlign.letterSpacing = 0f
            centerAlign.color = colorNavy
            centerAlign.textSize = if (amountPaise != null && amountPaise > 0L) 54f else 34f
            centerAlign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            canvas.drawText(amountLabel, width / 2f, 422f, centerAlign)

            // Reference / Client subtitle
            val metaLine = buildList {
                if (referenceLabel.isNotBlank()) add("Invoice: $referenceLabel")
                if (clientName.isNotBlank()) add(clientName)
            }.joinToString("  •  ").ifBlank { note }
            if (metaLine.isNotBlank()) {
                centerAlign.color = colorMuted
                centerAlign.textSize = 25f
                centerAlign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                canvas.drawText(metaLine.take(52), width / 2f, 502f, centerAlign)
            }

            // QR Code Frame
            val qrFrameTop = 532f
            val qrFrameSize = 576f
            val qrLeft = (width - qrFrameSize) / 2f
            val qrFrame = RectF(qrLeft, qrFrameTop, qrLeft + qrFrameSize, qrFrameTop + qrFrameSize)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(qrFrame, 28f, 28f, fillPaint)
            strokePaint.color = colorNavyLight
            strokePaint.strokeWidth = 4f
            canvas.drawRoundRect(qrFrame, 28f, 28f, strokePaint)

            if (qrBitmap != null) {
                val inset = 24
                val qrDst = Rect(
                    qrFrame.left.toInt() + inset,
                    qrFrame.top.toInt() + inset,
                    qrFrame.right.toInt() - inset,
                    qrFrame.bottom.toInt() - inset
                )
                canvas.drawBitmap(qrBitmap, null, qrDst, Paint(Paint.FILTER_BITMAP_FLAG))
            }

            // UPI ID Pill
            val upiLabelY = qrFrameTop + qrFrameSize + 58f
            centerAlign.color = colorInk
            centerAlign.textSize = 30f
            centerAlign.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            canvas.drawText("UPI ID: $upiId", width / 2f, upiLabelY, centerAlign)

            // Supported Apps Footer
            centerAlign.color = colorMuted
            centerAlign.textSize = 23f
            centerAlign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            canvas.drawText(
                "Scan with Google Pay  •  PhonePe  •  Paytm  •  BHIM  •  Any UPI App",
                width / 2f,
                upiLabelY + 52f,
                centerAlign
            )

            // Subtle footer note
            centerAlign.color = colorGold
            centerAlign.textSize = 20f
            centerAlign.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            canvas.drawText(
                "Please share UTR / Transaction Ref after payment",
                width / 2f,
                height - 78f,
                centerAlign
            )

            val outDir = File(context.cacheDir, "upi_qr").apply { mkdirs() }
            val safeRef = referenceLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "collect" }
            val outFile = File(outDir, "BSquare_UPI_QR_${safeRef}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            return outFile
        } finally {
            bitmap.recycle()
            if (qrBitmap != null && !qrBitmap.isRecycled) qrBitmap.recycle()
            if (logoBitmap != null && !logoBitmap.isRecycled) logoBitmap.recycle()
        }
    }

    fun shareUpiQrCard(
        context: Context,
        firm: FirmProfile,
        amountPaise: Long?,
        referenceLabel: String = "",
        clientName: String = "",
        note: String = ""
    ): Result<Unit> = runCatching {
        require(isValidUpiId(firm.upiId)) { "Please configure a valid UPI ID first." }
        val file = createBrandedQrShareImage(
            context = context,
            firm = firm,
            amountPaise = amountPaise,
            referenceLabel = referenceLabel,
            clientName = clientName,
            note = note
        )
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val amountPart = if (amountPaise != null && amountPaise > 0L) {
            " of ${CurrencyFormatter.formatInr(amountPaise)}"
        } else {
            ""
        }
        val refPart = if (referenceLabel.isNotBlank()) " for Invoice $referenceLabel" else ""
        val caption = buildString {
            appendLine("UPI Payment QR — $firmName")
            appendLine("Scan the attached QR code to pay$amountPart$refPart.")
            append("UPI ID: ${firm.upiId.trim()}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "UPI Payment QR — $firmName")
            putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share UPI Payment QR")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun openInUpiApp(context: Context, upiUri: String): Result<Unit> = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(upiUri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Pay with UPI App").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
