package com.example.mail

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentRecord
import com.example.pdf.InvoicePdfGenerator
import com.example.pdf.PdfExportOptions
import com.example.upi.UpiQrGenerator
import java.io.File

object WhatsAppShareManager {

    private const val PKG_WHATSAPP = "com.whatsapp"
    private const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    /**
     * Normalizes an Indian/international phone string into digits-only format suitable for wa.me
     * (e.g., "98765 43210" -> "919876543210", "+91-9876543210" -> "919876543210").
     */
    fun normalizeWhatsAppDigits(rawPhone: String?, defaultCountryCode: String = "91"): String? {
        val cleaned = rawPhone?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        val digits = cleaned.filter { it.isDigit() }
        if (digits.length < 7) return null
        return when {
            cleaned.startsWith("+") -> digits
            digits.length == 10 -> "$defaultCountryCode$digits"
            digits.length == 11 && digits.startsWith("0") -> "$defaultCountryCode${digits.drop(1)}"
            else -> digits
        }
    }

    private fun detectInstalledWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)) {
            val installed = runCatching {
                pm.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (installed) return pkg
        }
        return null
    }

    fun buildInvoiceWhatsAppText(
        firm: FirmProfile,
        invoice: Invoice,
        client: Client?,
        isReminder: Boolean
    ): String {
        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val signatory = firm.resolvedSignatoryName()
        val email = firm.resolvedHeaderEmail()
        val greeting = client?.contactPerson?.trim().takeIf { !it.isNullOrBlank() } ?: invoice.clientName
        val totalFmt = CurrencyFormatter.formatInr(invoice.grandTotalPaise)
        val balanceFmt = CurrencyFormatter.formatInr(invoice.balanceDuePaise)
        val issueDisplay = DateUtils.formatDisplay(invoice.issueDate)
        val dueDisplay = DateUtils.formatDisplay(invoice.dueDate)
        val daysPast = invoice.daysPastDue()

        return buildString {
            appendLine("Dear $greeting,")
            appendLine()
            if (isReminder) {
                val reminderNum = invoice.reminderCount + 1L
                when {
                    daysPast > 0 ->
                        appendLine("Gentle payment reminder (#$reminderNum) from *$firmName* — Invoice *${invoice.invoiceNumber}* dated $issueDisplay is overdue by *$daysPast day${if (daysPast == 1) "" else "s"}*.")
                    daysPast == 0 ->
                        appendLine("Kind payment reminder (#$reminderNum) from *$firmName* — Invoice *${invoice.invoiceNumber}* is *due today ($dueDisplay)*.")
                    else ->
                        appendLine("Friendly payment reminder (#$reminderNum) from *$firmName* for Invoice *${invoice.invoiceNumber}* due on *$dueDisplay*.")
                }
            } else {
                appendLine("Greetings from *$firmName*!")
                appendLine("Please find your ${invoice.parsedType.label} *${invoice.invoiceNumber}* dated $issueDisplay.")
            }
            appendLine()
            appendLine("*Invoice Summary*")
            appendLine("• Invoice No.: ${invoice.invoiceNumber}")
            if (invoice.financialYear.isNotBlank()) {
                appendLine("• FY: ${invoice.financialYear}")
            }
            appendLine("• Invoice Total: $totalFmt")
            if (invoice.settledPaise > 0L) {
                appendLine("• Paid / TDS Adjusted: ${CurrencyFormatter.formatInr(invoice.settledPaise)}")
            }
            if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                appendLine("• *Balance Payable: $balanceFmt*")
                appendLine("• Due Date: $dueDisplay")
            }

            val paymentLines = buildList {
                if (UpiQrGenerator.isValidUpiId(firm.upiId)) {
                    add("• UPI ID: `${firm.upiId.trim()}`")
                }
                if (firm.bankName.isNotBlank()) add("• Bank: ${firm.bankName}")
                if (firm.accountNo.isNotBlank()) add("• A/c No.: ${firm.accountNo}")
                if (firm.ifscCode.isNotBlank()) add("• IFSC: ${firm.ifscCode}")
            }
            if (paymentLines.isNotEmpty() && invoice.balanceDuePaise > 0L) {
                appendLine()
                appendLine("*Payment Details*")
                paymentLines.forEach { appendLine(it) }
                if (UpiQrGenerator.isValidUpiId(firm.upiId)) {
                    appendLine("You can also scan the Dynamic UPI QR printed on the attached PDF to pay $balanceFmt directly.")
                }
            }

            appendLine()
            if (isReminder) {
                appendLine("Kindly share the UTR / payment screenshot once remitted so we can issue your receipt and update our records.")
            } else {
                appendLine("Kindly quote invoice *${invoice.invoiceNumber}* on your remittance.")
            }
            appendLine()
            appendLine("Regards,")
            appendLine("*$signatory*")
            appendLine(firmName)
            append("Email: $email")
        }.trim()
    }

    fun buildPaymentReceiptWhatsAppText(
        firm: FirmProfile,
        invoice: Invoice,
        payment: PaymentRecord
    ): String {
        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val signatory = firm.resolvedSignatoryName()
        return buildString {
            appendLine("Dear ${invoice.clientName},")
            appendLine()
            appendLine("Thank you! We acknowledge receipt of your payment against Invoice *${invoice.invoiceNumber}*.")
            appendLine()
            appendLine("*Receipt Summary*")
            appendLine("• Date: ${DateUtils.formatDisplay(payment.paymentDate)}")
            appendLine("• Mode: ${payment.parsedMode.label}")
            appendLine("• Amount Received: *${CurrencyFormatter.formatInr(payment.amountReceivedPaise)}*")
            if (payment.tdsDeductedPaise > 0L) {
                appendLine("• TDS Adjusted (u/s 194J): ${CurrencyFormatter.formatInr(payment.tdsDeductedPaise)}")
            }
            if (payment.referenceNo.isNotBlank()) {
                appendLine("• Ref / UTR: ${payment.referenceNo}")
            }
            appendLine("• Remaining Balance: ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)}")
            appendLine()
            appendLine("The official Payment Receipt PDF is attached for your records.")
            appendLine()
            appendLine("Regards,")
            appendLine("*$signatory*")
            append(firmName)
        }.trim()
    }

    fun shareInvoicePdfViaWhatsApp(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        client: Client?,
        isReminder: Boolean,
        pdfOptions: PdfExportOptions = PdfExportOptions()
    ): Result<Unit> = runCatching {
        val pdfFile = InvoicePdfGenerator.generateInvoicePdf(context, firm, invoice, pdfOptions)
        val message = buildInvoiceWhatsAppText(firm, invoice, client, isReminder)
        sharePdfFileViaWhatsApp(
            context = context,
            pdfFile = pdfFile,
            caption = message,
            phone = client?.phone,
            chooserTitle = if (isReminder) {
                "Send WhatsApp Reminder — ${invoice.invoiceNumber}"
            } else {
                "Share Invoice via WhatsApp — ${invoice.invoiceNumber}"
            }
        ).getOrThrow()
    }

    fun openWhatsAppDirectChat(
        context: Context,
        phone: String?,
        message: String
    ): Result<Unit> = runCatching {
        val digits = normalizeWhatsAppDigits(phone)
        val encoded = Uri.encode(message)
        val url = if (digits != null) {
            "https://wa.me/$digits?text=$encoded"
        } else {
            "https://wa.me/?text=$encoded"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun sharePdfFileViaWhatsApp(
        context: Context,
        pdfFile: File,
        caption: String,
        phone: String? = null,
        chooserTitle: String = "Share PDF via WhatsApp"
    ): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val whatsappPkg = detectInstalledWhatsAppPackage(context)
        val digits = normalizeWhatsAppDigits(phone)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newRawUri(pdfFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (whatsappPkg != null) {
                setPackage(whatsappPkg)
                if (digits != null) {
                    putExtra("jid", "$digits@s.whatsapp.net")
                }
            }
        }

        val resolved = context.packageManager.queryIntentActivities(
            sendIntent,
            PackageManager.MATCH_DEFAULT_ONLY
        )
        val launchIntent = if (whatsappPkg != null && resolved.isNotEmpty()) {
            sendIntent
        } else {
            val genericIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                clipData = ClipData.newRawUri(pdfFile.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(genericIntent, chooserTitle)
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    }
}
