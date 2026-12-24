package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CaServiceCatalog
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceLineItem
import com.example.data.InvoiceStatus
import com.example.data.InvoiceType
import com.example.data.ReimbursementCatalog
import com.example.data.ReimbursementItem
import com.example.data.ReminderCadence
import com.example.data.TaxMode
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors

private data class EditableLineItem(
    val key: Long,
    val description: String,
    val sacCode: String,
    val period: String,
    val quantityText: String,
    val rateRupeesText: String,
    val discountRupeesText: String = "",
    val gstPercent: Long
)

private data class EditableReimbursementItem(
    val key: Long,
    val description: String,
    val category: String,
    val referenceNo: String,
    val amountRupeesText: String,
    val refHint: String = "Challan / CIN / SRN No."
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceEditorScreen(
    firmProfile: FirmProfile,
    clients: List<Client>,
    existingInvoice: Invoice?,
    preselectedClientId: String?,
    isBusy: Boolean,
    onBack: () -> Unit,
    onQuickAddClient: () -> Unit,
    onSaveInvoice: (Invoice, Boolean, Boolean) -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalBSquareColors.current
    val isEditing = existingInvoice != null

    val initialClient = remember(clients, existingInvoice, preselectedClientId) {
        val targetId = existingInvoice?.clientId ?: preselectedClientId
        clients.firstOrNull { it.id == targetId } ?: clients.firstOrNull()
    }

    var selectedClientId by remember(initialClient) { mutableStateOf(initialClient?.id.orEmpty()) }
    val selectedClient = remember(clients, selectedClientId) {
        clients.firstOrNull { it.id == selectedClientId }
    }

    var invoiceNumber by remember {
        mutableStateOf(existingInvoice?.invoiceNumber ?: firmProfile.formatNextInvoiceNumber())
    }
    var invoiceType by remember {
        mutableStateOf(
            existingInvoice?.parsedType ?: if (firmProfile.gstEnabled) InvoiceType.TAX_INVOICE else InvoiceType.BILL_OF_SUPPLY
        )
    }
    var taxMode by remember {
        mutableStateOf(
            existingInvoice?.parsedTaxMode ?: inferTaxMode(invoiceType, firmProfile, selectedClient)
        )
    }
    var financialYear by remember {
        mutableStateOf(existingInvoice?.financialYear?.ifBlank { DateUtils.currentFinancialYear() } ?: DateUtils.currentFinancialYear())
    }
    var fyDropdownExpanded by remember { mutableStateOf(false) }
    val fyOptions = remember(financialYear) {
        (DateUtils.financialYearOptions() + listOf(financialYear))
            .filter { it.isNotBlank() }
            .distinct()
    }
    val initialIssueDate = existingInvoice?.issueDate ?: DateUtils.todayIso()
    var issueDate by remember { mutableStateOf(initialIssueDate) }
    var paymentTermsDays by remember {
        mutableStateOf(
            if (existingInvoice != null &&
                DateUtils.isValidIsoDate(existingInvoice.issueDate) &&
                DateUtils.isValidIsoDate(existingInvoice.dueDate)
            ) {
                DateUtils.daysBetweenIso(existingInvoice.issueDate, existingInvoice.dueDate).coerceIn(0, 365)
            } else {
                15
            }
        )
    }
    var dueDate by remember {
        mutableStateOf(
            existingInvoice?.dueDate ?: DateUtils.addDaysToIso(initialIssueDate, 15)
        )
    }
    var showIssueDatePicker by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var notes by remember {
        mutableStateOf(existingInvoice?.notes ?: firmProfile.defaultPaymentTerms)
    }
    var sendEmailOnIssue by remember {
        mutableStateOf(!isEditing && firmProfile.autoEmailOnIssue)
    }
    var reminderEnabled by remember {
        mutableStateOf(existingInvoice?.reminderEnabled ?: firmProfile.defaultReminderEnabled)
    }
    var reminderIntervalDays by remember {
        mutableStateOf(existingInvoice?.reminderIntervalDays ?: firmProfile.defaultReminderIntervalDays)
    }

    var nextKey by remember { mutableStateOf(100L) }
    val lineItems = remember {
        mutableStateListOf<EditableLineItem>().apply {
            if (existingInvoice != null && existingInvoice.items.isNotEmpty()) {
                existingInvoice.items.forEachIndexed { idx, item ->
                    add(
                        EditableLineItem(
                            key = idx.toLong() + 1L,
                            description = item.description,
                            sacCode = item.sacCode,
                            period = item.period,
                            quantityText = item.quantity.toString(),
                            rateRupeesText = CurrencyFormatter.paiseToEditableRupees(item.ratePaise),
                            discountRupeesText = CurrencyFormatter.paiseToEditableRupees(item.discountPaise),
                            gstPercent = item.gstPercent
                        )
                    )
                }
            } else {
                add(
                    EditableLineItem(
                        key = 1L,
                        description = "",
                        sacCode = "998231",
                        period = DateUtils.currentFinancialYear(),
                        quantityText = "1",
                        rateRupeesText = "",
                        discountRupeesText = "",
                        gstPercent = if (firmProfile.gstEnabled) firmProfile.defaultGstPercent else 0L
                    )
                )
            }
        }
    }
    var nextReimbKey by remember { mutableStateOf(1000L) }
    val reimbursementItems = remember {
        mutableStateListOf<EditableReimbursementItem>().apply {
            existingInvoice?.reimbursements?.forEachIndexed { idx, item ->
                add(
                    EditableReimbursementItem(
                        key = 500L + idx.toLong(),
                        description = item.description,
                        category = item.category.ifBlank { "Statutory / Govt Fee" },
                        referenceNo = item.referenceNo,
                        amountRupeesText = CurrencyFormatter.paiseToEditableRupees(item.amountPaise)
                    )
                )
            }
        }
    }

    var showClientPicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun applyIssueDateChange(rawDate: String) {
        val cleaned = rawDate.take(10)
        issueDate = cleaned
        if (DateUtils.isValidIsoDate(cleaned)) {
            dueDate = DateUtils.addDaysToIso(cleaned, paymentTermsDays)
        }
    }

    fun applyPaymentTermsDays(days: Int) {
        val safeDays = days.coerceAtLeast(0)
        paymentTermsDays = safeDays
        val baseDate = if (DateUtils.isValidIsoDate(issueDate)) issueDate else DateUtils.todayIso()
        dueDate = DateUtils.addDaysToIso(baseDate, safeDays)
    }

    fun applyManualDueDateChange(rawDueDate: String) {
        val cleaned = rawDueDate.take(10)
        dueDate = cleaned
        if (DateUtils.isValidIsoDate(issueDate) && DateUtils.isValidIsoDate(cleaned)) {
            val diff = DateUtils.daysBetweenIso(issueDate, cleaned)
            if (diff >= 0) {
                paymentTermsDays = diff
            }
        }
    }

    fun applyFinancialYearChange(selectedFy: String) {
        val previousFy = financialYear
        financialYear = selectedFy
        for (i in lineItems.indices) {
            val currentPeriod = lineItems[i].period.trim()
            if (currentPeriod.isEmpty() || currentPeriod == previousFy) {
                lineItems[i] = lineItems[i].copy(period = selectedFy)
            }
        }
    }

    val applyGst = invoiceType == InvoiceType.TAX_INVOICE && taxMode != TaxMode.NON_GST
    val computedItems = lineItems.map { editable ->
        InvoiceLineItem.compute(
            description = editable.description,
            sacCode = editable.sacCode,
            period = editable.period,
            quantity = editable.quantityText.toLongOrNull() ?: 1L,
            ratePaise = CurrencyFormatter.parseRupeesToPaise(editable.rateRupeesText),
            gstPercent = editable.gstPercent,
            applyGst = applyGst,
            discountPaise = CurrencyFormatter.parseRupeesToPaise(editable.discountRupeesText)
        )
    }
    val grossSubtotalPaise = computedItems.sumOf { it.grossPaise() }
    val totalDiscountPaise = computedItems.sumOf { it.discountPaise }
    val subtotalPaise = computedItems.sumOf { it.taxablePaise }
    val totalTaxPaise = computedItems.sumOf { it.taxPaise }
    val cgstPaise = if (applyGst && taxMode == TaxMode.INTRA_STATE) totalTaxPaise / 2L else 0L
    val sgstPaise = if (applyGst && taxMode == TaxMode.INTRA_STATE) totalTaxPaise - cgstPaise else 0L
    val igstPaise = if (applyGst && taxMode == TaxMode.INTER_STATE) totalTaxPaise else 0L
    val computedReimbursements = reimbursementItems.map { editable ->
        ReimbursementItem(
            description = editable.description.trim(),
            category = editable.category.ifBlank { "Statutory / Govt Fee" }.trim(),
            referenceNo = editable.referenceNo.trim(),
            amountPaise = CurrencyFormatter.parseRupeesToPaise(editable.amountRupeesText)
        )
    }
    val reimbursementTotalPaise = computedReimbursements.sumOf { it.amountPaise }
    val grandTotalPaise = subtotalPaise + totalTaxPaise + reimbursementTotalPaise

    fun buildAndSubmit(targetStatus: InvoiceStatus) {
        val client = selectedClient
        if (client == null) {
            validationError = "Please select or add a client first."
            return
        }
        if (invoiceNumber.trim().isEmpty()) {
            validationError = "Invoice number is required."
            return
        }
        val validItems = computedItems.filter { it.description.isNotBlank() && it.grossPaise() > 0L }
        if (validItems.isEmpty()) {
            validationError = "Add at least one service line item with description and fee amount."
            return
        }
        if (validItems.size > 25) {
            validationError = "Maximum 25 service line items allowed per invoice."
            return
        }
        val validReimbursements = computedReimbursements.filter { it.description.isNotBlank() && it.amountPaise > 0L }
        if (validReimbursements.size > 20) {
            validationError = "Maximum 20 reimbursement items allowed per invoice."
            return
        }
        val validReimbPaise = validReimbursements.sumOf { it.amountPaise }
        val validDiscount = validItems.sumOf { it.discountPaise }
        val validSub = validItems.sumOf { it.taxablePaise }
        val validTax = validItems.sumOf { it.taxPaise }
        val validCgst = if (applyGst && taxMode == TaxMode.INTRA_STATE) validTax / 2L else 0L
        val validSgst = if (applyGst && taxMode == TaxMode.INTRA_STATE) validTax - validCgst else 0L
        val validIgst = if (applyGst && taxMode == TaxMode.INTER_STATE) validTax else 0L

        val finalInvoice = (existingInvoice ?: Invoice()).copy(
            invoiceNumber = invoiceNumber.trim(),
            invoiceType = invoiceType.name,
            clientId = client.id,
            clientName = client.name,
            clientEmail = client.email.trim().ifEmpty { existingInvoice?.clientEmail.orEmpty() },
            clientGstin = client.gstin,
            clientPan = client.pan,
            clientAddress = client.address,
            clientStateName = client.stateName,
            clientStateCode = client.stateCode,
            financialYear = financialYear.trim(),
            issueDate = issueDate.trim(),
            dueDate = dueDate.trim(),
            taxMode = if (applyGst) taxMode.name else TaxMode.NON_GST.name,
            items = validItems,
            discountPaise = validDiscount,
            reimbursements = validReimbursements,
            reimbursementPaise = validReimbPaise,
            subtotalPaise = validSub,
            cgstPaise = validCgst,
            sgstPaise = validSgst,
            igstPaise = validIgst,
            totalTaxPaise = validTax,
            grandTotalPaise = validSub + validTax + validReimbPaise,
            status = targetStatus.name,
            notes = notes.trim(),
            reminderEnabled = reminderEnabled,
            reminderIntervalDays = reminderIntervalDays.coerceIn(1L, 30L)
        )
        validationError = null
        val shouldIncrement = !isEditing && invoiceNumber.trim() == firmProfile.formatNextInvoiceNumber()
        val triggerEmailAfterSave = targetStatus == InvoiceStatus.ISSUED && sendEmailOnIssue
        onSaveInvoice(finalInvoice, shouldIncrement, triggerEmailAfterSave)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditing) "Edit ${existingInvoice?.invoiceNumber}" else "New Invoice",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { buildAndSubmit(InvoiceStatus.DRAFT) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("invoice_save_draft_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Draft")
                    }
                    Button(
                        onClick = { buildAndSubmit(InvoiceStatus.ISSUED) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                            .testTag("invoice_issue_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            when {
                                isEditing -> "Save & Issue"
                                sendEmailOnIssue -> "Issue & Email"
                                else -> "Issue Invoice"
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (validationError != null) {
                item(key = "val_err") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // 1. Client Selection Card
            item(key = "client_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "CLIENT / BILL TO",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold
                            )
                            AssistChip(
                                onClick = onQuickAddClient,
                                label = { Text("New Client") },
                                leadingIcon = {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("editor_add_client_chip")
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_client_selector")
                                .clickable { showClientPicker = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (selectedClient != null) {
                                    Text(
                                        text = selectedClient.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val meta = buildList {
                                        add(selectedClient.parsedEntityType.label)
                                        if (selectedClient.gstin.isNotBlank()) add("GSTIN ${selectedClient.gstin}")
                                        if (selectedClient.stateName.isNotBlank()) add("${selectedClient.stateName} (${selectedClient.stateCode})")
                                    }.joinToString(" • ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = if (clients.isEmpty()) "No clients yet — tap 'New Client' above" else "Tap to choose client",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Invoice Header & Tax Regime Card
            item(key = "header_meta") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val showGstControls = firmProfile.gstEnabled || invoiceType == InvoiceType.TAX_INVOICE
                        Text(
                            text = if (showGstControls) "INVOICE DETAILS & GST REGIME" else "INVOICE DETAILS",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )

                        if (showGstControls) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                InvoiceType.entries.forEach { type ->
                                    FilterChip(
                                        selected = invoiceType == type,
                                        onClick = {
                                            invoiceType = type
                                            taxMode = inferTaxMode(type, firmProfile, selectedClient)
                                        },
                                        label = { Text(type.label) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            if (invoiceType == InvoiceType.TAX_INVOICE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = taxMode == TaxMode.INTRA_STATE,
                                        onClick = { taxMode = TaxMode.INTRA_STATE },
                                        label = { Text("CGST + SGST") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilterChip(
                                        selected = taxMode == TaxMode.INTER_STATE,
                                        onClick = { taxMode = TaxMode.INTER_STATE },
                                        label = { Text("IGST") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "Non-GST Professional Fee Bill (Unregistered Firm • 0% GST). Enable GST anytime in Practice Settings once registered.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = invoiceNumber,
                                onValueChange = { invoiceNumber = it.take(50) },
                                label = { Text("Invoice No. *") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("editor_invoice_number_input")
                            )
                            ExposedDropdownMenuBox(
                                expanded = fyDropdownExpanded,
                                onExpandedChange = { fyDropdownExpanded = !fyDropdownExpanded },
                                modifier = Modifier.weight(1.0f)
                            ) {
                                OutlinedTextField(
                                    value = financialYear,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("FY") },
                                    singleLine = true,
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = fyDropdownExpanded)
                                    },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("editor_fy_dropdown")
                                )
                                ExposedDropdownMenu(
                                    expanded = fyDropdownExpanded,
                                    onDismissRequest = { fyDropdownExpanded = false }
                                ) {
                                    fyOptions.forEach { fyOption ->
                                        DropdownMenuItem(
                                            text = { Text(fyOption) },
                                            onClick = {
                                                applyFinancialYearChange(fyOption)
                                                fyDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = issueDate,
                                onValueChange = { applyIssueDateChange(it) },
                                label = { Text("Issue Date") },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showIssueDatePicker = true },
                                        modifier = Modifier.testTag("editor_issue_date_picker_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CalendarToday,
                                            contentDescription = "Pick Issue Date",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_issue_date_input")
                            )
                            OutlinedTextField(
                                value = dueDate,
                                onValueChange = { applyManualDueDateChange(it) },
                                label = { Text("Due Date") },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showDueDatePicker = true },
                                        modifier = Modifier.testTag("editor_due_date_picker_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CalendarToday,
                                            contentDescription = "Pick Due Date",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_due_date_input")
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val termPresets = listOf(
                                0 to "Immediate",
                                7 to "+7d",
                                15 to "+15d",
                                30 to "+30d",
                                45 to "+45d"
                            )
                            items(termPresets, key = { it.first }) { (days, label) ->
                                FilterChip(
                                    selected = paymentTermsDays == days,
                                    onClick = { applyPaymentTermsDays(days) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("editor_due_term_$days")
                                )
                            }
                        }
                        if (DateUtils.isValidIsoDate(dueDate)) {
                            Text(
                                text = "Due date auto-updates when Issue Date changes (+${paymentTermsDays}d -> ${DateUtils.formatDisplay(dueDate)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. Quick-Add Tax & Management Service Presets
            item(key = "ca_presets") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (applyGst) "QUICK-ADD TAX & MANAGEMENT SERVICES (SAC)" else "QUICK-ADD PROFESSIONAL SERVICES",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.gold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CaServiceCatalog.presets, key = { it.title }) { preset ->
                            AssistChip(
                                onClick = {
                                    val blankIdx = lineItems.indexOfFirst {
                                        it.description.isBlank() && it.rateRupeesText.isBlank()
                                    }
                                    val newItem = EditableLineItem(
                                        key = nextKey++,
                                        description = preset.title,
                                        sacCode = preset.sacCode,
                                        period = financialYear,
                                        quantityText = "1",
                                        rateRupeesText = preset.defaultRateRupees.toString(),
                                        gstPercent = if (applyGst) preset.defaultGstPercent else 0L
                                    )
                                    if (blankIdx >= 0) {
                                        lineItems[blankIdx] = newItem
                                    } else if (lineItems.size < 25) {
                                        lineItems.add(newItem)
                                    }
                                },
                                label = { Text(if (applyGst) "${preset.title} (${preset.sacCode})" else preset.title) }
                            )
                        }
                    }
                }
            }

            // 4. Service Line Items
            item(key = "items_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PROFESSIONAL SERVICES (${lineItems.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.gold
                    )
                    AssistChip(
                        onClick = {
                            if (lineItems.size < 25) {
                                lineItems.add(
                                    EditableLineItem(
                                        key = nextKey++,
                                        description = "",
                                        sacCode = "998231",
                                        period = financialYear,
                                        quantityText = "1",
                                        rateRupeesText = "",
                                        gstPercent = if (applyGst) firmProfile.defaultGstPercent else 0L
                                    )
                                )
                            }
                        },
                        label = { Text("Add Line") },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("editor_add_line_button")
                    )
                }
            }

            items(lineItems.indices.toList(), key = { idx -> lineItems[idx].key }) { idx ->
                val item = lineItems[idx]
                val computed = computedItems[idx]

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Line #${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = CurrencyFormatter.formatInr(computed.totalPaise),
                                    style = FinancialTypography.figureMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (lineItems.size > 1) {
                                    IconButton(onClick = { lineItems.removeAt(idx) }) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Remove service line",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = item.description,
                            onValueChange = { lineItems[idx] = item.copy(description = it.take(200)) },
                            label = { Text("Particulars of Work / Service *") },
                            placeholder = { Text("e.g. Monthly GST Return Filing (GSTR-1 & 3B)") },
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("line_item_desc_$idx")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (applyGst) {
                                OutlinedTextField(
                                    value = item.sacCode,
                                    onValueChange = { lineItems[idx] = item.copy(sacCode = it.take(12)) },
                                    label = { Text("SAC Code") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                            var lineFyExpanded by remember(item.key) { mutableStateOf(false) }
                            val lineFyOptions = remember(fyOptions, financialYear) {
                                buildList {
                                    addAll(fyOptions)
                                    add("$financialYear • Q1 (Apr–Jun)")
                                    add("$financialYear • Q2 (Jul–Sep)")
                                    add("$financialYear • Q3 (Oct–Dec)")
                                    add("$financialYear • Q4 (Jan–Mar)")
                                }.distinct()
                            }
                            ExposedDropdownMenuBox(
                                expanded = lineFyExpanded,
                                onExpandedChange = { lineFyExpanded = !lineFyExpanded },
                                modifier = Modifier.weight(1.2f)
                            ) {
                                OutlinedTextField(
                                    value = item.period,
                                    onValueChange = { lineItems[idx] = item.copy(period = it.take(40)) },
                                    label = { Text("FY / Period") },
                                    singleLine = true,
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = lineFyExpanded)
                                    },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryEditable)
                                        .fillMaxWidth()
                                        .testTag("line_item_fy_dropdown_$idx")
                                )
                                ExposedDropdownMenu(
                                    expanded = lineFyExpanded,
                                    onDismissRequest = { lineFyExpanded = false }
                                ) {
                                    lineFyOptions.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option) },
                                            onClick = {
                                                lineItems[idx] = item.copy(period = option)
                                                lineFyExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = item.quantityText,
                                onValueChange = { v ->
                                    if (v.all { it.isDigit() } && v.length <= 4) {
                                        lineItems[idx] = item.copy(quantityText = v)
                                    }
                                },
                                label = { Text("Qty") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.6f)
                            )
                            OutlinedTextField(
                                value = item.rateRupeesText,
                                onValueChange = { v ->
                                    if (v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) {
                                        lineItems[idx] = item.copy(rateRupeesText = v)
                                    }
                                },
                                label = { Text("Professional Fee (₹) *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("line_item_rate_$idx")
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = item.discountRupeesText,
                                onValueChange = { v ->
                                    if (v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) {
                                        lineItems[idx] = item.copy(discountRupeesText = v)
                                    }
                                },
                                label = { Text("Discount (₹)") },
                                placeholder = { Text("0") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("line_item_discount_$idx")
                            )
                            Surface(
                                modifier = Modifier.weight(0.95f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text(
                                        text = if (applyGst) "Taxable Value" else "Net Amount",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = CurrencyFormatter.formatInr(computed.taxablePaise),
                                        style = FinancialTypography.codeLabel,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (applyGst) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "GST:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                listOf(0L, 5L, 12L, 18L, 28L).forEach { rate ->
                                    FilterChip(
                                        selected = item.gstPercent == rate,
                                        onClick = { lineItems[idx] = item.copy(gstPercent = rate) },
                                        label = { Text("$rate%") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4b. Reimbursement of Expenses (Pure Agent — Non-GST / Excluded from Turnover)
            item(key = "reimbursements_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "REIMBURSEMENT OF EXPENSES (${reimbursementItems.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold
                            )
                            Text(
                                text = "Pure-agent payments to Govt./third party (challans, penalties, statutory fees) — 0% GST & excluded from fee turnover",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        AssistChip(
                            onClick = {
                                if (reimbursementItems.size < 20) {
                                    reimbursementItems.add(
                                        EditableReimbursementItem(
                                            key = nextReimbKey++,
                                            description = "",
                                            category = "Statutory / Govt Fee",
                                            referenceNo = "",
                                            amountRupeesText = ""
                                        )
                                    )
                                }
                            },
                            label = { Text("Add") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("editor_add_reimbursement_button")
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReimbursementCatalog.presets, key = { it.title }) { preset ->
                            AssistChip(
                                onClick = {
                                    if (reimbursementItems.size < 20) {
                                        reimbursementItems.add(
                                            EditableReimbursementItem(
                                                key = nextReimbKey++,
                                                description = preset.title,
                                                category = preset.category,
                                                referenceNo = "",
                                                amountRupeesText = "",
                                                refHint = preset.refHint
                                            )
                                        )
                                    }
                                },
                                label = { Text("+ ${preset.category}") },
                                modifier = Modifier.testTag("reimb_preset_${preset.category.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
                            )
                        }
                    }
                }
            }

            items(reimbursementItems.indices.toList(), key = { idx -> reimbursementItems[idx].key }) { idx ->
                val reimb = reimbursementItems[idx]
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Reimbursement #${idx + 1} • Non-GST",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.gold,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = { reimbursementItems.removeAt(idx) },
                                modifier = Modifier.testTag("reimb_delete_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Remove reimbursement item ${idx + 1}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        OutlinedTextField(
                            value = reimb.description,
                            onValueChange = { reimbursementItems[idx] = reimb.copy(description = it.take(200)) },
                            label = { Text("Particulars (e.g., Income Tax Challan / Penalty) *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reimb_desc_$idx")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = reimb.referenceNo,
                                onValueChange = { reimbursementItems[idx] = reimb.copy(referenceNo = it.take(80)) },
                                label = { Text("Ref / CIN / SRN") },
                                placeholder = { Text(reimb.refHint) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("reimb_ref_$idx")
                            )
                            OutlinedTextField(
                                value = reimb.amountRupeesText,
                                onValueChange = { v ->
                                    if (v.all { it.isDigit() || it == '.' } && v.count { it == '.' } <= 1) {
                                        reimbursementItems[idx] = reimb.copy(amountRupeesText = v)
                                    }
                                },
                                label = { Text("Amount (₹) *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .testTag("reimb_amount_$idx")
                            )
                        }
                    }
                }
            }

            // 5. Tax & Grand Total Summary Card
            item(key = "totals_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.goldContainer.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "BILLING SUMMARY",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                        if (totalDiscountPaise > 0L) {
                            SummaryLine("Gross Fees", CurrencyFormatter.formatInr(grossSubtotalPaise))
                            SummaryLine("Total Discount", "-${CurrencyFormatter.formatInr(totalDiscountPaise)}")
                        }
                        if (applyGst) {
                            SummaryLine("Taxable Fees Value", CurrencyFormatter.formatInr(subtotalPaise))
                            if (taxMode == TaxMode.INTRA_STATE) {
                                SummaryLine("CGST", CurrencyFormatter.formatInr(cgstPaise))
                                SummaryLine("SGST", CurrencyFormatter.formatInr(sgstPaise))
                            } else {
                                SummaryLine("IGST", CurrencyFormatter.formatInr(igstPaise))
                            }
                        } else if (totalDiscountPaise == 0L) {
                            SummaryLine("Professional Fees (Non-GST)", CurrencyFormatter.formatInr(subtotalPaise))
                        }
                        if (reimbursementTotalPaise > 0L) {
                            SummaryLine(
                                "Add: Reimbursements (Non-GST)",
                                CurrencyFormatter.formatInr(reimbursementTotalPaise)
                            )
                            Text(
                                text = "Pure-agent recovery paid to Govt./third party — excluded from GST & fee revenue.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(color = semantic.gold.copy(alpha = 0.35f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Grand Total",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = CurrencyFormatter.formatInr(grandTotalPaise),
                                style = FinancialTypography.figureLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = CurrencyFormatter.amountInWordsIndian(grandTotalPaise),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 6. Email Dispatch & Payment Reminders
            item(key = "email_reminder_card") {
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
                        Text(
                            text = "EMAIL DISPATCH & PAYMENT REMINDERS",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )

                        val clientMail = selectedClient?.email?.trim().orEmpty()
                        Text(
                            text = if (clientMail.isNotBlank()) {
                                "Recipient: $clientMail"
                            } else {
                                "No email saved on client profile — you can enter it before sending."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (clientMail.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Email invoice when issued",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Opens email draft with branded A4 PDF attached",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = sendEmailOnIssue,
                                onCheckedChange = { sendEmailOnIssue = it },
                                modifier = Modifier.testTag("editor_email_on_issue_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                                Text(
                                    text = "Automatically stops once full payment is recorded",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { reminderEnabled = it },
                                modifier = Modifier.testTag("editor_reminder_enabled_switch")
                            )
                        }

                        if (reminderEnabled) {
                            Text(
                                text = "Reminder frequency",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ReminderCadence.options, key = { it.first }) { (days, label) ->
                                    FilterChip(
                                        selected = reminderIntervalDays == days,
                                        onClick = { reminderIntervalDays = days },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Notes & Terms
            item(key = "notes_field") {
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(500) },
                    label = { Text("Payment Terms / Engagement Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "bottom_pad") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showClientPicker) {
        ModalBottomSheet(onDismissRequest = { showClientPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Select Client", style = MaterialTheme.typography.titleLarge)
                    AssistChip(
                        onClick = {
                            showClientPicker = false
                            onQuickAddClient()
                        },
                        label = { Text("Add New") },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                if (clients.isEmpty()) {
                    Text(
                        text = "No clients registered yet. Tap 'Add New' to add your first client.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(clients, key = { it.id }) { client ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedClientId = client.id
                                        taxMode = inferTaxMode(invoiceType, firmProfile, client)
                                        showClientPicker = false
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (client.id == selectedClientId) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                }
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = client.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${client.parsedEntityType.label} • ${client.stateName} (${client.stateCode})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showIssueDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtils.isoToUtcMillis(issueDate)
        )
        DatePickerDialog(
            onDismissRequest = { showIssueDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            applyIssueDateChange(DateUtils.utcMillisToIso(millis))
                        }
                        showIssueDatePicker = false
                    },
                    modifier = Modifier.testTag("issue_date_picker_confirm")
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showIssueDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showDueDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtils.isoToUtcMillis(dueDate)
        )
        DatePickerDialog(
            onDismissRequest = { showDueDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            applyManualDueDateChange(DateUtils.utcMillisToIso(millis))
                        }
                        showDueDatePicker = false
                    },
                    modifier = Modifier.testTag("due_date_picker_confirm")
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDueDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private fun inferTaxMode(type: InvoiceType, firm: FirmProfile, client: Client?): TaxMode {
    if (type == InvoiceType.BILL_OF_SUPPLY) return TaxMode.NON_GST
    if (client == null || firm.stateCode.isBlank() || client.stateCode.isBlank()) return TaxMode.INTRA_STATE
    return if (firm.stateCode.trim() == client.stateCode.trim()) TaxMode.INTRA_STATE else TaxMode.INTER_STATE
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = FinancialTypography.figureMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
