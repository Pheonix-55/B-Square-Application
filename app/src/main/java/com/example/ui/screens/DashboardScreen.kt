package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentRecord
import com.example.data.WorkspaceOption
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.FirmHeroBanner
import com.example.ui.components.InvoiceRowCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import com.example.viewmodel.BillingSnapshot

@Composable
fun DashboardScreen(
    snapshot: BillingSnapshot,
    notificationsEnabled: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSendReminderMail: (Invoice) -> Unit,
    onSendWhatsAppReminder: (Invoice) -> Unit,
    onNewInvoice: () -> Unit,
    onAddClient: () -> Unit,
    onAddExpense: () -> Unit,
    onOpenUpiQr: () -> Unit,
    onOpenAiChat: () -> Unit,
    onOpenRetainers: () -> Unit,
    onExportRevenueExcel: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenTeam: () -> Unit,
    onSwitchWorkspace: (WorkspaceOption) -> Unit,
    onOpenFirmSettings: () -> Unit,
    onViewAllInvoices: () -> Unit,
    onInvoiceClick: (Invoice) -> Unit,
    onOpenPdf: (Invoice) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    val metrics = snapshot.metrics
    val role = snapshot.currentRole
    val pendingInvoices = snapshot.invoices
        .filter {
            it.parsedStatus == InvoiceStatus.ISSUED ||
                it.parsedStatus == InvoiceStatus.PARTIALLY_PAID
        }
        .sortedBy { it.dueDate }
        .take(4)

    val recentPayments = snapshot.payments.take(4)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Multi-Workspace Switcher Bar (shown when user has shared workspaces)
        if (snapshot.availableWorkspaces.size > 1) {
            item(key = "workspace_switcher") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ACTIVE WORKSPACE",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold,
                                fontWeight = FontWeight.Bold
                            )
                            RoleBadge(role = role)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(snapshot.availableWorkspaces, key = { it.ownerUid }) { option ->
                                FilterChip(
                                    selected = option.ownerUid == snapshot.workspaceOwnerId,
                                    onClick = { onSwitchWorkspace(option) },
                                    label = {
                                        Text("${option.firmName} (${option.role.label})")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Executive Firm Letterhead Banner
        item(key = "hero_banner") {
            FirmHeroBanner(
                firmName = snapshot.firmProfile.firmName,
                subtitle = snapshot.firmProfile.subtitle,
                financialYear = DateUtils.currentFinancialYear(),
                outstandingPaise = metrics.totalOutstandingPaise,
                collectedPaise = metrics.totalCollectedPaise,
                billedPaise = metrics.totalBilledPaise,
                overdueCount = metrics.overdueCount
            )
        }

        // Role-Aware Quick Actions Bar
        item(key = "quick_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (role.canManageBilling) {
                    QuickActionTile(
                        icon = Icons.Filled.Add,
                        label = "New Bill",
                        onClick = onNewInvoice,
                        testTag = "quick_new_invoice_button",
                        highlighted = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                QuickActionTile(
                    icon = Icons.Filled.QrCode2,
                    label = "UPI QR",
                    onClick = onOpenUpiQr,
                    testTag = "quick_upi_qr_button",
                    highlighted = !role.canManageBilling,
                    modifier = Modifier.weight(1f)
                )
                if (role.canSubmitExpenses) {
                    QuickActionTile(
                        icon = Icons.Filled.AccountBalanceWallet,
                        label = "Expense",
                        onClick = onAddExpense,
                        testTag = "quick_add_expense_button",
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (role.canManageTeam) {
                    QuickActionTile(
                        icon = Icons.Filled.AdminPanelSettings,
                        label = "Team",
                        onClick = onOpenTeam,
                        testTag = "quick_team_button",
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                } else if (role.canManageBilling) {
                    QuickActionTile(
                        icon = Icons.Filled.PersonAdd,
                        label = "Client",
                        onClick = onAddClient,
                        testTag = "quick_add_client_button",
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    QuickActionTile(
                        icon = Icons.Filled.Business,
                        label = "Firm",
                        onClick = onOpenFirmSettings,
                        testTag = "quick_firm_settings_button",
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // B Square Gemini AI Chatbot Banner Card
        item(key = "gemini_ai_assistant_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_open_ai_chat_card")
                    .clickable(onClick = onOpenAiChat),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(semantic.heroBanner),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Gemini AI Assistant",
                                tint = semantic.gold,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Ask B Square Gemini AI",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Analyze unpaid bills, draft emails & ask tax questions",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onOpenAiChat,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("dashboard_open_ai_chat_button")
                    ) {
                        Text("Chat", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Admin Pending Expense Approval Alert Card
        if (role.canApproveExpenses && metrics.pendingExpenseCount > 0) {
            item(key = "pending_expense_approvals") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_pending_expenses_card")
                        .clickable(onClick = onOpenExpenses),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.goldContainer.copy(alpha = 0.65f)),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = semantic.heroBanner,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "${metrics.pendingExpenseCount} Expense${if (metrics.pendingExpenseCount == 1) "" else "s"} Pending Approval",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.heroBanner,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Total ${CurrencyFormatter.formatInr(metrics.pendingExpensePaise)} awaiting Admin review",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.heroBanner.copy(alpha = 0.85f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenExpenses,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("dashboard_review_expenses_button")
                        ) {
                            Text("Review", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Recurring Retainers Due Alert Card
        if (snapshot.dueRetainers.isNotEmpty() && role.canManageBilling) {
            item(key = "due_retainers_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_due_retainers_card")
                        .clickable(onClick = onOpenRetainers),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.goldContainer.copy(alpha = 0.7f)),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Autorenew,
                                contentDescription = null,
                                tint = semantic.heroBanner,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "${snapshot.dueRetainers.size} Recurring Retainer${if (snapshot.dueRetainers.size == 1) "" else "s"} Due",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.heroBanner,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Generate scheduled monthly/quarterly client bills in 1 tap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.heroBanner.copy(alpha = 0.85f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenRetainers,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("dashboard_open_retainers_button")
                        ) {
                            Text("Generate", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Payment Reminder Mails Due Card (automatically clears once paid!)
        if (snapshot.dueReminderInvoices.isNotEmpty()) {
            item(key = "payment_reminders_due") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_reminders_due_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.partialContainer.copy(alpha = 0.55f)),
                    border = BorderStroke(1.dp, semantic.partial.copy(alpha = 0.45f))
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = semantic.partial,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "${snapshot.dueReminderInvoices.size} Payment Reminder Mail${if (snapshot.dueReminderInvoices.size == 1) "" else "s"} Due",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = semantic.partial,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Follow up until payment is recorded",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (!notificationsEnabled) {
                                OutlinedButton(
                                    onClick = onRequestNotificationPermission,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("dashboard_enable_alerts_button")
                                ) {
                                    Text("Enable Alerts", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        snapshot.dueReminderInvoices.take(3).forEachIndexed { idx, inv ->
                            if (idx > 0) {
                                HorizontalDivider(color = semantic.partial.copy(alpha = 0.2f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInvoiceClick(inv) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${inv.clientName} (${inv.invoiceNumber})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val daysPast = inv.daysPastDue()
                                    val dueMeta = when {
                                        daysPast > 0 -> "${daysPast}d overdue"
                                        daysPast == 0 -> "Due today"
                                        else -> "Due ${DateUtils.formatDisplay(inv.dueDate)}"
                                    }
                                    Text(
                                        text = "${CurrencyFormatter.formatInr(inv.balanceDuePaise)} • $dueMeta • Sent ${inv.reminderCount}x",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (role.canManageBilling) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onSendWhatsAppReminder(inv) },
                                            modifier = Modifier.testTag("dashboard_whatsapp_reminder_${inv.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Chat,
                                                contentDescription = "Send WhatsApp reminder for ${inv.invoiceNumber}",
                                                tint = semantic.paid
                                            )
                                        }
                                        Button(
                                            onClick = { onSendReminderMail(inv) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = semantic.partial),
                                            modifier = Modifier.testTag("dashboard_send_reminder_${inv.id}")
                                        ) {
                                            Text("Remind", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2x2 Financial KPI Grid
        item(key = "kpi_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        label = "Fees Collected",
                        value = CurrencyFormatter.formatCompactInr(metrics.totalCollectedPaise),
                        sublabel = "${metrics.activeInvoiceCount} issued bills",
                        icon = Icons.Filled.CheckCircle,
                        accentColor = semantic.paid,
                        accentContainer = semantic.paidContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        label = "Approved Spend",
                        value = CurrencyFormatter.formatCompactInr(metrics.approvedExpensePaise),
                        sublabel = if (metrics.pendingExpenseCount > 0) "${metrics.pendingExpenseCount} pending approval" else "Expense ledger",
                        icon = Icons.Filled.AccountBalanceWallet,
                        accentColor = semantic.partial,
                        accentContainer = semantic.partialContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricCard(
                        label = "TDS u/s 194J",
                        value = CurrencyFormatter.formatCompactInr(metrics.totalTdsPaise),
                        sublabel = "Claimable in Form 26AS",
                        icon = Icons.Filled.AccountBalance,
                        accentColor = semantic.gold,
                        accentContainer = semantic.goldContainer,
                        modifier = Modifier.weight(1f)
                    )
                    if (snapshot.firmProfile.gstEnabled || metrics.totalGstBilledPaise > 0L) {
                        KpiMetricCard(
                            label = "GST Billed",
                            value = CurrencyFormatter.formatCompactInr(metrics.totalGstBilledPaise),
                            sublabel = "${metrics.clientCount} active clients",
                            icon = Icons.Filled.Percent,
                            accentColor = semantic.issued,
                            accentContainer = semantic.issuedContainer,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        KpiMetricCard(
                            label = "Active Clients",
                            value = metrics.clientCount.toString(),
                            sublabel = "Non-GST billing mode",
                            icon = Icons.Filled.Groups,
                            accentColor = semantic.issued,
                            accentContainer = semantic.issuedContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (metrics.totalReimbursementPaise > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiMetricCard(
                            label = "Fee Revenue (excl. Reimb.)",
                            value = CurrencyFormatter.formatCompactInr(metrics.totalFeeRevenuePaise),
                            sublabel = "Professional fees incl. GST",
                            icon = Icons.Filled.AccountBalance,
                            accentColor = semantic.issued,
                            accentContainer = semantic.issuedContainer,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            label = "Pure-Agent Reimb.",
                            value = CurrencyFormatter.formatCompactInr(metrics.totalReimbursementPaise),
                            sublabel = "Non-GST • Excl. from turnover",
                            icon = Icons.Filled.AccountBalanceWallet,
                            accentColor = semantic.gold,
                            accentContainer = semantic.goldContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Export Total Revenue to Excel (.xlsx) Card
        item(key = "revenue_excel_export_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_export_excel_card")
                    .clickable(onClick = onExportRevenueExcel),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(semantic.paidContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TableChart,
                                contentDescription = null,
                                tint = semantic.paid,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Export Total Revenue (Excel)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Billed ${CurrencyFormatter.formatInr(metrics.totalBilledPaise)} • .xlsx with 4 sheets",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onExportRevenueExcel,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("dashboard_export_excel_button")
                    ) {
                        Text("Export", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Pending / Open Invoices Section
        item(key = "pending_header") {
            SectionHeader(
                title = "Open & Due Invoices",
                actionLabel = if (snapshot.invoices.isNotEmpty()) "View All" else null,
                onActionClick = onViewAllInvoices
            )
        }

        if (pendingInvoices.isEmpty()) {
            item(key = "empty_pending") {
                if (snapshot.invoices.isEmpty()) {
                    EmptyLedgerState(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        title = "Ready to bill your first engagement",
                        message = if (snapshot.firmProfile.gstEnabled) {
                            "Add a client and issue a GST Tax Invoice or Professional Fee Bill under B Square and Associates letterhead."
                        } else {
                            "Add a client and issue a Non-GST Professional Fee Bill under B Square and Associates letterhead."
                        },
                        ctaLabel = if (role.canManageBilling) "Create First Invoice" else null,
                        onCtaClick = if (role.canManageBilling) onNewInvoice else null,
                        ctaTestTag = "dashboard_first_invoice_button"
                    )
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = semantic.paidContainer.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = semantic.paid
                            )
                            Column {
                                Text(
                                    text = "All issued invoices are settled",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.paid
                                )
                                Text(
                                    text = "No pending receivables at the moment.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            items(pendingInvoices, key = { "dash_inv_${it.id}" }) { invoice ->
                InvoiceRowCard(
                    invoice = invoice,
                    onClick = { onInvoiceClick(invoice) },
                    onPdfClick = { onOpenPdf(invoice) }
                )
            }
        }

        // Recent Receipts Section
        if (recentPayments.isNotEmpty()) {
            item(key = "recent_payments_header") {
                SectionHeader(title = "Recent Fee Receipts & TDS")
            }
            items(recentPayments, key = { "dash_pay_${it.id}" }) { payment ->
                PaymentActivityRow(payment = payment)
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (highlighted) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = modifier
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = if (highlighted) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PaymentActivityRow(
    payment: PaymentRecord,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(semantic.paidContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Payments,
                        contentDescription = null,
                        tint = semantic.paid,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = payment.clientName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${payment.invoiceNumber} • ${payment.parsedMode.label} • ${DateUtils.formatDisplay(payment.paymentDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "+${CurrencyFormatter.formatInr(payment.amountReceivedPaise)}",
                    style = FinancialTypography.figureMedium,
                    color = semantic.paid
                )
                if (payment.tdsDeductedPaise > 0L) {
                    Text(
                        text = "TDS ${CurrencyFormatter.formatInr(payment.tdsDeductedPaise, false)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.gold
                    )
                }
            }
        }
    }
}
