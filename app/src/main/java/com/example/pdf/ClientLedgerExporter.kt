package com.example.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentRecord
import com.example.excel.RevenueExcelExporter
import com.example.mail.WhatsAppShareManager
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ClientLedgerEntry(
    val date: String,
    val type: String, // "INVOICE" or "PAYMENT"
    val reference: String,
    val particulars: String,
    val debitPaise: Long,
    val creditPaise: Long,
    val runningBalancePaise: Long
)

data class ClientLedgerStatement(
    val client: Client,
    val periodLabel: String,
    val generatedDate: String,
    val entries: List<ClientLedgerEntry>,
    val totalBilledPaise: Long,
    val totalReceivedPaise: Long,
    val totalTdsPaise: Long,
    val totalDiscountPaise: Long,
    val closingBalancePaise: Long
)

object ClientLedgerExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f

    private val colorNavy = Color.parseColor("#0E2439")
    private val colorGold = Color.parseColor("#B8892E")
    private val colorInk = Color.parseColor("#111C28")
    private val colorMuted = Color.parseColor("#526173")
    private val colorRule = Color.parseColor("#D8D1C2")
    private val colorRowAlt = Color.parseColor("#FAF8F4")
    private val colorPaid = Color.parseColor("#146C43")

    fun buildStatement(
        client: Client,
        allInvoices: List<Invoice>,
        allPayments: List<PaymentRecord>,
        financialYearFilter: String? = null
    ): ClientLedgerStatement {
        val clientInvoices = allInvoices
            .filter {
                it.clientId == client.id &&
                    it.parsedStatus != InvoiceStatus.CANCELLED &&
                    it.parsedStatus != InvoiceStatus.DRAFT
            }
            .filter { inv ->
                financialYearFilter.isNullOrBlank() ||
                    inv.financialYear.equals(financialYearFilter, ignoreCase = true)
            }

        val matchingInvoiceIds = clientInvoices.map { it.id }.toSet()
        val clientPayments = allPayments.filter { p ->
            p.clientId == client.id &&
                (financialYearFilter.isNullOrBlank() || p.invoiceId in matchingInvoiceIds)
        }

        val rawItems = mutableListOf<Triple<String, Int, ClientLedgerEntry>>()
        clientInvoices.forEach { inv ->
            val summaryDesc = inv.items.firstOrNull()?.description?.take(42).orEmpty().ifBlank { inv.parsedType.label }
            val extraCount = (inv.items.size - 1).coerceAtLeast(0)
            val fullDesc = if (extraCount > 0) "$summaryDesc (+$extraCount more)" else summaryDesc
            rawItems.add(
                Triple(
                    inv.issueDate,
                    0,
                    ClientLedgerEntry(
                        date = inv.issueDate,
                        type = "INVOICE",
                        reference = inv.invoiceNumber,
                        particulars = fullDesc,
                        debitPaise = inv.grandTotalPaise,
                        creditPaise = 0L,
                        runningBalancePaise = 0L
                    )
                )
            )
        }
        clientPayments.forEach { pay ->
            val detail = buildList {
                add(pay.parsedMode.label)
                if (pay.referenceNo.isNotBlank()) add("Ref ${pay.referenceNo}")
                if (pay.tdsDeductedPaise > 0L) add("incl. TDS ${CurrencyFormatter.formatInr(pay.tdsDeductedPaise, false)}")
            }.joinToString(" • ")
            rawItems.add(
                Triple(
                    pay.paymentDate,
                    1,
                    ClientLedgerEntry(
                        date = pay.paymentDate,
                        type = "PAYMENT",
                        reference = "RCP / ${pay.invoiceNumber}",
                        particulars = detail,
                        debitPaise = 0L,
                        creditPaise = pay.totalSettledPaise,
                        runningBalancePaise = 0L
                    )
                )
            )
        }

        var running = 0L
        val orderedEntries = rawItems
            .sortedWith(compareBy<Triple<String, Int, ClientLedgerEntry>> { it.first }.thenBy { it.second })
            .map { (_, _, entry) ->
                running = (running + entry.debitPaise - entry.creditPaise)
                entry.copy(runningBalancePaise = running)
            }

        val totalBilled = clientInvoices.sumOf { it.grandTotalPaise }
        val totalReceived = clientPayments.sumOf { it.amountReceivedPaise }
        val totalTds = clientPayments.sumOf { it.tdsDeductedPaise }
        val totalDiscount = clientInvoices.sumOf { it.effectiveDiscountPaise() }
        val closing = (totalBilled - totalReceived - totalTds).coerceAtLeast(0L)

        return ClientLedgerStatement(
            client = client,
            periodLabel = financialYearFilter?.takeIf { it.isNotBlank() } ?: "All Financial Years",
            generatedDate = DateUtils.todayIso(),
            entries = orderedEntries,
            totalBilledPaise = totalBilled,
            totalReceivedPaise = totalReceived,
            totalTdsPaise = totalTds,
            totalDiscountPaise = totalDiscount,
            closingBalancePaise = closing
        )
    }

    private fun safeFilePrefix(client: Client, periodLabel: String): String {
        val c = client.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).trim('_').ifBlank { "Client" }
        val p = periodLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(16).trim('_')
        return "BSquare_Ledger_${c}_${p}"
    }

    fun generateClientLedgerPdf(
        context: Context,
        firm: FirmProfile,
        statement: ClientLedgerStatement
    ): File {
        val doc = PdfDocument()
        try {
            val entriesPerPageFirst = 16
            val entriesPerPageNext = 24
            val chunks = mutableListOf<List<ClientLedgerEntry>>()
            if (statement.entries.isEmpty()) {
                chunks.add(emptyList())
            } else {
                var idx = 0
                while (idx < statement.entries.size) {
                    val limit = if (chunks.isEmpty()) entriesPerPageFirst else entriesPerPageNext
                    chunks.add(statement.entries.subList(idx, minOf(idx + limit, statement.entries.size)))
                    idx += limit
                }
            }

            chunks.forEachIndexed { pageIndex, chunk ->
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = doc.startPage(pageInfo)
                drawLedgerPage(
                    canvas = page.canvas,
                    firm = firm,
                    statement = statement,
                    entries = chunk,
                    pageNumber = pageIndex + 1,
                    totalPages = chunks.size
                )
                doc.finishPage(page)
            }

            val dir = File(context.cacheDir, "ledgers").apply { mkdirs() }
            val outFile = File(dir, "${safeFilePrefix(statement.client, statement.periodLabel)}.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return outFile
        } finally {
            doc.close()
        }
    }

    private fun drawLedgerPage(
        canvas: android.graphics.Canvas,
        firm: FirmProfile,
        statement: ClientLedgerStatement,
        entries: List<ClientLedgerEntry>,
        pageNumber: Int,
        totalPages: Int
    ) {
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), Paint().apply { color = Color.WHITE })
        val navyPaint = Paint().apply { color = colorNavy }
        val goldPaint = Paint().apply { color = colorGold }
        val rulePaint = Paint().apply { color = colorRule; strokeWidth = 0.8f }

        val firmName = firm.firmName.ifBlank { "B Square and Associates" }
        val subtitle = firm.subtitle.ifBlank { "Tax & Management Services" }
        val email = firm.resolvedHeaderEmail()
        val signatory = firm.resolvedSignatoryName()

        // Header Banner
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 86f, navyPaint)
        canvas.drawRect(0f, 86f, PAGE_WIDTH.toFloat(), 90f, goldPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8CFA0")
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val smallRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D6DFEA")
            textSize = 8.5f
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawText(firmName, MARGIN, 34f, titlePaint)
        canvas.drawText(subtitle.uppercase(), MARGIN, 50f, subPaint)
        canvas.drawText("Email: $email", MARGIN, 68f, Paint(smallRight).apply { textAlign = Paint.Align.LEFT })

        canvas.drawText("CLIENT ACCOUNT STATEMENT", PAGE_WIDTH - MARGIN, 34f, metaRight)
        canvas.drawText("Period: ${statement.periodLabel}", PAGE_WIDTH - MARGIN, 52f, smallRight)
        canvas.drawText("Generated: ${DateUtils.formatDisplay(statement.generatedDate)}", PAGE_WIDTH - MARGIN, 68f, smallRight)

        var y = 112f

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGold
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9f
            typeface = Typeface.SANS_SERIF
        }
        val monoRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }

        if (pageNumber == 1) {
            // Client Block
            canvas.drawText("STATEMENT FOR", MARGIN, y, labelPaint)
            y += 16f
            canvas.drawText(statement.client.name, MARGIN, y, bodyBold)
            val idLine = listOfNotNull(
                statement.client.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
                statement.client.pan.takeIf { it.isNotBlank() }?.let { "PAN: $it" },
                statement.client.phone.takeIf { it.isNotBlank() }?.let { "Ph: $it" }
            ).joinToString("  •  ")
            if (idLine.isNotBlank()) {
                y += 14f
                canvas.drawText(idLine, MARGIN, y, Paint(body).apply { color = colorMuted })
            }
            y += 18f

            // 4 KPI Summary Cards
            val boxW = (PAGE_WIDTH - MARGIN * 2 - 24f) / 4f
            val kpis = listOf(
                Triple("TOTAL BILLED", CurrencyFormatter.formatInr(statement.totalBilledPaise, false), colorNavy),
                Triple("RECEIVED", CurrencyFormatter.formatInr(statement.totalReceivedPaise, false), colorPaid),
                Triple("TDS ADJUSTED", CurrencyFormatter.formatInr(statement.totalTdsPaise, false), colorGold),
                Triple("CLOSING DUE", CurrencyFormatter.formatInr(statement.closingBalancePaise, false), if (statement.closingBalancePaise > 0L) Color.parseColor("#B91C1C") else colorPaid)
            )
            kpis.forEachIndexed { idx, (lbl, value, accent) ->
                val left = MARGIN + idx * (boxW + 8f)
                val rect = RectF(left, y, left + boxW, y + 48f)
                canvas.drawRoundRect(rect, 6f, 6f, Paint().apply { color = colorRowAlt })
                canvas.drawRoundRect(rect, 6f, 6f, Paint().apply { color = colorRule; style = Paint.Style.STROKE; strokeWidth = 0.8f })
                canvas.drawText(lbl, left + 8f, y + 16f, Paint(labelPaint).apply { color = colorMuted; textSize = 7.5f })
                canvas.drawText(value, left + 8f, y + 36f, Paint(bodyBold).apply { color = accent; textSize = 10.5f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) })
            }
            y += 66f
        }

        // Ledger Table Header
        val colDate = MARGIN + 6f
        val colRef = MARGIN + 66f
        val colPart = MARGIN + 158f
        val colDebit = PAGE_WIDTH - MARGIN - 150f
        val colCredit = PAGE_WIDTH - MARGIN - 78f
        val colBal = PAGE_WIDTH - MARGIN - 6f

        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 24f, navyPaint)
        val th = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val thR = Paint(th).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("DATE", colDate, y + 15f, th)
        canvas.drawText("REF / DOC", colRef, y + 15f, th)
        canvas.drawText("PARTICULARS", colPart, y + 15f, th)
        canvas.drawText("DEBIT (₹)", colDebit, y + 15f, thR)
        canvas.drawText("CREDIT (₹)", colCredit, y + 15f, thR)
        canvas.drawText("BALANCE (₹)", colBal, y + 15f, thR)
        y += 24f

        if (entries.isEmpty()) {
            canvas.drawText("No transactions recorded in this period.", MARGIN + 10f, y + 24f, Paint(body).apply { color = colorMuted })
            y += 36f
        } else {
            entries.forEachIndexed { idx, entry ->
                val rowH = 26f
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowH, Paint().apply { color = colorRowAlt })
                }
                canvas.drawText(DateUtils.formatDisplay(entry.date), colDate, y + 16f, Paint(body).apply { textSize = 8f })
                canvas.drawText(entry.reference.take(15), colRef, y + 16f, Paint(body).apply { textSize = 8f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) })
                canvas.drawText(entry.particulars.take(30), colPart, y + 16f, Paint(body).apply { textSize = 8f; color = colorMuted })
                canvas.drawText(
                    if (entry.debitPaise > 0L) CurrencyFormatter.formatInr(entry.debitPaise, false) else "—",
                    colDebit,
                    y + 16f,
                    monoRight
                )
                canvas.drawText(
                    if (entry.creditPaise > 0L) CurrencyFormatter.formatInr(entry.creditPaise, false) else "—",
                    colCredit,
                    y + 16f,
                    Paint(monoRight).apply { color = if (entry.creditPaise > 0L) colorPaid else colorMuted }
                )
                canvas.drawText(
                    CurrencyFormatter.formatInr(entry.runningBalancePaise, false),
                    colBal,
                    y + 16f,
                    Paint(monoRight).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
                )
                y += rowH
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rulePaint)
            }
        }

        if (pageNumber == totalPages) {
            val sigY = maxOf(y + 24f, PAGE_HEIGHT - 102f)
            canvas.drawText("Regards,", PAGE_WIDTH - MARGIN, sigY, Paint(body).apply { textAlign = Paint.Align.RIGHT; color = colorMuted })
            canvas.drawText(signatory, PAGE_WIDTH - MARGIN, sigY + 16f, Paint(bodyBold).apply { textAlign = Paint.Align.RIGHT; color = colorNavy })
            canvas.drawText(firmName, PAGE_WIDTH - MARGIN, sigY + 30f, Paint(body).apply { textAlign = Paint.Align.RIGHT; color = colorMuted })
        }

        canvas.drawText(
            "Page $pageNumber of $totalPages  •  $firmName  •  $email",
            PAGE_WIDTH / 2f,
            PAGE_HEIGHT - 22f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorMuted; textSize = 8f; textAlign = Paint.Align.CENTER }
        )
    }

    fun generateClientLedgerXlsx(
        context: Context,
        firm: FirmProfile,
        statement: ClientLedgerStatement
    ): File {
        val dir = File(context.cacheDir, "ledgers").apply { mkdirs() }
        val outFile = File(dir, "${safeFilePrefix(statement.client, statement.periodLabel)}.xlsx")
        FileOutputStream(outFile).use { fos ->
            ZipOutputStream(BufferedOutputStream(fos)).use { zos ->
                fun putEntry(name: String, xml: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(xml.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                putEntry(
                    "[Content_Types].xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                      <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                    </Types>""".trimIndent()
                )
                putEntry(
                    "_rels/.rels",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>""".trimIndent()
                )
                putEntry(
                    "xl/workbook.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="Client Statement" sheetId="1" r:id="rId1"/></sheets>
                    </workbook>""".trimIndent()
                )
                putEntry(
                    "xl/_rels/workbook.xml.rels",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                      <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                    </Relationships>""".trimIndent()
                )
                putEntry(
                    "xl/styles.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <fonts count="2">
                        <font><sz val="11"/><name val="Calibri"/></font>
                        <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                      </fonts>
                      <fills count="3">
                        <fill><patternFill patternType="none"/></fill>
                        <fill><patternFill patternType="gray125"/></fill>
                        <fill><patternFill patternType="solid"><fgColor rgb="FF0E2439"/></patternFill></fill>
                      </fills>
                      <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                      <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                      <cellXfs count="2">
                        <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                        <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
                      </cellXfs>
                    </styleSheet>""".trimIndent()
                )
                putEntry("xl/worksheets/sheet1.xml", buildLedgerSheetXml(firm, statement))
            }
        }
        return outFile
    }

    private fun buildLedgerSheetXml(firm: FirmProfile, statement: ClientLedgerStatement): String {
        fun esc(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
        fun colName(index: Int): String = ('A'.code + index).toChar().toString()
        fun strCell(row: Int, col: Int, value: String, style: Int = 0): String =
            """<c r="${colName(col)}$row" t="inlineStr" s="$style"><is><t>${esc(value)}</t></is></c>"""
        fun numCell(row: Int, col: Int, paise: Long): String =
            """<c r="${colName(col)}$row" s="0"><v>${String.format(Locale.US, "%.2f", paise / 100.0)}</v></c>"""

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")

        var r = 1
        sb.append("""<row r="$r">${strCell(r, 0, "${firm.firmName.ifBlank { "B Square and Associates" }} — Client Account Statement", 1)}</row>""")
        r++
        sb.append("""<row r="$r">${strCell(r, 0, "Client")}${strCell(r, 1, statement.client.name)}${strCell(r, 2, "Period")}${strCell(r, 3, statement.periodLabel)}</row>""")
        r++
        sb.append("""<row r="$r">${strCell(r, 0, "Total Billed (INR)")}${numCell(r, 1, statement.totalBilledPaise)}${strCell(r, 2, "Total Received (INR)")}${numCell(r, 3, statement.totalReceivedPaise)}</row>""")
        r++
        sb.append("""<row r="$r">${strCell(r, 0, "TDS Adjusted (INR)")}${numCell(r, 1, statement.totalTdsPaise)}${strCell(r, 2, "Closing Balance Due (INR)")}${numCell(r, 3, statement.closingBalancePaise)}</row>""")
        r += 2

        val headers = listOf("Date", "Type", "Reference", "Particulars", "Debit (INR)", "Credit (INR)", "Running Balance (INR)")
        sb.append("""<row r="$r">""")
        headers.forEachIndexed { idx, h -> sb.append(strCell(r, idx, h, 1)) }
        sb.append("</row>")
        r++

        statement.entries.forEach { e ->
            sb.append("""<row r="$r">""")
            sb.append(strCell(r, 0, e.date))
            sb.append(strCell(r, 1, e.type))
            sb.append(strCell(r, 2, e.reference))
            sb.append(strCell(r, 3, e.particulars))
            sb.append(numCell(r, 4, e.debitPaise))
            sb.append(numCell(r, 5, e.creditPaise))
            sb.append(numCell(r, 6, e.runningBalancePaise))
            sb.append("</row>")
            r++
        }

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun shareClientLedgerPdf(
        context: Context,
        firm: FirmProfile,
        statement: ClientLedgerStatement
    ): Result<Unit> = runCatching {
        val pdfFile = generateClientLedgerPdf(context, firm, statement)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Account Statement (${statement.periodLabel}) — ${statement.client.name}")
            putExtra(
                Intent.EXTRA_TEXT,
                "Dear ${statement.client.name},\n\nPlease find attached your Account Statement for ${statement.periodLabel}.\n" +
                    "Total Billed: ${CurrencyFormatter.formatInr(statement.totalBilledPaise)}\n" +
                    "Closing Balance Due: ${CurrencyFormatter.formatInr(statement.closingBalancePaise)}\n\n" +
                    "Regards,\n${firm.resolvedSignatoryName()}\n${firm.firmName.ifBlank { "B Square and Associates" }}"
            )
            clipData = ClipData.newRawUri(pdfFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Client Statement PDF")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun shareClientLedgerViaWhatsApp(
        context: Context,
        firm: FirmProfile,
        statement: ClientLedgerStatement
    ): Result<Unit> = runCatching {
        val pdfFile = generateClientLedgerPdf(context, firm, statement)
        val caption = buildString {
            appendLine("Dear ${statement.client.name},")
            appendLine()
            appendLine("Please find attached your *Account Statement (${statement.periodLabel})* from *${firm.firmName.ifBlank { "B Square and Associates" }}*.")
            appendLine("• Total Billed: ${CurrencyFormatter.formatInr(statement.totalBilledPaise)}")
            appendLine("• Received + TDS: ${CurrencyFormatter.formatInr(statement.totalReceivedPaise + statement.totalTdsPaise)}")
            appendLine("• *Closing Balance Due: ${CurrencyFormatter.formatInr(statement.closingBalancePaise)}*")
            appendLine()
            appendLine("Regards,")
            append("*${firm.resolvedSignatoryName()}*")
        }
        WhatsAppShareManager.sharePdfFileViaWhatsApp(
            context = context,
            pdfFile = pdfFile,
            caption = caption,
            phone = statement.client.phone,
            chooserTitle = "Share Client Statement via WhatsApp"
        ).getOrThrow()
    }

    fun shareClientLedgerXlsx(
        context: Context,
        firm: FirmProfile,
        statement: ClientLedgerStatement
    ): Result<Unit> = runCatching {
        val file = generateClientLedgerXlsx(context, firm, statement)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = RevenueExcelExporter.XLSX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Client Ledger Excel (${statement.periodLabel}) — ${statement.client.name}")
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share Client Ledger Excel (.xlsx)")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
