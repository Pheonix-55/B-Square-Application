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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.EntityType
import com.example.data.FirmProfile
import com.example.data.IndianStates
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.PaymentRecord
import com.example.mail.WhatsAppShareManager
import com.example.pdf.ClientLedgerExporter
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.InvoiceRowCard
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors

private data class ClientBillingSummary(
    val client: Client,
    val allInvoices: List<Invoice>,
    val activeInvoiceCount: Int,
    val totalBilledPaise: Long,
    val totalCollectedPaise: Long,
    val totalTdsPaise: Long,
    val totalDiscountPaise: Long,
    val totalOutstandingPaise: Long,
    val overdueCount: Int
) {
    val totalSettledPaise: Long get() = totalCollectedPaise + totalTdsPaise
    val collectionRatePercent: Int
        get() = if (totalBilledPaise > 0L) {
            ((totalSettledPaise.toDouble() / totalBilledPaise.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientsScreen(
    firmProfile: FirmProfile,
    clients: List<Client>,
    invoices: List<Invoice>,
    payments: List<PaymentRecord>,
    canManageBilling: Boolean,
    canDeleteClients: Boolean,
    onAddClient: () -> Unit,
    onEditClient: (Client) -> Unit,
    onDeleteClient: (Client, Boolean) -> Unit,
    onCreateInvoiceForClient: (Client) -> Unit,
    onOpenClientUpiQr: (Client, Long) -> Unit,
    onInvoiceClick: (Invoice) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedClientId by rememberSaveable { mutableStateOf<String?>(null) }

    val summariesByClientId = remember(clients, invoices) {
        val grouped = invoices.groupBy { it.clientId }
        clients.associate { client ->
            val all = grouped[client.id].orEmpty()
            val nonCancelled = all.filter { it.parsedStatus != InvoiceStatus.CANCELLED }
            val billed = nonCancelled.filter { it.parsedStatus != InvoiceStatus.DRAFT }
            client.id to ClientBillingSummary(
                client = client,
                allInvoices = all,
                activeInvoiceCount = nonCancelled.size,
                totalBilledPaise = billed.sumOf { it.grandTotalPaise },
                totalCollectedPaise = billed.sumOf { it.amountPaidPaise },
                totalTdsPaise = billed.sumOf { it.tdsDeductedPaise },
                totalDiscountPaise = billed.sumOf { it.effectiveDiscountPaise() },
                totalOutstandingPaise = billed.sumOf { it.balanceDuePaise },
                overdueCount = billed.count { it.isOverdue() }
            )
        }
    }

    val portfolioTotalBilled = remember(summariesByClientId) {
        summariesByClientId.values.sumOf { it.totalBilledPaise }
    }
    val portfolioTotalSettled = remember(summariesByClientId) {
        summariesByClientId.values.sumOf { it.totalSettledPaise }
    }
    val portfolioTotalDiscounts = remember(summariesByClientId) {
        summariesByClientId.values.sumOf { it.totalDiscountPaise }
    }
    val portfolioTotalOutstanding = remember(summariesByClientId) {
        summariesByClientId.values.sumOf { it.totalOutstandingPaise }
    }
    val activeBilledClientsCount = remember(summariesByClientId) {
        summariesByClientId.values.count { it.totalBilledPaise > 0L }
    }
    val clientsWithDuesCount = remember(summariesByClientId) {
        summariesByClientId.values.count { it.totalOutstandingPaise > 0L }
    }
    val topClientSummary = remember(summariesByClientId) {
        summariesByClientId.values
            .filter { it.totalBilledPaise > 0L }
            .maxByOrNull { it.totalBilledPaise }
    }

    val selectedSummary = remember(summariesByClientId, selectedClientId) {
        selectedClientId?.let { summariesByClientId[it] }
    }

    val filteredClients = remember(clients, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) clients else clients.filter { c ->
            c.name.lowercase().contains(q) ||
                c.gstin.lowercase().contains(q) ||
                c.pan.lowercase().contains(q) ||
                c.contactPerson.lowercase().contains(q)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search client, GSTIN, PAN, or contact...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search clients") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clients_search_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${filteredClients.size} registered client${if (filteredClients.size == 1) "" else "s"}" +
                    if (clientsWithDuesCount > 0) " • $clientsWithDuesCount with balance due" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (filteredClients.isEmpty()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                EmptyLedgerState(
                    icon = Icons.Filled.Groups,
                    title = if (clients.isEmpty()) "Build your client register" else "No matching clients",
                    message = if (clients.isEmpty()) {
                        "Store client GSTIN, PAN, entity type, and place of supply once for instant GST-compliant invoicing."
                    } else {
                        "Try a different name, PAN, or GSTIN."
                    },
                    ctaLabel = if (clients.isEmpty() && canManageBilling) "Add First Client" else null,
                    onCtaClick = if (clients.isEmpty() && canManageBilling) onAddClient else null,
                    ctaTestTag = "clients_empty_add_button"
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (searchQuery.isBlank()) {
                    item(key = "client_portfolio_summary") {
                        ClientPortfolioSummaryCard(
                            totalClients = clients.size,
                            activeBilledClients = activeBilledClientsCount,
                            clientsWithDues = clientsWithDuesCount,
                            totalBilledPaise = portfolioTotalBilled,
                            totalSettledPaise = portfolioTotalSettled,
                            totalDiscountsPaise = portfolioTotalDiscounts,
                            totalOutstandingPaise = portfolioTotalOutstanding,
                            topClient = topClientSummary,
                            onOpenTopClient = { top -> selectedClientId = top.client.id }
                        )
                    }
                }

                items(filteredClients, key = { it.id }) { client ->
                    val summary = summariesByClientId[client.id] ?: ClientBillingSummary(
                        client = client,
                        allInvoices = emptyList(),
                        activeInvoiceCount = 0,
                        totalBilledPaise = 0L,
                        totalCollectedPaise = 0L,
                        totalTdsPaise = 0L,
                        totalDiscountPaise = 0L,
                        totalOutstandingPaise = 0L,
                        overdueCount = 0
                    )

                    ClientCard(
                        summary = summary,
                        onClick = { selectedClientId = client.id },
                        onUpiQrClick = {
                            onOpenClientUpiQr(client, summary.totalOutstandingPaise)
                        }
                    )
                }
            }
        }
    }

    if (selectedSummary != null) {
        val selectedClient = selectedSummary.client
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { selectedClientId = null },
            sheetState = sheetState
        ) {
            ClientLedgerSheetContent(
                firmProfile = firmProfile,
                summary = selectedSummary,
                allPayments = payments,
                canManageBilling = canManageBilling,
                canDeleteClients = canDeleteClients,
                onCreateInvoice = {
                    selectedClientId = null
                    onCreateInvoiceForClient(selectedClient)
                },
                onOpenUpiQr = {
                    selectedClientId = null
                    onOpenClientUpiQr(selectedClient, selectedSummary.totalOutstandingPaise)
                },
                onEdit = {
                    selectedClientId = null
                    onEditClient(selectedClient)
                },
                onDelete = {
                    selectedClientId = null
                    onDeleteClient(selectedClient, selectedSummary.allInvoices.isNotEmpty())
                },
                onInvoiceClick = { inv ->
                    selectedClientId = null
                    onInvoiceClick(inv)
                },
                onShowMessage = onShowMessage
            )
        }
    }
}

@Composable
private fun ClientPortfolioSummaryCard(
    totalClients: Int,
    activeBilledClients: Int,
    clientsWithDues: Int,
    totalBilledPaise: Long,
    totalSettledPaise: Long,
    totalDiscountsPaise: Long,
    totalOutstandingPaise: Long,
    topClient: ClientBillingSummary?,
    onOpenTopClient: (ClientBillingSummary) -> Unit
) {
    val semantic = LocalBSquareColors.current
    val realizationProgress = if (totalBilledPaise > 0L) {
        (totalSettledPaise.toFloat() / totalBilledPaise.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val realizationPercent = (realizationProgress * 100f).toInt()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("clients_summary_banner"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Executive Navy Header Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(semantic.heroBanner)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "CLIENT SUMMARY",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$totalClients Clients • $activeBilledClients Billed",
                            style = MaterialTheme.typography.titleMedium,
                            color = semantic.heroOnBanner,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "$realizationPercent% Collected",
                            style = FinancialTypography.codeLabel,
                            color = semantic.gold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Collection Progress Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(realizationProgress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(semantic.gold)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryHeaderMetric(
                        label = "Total Billed",
                        value = CurrencyFormatter.formatCompactInr(totalBilledPaise),
                        valueColor = semantic.heroOnBanner
                    )
                    SummaryHeaderMetric(
                        label = "Settled",
                        value = CurrencyFormatter.formatCompactInr(totalSettledPaise),
                        valueColor = semantic.gold
                    )
                    SummaryHeaderMetric(
                        label = "Outstanding",
                        value = CurrencyFormatter.formatCompactInr(totalOutstandingPaise),
                        valueColor = if (totalOutstandingPaise > 0L) Color(0xFFFFCF87) else semantic.heroOnBanner,
                        alignEnd = true
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(semantic.gold)
            )

            // Secondary Insights Row (Discounts + Dues Count + Top Client)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (totalDiscountsPaise > 0L) {
                            "Total Discounts Given: ${CurrencyFormatter.formatInr(totalDiscountsPaise, false)}"
                        } else {
                            "No invoice discounts applied yet"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (clientsWithDues > 0) {
                        Text(
                            text = "$clientsWithDues due",
                            style = FinancialTypography.codeLabel,
                            color = semantic.partial,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (topClient != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenTopClient(topClient) }
                            .testTag("clients_summary_top_client"),
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.goldContainer.copy(alpha = 0.55f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WorkspacePremium,
                                contentDescription = null,
                                tint = semantic.gold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Top Client: ${topClient.client.name}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = CurrencyFormatter.formatCompactInr(topClient.totalBilledPaise),
                                style = FinancialTypography.codeLabel,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryHeaderMetric(
    label: String,
    value: String,
    valueColor: Color,
    alignEnd: Boolean = false
) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f)
        )
        Text(
            text = value,
            style = FinancialTypography.figureMedium,
            color = valueColor,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ClientCard(
    summary: ClientBillingSummary,
    onClick: () -> Unit,
    onUpiQrClick: () -> Unit
) {
    val client = summary.client
    val semantic = LocalBSquareColors.current
    val initials = remember(client.name) {
        client.name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "C" }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("client_card_${client.id}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = client.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = client.parsedEntityType.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                        if (client.stateName.isNotBlank()) {
                            Text(
                                text = "• ${client.stateName} (${client.stateCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (summary.totalOutstandingPaise > 0L) {
                    Surface(
                        modifier = Modifier
                            .testTag("client_card_qr_${client.id}")
                            .clickable(onClick = onUpiQrClick),
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.paidContainer.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, semantic.paid.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCode2,
                                contentDescription = "Collect via UPI QR for ${client.name}",
                                tint = semantic.paid,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "QR",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.paid,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (client.gstin.isNotBlank() || client.pan.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (client.gstin.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "GSTIN ${client.gstin}",
                                style = FinancialTypography.codeLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (client.pan.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "PAN ${client.pan}",
                                style = FinancialTypography.codeLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${summary.activeInvoiceCount} bill${if (summary.activeInvoiceCount == 1) "" else "s"} • Billed ${CurrencyFormatter.formatCompactInr(summary.totalBilledPaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (summary.totalDiscountPaise > 0L) {
                        Text(
                            text = "Discounts given: ${CurrencyFormatter.formatInr(summary.totalDiscountPaise, false)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (summary.totalOutstandingPaise > 0L) {
                            "Due ${CurrencyFormatter.formatInr(summary.totalOutstandingPaise, false)}"
                        } else {
                            "Settled"
                        },
                        style = FinancialTypography.codeLabel,
                        color = if (summary.totalOutstandingPaise > 0L) semantic.partial else semantic.paid,
                        fontWeight = FontWeight.Bold
                    )
                    if (summary.overdueCount > 0) {
                        Text(
                            text = "${summary.overdueCount} overdue",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.overdue
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientLedgerSheetContent(
    firmProfile: FirmProfile,
    summary: ClientBillingSummary,
    allPayments: List<PaymentRecord>,
    canManageBilling: Boolean,
    canDeleteClients: Boolean,
    onCreateInvoice: () -> Unit,
    onOpenUpiQr: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onInvoiceClick: (Invoice) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val client = summary.client
    val clientInvoices = summary.allInvoices
    val semantic = LocalBSquareColors.current
    val context = LocalContext.current
    val availableFys = remember(clientInvoices) {
        clientInvoices.map { it.financialYear }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedDescending()
    }
    var selectedFy by remember(client.id) { mutableStateOf<String?>(null) }
    val statement = remember(client, clientInvoices, allPayments, selectedFy) {
        ClientLedgerExporter.buildStatement(
            client = client,
            allInvoices = clientInvoices,
            allPayments = allPayments,
            financialYearFilter = selectedFy
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CLIENT SUMMARY • ${client.parsedEntityType.label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.gold,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = client.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (client.contactPerson.isNotBlank() || client.phone.isNotBlank()) {
                    Text(
                        text = listOfNotNull(
                            client.contactPerson.takeIf { it.isNotBlank() },
                            client.phone.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row {
                if (canManageBilling) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("client_sheet_edit_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit client")
                    }
                }
                if (canDeleteClients) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("client_sheet_delete_button")
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete client",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Expanded Client Summary KPI Grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerMiniStat(
                    label = "Total Billed",
                    value = CurrencyFormatter.formatCompactInr(summary.totalBilledPaise),
                    modifier = Modifier.weight(1f)
                )
                LedgerMiniStat(
                    label = "Collected (${summary.collectionRatePercent}%)",
                    value = CurrencyFormatter.formatCompactInr(summary.totalSettledPaise),
                    valueColor = semantic.paid,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerMiniStat(
                    label = "Discounts Given",
                    value = CurrencyFormatter.formatCompactInr(summary.totalDiscountPaise),
                    valueColor = semantic.gold,
                    modifier = Modifier.weight(1f)
                )
                LedgerMiniStat(
                    label = "Balance Due",
                    value = CurrencyFormatter.formatCompactInr(summary.totalOutstandingPaise),
                    valueColor = if (summary.totalOutstandingPaise > 0L) semantic.partial else semantic.paid,
                    modifier = Modifier.weight(1f)
                )
            }
            if (summary.totalTdsPaise > 0L) {
                Text(
                    text = "Includes Cash/Bank ${CurrencyFormatter.formatInr(summary.totalCollectedPaise, false)} + TDS u/s 194J ${CurrencyFormatter.formatInr(summary.totalTdsPaise, false)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Primary Client Actions (Create Invoice + Dynamic Payment QR + Email)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canManageBilling) {
                Button(
                    onClick = onCreateInvoice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("client_sheet_bill_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Create Invoice for ${client.name.take(22)}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenUpiQr,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("client_sheet_upi_qr_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (summary.totalOutstandingPaise > 0L) "Collect Due QR" else "Payment QR",
                        maxLines = 1
                    )
                }

                if (client.phone.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val greeting = "Dear ${client.contactPerson.ifBlank { client.name }},\n\n" +
                                "Greetings from ${firmProfile.firmName.ifBlank { "B Square and Associates" }}." +
                                if (summary.totalOutstandingPaise > 0L) {
                                    " Your current outstanding balance is ${CurrencyFormatter.formatInr(summary.totalOutstandingPaise)}."
                                } else {
                                    ""
                                } +
                                "\n\nRegards,\n${firmProfile.resolvedSignatoryName()}"
                            WhatsAppShareManager.openWhatsAppDirectChat(
                                context = context,
                                phone = client.phone,
                                message = greeting
                            ).onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "Unable to open WhatsApp")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("client_sheet_whatsapp_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.paid.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.paid),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("WhatsApp", maxLines = 1)
                    }
                } else if (client.email.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:${Uri.encode(client.email.trim())}")
                                putExtra(Intent.EXTRA_SUBJECT, "Account Summary — ${client.name}")
                            }
                            runCatching { context.startActivity(mailIntent) }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("client_sheet_email_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Email Client", maxLines = 1)
                    }
                }
            }
        }

        // Client Account Statement / Running Ledger Export Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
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
                    Column {
                        Text(
                            text = "ACCOUNT STATEMENT & LEDGER",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${statement.entries.size} ledger entr${if (statement.entries.size == 1) "y" else "ies"} • Closing ${CurrencyFormatter.formatInr(statement.closingBalancePaise, false)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (availableFys.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item(key = "fy_all") {
                            FilterChip(
                                selected = selectedFy == null,
                                onClick = { selectedFy = null },
                                label = { Text("All FYs", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        items(availableFys, key = { it }) { fy ->
                            FilterChip(
                                selected = selectedFy == fy,
                                onClick = { selectedFy = fy },
                                label = { Text(fy, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                if (statement.entries.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        statement.entries.takeLast(4).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${DateUtils.formatDisplay(entry.date)} • ${entry.reference}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.particulars,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (entry.debitPaise > 0L) {
                                            "Dr ${CurrencyFormatter.formatInr(entry.debitPaise, false)}"
                                        } else {
                                            "Cr ${CurrencyFormatter.formatInr(entry.creditPaise, false)}"
                                        },
                                        style = FinancialTypography.codeLabel,
                                        color = if (entry.creditPaise > 0L) semantic.paid else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Bal ${CurrencyFormatter.formatInr(entry.runningBalancePaise, false)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            ClientLedgerExporter.shareClientLedgerPdf(context, firmProfile, statement)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Unable to export client statement PDF")
                                }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("client_ledger_pdf_button")
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            ClientLedgerExporter.shareClientLedgerXlsx(context, firmProfile, statement)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Unable to export client ledger Excel")
                                }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("client_ledger_excel_button")
                    ) {
                        Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Excel", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    Button(
                        onClick = {
                            ClientLedgerExporter.shareClientLedgerViaWhatsApp(context, firmProfile, statement)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Unable to share client statement on WhatsApp")
                                }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.paid),
                        modifier = Modifier
                            .weight(1.15f)
                            .height(48.dp)
                            .testTag("client_ledger_whatsapp_button")
                    ) {
                        Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("WhatsApp", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }

        if (client.address.isNotBlank() || client.gstin.isNotBlank() || client.email.isNotBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (client.gstin.isNotBlank()) {
                        Text("GSTIN: ${client.gstin}", style = FinancialTypography.codeLabel)
                    }
                    if (client.pan.isNotBlank()) {
                        Text("PAN: ${client.pan}", style = FinancialTypography.codeLabel)
                    }
                    if (client.stateName.isNotBlank()) {
                        Text("State: ${client.stateName} (${client.stateCode})", style = MaterialTheme.typography.bodySmall)
                    }
                    if (client.email.isNotBlank()) {
                        Text("Email: ${client.email}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (client.address.isNotBlank()) {
                        Text(client.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Text(
            text = "CLIENT INVOICES (${clientInvoices.size})",
            style = MaterialTheme.typography.labelSmall,
            color = semantic.gold
        )

        if (clientInvoices.isEmpty()) {
            Text(
                text = "No invoices raised for this client yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            clientInvoices.forEach { invoice ->
                InvoiceRowCard(invoice = invoice, onClick = { onInvoiceClick(invoice) })
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun LedgerMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = FinancialTypography.figureMedium,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ClientEditorDialog(
    initialClient: Client?,
    defaultStateName: String,
    defaultStateCode: String,
    onDismiss: () -> Unit,
    onSave: (Client) -> Unit
) {
    var name by remember { mutableStateOf(initialClient?.name.orEmpty()) }
    var entityType by remember { mutableStateOf(initialClient?.parsedEntityType ?: EntityType.PRIVATE_LIMITED) }
    var contactPerson by remember { mutableStateOf(initialClient?.contactPerson.orEmpty()) }
    var phone by remember { mutableStateOf(initialClient?.phone.orEmpty()) }
    var email by remember { mutableStateOf(initialClient?.email.orEmpty()) }
    var gstin by remember { mutableStateOf(initialClient?.gstin.orEmpty()) }
    var pan by remember { mutableStateOf(initialClient?.pan.orEmpty()) }
    var address by remember { mutableStateOf(initialClient?.address.orEmpty()) }
    var stateName by remember { mutableStateOf(initialClient?.stateName?.ifBlank { defaultStateName } ?: defaultStateName) }
    var stateCode by remember { mutableStateOf(initialClient?.stateCode?.ifBlank { defaultStateCode } ?: defaultStateCode) }
    var notes by remember { mutableStateOf(initialClient?.notes.orEmpty()) }
    var stateMenuExpanded by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialClient == null) "Add Client" else "Edit Client",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = { Text("Client Legal / Trade Name *") },
                    isError = nameError != null,
                    supportingText = nameError?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("client_name_input")
                )

                Text(
                    text = "Entity Constitution",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(EntityType.entries, key = { it.name }) { type ->
                        FilterChip(
                            selected = entityType == type,
                            onClick = { entityType = type },
                            label = { Text(type.label) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gstin,
                        onValueChange = { raw ->
                            val clean = raw.uppercase().take(15)
                            gstin = clean
                            if (clean.length >= 2) {
                                val matched = IndianStates.list.firstOrNull { it.code == clean.take(2) }
                                if (matched != null) {
                                    stateCode = matched.code
                                    stateName = matched.name
                                }
                            }
                            if (clean.length >= 12 && pan.isBlank()) {
                                pan = clean.substring(2, 12)
                            }
                        },
                        label = { Text("GSTIN (Optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("client_gstin_input")
                    )
                    OutlinedTextField(
                        value = pan,
                        onValueChange = { pan = it.uppercase().take(10) },
                        label = { Text("PAN") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("client_pan_input")
                    )
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { stateMenuExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Place of Supply: $stateName ($stateCode)")
                    }
                    DropdownMenu(
                        expanded = stateMenuExpanded,
                        onDismissRequest = { stateMenuExpanded = false }
                    ) {
                        IndianStates.list.forEach { st ->
                            DropdownMenuItem(
                                text = { Text("${st.code} — ${st.name}") },
                                onClick = {
                                    stateCode = st.code
                                    stateName = st.name
                                    stateMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = contactPerson,
                    onValueChange = { contactPerson = it.take(100) },
                    label = { Text("Contact Person") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.take(30) },
                        label = { Text("Phone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(120) },
                        label = { Text("Billing Email") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(300) },
                    label = { Text("Billing Address") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(400) },
                    label = { Text("Retainer / Engagement Notes") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isEmpty()) {
                        nameError = "Client name is required"
                        return@Button
                    }
                    onSave(
                        (initialClient ?: Client()).copy(
                            name = name.trim(),
                            entityType = entityType.name,
                            contactPerson = contactPerson.trim(),
                            phone = phone.trim(),
                            email = email.trim(),
                            gstin = gstin.trim().uppercase(),
                            pan = pan.trim().uppercase(),
                            address = address.trim(),
                            stateName = stateName,
                            stateCode = stateCode,
                            notes = notes.trim(),
                            active = true
                        )
                    )
                },
                modifier = Modifier.testTag("client_save_button")
            ) {
                Text(if (initialClient == null) "Save Client" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
