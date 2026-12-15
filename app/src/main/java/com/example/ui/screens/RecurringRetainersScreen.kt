package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.example.data.InvoiceLineItem
import com.example.data.RecurringRetainer
import com.example.data.RetainerFrequency
import com.example.ui.components.EmptyLedgerState
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringRetainersScreen(
    retainers: List<RecurringRetainer>,
    dueRetainers: List<RecurringRetainer>,
    clients: List<Client>,
    firmProfile: FirmProfile,
    canManageBilling: Boolean,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSaveRetainer: (RecurringRetainer) -> Unit,
    onToggleActive: (RecurringRetainer, Boolean) -> Unit,
    onDeleteRetainer: (RecurringRetainer) -> Unit,
    onGenerateInvoice: (RecurringRetainer, Boolean) -> Unit,
    onGenerateAllDue: () -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalBSquareColors.current
    var showEditor by remember { mutableStateOf(false) }
    var editingRetainer by remember { mutableStateOf<RecurringRetainer?>(null) }
    var deletingRetainer by remember { mutableStateOf<RecurringRetainer?>(null) }

    val activeRetainers = remember(retainers) { retainers.filter { it.active } }
    val estimatedMonthlyPaise = remember(activeRetainers) {
        activeRetainers.sumOf { r ->
            val months = r.parsedFrequency.monthsInterval.coerceAtLeast(1)
            r.resolvedFeePaise() / months
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Recurring Retainers",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${activeRetainers.size} active schedule${if (activeRetainers.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("retainers_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            if (canManageBilling) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingRetainer = null
                        showEditor = true
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = "Add Retainer") },
                    text = { Text("New Retainer") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("fab_new_retainer")
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Executive Retainer Run-Rate Banner
            item(key = "retainer_summary_banner") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.heroBanner),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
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
                            Column {
                                Text(
                                    text = "RECURRING FEE BOOK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.gold,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${CurrencyFormatter.formatCompactInr(estimatedMonthlyPaise)} / month",
                                    style = FinancialTypography.figureLarge,
                                    color = semantic.heroOnBanner
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (dueRetainers.isNotEmpty()) semantic.gold else Color.White.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = if (dueRetainers.isNotEmpty()) "${dueRetainers.size} DUE NOW" else "ALL ON TRACK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dueRetainers.isNotEmpty()) semantic.heroBanner else semantic.heroOnBanner,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (dueRetainers.isNotEmpty() && canManageBilling) {
                            Button(
                                onClick = onGenerateAllDue,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = semantic.gold,
                                    contentColor = semantic.heroBanner
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("retainers_generate_all_due_button")
                            ) {
                                Icon(Icons.Filled.PostAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Generate All Due Drafts (${dueRetainers.size})",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            if (retainers.isEmpty()) {
                item(key = "retainers_empty") {
                    EmptyLedgerState(
                        icon = Icons.Filled.Autorenew,
                        title = "Automate monthly & quarterly retainers",
                        message = "Schedule recurring GST filing, bookkeeping, payroll, or advisory retainers once and generate numbered B Square invoices in one tap.",
                        ctaLabel = if (canManageBilling) "Schedule First Retainer" else null,
                        onCtaClick = if (canManageBilling) {
                            {
                                editingRetainer = null
                                showEditor = true
                            }
                        } else null,
                        ctaTestTag = "retainers_empty_add_button"
                    )
                }
            } else {
                items(retainers, key = { it.id }) { retainer ->
                    RetainerCard(
                        retainer = retainer,
                        canManageBilling = canManageBilling,
                        isBusy = isBusy,
                        onToggleActive = { active -> onToggleActive(retainer, active) },
                        onGenerateDraft = { onGenerateInvoice(retainer, false) },
                        onIssueNow = { onGenerateInvoice(retainer, true) },
                        onEdit = {
                            editingRetainer = retainer
                            showEditor = true
                        },
                        onDelete = { deletingRetainer = retainer }
                    )
                }
            }
        }
    }

    if (showEditor) {
        RetainerEditorDialog(
            initialRetainer = editingRetainer,
            clients = clients,
            firmProfile = firmProfile,
            isBusy = isBusy,
            onDismiss = {
                showEditor = false
                editingRetainer = null
            },
            onSave = { updated ->
                onSaveRetainer(updated)
                showEditor = false
                editingRetainer = null
            }
        )
    }

    if (deletingRetainer != null) {
        val target = deletingRetainer!!
        AlertDialog(
            onDismissRequest = { deletingRetainer = null },
            title = { Text("Delete retainer schedule?") },
            text = { Text("Remove \"${target.title}\" for ${target.clientName}? Previously generated invoices will remain untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        deletingRetainer = null
                        onDeleteRetainer(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRetainer = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RetainerCard(
    retainer: RecurringRetainer,
    canManageBilling: Boolean,
    isBusy: Boolean,
    onToggleActive: (Boolean) -> Unit,
    onGenerateDraft: () -> Unit,
    onIssueNow: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalBSquareColors.current
    val dueNow = retainer.isDue()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("retainer_card_${retainer.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (dueNow) 1.5.dp else 1.dp,
            color = if (dueNow) semantic.gold else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.goldContainer
                        ) {
                            Text(
                                text = retainer.parsedFrequency.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.heroBanner,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (dueNow) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = semantic.overdueContainer
                            ) {
                                Text(
                                    text = "DUE NOW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.overdue,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        } else if (!retainer.active) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "PAUSED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = retainer.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = retainer.clientName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = CurrencyFormatter.formatInr(retainer.resolvedFeePaise(), showDecimals = false),
                        style = FinancialTypography.figureMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "per cycle",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Next Bill: ${DateUtils.formatDisplay(retainer.nextRunDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (dueNow) semantic.overdue else MaterialTheme.colorScheme.onSurface
                    )
                    val meta = buildList {
                        add("Due +${retainer.dueDays}d")
                        if (retainer.generatedCount > 0L) add("${retainer.generatedCount} generated")
                        if (retainer.lastGeneratedDate.isNotBlank()) add("Last ${DateUtils.formatDisplay(retainer.lastGeneratedDate)}")
                    }.joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (canManageBilling) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = retainer.active,
                            onCheckedChange = onToggleActive,
                            modifier = Modifier.testTag("retainer_switch_${retainer.id}")
                        )
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("retainer_edit_${retainer.id}")) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit retainer")
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("retainer_delete_${retainer.id}")) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Delete retainer",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            if (canManageBilling && retainer.active) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onGenerateDraft,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("retainer_draft_bill_${retainer.id}")
                    ) {
                        Icon(Icons.Filled.PostAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Draft Bill", maxLines = 1)
                    }
                    Button(
                        onClick = onIssueNow,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.paid),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("retainer_issue_bill_${retainer.id}")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Issue Bill", maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RetainerEditorDialog(
    initialRetainer: RecurringRetainer?,
    clients: List<Client>,
    firmProfile: FirmProfile,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (RecurringRetainer) -> Unit
) {
    val isEditing = initialRetainer != null
    var selectedClient by remember {
        mutableStateOf(
            clients.firstOrNull { it.id == initialRetainer?.clientId } ?: clients.firstOrNull()
        )
    }
    var clientMenuExpanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(initialRetainer?.title.orEmpty()) }
    var feeText by remember {
        mutableStateOf(
            initialRetainer?.resolvedFeePaise()?.takeIf { it > 0L }
                ?.let { CurrencyFormatter.paiseToEditableRupees(it) }.orEmpty()
        )
    }
    var sacCode by remember {
        mutableStateOf(initialRetainer?.items?.firstOrNull()?.sacCode?.ifBlank { "998232" } ?: "998232")
    }
    var gstPercent by remember {
        mutableLongStateOf(
            initialRetainer?.items?.firstOrNull()?.gstPercent
                ?: if (firmProfile.gstEnabled) firmProfile.defaultGstPercent.coerceAtLeast(18L) else 0L
        )
    }
    var frequency by remember { mutableStateOf(initialRetainer?.parsedFrequency ?: RetainerFrequency.MONTHLY) }
    var nextRunDate by remember {
        mutableStateOf(initialRetainer?.nextRunDate?.ifBlank { DateUtils.todayIso() } ?: DateUtils.todayIso())
    }
    var dueDays by remember { mutableLongStateOf(initialRetainer?.dueDays ?: 15L) }
    var notes by remember { mutableStateOf(initialRetainer?.notes.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Edit Retainer Schedule" else "New Recurring Retainer",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (validationError != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Client Selector
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { clientMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("retainer_client_selector")
                    ) {
                        Text(
                            text = selectedClient?.name ?: "Select Client *",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    DropdownMenu(
                        expanded = clientMenuExpanded,
                        onDismissRequest = { clientMenuExpanded = false }
                    ) {
                        clients.forEach { client ->
                            DropdownMenuItem(
                                text = { Text(client.name) },
                                onClick = {
                                    selectedClient = client
                                    clientMenuExpanded = false
                                    validationError = null
                                }
                            )
                        }
                    }
                }

                // Quick Service Presets
                Text(
                    text = "Quick Retainer Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CaServiceCatalog.presets.take(7), key = { it.title }) { preset ->
                        AssistChip(
                            onClick = {
                                title = preset.title
                                feeText = preset.defaultRateRupees.toString()
                                sacCode = preset.sacCode
                                if (firmProfile.gstEnabled) gstPercent = preset.defaultGstPercent
                                validationError = null
                            },
                            label = { Text(preset.title.take(26), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(160)
                        validationError = null
                    },
                    label = { Text("Retainer Service Description *") },
                    placeholder = { Text("e.g. Monthly GST Return Filing (GSTR-1 / 3B)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("retainer_title_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = feeText,
                        onValueChange = { raw ->
                            if (raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1) {
                                feeText = raw.take(12)
                                validationError = null
                            }
                        },
                        label = { Text("Cycle Fee (₹) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("retainer_fee_input")
                    )
                    OutlinedTextField(
                        value = sacCode,
                        onValueChange = { sacCode = it.take(12) },
                        label = { Text("SAC Code") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                Text(
                    text = "Billing Frequency",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(RetainerFrequency.entries, key = { it.name }) { freq ->
                        FilterChip(
                            selected = frequency == freq,
                            onClick = { frequency = freq },
                            label = { Text(freq.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Next Billing Date Picker Button
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("retainer_next_date_button")
                ) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Next Billing Date: ${DateUtils.formatDisplay(nextRunDate)}")
                }

                Text(
                    text = "Payment Due Terms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(0L to "Immediate", 7L to "7 Days", 15L to "15 Days", 30L to "30 Days"), key = { it.first }) { (days, lbl) ->
                        FilterChip(
                            selected = dueDays == days,
                            onClick = { dueDays = days },
                            label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(400) },
                    label = { Text("Invoice Notes (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val client = selectedClient
                    val cleanTitle = title.trim()
                    val feePaise = CurrencyFormatter.parseRupeesToPaise(feeText)
                    when {
                        client == null -> validationError = "Please select a client first."
                        cleanTitle.isEmpty() -> validationError = "Enter a retainer description."
                        feePaise <= 0L -> validationError = "Enter a fee greater than zero."
                        !DateUtils.isValidIsoDate(nextRunDate) -> validationError = "Pick a valid next billing date."
                        else -> {
                            val item = InvoiceLineItem.compute(
                                description = cleanTitle,
                                sacCode = sacCode.ifBlank { "998232" },
                                period = "",
                                quantity = 1L,
                                ratePaise = feePaise,
                                gstPercent = if (firmProfile.gstEnabled) gstPercent else 0L,
                                applyGst = firmProfile.gstEnabled
                            )
                            onSave(
                                (initialRetainer ?: RecurringRetainer()).copy(
                                    title = cleanTitle,
                                    clientId = client.id,
                                    clientName = client.name,
                                    clientEmail = client.email,
                                    frequency = frequency.name,
                                    nextRunDate = nextRunDate,
                                    dueDays = dueDays,
                                    items = listOf(item),
                                    subtotalPaise = feePaise,
                                    notes = notes.trim(),
                                    active = initialRetainer?.active ?: true
                                )
                            )
                        }
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("retainer_save_button")
            ) {
                Text(if (isEditing) "Update Schedule" else "Save Retainer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) { Text("Cancel") }
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = DateUtils.isoToUtcMillis(nextRunDate)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            nextRunDate = DateUtils.utcMillisToIso(millis)
                        }
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}
