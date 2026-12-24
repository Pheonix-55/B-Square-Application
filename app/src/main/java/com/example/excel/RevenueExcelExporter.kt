package com.example.excel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.DateUtils
import com.example.data.Expense
import com.example.data.ExpenseStatus
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentRecord
import com.example.viewmodel.BillingSnapshot
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class RevenueExportRange(val label: String, val fileTag: String) {
    ALL_TIME("All Time", "AllTime"),
    CURRENT_FY("Current FY", "CurrentFY"),
    THIS_MONTH("This Month", "ThisMonth"),
    PAID_ONLY("Paid Only", "PaidOnly")
}

data class RevenueExportOptions(
    val range: RevenueExportRange = RevenueExportRange.ALL_TIME,
    val includeDrafts: Boolean = false
)

data class MonthlyRevenueRow(
    val monthKey: String,
    val monthLabel: String,
    val invoiceCount: Int,
    val discountPaise: Long,
    val taxablePaise: Long,
    val gstPaise: Long,
    val totalRevenuePaise: Long,
    val reimbursementPaise: Long,
    val collectedPaise: Long,
    val tdsPaise: Long,
    val outstandingPaise: Long
)

data class ClientRevenueRow(
    val clientName: String,
    val clientGstin: String,
    val invoiceCount: Int,
    val discountPaise: Long,
    val taxablePaise: Long,
    val gstPaise: Long,
    val totalRevenuePaise: Long,
    val reimbursementPaise: Long,
    val collectedPaise: Long,
    val tdsPaise: Long,
    val outstandingPaise: Long
)

data class RevenueExportDataset(
    val periodLabel: String,
    val generatedDate: String,
    val invoices: List<Invoice>,
    val payments: List<PaymentRecord>,
    val expenses: List<Expense>,
    val monthlyBreakdown: List<MonthlyRevenueRow>,
    val clientBreakdown: List<ClientRevenueRow>,
    val totalDiscountPaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val totalTaxPaise: Long,
    val totalRevenuePaise: Long,
    val totalReimbursementPaise: Long,
    val totalGrandReceivablePaise: Long,
    val totalCollectedPaise: Long,
    val totalTdsPaise: Long,
    val totalSettledPaise: Long,
    val totalOutstandingPaise: Long,
    val approvedExpensePaise: Long,
    val totalExpensePaise: Long,
    val netSurplusPaise: Long
)

object RevenueExcelExporter {

    const val XLSX_MIME_TYPE =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun buildDataset(
        snapshot: BillingSnapshot,
        options: RevenueExportOptions = RevenueExportOptions()
    ): RevenueExportDataset {
        val todayIso = DateUtils.todayIso()
        val currentFy = DateUtils.currentFinancialYear()
        val currentMonthPrefix = todayIso.take(7) // yyyy-MM

        val filteredInvoices = snapshot.invoices
            .filter { inv ->
                val status = inv.parsedStatus
                if (status == InvoiceStatus.CANCELLED) return@filter false
                if (status == InvoiceStatus.DRAFT && !options.includeDrafts) return@filter false

                when (options.range) {
                    RevenueExportRange.ALL_TIME -> true
                    RevenueExportRange.CURRENT_FY ->
                        inv.financialYear.equals(currentFy, ignoreCase = true) ||
                            isDateInFinancialYear(inv.issueDate, currentFy)
                    RevenueExportRange.THIS_MONTH ->
                        inv.issueDate.startsWith(currentMonthPrefix)
                    RevenueExportRange.PAID_ONLY ->
                        status == InvoiceStatus.PAID
                }
            }
            .sortedWith(compareByDescending<Invoice> { it.issueDate }.thenByDescending { it.invoiceNumber })

        val matchingInvoiceIds = filteredInvoices.map { it.id }.toSet()

        val filteredPayments = snapshot.payments
            .filter { pay ->
                when (options.range) {
                    RevenueExportRange.ALL_TIME -> true
                    RevenueExportRange.CURRENT_FY ->
                        isDateInFinancialYear(pay.paymentDate, currentFy) ||
                            pay.invoiceId in matchingInvoiceIds
                    RevenueExportRange.THIS_MONTH ->
                        pay.paymentDate.startsWith(currentMonthPrefix)
                    RevenueExportRange.PAID_ONLY ->
                        pay.invoiceId in matchingInvoiceIds
                }
            }
            .sortedByDescending { it.paymentDate }

        val filteredExpenses = snapshot.expenses
            .filter { exp ->
                when (options.range) {
                    RevenueExportRange.ALL_TIME -> true
                    RevenueExportRange.CURRENT_FY -> isDateInFinancialYear(exp.expenseDate, currentFy)
                    RevenueExportRange.THIS_MONTH -> exp.expenseDate.startsWith(currentMonthPrefix)
                    RevenueExportRange.PAID_ONLY -> exp.parsedStatus == ExpenseStatus.APPROVED
                }
            }
            .sortedByDescending { it.expenseDate }

        val totalDiscountPaise = filteredInvoices.sumOf { it.effectiveDiscountPaise() }
        val taxablePaise = filteredInvoices.sumOf { it.subtotalPaise }
        val cgstPaise = filteredInvoices.sumOf { it.cgstPaise }
        val sgstPaise = filteredInvoices.sumOf { it.sgstPaise }
        val igstPaise = filteredInvoices.sumOf { it.igstPaise }
        val totalTaxPaise = filteredInvoices.sumOf { it.totalTaxPaise }
        val totalRevenuePaise = filteredInvoices.sumOf { it.feeTotalInclTaxPaise }
        val totalReimbursementPaise = filteredInvoices.sumOf { it.effectiveReimbursementPaise() }
        val totalGrandReceivablePaise = filteredInvoices.sumOf { it.grandTotalPaise }
        val totalCollectedPaise = filteredInvoices.sumOf { it.amountPaidPaise }
        val totalTdsPaise = filteredInvoices.sumOf { it.tdsDeductedPaise }
        val totalSettledPaise = totalCollectedPaise + totalTdsPaise
        val totalOutstandingPaise = filteredInvoices.sumOf { it.balanceDuePaise }

        val approvedExpensePaise = filteredExpenses
            .filter { it.parsedStatus == ExpenseStatus.APPROVED }
            .sumOf { it.amountPaise }
        val totalExpensePaise = filteredExpenses
            .filter { it.parsedStatus != ExpenseStatus.REJECTED }
            .sumOf { it.amountPaise }
        val netSurplusPaise = totalRevenuePaise - approvedExpensePaise

        val monthlyBreakdown = filteredInvoices
            .groupBy { inv ->
                if (inv.issueDate.length >= 7) inv.issueDate.take(7) else "Unknown"
            }
            .entries
            .sortedBy { it.key }
            .map { (monthKey, invs) ->
                MonthlyRevenueRow(
                    monthKey = monthKey,
                    monthLabel = formatMonthLabel(monthKey),
                    invoiceCount = invs.size,
                    discountPaise = invs.sumOf { it.effectiveDiscountPaise() },
                    taxablePaise = invs.sumOf { it.subtotalPaise },
                    gstPaise = invs.sumOf { it.totalTaxPaise },
                    totalRevenuePaise = invs.sumOf { it.feeTotalInclTaxPaise },
                    reimbursementPaise = invs.sumOf { it.effectiveReimbursementPaise() },
                    collectedPaise = invs.sumOf { it.amountPaidPaise },
                    tdsPaise = invs.sumOf { it.tdsDeductedPaise },
                    outstandingPaise = invs.sumOf { it.balanceDuePaise }
                )
            }

        val clientBreakdown = filteredInvoices
            .groupBy { it.clientName.trim().ifBlank { "Unnamed Client" } }
            .entries
            .map { (clientName, invs) ->
                val gstin = invs.firstOrNull { it.clientGstin.isNotBlank() }?.clientGstin.orEmpty()
                ClientRevenueRow(
                    clientName = clientName,
                    clientGstin = gstin,
                    invoiceCount = invs.size,
                    discountPaise = invs.sumOf { it.effectiveDiscountPaise() },
                    taxablePaise = invs.sumOf { it.subtotalPaise },
                    gstPaise = invs.sumOf { it.totalTaxPaise },
                    totalRevenuePaise = invs.sumOf { it.feeTotalInclTaxPaise },
                    reimbursementPaise = invs.sumOf { it.effectiveReimbursementPaise() },
                    collectedPaise = invs.sumOf { it.amountPaidPaise },
                    tdsPaise = invs.sumOf { it.tdsDeductedPaise },
                    outstandingPaise = invs.sumOf { it.balanceDuePaise }
                )
            }
            .sortedByDescending { it.totalRevenuePaise }

        val periodLabel = when (options.range) {
            RevenueExportRange.ALL_TIME -> "All Time"
            RevenueExportRange.CURRENT_FY -> currentFy
            RevenueExportRange.THIS_MONTH -> formatMonthLabel(currentMonthPrefix)
            RevenueExportRange.PAID_ONLY -> "Paid Invoices Only"
        } + if (options.includeDrafts) " (incl. Drafts)" else ""

        return RevenueExportDataset(
            periodLabel = periodLabel,
            generatedDate = DateUtils.formatDisplay(todayIso),
            invoices = filteredInvoices,
            payments = filteredPayments,
            expenses = filteredExpenses,
            monthlyBreakdown = monthlyBreakdown,
            clientBreakdown = clientBreakdown,
            totalDiscountPaise = totalDiscountPaise,
            taxablePaise = taxablePaise,
            cgstPaise = cgstPaise,
            sgstPaise = sgstPaise,
            igstPaise = igstPaise,
            totalTaxPaise = totalTaxPaise,
            totalRevenuePaise = totalRevenuePaise,
            totalReimbursementPaise = totalReimbursementPaise,
            totalGrandReceivablePaise = totalGrandReceivablePaise,
            totalCollectedPaise = totalCollectedPaise,
            totalTdsPaise = totalTdsPaise,
            totalSettledPaise = totalSettledPaise,
            totalOutstandingPaise = totalOutstandingPaise,
            approvedExpensePaise = approvedExpensePaise,
            totalExpensePaise = totalExpensePaise,
            netSurplusPaise = netSurplusPaise
        )
    }

    fun suggestedFileName(firm: FirmProfile, options: RevenueExportOptions): String {
        val firmSlug = firm.firmName
            .ifBlank { "BSquare" }
            .replace(Regex("[^a-zA-Z0-9]+"), "_")
            .trim('_')
            .take(24)
            .ifBlank { "BSquare" }
        val dateStamp = DateUtils.todayIso()
        return "${firmSlug}_Total_Revenue_${options.range.fileTag}_${dateStamp}.xlsx"
    }

    fun writeExcelToUri(
        context: Context,
        uri: Uri,
        snapshot: BillingSnapshot,
        options: RevenueExportOptions
    ): Result<String> = runCatching {
        val dataset = buildDataset(snapshot, options)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            BufferedOutputStream(out).use { buffered ->
                writeWorkbook(snapshot.firmProfile, dataset, buffered)
            }
        } ?: error("Unable to open destination file for writing.")
        suggestedFileName(snapshot.firmProfile, options)
    }

    fun generateCachedExcelFile(
        context: Context,
        snapshot: BillingSnapshot,
        options: RevenueExportOptions
    ): File {
        val dataset = buildDataset(snapshot, options)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(dir, suggestedFileName(snapshot.firmProfile, options))
        BufferedOutputStream(FileOutputStream(outFile)).use { out ->
            writeWorkbook(snapshot.firmProfile, dataset, out)
        }
        return outFile
    }

    fun shareExcelFile(
        context: Context,
        snapshot: BillingSnapshot,
        options: RevenueExportOptions
    ): Result<Unit> = runCatching {
        val file = generateCachedExcelFile(context, snapshot, options)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val firmName = snapshot.firmProfile.firmName.ifBlank { "B Square and Associates" }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = XLSX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$firmName — Total Revenue Report (${options.range.label})")
            putExtra(
                Intent.EXTRA_TEXT,
                "Attached is the Total Revenue Excel workbook (.xlsx) for $firmName (${options.range.label})."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "Share Revenue Excel (.xlsx)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun writeWorkbook(
        firm: FirmProfile,
        dataset: RevenueExportDataset,
        output: OutputStream
    ) {
        val sheet1Xml = buildRevenueSummarySheetXml(firm, dataset)
        val sheet2Xml = buildInvoicesSheetXml(dataset)
        val sheet3Xml = buildPaymentsSheetXml(dataset)
        val sheet4Xml = buildExpensesSheetXml(dataset)

        ZipOutputStream(output).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheet1Xml)
            writeZipEntry(zip, "xl/worksheets/sheet2.xml", sheet2Xml)
            writeZipEntry(zip, "xl/worksheets/sheet3.xml", sheet3Xml)
            writeZipEntry(zip, "xl/worksheets/sheet4.xml", sheet4Xml)
        }
    }

    // -------------------------------------------------------------------------
    // Sheet 1: Revenue Summary (Executive KPIs + Monthly + By Client)
    // -------------------------------------------------------------------------
    private fun buildRevenueSummarySheetXml(
        firm: FirmProfile,
        dataset: RevenueExportDataset
    ): String {
        val sheet = SheetBuilder(
            colWidths = listOf(30.0, 20.0, 12.0, 16.0, 18.0, 16.0, 20.0, 18.0, 16.0, 18.0)
        )

        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val subtitle = firm.subtitle.ifBlank { "Tax & Management Services" }
        val supportEmail = firm.email.ifBlank { FirmProfile.SUPPORT_EMAIL }

        // Title Letterhead
        sheet.addRow(height = 28.0) { r ->
            r.str(1, "$firmName — TOTAL REVENUE REPORT", STYLE_TITLE)
        }
        sheet.addRow(height = 20.0) { r ->
            val taxIds = buildList {
                if (firm.gstEnabled && firm.gstin.isNotBlank()) {
                    add("GSTIN: ${firm.gstin}")
                } else {
                    add("Non-GST (Unregistered)")
                }
                if (firm.pan.isNotBlank()) add("PAN: ${firm.pan}")
                add("Support: $supportEmail")
                add("Period: ${dataset.periodLabel}")
                add("Generated: ${dataset.generatedDate}")
            }.joinToString("  |  ")
            r.str(1, "$subtitle  •  $taxIds", STYLE_SUBTITLE)
        }
        sheet.addBlankRow()

        // Section A: Total Revenue Executive Summary
        sheet.addRow(height = 22.0) { r ->
            r.str(1, "EXECUTIVE REVENUE SUMMARY", STYLE_SECTION_HEADER)
            r.str(2, "AMOUNT (INR)", STYLE_SECTION_HEADER)
            r.str(3, "NOTES / BASIS", STYLE_SECTION_HEADER)
        }

        val kpiRows: List<Triple<String, Long, String>> = listOf(
            Triple("Professional Fee Revenue (excl. Reimb.)", dataset.totalRevenuePaise, "${dataset.invoices.size} active invoices • Fee turnover incl. GST"),
            Triple("Taxable Professional Fees", dataset.taxablePaise, "Net pre-GST fee value (after discount)"),
            Triple("Total Discounts Given", dataset.totalDiscountPaise, "Aggregate line-item discounts across invoices"),
            Triple("CGST Billed", dataset.cgstPaise, "Intra-state Central GST"),
            Triple("SGST Billed", dataset.sgstPaise, "Intra-state State GST"),
            Triple("IGST Billed", dataset.igstPaise, "Inter-state Integrated GST"),
            Triple("Total GST Billed", dataset.totalTaxPaise, "CGST + SGST + IGST"),
            Triple("Reimbursements (Pure Agent, Non-GST)", dataset.totalReimbursementPaise, "Govt./third-party recoveries — excluded from revenue & GST"),
            Triple("Total Receivable (Grand Total)", dataset.totalGrandReceivablePaise, "Fee Revenue + Pure-Agent Reimbursements"),
            Triple("Fees Collected (Bank / UPI / Cash)", dataset.totalCollectedPaise, "${dataset.payments.size} receipt entries"),
            Triple("TDS Deducted u/s 194J", dataset.totalTdsPaise, "Claimable in Form 26AS"),
            Triple("Total Settled (Cash + TDS)", dataset.totalSettledPaise, "Fees Collected + TDS"),
            Triple("Outstanding Receivables", dataset.totalOutstandingPaise, "Unpaid invoice balance"),
            Triple("Approved Expenses", dataset.approvedExpensePaise, "${dataset.expenses.count { it.parsedStatus == ExpenseStatus.APPROVED }} approved entries"),
            Triple("Net Revenue Surplus (Fee Rev. - Approved Spend)", dataset.netSurplusPaise, "Professional Fee Revenue minus Approved Expenses")
        )

        kpiRows.forEachIndexed { index, (label, paise, note) ->
            val isHero = index == 0 || index == kpiRows.lastIndex
            val labelStyle = when {
                index == 0 -> STYLE_HIGHLIGHT_LABEL
                index == kpiRows.lastIndex -> STYLE_TOTAL_LABEL
                index % 2 == 1 -> STYLE_ZEBRA_TEXT
                else -> STYLE_TEXT
            }
            val amtStyle = when {
                index == 0 -> STYLE_HIGHLIGHT_CURRENCY
                index == kpiRows.lastIndex -> STYLE_TOTAL_CURRENCY
                index % 2 == 1 -> STYLE_ZEBRA_CURRENCY
                else -> STYLE_CURRENCY
            }
            val noteStyle = when {
                isHero -> labelStyle
                index % 2 == 1 -> STYLE_ZEBRA_TEXT
                else -> STYLE_TEXT
            }
            sheet.addRow(height = if (isHero) 22.0 else 19.0) { r ->
                r.str(1, label, labelStyle)
                r.currency(2, paise, amtStyle)
                r.str(3, note, noteStyle)
            }
        }

        sheet.addBlankRow()

        // Section B: Monthly Revenue Breakdown
        sheet.addRow(height = 22.0) { r ->
            r.str(1, "MONTHLY REVENUE BREAKDOWN", STYLE_SECTION_HEADER)
        }
        sheet.addRow(height = 22.0) { r ->
            r.str(1, "Month", STYLE_TABLE_HEADER)
            r.str(2, "Period Code", STYLE_TABLE_HEADER)
            r.str(3, "Invoices", STYLE_TABLE_HEADER)
            r.str(4, "Discount (₹)", STYLE_TABLE_HEADER)
            r.str(5, "Taxable Value (₹)", STYLE_TABLE_HEADER)
            r.str(6, "Total GST (₹)", STYLE_TABLE_HEADER)
            r.str(7, "Total Revenue (₹)", STYLE_TABLE_HEADER)
            r.str(8, "Collected (₹)", STYLE_TABLE_HEADER)
            r.str(9, "TDS u/s 194J (₹)", STYLE_TABLE_HEADER)
            r.str(10, "Outstanding (₹)", STYLE_TABLE_HEADER)
        }

        if (dataset.monthlyBreakdown.isEmpty()) {
            sheet.addRow { r ->
                r.str(1, "No invoices recorded in this period.", STYLE_SUBTITLE)
            }
        } else {
            val startRow = sheet.nextRowIndex
            dataset.monthlyBreakdown.forEachIndexed { idx, row ->
                val zebra = idx % 2 == 1
                val sText = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sInt = if (zebra) STYLE_ZEBRA_INT else STYLE_INT
                val sCur = if (zebra) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                sheet.addRow { r ->
                    r.str(1, row.monthLabel, sText)
                    r.str(2, row.monthKey, sText)
                    r.integer(3, row.invoiceCount.toLong(), sInt)
                    r.currency(4, row.discountPaise, sCur)
                    r.currency(5, row.taxablePaise, sCur)
                    r.currency(6, row.gstPaise, sCur)
                    r.currency(7, row.totalRevenuePaise, sCur)
                    r.currency(8, row.collectedPaise, sCur)
                    r.currency(9, row.tdsPaise, sCur)
                    r.currency(10, row.outstandingPaise, sCur)
                }
            }
            val endRow = sheet.nextRowIndex - 1
            sheet.addRow(height = 22.0) { r ->
                r.str(1, "TOTAL", STYLE_TOTAL_LABEL)
                r.str(2, "", STYLE_TOTAL_LABEL)
                r.formulaInt(3, "SUM(C$startRow:C$endRow)", dataset.invoices.size.toLong(), STYLE_TOTAL_INT)
                r.formulaCurrency(4, "SUM(D$startRow:D$endRow)", dataset.totalDiscountPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(5, "SUM(E$startRow:E$endRow)", dataset.taxablePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(6, "SUM(F$startRow:F$endRow)", dataset.totalTaxPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(7, "SUM(G$startRow:G$endRow)", dataset.totalRevenuePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(8, "SUM(H$startRow:H$endRow)", dataset.totalCollectedPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(9, "SUM(I$startRow:I$endRow)", dataset.totalTdsPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(10, "SUM(J$startRow:J$endRow)", dataset.totalOutstandingPaise, STYLE_TOTAL_CURRENCY)
            }
        }

        sheet.addBlankRow()

        // Section C: Revenue by Client
        sheet.addRow(height = 22.0) { r ->
            r.str(1, "REVENUE BY CLIENT", STYLE_SECTION_HEADER)
        }
        sheet.addRow(height = 22.0) { r ->
            r.str(1, "Client Name", STYLE_TABLE_HEADER)
            r.str(2, "Client GSTIN", STYLE_TABLE_HEADER)
            r.str(3, "Invoices", STYLE_TABLE_HEADER)
            r.str(4, "Discount (₹)", STYLE_TABLE_HEADER)
            r.str(5, "Taxable Value (₹)", STYLE_TABLE_HEADER)
            r.str(6, "Total GST (₹)", STYLE_TABLE_HEADER)
            r.str(7, "Total Revenue (₹)", STYLE_TABLE_HEADER)
            r.str(8, "Collected (₹)", STYLE_TABLE_HEADER)
            r.str(9, "TDS u/s 194J (₹)", STYLE_TABLE_HEADER)
            r.str(10, "Outstanding (₹)", STYLE_TABLE_HEADER)
        }

        if (dataset.clientBreakdown.isEmpty()) {
            sheet.addRow { r ->
                r.str(1, "No client revenue recorded in this period.", STYLE_SUBTITLE)
            }
        } else {
            val startRow = sheet.nextRowIndex
            dataset.clientBreakdown.forEachIndexed { idx, row ->
                val zebra = idx % 2 == 1
                val sText = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sInt = if (zebra) STYLE_ZEBRA_INT else STYLE_INT
                val sCur = if (zebra) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                sheet.addRow { r ->
                    r.str(1, row.clientName, sText)
                    r.str(2, row.clientGstin.ifBlank { "-" }, sText)
                    r.integer(3, row.invoiceCount.toLong(), sInt)
                    r.currency(4, row.discountPaise, sCur)
                    r.currency(5, row.taxablePaise, sCur)
                    r.currency(6, row.gstPaise, sCur)
                    r.currency(7, row.totalRevenuePaise, sCur)
                    r.currency(8, row.collectedPaise, sCur)
                    r.currency(9, row.tdsPaise, sCur)
                    r.currency(10, row.outstandingPaise, sCur)
                }
            }
            val endRow = sheet.nextRowIndex - 1
            sheet.addRow(height = 22.0) { r ->
                r.str(1, "TOTAL", STYLE_TOTAL_LABEL)
                r.str(2, "${dataset.clientBreakdown.size} clients", STYLE_TOTAL_LABEL)
                r.formulaInt(3, "SUM(C$startRow:C$endRow)", dataset.invoices.size.toLong(), STYLE_TOTAL_INT)
                r.formulaCurrency(4, "SUM(D$startRow:D$endRow)", dataset.totalDiscountPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(5, "SUM(E$startRow:E$endRow)", dataset.taxablePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(6, "SUM(F$startRow:F$endRow)", dataset.totalTaxPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(7, "SUM(G$startRow:G$endRow)", dataset.totalRevenuePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(8, "SUM(H$startRow:H$endRow)", dataset.totalCollectedPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(9, "SUM(I$startRow:I$endRow)", dataset.totalTdsPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(10, "SUM(J$startRow:J$endRow)", dataset.totalOutstandingPaise, STYLE_TOTAL_CURRENCY)
            }
        }

        return sheet.buildXml()
    }

    // -------------------------------------------------------------------------
    // Sheet 2: Invoices Register
    // -------------------------------------------------------------------------
    private fun buildInvoicesSheetXml(dataset: RevenueExportDataset): String {
        val sheet = SheetBuilder(
            colWidths = listOf(
                18.0, 22.0, 14.0, 14.0, 13.0, 28.0, 18.0, 22.0, 15.0,
                15.0, 17.0, 14.0, 14.0, 14.0, 16.0, 18.0, 19.0, 19.0, 17.0, 15.0, 17.0
            )
        )

        sheet.addRow(height = 24.0) { r ->
            r.str(1, "Invoice No.", STYLE_TABLE_HEADER)
            r.str(2, "Invoice Type", STYLE_TABLE_HEADER)
            r.str(3, "Issue Date", STYLE_TABLE_HEADER)
            r.str(4, "Due Date", STYLE_TABLE_HEADER)
            r.str(5, "Financial Year", STYLE_TABLE_HEADER)
            r.str(6, "Client Name", STYLE_TABLE_HEADER)
            r.str(7, "Client GSTIN", STYLE_TABLE_HEADER)
            r.str(8, "Tax Mode", STYLE_TABLE_HEADER)
            r.str(9, "Status", STYLE_TABLE_HEADER)
            r.str(10, "Discount (₹)", STYLE_TABLE_HEADER)
            r.str(11, "Taxable Value (₹)", STYLE_TABLE_HEADER)
            r.str(12, "CGST (₹)", STYLE_TABLE_HEADER)
            r.str(13, "SGST (₹)", STYLE_TABLE_HEADER)
            r.str(14, "IGST (₹)", STYLE_TABLE_HEADER)
            r.str(15, "Total GST (₹)", STYLE_TABLE_HEADER)
            r.str(16, "Fee Revenue (₹)", STYLE_TABLE_HEADER)
            r.str(17, "Reimb. Non-GST (₹)", STYLE_TABLE_HEADER)
            r.str(18, "Grand Total (₹)", STYLE_TABLE_HEADER)
            r.str(19, "Amount Received (₹)", STYLE_TABLE_HEADER)
            r.str(20, "TDS u/s 194J (₹)", STYLE_TABLE_HEADER)
            r.str(21, "Balance Due (₹)", STYLE_TABLE_HEADER)
        }

        if (dataset.invoices.isEmpty()) {
            sheet.addRow { r ->
                r.str(1, "No matching invoices for ${dataset.periodLabel}.", STYLE_SUBTITLE)
            }
        } else {
            val startRow = sheet.nextRowIndex
            dataset.invoices.forEachIndexed { idx, inv ->
                val zebra = idx % 2 == 1
                val sText = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sCur = if (zebra) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                sheet.addRow { r ->
                    r.str(1, inv.invoiceNumber, sText)
                    r.str(2, inv.parsedType.label, sText)
                    r.str(3, inv.issueDate, sText)
                    r.str(4, inv.dueDate, sText)
                    r.str(5, inv.financialYear, sText)
                    r.str(6, inv.clientName, sText)
                    r.str(7, inv.clientGstin.ifBlank { "-" }, sText)
                    r.str(8, inv.parsedTaxMode.label, sText)
                    r.str(9, inv.parsedStatus.label, sText)
                    r.currency(10, inv.effectiveDiscountPaise(), sCur)
                    r.currency(11, inv.subtotalPaise, sCur)
                    r.currency(12, inv.cgstPaise, sCur)
                    r.currency(13, inv.sgstPaise, sCur)
                    r.currency(14, inv.igstPaise, sCur)
                    r.currency(15, inv.totalTaxPaise, sCur)
                    r.currency(16, inv.feeTotalInclTaxPaise, sCur)
                    r.currency(17, inv.effectiveReimbursementPaise(), sCur)
                    r.currency(18, inv.grandTotalPaise, sCur)
                    r.currency(19, inv.amountPaidPaise, sCur)
                    r.currency(20, inv.tdsDeductedPaise, sCur)
                    r.currency(21, inv.balanceDuePaise, sCur)
                }
            }
            val endRow = sheet.nextRowIndex - 1
            sheet.addRow(height = 22.0) { r ->
                r.str(1, "TOTAL", STYLE_TOTAL_LABEL)
                r.str(2, "${dataset.invoices.size} invoices", STYLE_TOTAL_LABEL)
                for (c in 3..9) r.str(c, "", STYLE_TOTAL_LABEL)
                r.formulaCurrency(10, "SUM(J$startRow:J$endRow)", dataset.totalDiscountPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(11, "SUM(K$startRow:K$endRow)", dataset.taxablePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(12, "SUM(L$startRow:L$endRow)", dataset.cgstPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(13, "SUM(M$startRow:M$endRow)", dataset.sgstPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(14, "SUM(N$startRow:N$endRow)", dataset.igstPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(15, "SUM(O$startRow:O$endRow)", dataset.totalTaxPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(16, "SUM(P$startRow:P$endRow)", dataset.totalRevenuePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(17, "SUM(Q$startRow:Q$endRow)", dataset.totalReimbursementPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(18, "SUM(R$startRow:R$endRow)", dataset.totalGrandReceivablePaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(19, "SUM(S$startRow:S$endRow)", dataset.totalCollectedPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(20, "SUM(T$startRow:T$endRow)", dataset.totalTdsPaise, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(21, "SUM(U$startRow:U$endRow)", dataset.totalOutstandingPaise, STYLE_TOTAL_CURRENCY)
            }
        }

        return sheet.buildXml()
    }

    // -------------------------------------------------------------------------
    // Sheet 3: Receipts & TDS Ledger
    // -------------------------------------------------------------------------
    private fun buildPaymentsSheetXml(dataset: RevenueExportDataset): String {
        val sheet = SheetBuilder(
            colWidths = listOf(14.0, 18.0, 28.0, 16.0, 22.0, 18.0, 16.0, 18.0, 28.0)
        )

        sheet.addRow(height = 24.0) { r ->
            r.str(1, "Payment Date", STYLE_TABLE_HEADER)
            r.str(2, "Invoice No.", STYLE_TABLE_HEADER)
            r.str(3, "Client Name", STYLE_TABLE_HEADER)
            r.str(4, "Payment Mode", STYLE_TABLE_HEADER)
            r.str(5, "Reference / UTR", STYLE_TABLE_HEADER)
            r.str(6, "Amount Received (₹)", STYLE_TABLE_HEADER)
            r.str(7, "TDS Deducted (₹)", STYLE_TABLE_HEADER)
            r.str(8, "Total Settled (₹)", STYLE_TABLE_HEADER)
            r.str(9, "Notes", STYLE_TABLE_HEADER)
        }

        if (dataset.payments.isEmpty()) {
            sheet.addRow { r ->
                r.str(1, "No fee receipts recorded for ${dataset.periodLabel}.", STYLE_SUBTITLE)
            }
        } else {
            val startRow = sheet.nextRowIndex
            dataset.payments.forEachIndexed { idx, pay ->
                val zebra = idx % 2 == 1
                val sText = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sCur = if (zebra) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                sheet.addRow { r ->
                    r.str(1, pay.paymentDate, sText)
                    r.str(2, pay.invoiceNumber, sText)
                    r.str(3, pay.clientName, sText)
                    r.str(4, pay.parsedMode.label, sText)
                    r.str(5, pay.referenceNo.ifBlank { "-" }, sText)
                    r.currency(6, pay.amountReceivedPaise, sCur)
                    r.currency(7, pay.tdsDeductedPaise, sCur)
                    r.currency(8, pay.totalSettledPaise, sCur)
                    r.str(9, pay.notes, sText)
                }
            }
            val endRow = sheet.nextRowIndex - 1
            val sumReceived = dataset.payments.sumOf { it.amountReceivedPaise }
            val sumTds = dataset.payments.sumOf { it.tdsDeductedPaise }
            val sumSettled = dataset.payments.sumOf { it.totalSettledPaise }
            sheet.addRow(height = 22.0) { r ->
                r.str(1, "TOTAL", STYLE_TOTAL_LABEL)
                r.str(2, "${dataset.payments.size} receipts", STYLE_TOTAL_LABEL)
                for (c in 3..5) r.str(c, "", STYLE_TOTAL_LABEL)
                r.formulaCurrency(6, "SUM(F$startRow:F$endRow)", sumReceived, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(7, "SUM(G$startRow:G$endRow)", sumTds, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(8, "SUM(H$startRow:H$endRow)", sumSettled, STYLE_TOTAL_CURRENCY)
                r.str(9, "", STYLE_TOTAL_LABEL)
            }
        }

        return sheet.buildXml()
    }

    // -------------------------------------------------------------------------
    // Sheet 4: Expenses Ledger
    // -------------------------------------------------------------------------
    private fun buildExpensesSheetXml(dataset: RevenueExportDataset): String {
        val sheet = SheetBuilder(
            colWidths = listOf(14.0, 28.0, 22.0, 22.0, 22.0, 16.0, 15.0, 16.0, 14.0, 17.0, 20.0, 20.0)
        )

        sheet.addRow(height = 24.0) { r ->
            r.str(1, "Expense Date", STYLE_TABLE_HEADER)
            r.str(2, "Title", STYLE_TABLE_HEADER)
            r.str(3, "Category", STYLE_TABLE_HEADER)
            r.str(4, "Vendor", STYLE_TABLE_HEADER)
            r.str(5, "Client", STYLE_TABLE_HEADER)
            r.str(6, "Status", STYLE_TABLE_HEADER)
            r.str(7, "Payment Mode", STYLE_TABLE_HEADER)
            r.str(8, "Base Cost (₹)", STYLE_TABLE_HEADER)
            r.str(9, "GST (₹)", STYLE_TABLE_HEADER)
            r.str(10, "Total Amount (₹)", STYLE_TABLE_HEADER)
            r.str(11, "Submitted By", STYLE_TABLE_HEADER)
            r.str(12, "Reviewed By", STYLE_TABLE_HEADER)
        }

        if (dataset.expenses.isEmpty()) {
            sheet.addRow { r ->
                r.str(1, "No expenses recorded for ${dataset.periodLabel}.", STYLE_SUBTITLE)
            }
        } else {
            val startRow = sheet.nextRowIndex
            dataset.expenses.forEachIndexed { idx, exp ->
                val zebra = idx % 2 == 1
                val sText = if (zebra) STYLE_ZEBRA_TEXT else STYLE_TEXT
                val sCur = if (zebra) STYLE_ZEBRA_CURRENCY else STYLE_CURRENCY
                sheet.addRow { r ->
                    r.str(1, exp.expenseDate, sText)
                    r.str(2, exp.title, sText)
                    r.str(3, exp.parsedCategory.label, sText)
                    r.str(4, exp.vendorName.ifBlank { "-" }, sText)
                    r.str(5, exp.clientName.ifBlank { "-" }, sText)
                    r.str(6, exp.parsedStatus.label, sText)
                    r.str(7, exp.parsedPaymentMode.label, sText)
                    r.currency(8, exp.netCostPaise, sCur)
                    r.currency(9, exp.gstPaise, sCur)
                    r.currency(10, exp.amountPaise, sCur)
                    r.str(11, exp.submittedByName.ifBlank { exp.submittedByEmail }, sText)
                    r.str(12, exp.reviewedByName.ifBlank { "-" }, sText)
                }
            }
            val endRow = sheet.nextRowIndex - 1
            val sumBase = dataset.expenses.sumOf { it.netCostPaise }
            val sumGst = dataset.expenses.sumOf { it.gstPaise }
            val sumTotal = dataset.expenses.sumOf { it.amountPaise }
            sheet.addRow(height = 22.0) { r ->
                r.str(1, "TOTAL", STYLE_TOTAL_LABEL)
                r.str(2, "${dataset.expenses.size} expenses", STYLE_TOTAL_LABEL)
                for (c in 3..7) r.str(c, "", STYLE_TOTAL_LABEL)
                r.formulaCurrency(8, "SUM(H$startRow:H$endRow)", sumBase, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(9, "SUM(I$startRow:I$endRow)", sumGst, STYLE_TOTAL_CURRENCY)
                r.formulaCurrency(10, "SUM(J$startRow:J$endRow)", sumTotal, STYLE_TOTAL_CURRENCY)
                r.str(11, "", STYLE_TOTAL_LABEL)
                r.str(12, "", STYLE_TOTAL_LABEL)
            }
        }

        return sheet.buildXml()
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private fun isDateInFinancialYear(isoDate: String, fyLabel: String): Boolean {
        if (isoDate.length < 10) return false
        val startYear = fyLabel.removePrefix("FY").trim().take(4).toIntOrNull() ?: return false
        val fyStart = "$startYear-04-01"
        val fyEnd = "${startYear + 1}-03-31"
        return isoDate >= fyStart && isoDate <= fyEnd
    }

    private fun formatMonthLabel(monthKey: String): String {
        if (monthKey.length != 7) return monthKey
        return try {
            val parser = SimpleDateFormat("yyyy-MM", Locale.US).apply { isLenient = false }
            val formatter = SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
            val date = parser.parse(monthKey) ?: return monthKey
            formatter.format(date)
        } catch (_: Exception) {
            monthKey
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun columnLetter(colIndex1Based: Int): String {
        var n = colIndex1Based
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun formatRupeesNumber(paise: Long): String =
        String.format(Locale.US, "%.2f", paise / 100.0)

    private class RowBuilder(private val rowIndex: Int) {
        private val cells = StringBuilder()

        fun str(col: Int, value: String, styleId: Int = STYLE_TEXT) {
            val ref = "${columnLetter(col)}$rowIndex"
            cells.append("<c r=\"$ref\" s=\"$styleId\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
            cells.append(escapeXml(value))
            cells.append("</t></is></c>")
        }

        fun integer(col: Int, value: Long, styleId: Int = STYLE_INT) {
            val ref = "${columnLetter(col)}$rowIndex"
            cells.append("<c r=\"$ref\" s=\"$styleId\"><v>$value</v></c>")
        }

        fun currency(col: Int, paise: Long, styleId: Int = STYLE_CURRENCY) {
            val ref = "${columnLetter(col)}$rowIndex"
            cells.append("<c r=\"$ref\" s=\"$styleId\"><v>${formatRupeesNumber(paise)}</v></c>")
        }

        fun formulaInt(col: Int, formula: String, cachedValue: Long, styleId: Int) {
            val ref = "${columnLetter(col)}$rowIndex"
            cells.append("<c r=\"$ref\" s=\"$styleId\"><f>$formula</f><v>$cachedValue</v></c>")
        }

        fun formulaCurrency(col: Int, formula: String, cachedPaise: Long, styleId: Int) {
            val ref = "${columnLetter(col)}$rowIndex"
            cells.append("<c r=\"$ref\" s=\"$styleId\"><f>$formula</f><v>${formatRupeesNumber(cachedPaise)}</v></c>")
        }

        fun build(): String = cells.toString()
    }

    private class SheetBuilder(private val colWidths: List<Double>) {
        private val rowsXml = StringBuilder()
        var nextRowIndex: Int = 1
            private set

        fun addRow(height: Double? = null, block: (RowBuilder) -> Unit) {
            val rIdx = nextRowIndex++
            val rb = RowBuilder(rIdx)
            block(rb)
            val htAttr = if (height != null) {
                " ht=\"${String.format(Locale.US, "%.1f", height)}\" customHeight=\"1\""
            } else {
                ""
            }
            rowsXml.append("<row r=\"$rIdx\"$htAttr>")
            rowsXml.append(rb.build())
            rowsXml.append("</row>\n")
        }

        fun addBlankRow() {
            nextRowIndex++
        }

        fun buildXml(): String {
            val colsXml = buildString {
                if (colWidths.isNotEmpty()) {
                    append("<cols>")
                    colWidths.forEachIndexed { idx, w ->
                        val c = idx + 1
                        append("<col min=\"$c\" max=\"$c\" width=\"${String.format(Locale.US, "%.1f", w)}\" customWidth=\"1\"/>")
                    }
                    append("</cols>")
                }
            }
            return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews><sheetView workbookViewId="0"/></sheetViews>
  <sheetFormatPr defaultRowHeight="19"/>
  $colsXml
  <sheetData>
$rowsXml  </sheetData>
</worksheet>"""
        }
    }

    // -------------------------------------------------------------------------
    // OOXML Style IDs (matching STYLES_XML cellXfs order)
    // -------------------------------------------------------------------------
    private const val STYLE_TEXT = 0
    private const val STYLE_TITLE = 1
    private const val STYLE_SUBTITLE = 2
    private const val STYLE_SECTION_HEADER = 3
    private const val STYLE_TABLE_HEADER = 4
    private const val STYLE_CURRENCY = 5
    private const val STYLE_INT = 6
    private const val STYLE_ZEBRA_TEXT = 7
    private const val STYLE_ZEBRA_CURRENCY = 8
    private const val STYLE_ZEBRA_INT = 9
    private const val STYLE_TOTAL_LABEL = 10
    private const val STYLE_TOTAL_CURRENCY = 11
    private const val STYLE_TOTAL_INT = 12
    private const val STYLE_HIGHLIGHT_LABEL = 13
    private const val STYLE_HIGHLIGHT_CURRENCY = 14

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private const val WORKBOOK_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Revenue Summary" sheetId="1" r:id="rId1"/>
    <sheet name="Invoices Register" sheetId="2" r:id="rId2"/>
    <sheet name="Receipts &amp; TDS" sheetId="3" r:id="rId3"/>
    <sheet name="Expenses" sheetId="4" r:id="rId4"/>
  </sheets>
</workbook>"""

    private const val WORKBOOK_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet4.xml"/>
  <Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="2">
    <numFmt numFmtId="164" formatCode="₹#,##0.00;₹-#,##0.00;₹0.00"/>
    <numFmt numFmtId="165" formatCode="#,##0"/>
  </numFmts>
  <fonts count="5">
    <font><sz val="10"/><color rgb="FF182433"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FF0E2439"/><name val="Calibri"/></font>
    <font><i/><sz val="10"/><color rgb="FF5A6778"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF0E2439"/><name val="Calibri"/></font>
  </fonts>
  <fills count="6">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0E2439"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF6ECD4"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFFAF8F4"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE6F4EA"/></patternFill></fill>
  </fills>
  <borders count="3">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFD8D1C2"/></left>
      <right style="thin"><color rgb="FFD8D1C2"/></right>
      <top style="thin"><color rgb="FFD8D1C2"/></top>
      <bottom style="thin"><color rgb="FFD8D1C2"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left/><right/>
      <top style="thin"><color rgb="FF0E2439"/></top>
      <bottom style="double"><color rgb="FF0E2439"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="15">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="3" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="4" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="4" fillId="3" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="4" fillId="3" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="164" fontId="4" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
  </cellXfs>
</styleSheet>"""
}
