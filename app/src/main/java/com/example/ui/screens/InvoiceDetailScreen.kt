package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentMode
import com.example.data.PaymentRecord
import com.example.data.ReminderCadence
import com.example.data.TaxMode
import com.example.data.UserRole
import com.example.mail.WhatsAppShareManager
import com.example.pdf.InvoicePdfGenerator
import com.example.pdf.PaymentReceiptPdfGenerator
import com.example.ui.components.InvoiceStatusChip
import com.example.ui.components.InvoiceUpiQrCard
import com.example.ui.components.UpiPaymentQrDialog
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceDetailScreen(
    firmProfile: FirmProfile,
    invoice: Invoice,
    client: Client?,
    clientEmail: String,
    payments: List<PaymentRecord>,
    currentRole: UserRole,
    isBusy: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenPdfPreview: () -> Unit,
    onSendInvoiceEmail: () -> Unit,
    onSendPaymentReminder: () -> Unit,
    onLogWhatsAppReminder: () -> Unit,
    onUpdateReminderSettings: (Boolean, Long) -> Unit,
    onIssueDraft: () -> Unit,
    onCancelInvoice: () -> Unit,
    onDeleteInvoice: () -> Unit,
    onRecordPayment: (
        amountReceivedPaise: Long,
        tdsDeductedPaise: Long,
        mode: PaymentMode,
        referenceNo: String,
        paymentDate: String,
        notes: String
    ) -> Unit,
    onUndoPayment: (PaymentRecord) -> Unit,
    onResetInvoiceUnpaid: () -> Unit,
    onSaveQuickUpiId: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val semantic = LocalBSquareColors.current

    var showPaymentSheet by remember { mutableStateOf(false) }
    var showUpiQrDialog by remember { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var paymentToUndo by remember { mutableStateOf<PaymentRecord?>(null) }
    var showResetUnpaidConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = invoice.invoiceNumber,
                            style = FinancialTypography.figureMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = invoice.parsedType.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                        IconButton(
                            onClick = { showUpiQrDialog = true },
                            modifier = Modifier.testTag("detail_upi_qr_icon_button")
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = "Show Dynamic UPI Payment QR")
                        }
                    }
                    if (invoice.canEdit && currentRole.canManageBilling) {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("detail_edit_button")) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit invoice")
                        }
                    }
                    if (currentRole.canManageBilling) {
                        IconButton(
                            onClick = onSendInvoiceEmail,
                            modifier = Modifier.testTag("detail_email_icon_button")
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = "Email invoice PDF")
                        }
                    }
                    IconButton(
                        onClick = onOpenPdfPreview,
                        modifier = Modifier.testTag("detail_open_pdf_preview_icon")
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = "Preview and export PDF invoice")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Primary Action Strip
            item(key = "actions_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenPdfPreview,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_preview_pdf_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("PDF Invoice")
                        }

                        when {
                            invoice.parsedStatus == InvoiceStatus.DRAFT && currentRole.canManageBilling -> {
                                OutlinedButton(
                                    onClick = onIssueDraft,
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_issue_draft_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Issue Bill")
                                }
                            }
                            invoice.canRecordPayment && currentRole.canRecordPayments -> {
                                Button(
                                    onClick = { showPaymentSheet = true },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .height(48.dp)
                                        .testTag("detail_record_payment_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = semantic.paid)
                                ) {
                                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Record Receipt")
                                }
                            }
                            invoice.parsedStatus == InvoiceStatus.PAID && invoice.canUndoPayment && currentRole.canRecordPayments -> {
                                OutlinedButton(
                                    onClick = {
                                        if (payments.size == 1) {
                                            paymentToUndo = payments.first()
                                        } else {
                                            showResetUnpaidConfirm = true
                                        }
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .height(48.dp)
                                        .testTag("detail_undo_payment_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Undo Payment", maxLines = 1)
                                }
                            }
                        }
                    }

                    // One-Tap WhatsApp Invoice Share Button
                    OutlinedButton(
                        onClick = {
                            WhatsAppShareManager.shareInvoicePdfViaWhatsApp(
                                context = context,
                                firm = firmProfile,
                                invoice = invoice,
                                client = client,
                                isReminder = false
                            ).onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "Unable to share invoice via WhatsApp")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("detail_whatsapp_invoice_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.paid.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.paid)
                    ) {
                        Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (!client?.phone.isNullOrBlank()) {
                                "Share Invoice PDF on WhatsApp (${client?.phone})"
                            } else {
                                "Share Invoice PDF on WhatsApp"
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Authentic Letterhead Document Preview Card
            item(key = "letterhead_preview") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Top Navy Letterhead Strip
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(semantic.heroBanner)
                                .padding(18.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.7f)),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_bsquare_mark),
                                        contentDescription = "B Square Associates Logo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .padding(4.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = firmProfile.firmName.ifBlank { "B Square and Associates" },
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = MaterialTheme.typography.headlineMedium.fontFamily
                                        ),
                                        color = semantic.heroOnBanner
                                    )
                                    Text(
                                        text = firmProfile.subtitle.ifBlank { "Tax & Management Services" }.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.gold
                                    )
                                }
                                InvoiceStatusChip(invoice = invoice)
                            }
                            val firmIds = buildList {
                                if (firmProfile.frn.isNotBlank()) add("Reg.: ${firmProfile.frn}")
                                if (firmProfile.gstin.isNotBlank()) add("GSTIN: ${firmProfile.gstin}")
                                add("Email: ${firmProfile.resolvedHeaderEmail()}")
                            }.joinToString(" • ")
                            if (firmIds.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = firmIds,
                                    style = FinancialTypography.codeLabel,
                                    color = semantic.heroOnBanner.copy(alpha = 0.85f)
                                )
                            }
                        }

                        // Gold accent rule
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(semantic.gold)
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Client & Dates Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1.2f)) {
                                    Text(
                                        text = "BILL TO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.gold
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = invoice.clientName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (invoice.clientGstin.isNotBlank()) {
                                        Text(
                                            text = "GSTIN: ${invoice.clientGstin}",
                                            style = FinancialTypography.codeLabel,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (invoice.clientStateName.isNotBlank()) {
                                        Text(
                                            text = "${invoice.clientStateName} (${invoice.clientStateCode})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.weight(0.9f)
                                ) {
                                    Text(
                                        text = invoice.financialYear,
                                        style = FinancialTypography.codeLabel,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Issued ${DateUtils.formatDisplay(invoice.issueDate)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Due ${DateUtils.formatDisplay(invoice.dueDate)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (invoice.isOverdue()) semantic.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (invoice.isOverdue()) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Itemized Services
                            Text(
                                text = "PARTICULARS OF SERVICES",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold
                            )
                            invoice.items.forEachIndexed { idx, item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${idx + 1}. ${item.description}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        val detail = buildList {
                                            if (invoice.parsedTaxMode != TaxMode.NON_GST && item.sacCode.isNotBlank()) add("SAC ${item.sacCode}")
                                            if (item.period.isNotBlank()) add(item.period)
                                            if (item.quantity > 1L) add("Qty ${item.quantity} × ${CurrencyFormatter.formatInr(item.ratePaise, false)}")
                                            if (item.discountPaise > 0L) add("Disc -${CurrencyFormatter.formatInr(item.discountPaise, false)}")
                                            if (invoice.parsedTaxMode != TaxMode.NON_GST) add("GST ${item.gstPercent}%")
                                        }.joinToString(" • ")
                                        if (detail.isNotBlank()) {
                                            Text(
                                                text = detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = CurrencyFormatter.formatInr(item.totalPaise),
                                        style = FinancialTypography.figureMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (idx < invoice.items.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                            }

                            if (invoice.hasReimbursements) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = "REIMBURSEMENT OF EXPENSES (PURE AGENT — NON-GST)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.gold
                                )
                                Text(
                                    text = "Paid directly to Govt. / third party on client's behalf; excluded from GST & fee turnover.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (invoice.reimbursements.isNotEmpty()) {
                                    invoice.reimbursements.forEachIndexed { rIdx, rItem ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${rIdx + 1}. ${rItem.description}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                val meta = buildList {
                                                    if (rItem.category.isNotBlank()) add(rItem.category)
                                                    if (rItem.referenceNo.isNotBlank()) add("Ref: ${rItem.referenceNo}")
                                                    add("Non-GST")
                                                }.joinToString(" • ")
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = CurrencyFormatter.formatInr(rItem.amountPaise),
                                                style = FinancialTypography.figureMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        if (rIdx < invoice.reimbursements.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Tax & Balance Breakdown
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val invDiscount = invoice.effectiveDiscountPaise()
                                val invReimb = invoice.effectiveReimbursementPaise()
                                if (invDiscount > 0L) {
                                    DetailRow("Gross Fees", CurrencyFormatter.formatInr(invoice.grossSubtotalPaise()))
                                    DetailRow("Less: Discount", "-${CurrencyFormatter.formatInr(invDiscount)}", semantic.gold)
                                }
                                when (invoice.parsedTaxMode) {
                                    TaxMode.INTRA_STATE -> {
                                        DetailRow("Taxable Value", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                                        DetailRow("CGST", CurrencyFormatter.formatInr(invoice.cgstPaise))
                                        DetailRow("SGST", CurrencyFormatter.formatInr(invoice.sgstPaise))
                                    }
                                    TaxMode.INTER_STATE -> {
                                        DetailRow("Taxable Value", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                                        DetailRow("IGST", CurrencyFormatter.formatInr(invoice.igstPaise))
                                    }
                                    TaxMode.NON_GST -> {
                                        DetailRow("Professional Fees", CurrencyFormatter.formatInr(invoice.subtotalPaise))
                                        DetailRow("GST Status", "Not Applicable (Non-GST)")
                                    }
                                }
                                if (invReimb > 0L) {
                                    DetailRow("Add: Reimbursements (Non-GST)", CurrencyFormatter.formatInr(invReimb), semantic.gold)
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = semantic.goldContainer.copy(alpha = 0.55f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Grand Total",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatInr(invoice.grandTotalPaise),
                                            style = FinancialTypography.figureLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    text = CurrencyFormatter.amountInWordsIndian(invoice.grandTotalPaise),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (invoice.amountPaidPaise > 0L || invoice.tdsDeductedPaise > 0L) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val settledRatio = if (invoice.grandTotalPaise > 0L) {
                                        (invoice.settledPaise.toFloat() / invoice.grandTotalPaise.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    val settledPct = (settledRatio * 100f).toInt()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Settlement Progress",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$settledPct% settled",
                                            style = FinancialTypography.codeLabel,
                                            color = semantic.paid,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { settledRatio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(999.dp)),
                                        color = semantic.paid,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    DetailRow("Received in Bank/Cash", CurrencyFormatter.formatInr(invoice.amountPaidPaise), semantic.paid)
                                    if (invoice.tdsDeductedPaise > 0L) {
                                        DetailRow("TDS Deducted (u/s 194J)", CurrencyFormatter.formatInr(invoice.tdsDeductedPaise), semantic.gold)
                                    }
                                    DetailRow(
                                        label = "Balance Due",
                                        value = CurrencyFormatter.formatInr(invoice.balanceDuePaise),
                                        valueColor = if (invoice.balanceDuePaise > 0L) semantic.partial else semantic.paid,
                                        bold = true
                                    )
                                }
                            }

                            if (invoice.notes.isNotBlank()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = invoice.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "Regards,",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = firmProfile.resolvedSignatoryName(),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = firmProfile.firmName.ifBlank { "B Square and Associates" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Dynamic UPI Payment QR Card for open / unpaid invoices
            if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                item(key = "dynamic_upi_qr_card") {
                    InvoiceUpiQrCard(
                        firmProfile = firmProfile,
                        invoice = invoice,
                        canEditFirmSettings = currentRole.canEditFirmSettings,
                        onExpandFullQr = { showUpiQrDialog = true },
                        onSetupUpiId = { showUpiQrDialog = true },
                        onShowMessage = onShowMessage
                    )
                }
            }

            // Email Dispatch & Payment Reminder Schedule Card
            item(key = "email_reminder_status") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EMAIL & PAYMENT REMINDERS",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold
                            )
                            if (invoice.isReminderDue()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = semantic.overdueContainer
                                ) {
                                    Text(
                                        text = "REMINDER DUE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.overdue,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        // Recipient & Initial Mail Status
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (invoice.initialEmailSentDate.isNotBlank()) {
                                        "Invoice mailed on ${DateUtils.formatDisplay(invoice.initialEmailSentDate)}"
                                    } else {
                                        "Invoice email not sent yet"
                                    },
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = clientEmail.ifBlank { "No client email saved — enter when sending" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (currentRole.canManageBilling) {
                                OutlinedButton(
                                    onClick = onSendInvoiceEmail,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("detail_send_invoice_mail_button")
                                ) {
                                    Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (invoice.initialEmailSentDate.isNotBlank()) "Resend" else "Email Bill")
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        when (invoice.parsedStatus) {
                            InvoiceStatus.PAID -> {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = semantic.paidContainer.copy(alpha = 0.7f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = semantic.paid
                                        )
                                        Column {
                                            Text(
                                                text = "Payment received — reminders stopped",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = semantic.paid
                                            )
                                            if (invoice.reminderCount > 0L) {
                                                Text(
                                                    text = "${invoice.reminderCount} reminder mail${if (invoice.reminderCount == 1L) "" else "s"} sent before settlement.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            InvoiceStatus.CANCELLED -> {
                                Text(
                                    text = "Invoice cancelled — payment reminders disabled.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            InvoiceStatus.DRAFT -> {
                                Text(
                                    text = "Issue this draft invoice to begin sending payment reminder mails (${ReminderCadence.labelFor(invoice.reminderIntervalDays)}).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            InvoiceStatus.ISSUED, InvoiceStatus.PARTIALLY_PAID -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Reminder mails until paid",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        val nextIso = invoice.nextReminderDateIso()
                                        val scheduleHint = when {
                                            !invoice.reminderEnabled -> "Paused — toggle on to follow up until paid"
                                            nextIso == null -> "Active"
                                            nextIso <= DateUtils.todayIso() -> "Reminder due now • Sent ${invoice.reminderCount}x"
                                            else -> "Next reminder: ${DateUtils.formatDisplay(nextIso)} • Sent ${invoice.reminderCount}x"
                                        }
                                        Text(
                                            text = scheduleHint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (invoice.isReminderDue()) semantic.overdue else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = invoice.reminderEnabled,
                                        enabled = currentRole.canManageBilling,
                                        onCheckedChange = { enabled ->
                                            onUpdateReminderSettings(enabled, invoice.reminderIntervalDays)
                                        },
                                        modifier = Modifier.testTag("detail_reminder_switch")
                                    )
                                }

                                if (invoice.reminderEnabled && currentRole.canManageBilling) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(ReminderCadence.options, key = { it.first }) { (days, label) ->
                                            FilterChip(
                                                selected = invoice.reminderIntervalDays == days,
                                                onClick = {
                                                    if (invoice.reminderIntervalDays != days) {
                                                        onUpdateReminderSettings(true, days)
                                                    }
                                                },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                }

                                if (currentRole.canManageBilling) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = onSendPaymentReminder,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("detail_send_reminder_button"),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = semantic.partial)
                                        ) {
                                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Email (#${invoice.reminderCount + 1})", maxLines = 1)
                                        }
                                        Button(
                                            onClick = {
                                                WhatsAppShareManager.shareInvoicePdfViaWhatsApp(
                                                    context = context,
                                                    firm = firmProfile,
                                                    invoice = invoice,
                                                    client = client,
                                                    isReminder = true
                                                ).onSuccess {
                                                    onLogWhatsAppReminder()
                                                }.onFailure { err ->
                                                    onShowMessage(err.localizedMessage ?: "Unable to share WhatsApp reminder")
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("detail_whatsapp_reminder_button"),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = semantic.paid)
                                        ) {
                                            Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("WhatsApp", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Payment & TDS Receipts History
            item(key = "payments_header") {
                Text(
                    text = "PAYMENT & TDS RECEIPTS (${payments.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.gold
                )
            }

            if (payments.isEmpty()) {
                item(key = "no_payments") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "No receipts recorded against this invoice yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (invoice.canUndoPayment && currentRole.canRecordPayments) {
                            OutlinedButton(
                                onClick = { showResetUnpaidConfirm = true },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("detail_reset_unpaid_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Undo Payment & Mark Unpaid")
                            }
                        }
                    }
                }
            } else {
                items(payments, key = { it.id }) { payment ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${payment.parsedMode.label} • ${DateUtils.formatDisplay(payment.paymentDate)}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = CurrencyFormatter.formatInr(payment.totalSettledPaise),
                                    style = FinancialTypography.figureMedium,
                                    color = semantic.paid
                                )
                            }
                            Text(
                                text = "Received ${CurrencyFormatter.formatInr(payment.amountReceivedPaise)}" +
                                    if (payment.tdsDeductedPaise > 0L) "  •  TDS ${CurrencyFormatter.formatInr(payment.tdsDeductedPaise)}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (payment.referenceNo.isNotBlank()) {
                                Text(
                                    text = "Ref / UTR: ${payment.referenceNo}",
                                    style = FinancialTypography.codeLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (payment.notes.isNotBlank()) {
                                Text(
                                    text = payment.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        PaymentReceiptPdfGenerator.shareReceiptPdf(
                                            context = context,
                                            firm = firmProfile,
                                            invoice = invoice,
                                            payment = payment
                                        ).onFailure { err ->
                                            onShowMessage(err.localizedMessage ?: "Unable to generate payment receipt PDF")
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("payment_receipt_pdf_${payment.id}")
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Receipt PDF", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        PaymentReceiptPdfGenerator.shareReceiptViaWhatsApp(
                                            context = context,
                                            firm = firmProfile,
                                            invoice = invoice,
                                            client = client,
                                            payment = payment
                                        ).onFailure { err ->
                                            onShowMessage(err.localizedMessage ?: "Unable to share receipt on WhatsApp")
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, semantic.paid.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.paid),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("payment_receipt_whatsapp_${payment.id}")
                                ) {
                                    Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("WhatsApp", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                            if (currentRole.canRecordPayments && invoice.canUndoPayment) {
                                Spacer(modifier = Modifier.height(2.dp))
                                OutlinedButton(
                                    onClick = { paymentToUndo = payment },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("payment_undo_${payment.id}")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Undo This Payment", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Secondary Management Actions (Cancel / Delete unpaid — Admin & Accountant only)
            if (currentRole.canRecordPayments && (invoice.canCancel || invoice.canDelete)) {
                item(key = "danger_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (invoice.canCancel) {
                            OutlinedButton(
                                onClick = { showCancelConfirm = true },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_cancel_invoice_button"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cancel Bill")
                            }
                        }
                        if (invoice.canDelete) {
                            OutlinedButton(
                                onClick = { showDeleteConfirm = true },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("detail_delete_invoice_button"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete")
                            }
                        }
                    }
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showPaymentSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPaymentSheet = false },
            sheetState = sheetState
        ) {
            RecordPaymentSheetContent(
                invoice = invoice,
                isBusy = isBusy,
                onSubmit = { cash, tds, mode, ref, date, note ->
                    showPaymentSheet = false
                    onRecordPayment(cash, tds, mode, ref, date, note)
                }
            )
        }
    }

    if (showUpiQrDialog) {
        UpiPaymentQrDialog(
            firmProfile = firmProfile,
            invoice = invoice,
            canEditFirmSettings = currentRole.canEditFirmSettings,
            isBusy = isBusy,
            onSaveQuickUpiId = onSaveQuickUpiId,
            onDismiss = { showUpiQrDialog = false },
            onShowMessage = onShowMessage
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("Cancel ${invoice.invoiceNumber}?") },
            text = { Text("Cancelled invoices are locked for audit trail compliance and excluded from receivables.") },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirm = false
                        onCancelInvoice()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Cancel Invoice")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("Keep") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${invoice.invoiceNumber}?") },
            text = { Text("This draft or cancelled bill will be permanently removed.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteInvoice()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Keep") }
            }
        )
    }

    val targetUndoPayment = paymentToUndo
    if (targetUndoPayment != null) {
        val restoredPaid = (invoice.amountPaidPaise - targetUndoPayment.amountReceivedPaise).coerceAtLeast(0L)
        val restoredTds = (invoice.tdsDeductedPaise - targetUndoPayment.tdsDeductedPaise).coerceAtLeast(0L)
        val restoredSettled = restoredPaid + restoredTds
        val restoredBalance = (invoice.grandTotalPaise - restoredSettled).coerceAtLeast(0L)
        val nextStatusLabel = if (restoredSettled == 0L) "Issued (Unpaid)" else "Partially Paid"
        AlertDialog(
            onDismissRequest = { paymentToUndo = null },
            title = { Text("Undo payment of ${CurrencyFormatter.formatInr(targetUndoPayment.totalSettledPaise)}?") },
            text = {
                Text(
                    "This removes the ${targetUndoPayment.parsedMode.label} receipt dated ${DateUtils.formatDisplay(targetUndoPayment.paymentDate)} " +
                        "and restores ${invoice.invoiceNumber} to $nextStatusLabel with balance due ${CurrencyFormatter.formatInr(restoredBalance)}."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        paymentToUndo = null
                        onUndoPayment(targetUndoPayment)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_undo_payment_button")
                ) {
                    Text("Undo Payment")
                }
            },
            dismissButton = {
                TextButton(onClick = { paymentToUndo = null }) { Text("Keep Receipt") }
            }
        )
    }

    if (showResetUnpaidConfirm) {
        AlertDialog(
            onDismissRequest = { showResetUnpaidConfirm = false },
            title = { Text("Mark ${invoice.invoiceNumber} as Unpaid?") },
            text = {
                val receiptNote = if (payments.isNotEmpty()) {
                    "This will remove all ${payments.size} recorded payment receipt(s) and "
                } else {
                    "This will "
                }
                Text(
                    "${receiptNote}restore the full balance due of ${CurrencyFormatter.formatInr(invoice.grandTotalPaise)} (status: Issued)."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetUnpaidConfirm = false
                        onResetInvoiceUnpaid()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_reset_unpaid_button")
                ) {
                    Text("Undo & Mark Unpaid")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetUnpaidConfirm = false }) { Text("Keep Paid") }
            }
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (bold) FinancialTypography.figureMedium else FinancialTypography.codeLabel,
            color = valueColor,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold
        )
    }
}

@Composable
private fun RecordPaymentSheetContent(
    invoice: Invoice,
    isBusy: Boolean,
    onSubmit: (Long, Long, PaymentMode, String, String, String) -> Unit
) {
    val semantic = LocalBSquareColors.current
    var cashText by remember { mutableStateOf(CurrencyFormatter.paiseToEditableRupees(invoice.balanceDuePaise)) }
    var tdsText by remember { mutableStateOf("0") }
    var selectedMode by remember { mutableStateOf(PaymentMode.NEFT_RTGS) }
    var referenceNo by remember { mutableStateOf("") }
    var paymentDate by remember { mutableStateOf(DateUtils.todayIso()) }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val cashPaise = CurrencyFormatter.parseRupeesToPaise(cashText)
    val tdsPaise = CurrencyFormatter.parseRupeesToPaise(tdsText)
    val totalSettling = cashPaise + tdsPaise

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Record Payment & TDS",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Balance Due: ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)}",
            style = FinancialTypography.figureMedium,
            color = semantic.gold
        )

        // 1-tap Section 194J TDS Split & Partial Installment Presets
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "preset_full") {
                AssistChip(
                    onClick = {
                        tdsText = "0"
                        cashText = CurrencyFormatter.paiseToEditableRupees(invoice.balanceDuePaise)
                        errorMsg = null
                    },
                    label = { Text("Full Balance") }
                )
            }
            item(key = "preset_50") {
                AssistChip(
                    onClick = {
                        val half = (invoice.balanceDuePaise / 2L).coerceAtLeast(100L)
                        tdsText = "0"
                        cashText = CurrencyFormatter.paiseToEditableRupees(half)
                        notes = "Partial payment (50% installment)"
                        errorMsg = null
                    },
                    label = { Text("50% Part") },
                    modifier = Modifier.testTag("payment_preset_50_chip")
                )
            }
            item(key = "preset_25") {
                AssistChip(
                    onClick = {
                        val quarter = (invoice.balanceDuePaise / 4L).coerceAtLeast(100L)
                        tdsText = "0"
                        cashText = CurrencyFormatter.paiseToEditableRupees(quarter)
                        notes = "Partial payment (25% advance/installment)"
                        errorMsg = null
                    },
                    label = { Text("25% Part") },
                    modifier = Modifier.testTag("payment_preset_25_chip")
                )
            }
            item(key = "preset_tds") {
                AssistChip(
                    onClick = {
                        val tds10 = ((invoice.subtotalPaise.toDouble() * 0.10).roundToLong())
                            .coerceAtMost(invoice.balanceDuePaise)
                        val netCash = (invoice.balanceDuePaise - tds10).coerceAtLeast(0L)
                        tdsText = CurrencyFormatter.paiseToEditableRupees(tds10).ifEmpty { "0" }
                        cashText = CurrencyFormatter.paiseToEditableRupees(netCash).ifEmpty { "0" }
                        notes = "Settled net of 10% TDS u/s 194J"
                        errorMsg = null
                    },
                    leadingIcon = { Icon(Icons.Filled.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("10% TDS 194J") },
                    modifier = Modifier.testTag("payment_tds_194j_chip")
                )
            }
        }

        if (errorMsg != null) {
            Text(
                text = errorMsg.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = cashText,
                onValueChange = { v ->
                    if (v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) {
                        cashText = v
                        errorMsg = null
                    }
                },
                label = { Text("Net Received (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("payment_cash_input")
            )
            OutlinedTextField(
                value = tdsText,
                onValueChange = { v ->
                    if (v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) {
                        tdsText = v
                        errorMsg = null
                    }
                },
                label = { Text("TDS Deducted (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("payment_tds_input")
            )
        }

        Text(
            text = "Payment Mode",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PaymentMode.entries, key = { it.name }) { mode ->
                FilterChip(
                    selected = selectedMode == mode,
                    onClick = { selectedMode = mode },
                    label = { Text(mode.label) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = referenceNo,
                onValueChange = { referenceNo = it.take(80) },
                label = { Text("UTR / Cheque / Ref") },
                singleLine = true,
                modifier = Modifier.weight(1.2f)
            )
            OutlinedTextField(
                value = paymentDate,
                onValueChange = { paymentDate = it.take(10) },
                label = { Text("Date") },
                singleLine = true,
                modifier = Modifier.weight(0.9f)
            )
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it.take(300) },
            label = { Text("Narration / Remarks") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                if (totalSettling <= 0L) {
                    errorMsg = "Enter a cash amount or TDS greater than zero."
                    return@Button
                }
                if (totalSettling > invoice.balanceDuePaise) {
                    errorMsg = "Total (${CurrencyFormatter.formatInr(totalSettling)}) exceeds balance due."
                    return@Button
                }
                onSubmit(cashPaise, tdsPaise, selectedMode, referenceNo.trim(), paymentDate.trim(), notes.trim())
            },
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("payment_confirm_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Save Receipt (${CurrencyFormatter.formatInr(totalSettling)})")
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
