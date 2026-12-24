package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyFormatter
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.InvoiceRowCard
import com.example.ui.theme.FinancialTypography

private enum class InvoiceFilter(val label: String) {
    ALL("All"),
    UNPAID("Unpaid"),
    DRAFT("Drafts"),
    PAID("Paid"),
    CANCELLED("Cancelled")
}

@Composable
fun InvoicesScreen(
    invoices: List<Invoice>,
    dueRetainerCount: Int,
    canManageBilling: Boolean,
    onInvoiceClick: (Invoice) -> Unit,
    onOpenPdf: (Invoice) -> Unit,
    onOpenUpiQr: (Invoice) -> Unit,
    onNewInvoice: () -> Unit,
    onOpenRetainers: () -> Unit,
    onExportRevenueExcel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(InvoiceFilter.ALL.name) }
    val selectedFilter = remember(selectedFilterName) {
        InvoiceFilter.entries.firstOrNull { it.name == selectedFilterName } ?: InvoiceFilter.ALL
    }

    val filtered = remember(invoices, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        invoices.filter { inv ->
            val matchesFilter = when (selectedFilter) {
                InvoiceFilter.ALL -> true
                InvoiceFilter.UNPAID -> inv.parsedStatus == InvoiceStatus.ISSUED || inv.parsedStatus == InvoiceStatus.PARTIALLY_PAID
                InvoiceFilter.DRAFT -> inv.parsedStatus == InvoiceStatus.DRAFT
                InvoiceFilter.PAID -> inv.parsedStatus == InvoiceStatus.PAID
                InvoiceFilter.CANCELLED -> inv.parsedStatus == InvoiceStatus.CANCELLED
            }
            val matchesSearch = q.isEmpty() ||
                inv.invoiceNumber.lowercase().contains(q) ||
                inv.clientName.lowercase().contains(q) ||
                inv.financialYear.lowercase().contains(q) ||
                inv.items.any { it.description.lowercase().contains(q) } ||
                inv.reimbursements.any {
                    it.description.lowercase().contains(q) || it.referenceNo.lowercase().contains(q)
                }
            matchesFilter && matchesSearch
        }
    }

    val filteredNonCancelled = remember(filtered) {
        filtered.filter { it.parsedStatus != InvoiceStatus.CANCELLED }
    }
    val filteredSum = remember(filteredNonCancelled) {
        filteredNonCancelled.sumOf { it.grandTotalPaise }
    }
    val filteredReimbSum = remember(filteredNonCancelled) {
        filteredNonCancelled.sumOf { it.effectiveReimbursementPaise() }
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
                placeholder = { Text("Search invoice #, client, or engagement...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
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
                    .testTag("invoices_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(InvoiceFilter.entries, key = { it.name }) { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilterName = filter.name },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("invoice_filter_${filter.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${filtered.size} invoice${if (filtered.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Total ${CurrencyFormatter.formatInr(filteredSum)}",
                        style = FinancialTypography.codeLabel,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (filteredReimbSum > 0L) {
                        Text(
                            text = "Incl. Reimb. (Non-GST): ${CurrencyFormatter.formatInr(filteredReimbSum)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onOpenRetainers,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("invoices_open_retainers_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Autorenew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (dueRetainerCount > 0) "Retainers ($dueRetainerCount)" else "Retainers",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    OutlinedButton(
                        onClick = onExportRevenueExcel,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("invoices_export_excel_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TableChart,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Excel", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            BoxEmptyWrapper(
                hasAnyInvoices = invoices.isNotEmpty(),
                canManageBilling = canManageBilling,
                onNewInvoice = onNewInvoice
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { invoice ->
                    InvoiceRowCard(
                        invoice = invoice,
                        onClick = { onInvoiceClick(invoice) },
                        onPdfClick = { onOpenPdf(invoice) },
                        onUpiQrClick = { onOpenUpiQr(invoice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxEmptyWrapper(
    hasAnyInvoices: Boolean,
    canManageBilling: Boolean,
    onNewInvoice: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        EmptyLedgerState(
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            title = if (hasAnyInvoices) "No matching invoices" else "No invoices billed yet",
            message = if (hasAnyInvoices) {
                "Try adjusting your search query or status filter."
            } else {
                "Create a Professional Fee Bill or Tax Invoice for your tax and management engagements."
            },
            ctaLabel = if (!hasAnyInvoices && canManageBilling) "New Invoice" else null,
            onCtaClick = if (!hasAnyInvoices && canManageBilling) onNewInvoice else null,
            ctaTestTag = "invoices_empty_new_button"
        )
    }
}
