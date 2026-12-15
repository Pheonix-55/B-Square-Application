package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.Expense
import com.example.data.ExpenseStatus
import com.example.data.UserRole
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.KpiMetricCard
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors

private enum class ExpenseFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected")
}

private data class ReviewDecisionRequest(
    val expense: Expense,
    val approve: Boolean
)

@Composable
fun ExpensesScreen(
    expenses: List<Expense>,
    currentUserId: String,
    currentRole: UserRole,
    isBusy: Boolean,
    onAddExpense: () -> Unit,
    onEditExpense: (Expense) -> Unit,
    onApproveOrReject: (Expense, Boolean, String) -> Unit,
    onReopenExpense: (Expense) -> Unit,
    onDeleteExpense: (Expense) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    var selectedFilter by remember { mutableStateOf(ExpenseFilter.ALL) }
    var reviewRequest by remember { mutableStateOf<ReviewDecisionRequest?>(null) }
    var reviewRemarks by remember { mutableStateOf("") }
    var pendingDeleteExpense by remember { mutableStateOf<Expense?>(null) }

    val pendingList = remember(expenses) { expenses.filter { it.parsedStatus == ExpenseStatus.PENDING } }
    val approvedList = remember(expenses) { expenses.filter { it.parsedStatus == ExpenseStatus.APPROVED } }
    val rejectedList = remember(expenses) { expenses.filter { it.parsedStatus == ExpenseStatus.REJECTED } }

    val filteredExpenses = remember(expenses, selectedFilter) {
        when (selectedFilter) {
            ExpenseFilter.ALL -> expenses
            ExpenseFilter.PENDING -> expenses.filter { it.parsedStatus == ExpenseStatus.PENDING }
            ExpenseFilter.APPROVED -> expenses.filter { it.parsedStatus == ExpenseStatus.APPROVED }
            ExpenseFilter.REJECTED -> expenses.filter { it.parsedStatus == ExpenseStatus.REJECTED }
        }
    }

    val pendingTotalPaise = remember(pendingList) { pendingList.sumOf { it.amountPaise } }
    val approvedTotalPaise = remember(approvedList) { approvedList.sumOf { it.amountPaise } }
    val approvedGstPaise = remember(approvedList) { approvedList.sumOf { it.gstPaise } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // KPI Summary Header
        item(key = "expense_kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiMetricCard(
                    label = "Pending Approval",
                    value = CurrencyFormatter.formatCompactInr(pendingTotalPaise),
                    sublabel = "${pendingList.size} awaiting Admin",
                    icon = Icons.Filled.HourglassTop,
                    accentColor = semantic.partial,
                    accentContainer = semantic.partialContainer,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    label = "Approved Spend",
                    value = CurrencyFormatter.formatCompactInr(approvedTotalPaise),
                    sublabel = if (approvedGstPaise > 0L) {
                        "Input GST: ${CurrencyFormatter.formatCompactInr(approvedGstPaise)}"
                    } else {
                        "${approvedList.size} approved bills"
                    },
                    icon = Icons.Filled.CheckCircle,
                    accentColor = semantic.paid,
                    accentContainer = semantic.paidContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Role Governance Strip
        item(key = "expense_role_banner") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (currentRole.canApproveExpenses) {
                    semantic.goldContainer.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = if (currentRole.canApproveExpenses) semantic.heroBanner else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = when {
                            currentRole.canApproveExpenses ->
                                "Admin Access: You can submit expenses and approve or reject pending claims."
                            currentRole.canSubmitExpenses ->
                                "${currentRole.label} Access: You can submit and edit your pending expenses. Only Admins can approve."
                            else ->
                                "Viewer Access: Read-only view of firm expenses."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (currentRole.canApproveExpenses) semantic.heroBanner else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Filter Chips
        item(key = "expense_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ExpenseFilter.entries, key = { it.name }) { filter ->
                    val count = when (filter) {
                        ExpenseFilter.ALL -> expenses.size
                        ExpenseFilter.PENDING -> pendingList.size
                        ExpenseFilter.APPROVED -> approvedList.size
                        ExpenseFilter.REJECTED -> rejectedList.size
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text("${filter.label} ($count)") },
                        modifier = Modifier.testTag("expense_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (filteredExpenses.isEmpty()) {
            item(key = "expenses_empty") {
                EmptyLedgerState(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = if (expenses.isEmpty()) "No expenses recorded yet" else "No expenses in this status",
                    message = if (expenses.isEmpty()) {
                        "Log office overheads, statutory challans, travel, or client disbursements and route them for Admin approval."
                    } else {
                        "Switch the filter above to view expenses in other approval stages."
                    },
                    ctaLabel = if (currentRole.canSubmitExpenses && expenses.isEmpty()) "Add Expense" else null,
                    onCtaClick = if (currentRole.canSubmitExpenses && expenses.isEmpty()) onAddExpense else null,
                    ctaTestTag = "expenses_empty_add_button"
                )
            }
        } else {
            items(filteredExpenses, key = { it.id }) { expense ->
                ExpenseCard(
                    expense = expense,
                    currentUserId = currentUserId,
                    currentRole = currentRole,
                    isBusy = isBusy,
                    onEdit = { onEditExpense(expense) },
                    onDelete = { pendingDeleteExpense = expense },
                    onRequestApprove = {
                        reviewRemarks = ""
                        reviewRequest = ReviewDecisionRequest(expense, approve = true)
                    },
                    onRequestReject = {
                        reviewRemarks = ""
                        reviewRequest = ReviewDecisionRequest(expense, approve = false)
                    },
                    onReopen = { onReopenExpense(expense) }
                )
            }
        }

        item(key = "expenses_bottom_spacer") {
            Spacer(modifier = Modifier.height(76.dp))
        }
    }

    // Admin Approve / Reject Confirmation Dialog
    val activeDecision = reviewRequest
    if (activeDecision != null) {
        val exp = activeDecision.expense
        AlertDialog(
            onDismissRequest = { reviewRequest = null },
            title = {
                Text(
                    text = if (activeDecision.approve) "Approve Expense?" else "Reject Expense?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${exp.title} — ${CurrencyFormatter.formatInr(exp.amountPaise)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Submitted by ${exp.submittedByName.ifBlank { "Team Member" }} on ${DateUtils.formatDisplay(exp.expenseDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = reviewRemarks,
                        onValueChange = { reviewRemarks = it.take(300) },
                        label = {
                            Text(if (activeDecision.approve) "Approval Note (Optional)" else "Rejection Reason")
                        },
                        placeholder = {
                            Text(if (activeDecision.approve) "e.g. Verified against receipt" else "e.g. Attach GST bill / clarify client")
                        },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("expense_review_notes_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApproveOrReject(exp, activeDecision.approve, reviewRemarks.trim())
                        reviewRequest = null
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeDecision.approve) semantic.paid else MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("expense_confirm_review_button")
                ) {
                    Text(if (activeDecision.approve) "Confirm Approval" else "Confirm Rejection")
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewRequest = null }, enabled = !isBusy) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Expense Confirmation Dialog
    val deleteTarget = pendingDeleteExpense
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteExpense = null },
            title = { Text("Delete Pending Expense?") },
            text = {
                Text("Remove \"${deleteTarget.title}\" (${CurrencyFormatter.formatInr(deleteTarget.amountPaise)}) from the expense register?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteExpense(deleteTarget)
                        pendingDeleteExpense = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteExpense = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ExpenseCard(
    expense: Expense,
    currentUserId: String,
    currentRole: UserRole,
    isBusy: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRequestApprove: () -> Unit,
    onRequestReject: () -> Unit,
    onReopen: () -> Unit
) {
    val semantic = LocalBSquareColors.current
    val (statusFg, statusBg) = when (expense.parsedStatus) {
        ExpenseStatus.PENDING -> semantic.partial to semantic.partialContainer
        ExpenseStatus.APPROVED -> semantic.paid to semantic.paidContainer
        ExpenseStatus.REJECTED -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.errorContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_card_${expense.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (expense.parsedStatus == ExpenseStatus.PENDING) {
                semantic.partial.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(
                            label = expense.parsedStatus.label,
                            contentColor = statusFg,
                            containerColor = statusBg
                        )
                        StatusChip(
                            label = expense.parsedCategory.label,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = expense.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = CurrencyFormatter.formatInr(expense.amountPaise),
                        style = FinancialTypography.figureMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (expense.gstPaise > 0L) {
                        Text(
                            text = "GST ${CurrencyFormatter.formatInr(expense.gstPaise, false)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                }
            }

            // Metadata line
            val metaParts = buildList {
                if (expense.vendorName.isNotBlank()) add(expense.vendorName)
                add(DateUtils.formatDisplay(expense.expenseDate))
                add(expense.parsedPaymentMode.label)
                if (expense.referenceNo.isNotBlank()) add("Ref: ${expense.referenceNo}")
            }
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (expense.clientName.isNotBlank()) {
                Text(
                    text = "Client: ${expense.clientName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (expense.notes.isNotBlank()) {
                Text(
                    text = expense.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Audit trail (Submitter & Admin Reviewer)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Submitted by ${expense.submittedByName.ifBlank { "Member" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (expense.reviewedByName.isNotBlank() && expense.parsedStatus != ExpenseStatus.PENDING) {
                        val verb = if (expense.parsedStatus == ExpenseStatus.APPROVED) "Approved" else "Rejected"
                        Text(
                            text = "$verb by ${expense.reviewedByName} on ${DateUtils.formatDisplay(expense.reviewedDate)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Medium
                        )
                        if (expense.approvalNotes.isNotBlank()) {
                            Text(
                                text = "Note: ${expense.approvalNotes}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Edit & Delete for Pending expense (Admin or Submitter)
                if (expense.canEdit(currentUserId, currentRole)) {
                    Row {
                        IconButton(
                            onClick = onEdit,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("expense_edit_${expense.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit expense",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("expense_delete_${expense.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete expense",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Admin-only Approval Action Row
            if (currentRole.canApproveExpenses && expense.parsedStatus == ExpenseStatus.PENDING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestReject,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expense_reject_${expense.id}")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reject")
                    }
                    Button(
                        onClick = onRequestApprove,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = semantic.paid),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expense_approve_${expense.id}")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Approve")
                    }
                }
            } else if (currentRole.canApproveExpenses && expense.parsedStatus == ExpenseStatus.REJECTED) {
                OutlinedButton(
                    onClick = onReopen,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_reopen_${expense.id}")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reopen to Pending Approval")
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    contentColor: Color,
    containerColor: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
