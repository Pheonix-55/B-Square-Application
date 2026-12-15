package com.example.mail

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.pdf.InvoicePdfGenerator
import com.example.pdf.PdfExportOptions
import com.example.upi.UpiQrGenerator

enum class InvoiceEmailKind {
    INITIAL_INVOICE,
    PAYMENT_REMINDER
}

data class InvoiceEmailDraft(
    val kind: InvoiceEmailKind,
    val toEmail: String,
    val ccEmail: String,
    val subject: String,
    val body: String,
    val attachPdf: Boolean = true
)

object InvoiceEmailManager {

    fun buildDraft(
        kind: InvoiceEmailKind,
        firm: FirmProfile,
        invoice: Invoice,
        client: Client?
    ): InvoiceEmailDraft {
        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val subtitle = firm.subtitle.ifBlank { "Tax & Management Services" }
        val toEmail = invoice.clientEmail.trim().ifEmpty { client?.email?.trim().orEmpty() }
        val supportEmail = firm.resolvedHeaderEmail()
        val signatoryName = firm.resolvedSignatoryName()
        val ccEmail = supportEmail
        val contactGreeting = client?.contactPerson?.trim().takeIf { !it.isNullOrBlank() } ?: invoice.clientName
        val totalFormatted = CurrencyFormatter.formatInr(invoice.grandTotalPaise)
        val balanceFormatted = CurrencyFormatter.formatInr(invoice.balanceDuePaise)
        val dueDisplay = DateUtils.formatDisplay(invoice.dueDate)
        val issueDisplay = DateUtils.formatDisplay(invoice.issueDate)
        val daysPast = invoice.daysPastDue()
        val nextReminderNum = invoice.reminderCount + 1L

        val subject = when (kind) {
            InvoiceEmailKind.INITIAL_INVOICE ->
                "Invoice ${invoice.invoiceNumber} from $firmName — $totalFormatted (Due $dueDisplay)"
            InvoiceEmailKind.PAYMENT_REMINDER -> when {
                daysPast > 0 ->
                    "Payment Reminder #$nextReminderNum (Overdue by $daysPast day${if (daysPast == 1) "" else "s"}): Invoice ${invoice.invoiceNumber} — $balanceFormatted"
                daysPast == 0 ->
                    "Payment Reminder #$nextReminderNum (Due Today): Invoice ${invoice.invoiceNumber} — $balanceFormatted"
                else ->
                    "Gentle Payment Reminder #$nextReminderNum: Invoice ${invoice.invoiceNumber} — $balanceFormatted Due $dueDisplay"
            }
        }

        val servicesSummary = invoice.items.mapIndexed { index, item ->
            val periodTag = if (item.period.isNotBlank()) " (${item.period})" else ""
            "  ${index + 1}. ${item.description}$periodTag — ${CurrencyFormatter.formatInr(item.totalPaise)}"
        }.joinToString("\n")

        val bankBlock = buildList {
            if (firm.bankName.isNotBlank()) add("Bank: ${firm.bankName}")
            if (firm.accountNo.isNotBlank()) add("Account No.: ${firm.accountNo}")
            if (firm.ifscCode.isNotBlank()) add("IFSC Code: ${firm.ifscCode}")
            if (firm.upiId.isNotBlank()) add("UPI ID: ${firm.upiId}")
            if (UpiQrGenerator.isValidUpiId(firm.upiId) && invoice.balanceDuePaise > 0L) {
                add("Dynamic UPI QR: Scan the UPI QR code printed on the attached PDF invoice to pay $balanceFormatted instantly via GPay, PhonePe, Paytm, or BHIM.")
            }
        }.joinToString("\n")

        val body = buildString {
            appendLine("Dear $contactGreeting,")
            appendLine()
            when (kind) {
                InvoiceEmailKind.INITIAL_INVOICE -> {
                    appendLine("Greetings from $firmName.")
                    appendLine()
                    appendLine("Please find attached ${invoice.parsedType.label} ${invoice.invoiceNumber} dated $issueDisplay for the professional services rendered:")
                }
                InvoiceEmailKind.PAYMENT_REMINDER -> {
                    when {
                        daysPast > 0 -> {
                            appendLine("This is a follow-up reminder (#$nextReminderNum) regarding invoice ${invoice.invoiceNumber} dated $issueDisplay, which was due on $dueDisplay ($daysPast day${if (daysPast == 1) "" else "s"} overdue).")
                        }
                        daysPast == 0 -> {
                            appendLine("This is a kind reminder (#$nextReminderNum) that invoice ${invoice.invoiceNumber} dated $issueDisplay is due for payment today ($dueDisplay).")
                        }
                        else -> {
                            val daysLeft = -daysPast
                            appendLine("This is a gentle payment reminder (#$nextReminderNum) for invoice ${invoice.invoiceNumber} dated $issueDisplay, due on $dueDisplay ($daysLeft day${if (daysLeft == 1) "" else "s"} remaining).")
                        }
                    }
                    appendLine()
                    appendLine("A copy of the invoice is attached for your quick reference.")
                }
            }
            appendLine()
            appendLine("Invoice Summary:")
            appendLine("• Invoice No.: ${invoice.invoiceNumber}")
            if (invoice.financialYear.isNotBlank()) {
                appendLine("• Financial Year: ${invoice.financialYear}")
            }
            appendLine("• Invoice Date: $issueDisplay")
            appendLine("• Due Date: $dueDisplay")
            val effectiveDiscount = invoice.effectiveDiscountPaise()
            if (effectiveDiscount > 0L) {
                appendLine("• Discount Applied: -${CurrencyFormatter.formatInr(effectiveDiscount)}")
            }
            appendLine("• Invoice Total: $totalFormatted")
            if (invoice.settledPaise > 0L) {
                appendLine("• Received / TDS Adjusted: ${CurrencyFormatter.formatInr(invoice.settledPaise)}")
                appendLine("• Balance Pending: $balanceFormatted")
            } else {
                appendLine("• Amount Payable: $balanceFormatted")
            }

            if (servicesSummary.isNotBlank()) {
                appendLine()
                appendLine("Services Billed:")
                appendLine(servicesSummary)
            }

            if (bankBlock.isNotBlank()) {
                appendLine()
                appendLine("Payment / Remittance Details:")
                appendLine(bankBlock)
            }

            appendLine()
            if (kind == InvoiceEmailKind.PAYMENT_REMINDER) {
                appendLine("Kindly arrange payment at the earliest and share the UTR / payment reference so we can update our records and stop further reminders. If you have already remitted this amount, please disregard this reminder and share the remittance details.")
            } else {
                appendLine("Kindly process the payment on or before $dueDisplay and quote invoice number ${invoice.invoiceNumber} on your remittance.")
            }
            appendLine()
            appendLine("Regards,")
            appendLine(signatoryName)
            appendLine(firmName)
            appendLine(subtitle)
            val contactLine = listOfNotNull(
                firm.phone.takeIf { it.isNotBlank() },
                "Email: $supportEmail"
            ).joinToString(" | ")
            if (contactLine.isNotBlank()) {
                append(contactLine)
            }
        }.trim()

        return InvoiceEmailDraft(
            kind = kind,
            toEmail = toEmail,
            ccEmail = ccEmail,
            subject = subject,
            body = body,
            attachPdf = true
        )
    }

    fun launchEmailComposer(
        context: Context,
        firm: FirmProfile,
        invoice: Invoice,
        draft: InvoiceEmailDraft,
        pdfOptions: PdfExportOptions = PdfExportOptions()
    ): Result<Unit> = runCatching {
        val toList = draft.toEmail
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toTypedArray()
        val ccList = draft.ccEmail
            .split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toTypedArray()

        val pdfUri: Uri? = if (draft.attachPdf) {
            val file = InvoicePdfGenerator.generateInvoicePdf(context, firm, invoice, pdfOptions)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            null
        }

        val emailIntent = if (pdfUri != null) {
            Intent(Intent.ACTION_SEND).apply {
                type = "message/rfc822"
                if (toList.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, toList)
                if (ccList.isNotEmpty()) putExtra(Intent.EXTRA_CC, ccList)
                putExtra(Intent.EXTRA_SUBJECT, draft.subject)
                putExtra(Intent.EXTRA_TEXT, draft.body)
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                clipData = ClipData.newRawUri(InvoicePdfGenerator.suggestedFileName(invoice), pdfUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                if (toList.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, toList)
                if (ccList.isNotEmpty()) putExtra(Intent.EXTRA_CC, ccList)
                putExtra(Intent.EXTRA_SUBJECT, draft.subject)
                putExtra(Intent.EXTRA_TEXT, draft.body)
            }
        }

        val resolved = context.packageManager.queryIntentActivities(emailIntent, 0)
        val launchIntent = if (resolved.isNotEmpty()) {
            Intent.createChooser(
                emailIntent,
                if (draft.kind == InvoiceEmailKind.PAYMENT_REMINDER) {
                    "Send Payment Reminder — ${invoice.invoiceNumber}"
                } else {
                    "Email Invoice — ${invoice.invoiceNumber}"
                }
            )
        } else {
            // Fallback for devices where email apps register application/pdf instead of message/rfc822
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = if (pdfUri != null) "application/pdf" else "text/plain"
                if (toList.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, toList)
                if (ccList.isNotEmpty()) putExtra(Intent.EXTRA_CC, ccList)
                putExtra(Intent.EXTRA_SUBJECT, draft.subject)
                putExtra(Intent.EXTRA_TEXT, draft.body)
                if (pdfUri != null) {
                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                    clipData = ClipData.newRawUri(InvoicePdfGenerator.suggestedFileName(invoice), pdfUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            Intent.createChooser(fallback, "Choose Email App — ${invoice.invoiceNumber}")
        }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    }
}
