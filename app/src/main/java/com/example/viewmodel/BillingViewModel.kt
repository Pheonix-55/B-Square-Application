package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BillingRepository
import com.example.data.Client
import com.example.data.DateUtils
import com.example.data.Expense
import com.example.data.ExpenseStatus
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.MemberIdentityUtils
import com.example.data.MemberInvite
import com.example.data.PaymentMode
import com.example.data.PaymentRecord
import com.example.data.RecurringRetainer
import com.example.data.TeamMember
import com.example.data.UserRole
import com.example.data.UserSecurityConfig
import com.example.data.WorkspaceOption
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class DashboardMetrics(
    val totalBilledPaise: Long = 0L,
    val totalFeeRevenuePaise: Long = 0L,
    val totalReimbursementPaise: Long = 0L,
    val totalCollectedPaise: Long = 0L,
    val totalTdsPaise: Long = 0L,
    val totalOutstandingPaise: Long = 0L,
    val totalGstBilledPaise: Long = 0L,
    val activeInvoiceCount: Int = 0,
    val overdueCount: Int = 0,
    val draftCount: Int = 0,
    val clientCount: Int = 0,
    val pendingExpenseCount: Int = 0,
    val pendingExpensePaise: Long = 0L,
    val approvedExpensePaise: Long = 0L
)

data class BillingSnapshot(
    val workspaceOwnerId: String = "",
    val currentUserId: String = "",
    val currentRole: UserRole = UserRole.ADMIN,
    val availableWorkspaces: List<WorkspaceOption> = emptyList(),
    val firmProfile: FirmProfile = FirmProfile(),
    val clients: List<Client> = emptyList(),
    val invoices: List<Invoice> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val teamMembers: List<TeamMember> = emptyList(),
    val recurringRetainers: List<RecurringRetainer> = emptyList(),
    val dueRetainers: List<RecurringRetainer> = emptyList(),
    val dueReminderInvoices: List<Invoice> = emptyList(),
    val metrics: DashboardMetrics = DashboardMetrics()
)

@OptIn(ExperimentalCoroutinesApi::class)
class BillingViewModel(
    private val repository: BillingRepository,
    private val currentUserId: String,
    private val currentUserEmail: String?,
    private val currentUserPhone: String?,
    private val currentUserName: String?
) : ViewModel() {

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _activeWorkspaceOwnerId = MutableStateFlow(currentUserId)
    val activeWorkspaceOwnerId: StateFlow<String> = _activeWorkspaceOwnerId.asStateFlow()

    val securityConfigState: StateFlow<UiState<UserSecurityConfig>> =
        repository.observeUserSecurityConfig(currentUserId)
            .map<UserSecurityConfig, UiState<UserSecurityConfig>> { UiState.Success(it) }
            .catch { emit(UiState.Success(UserSecurityConfig(userId = currentUserId))) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val myInvitesFlow: StateFlow<List<MemberInvite>> =
        repository.observeMyInvites(currentUserEmail, currentUserPhone)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList()
            )

    init {
        viewModelScope.launch {
            repository.ensureDefaultFirmProfile(currentUserId)
        }
    }

    val billingState: StateFlow<UiState<BillingSnapshot>> = combine(
        _activeWorkspaceOwnerId,
        myInvitesFlow
    ) { ownerId, invites -> ownerId to invites }
        .flatMapLatest { (ownerId, invites) ->
            val coreFlow = combine(
                repository.observeFirmProfile(ownerId),
                repository.observeClients(ownerId),
                repository.observeInvoices(ownerId),
                repository.observePayments(ownerId)
            ) { profile, clients, invoices, payments ->
                CoreBillingData(profile, clients, invoices, payments)
            }

            combine(
                coreFlow,
                repository.observeExpenses(ownerId),
                repository.observeTeamMembers(ownerId),
                repository.observeRecurringRetainers(ownerId)
            ) { core, expenses, teamMembers, recurringRetainers ->
                val today = DateUtils.todayIso()
                val nonCancelled = core.invoices.filter { it.parsedStatus != InvoiceStatus.CANCELLED }
                val issuedAndActive = nonCancelled.filter { it.parsedStatus != InvoiceStatus.DRAFT }

                val pendingExpenses = expenses.filter { it.parsedStatus == ExpenseStatus.PENDING }
                val approvedExpenses = expenses.filter { it.parsedStatus == ExpenseStatus.APPROVED }

                val metrics = DashboardMetrics(
                    totalBilledPaise = issuedAndActive.sumOf { it.grandTotalPaise },
                    totalFeeRevenuePaise = issuedAndActive.sumOf { it.feeTotalInclTaxPaise },
                    totalReimbursementPaise = issuedAndActive.sumOf { it.effectiveReimbursementPaise() },
                    totalCollectedPaise = issuedAndActive.sumOf { it.amountPaidPaise },
                    totalTdsPaise = issuedAndActive.sumOf { it.tdsDeductedPaise },
                    totalOutstandingPaise = issuedAndActive.sumOf { it.balanceDuePaise },
                    totalGstBilledPaise = issuedAndActive.sumOf { it.totalTaxPaise },
                    activeInvoiceCount = issuedAndActive.size,
                    overdueCount = issuedAndActive.count { it.isOverdue(today) },
                    draftCount = core.invoices.count { it.parsedStatus == InvoiceStatus.DRAFT },
                    clientCount = core.clients.count { it.active },
                    pendingExpenseCount = pendingExpenses.size,
                    pendingExpensePaise = pendingExpenses.sumOf { it.amountPaise },
                    approvedExpensePaise = approvedExpenses.sumOf { it.amountPaise }
                )

                val dueReminders = issuedAndActive
                    .filter { it.isReminderDue(today) }
                    .sortedBy { it.dueDate }

                val resolvedRole = resolveCurrentRole(
                    workspaceOwnerId = ownerId,
                    teamMembers = teamMembers,
                    invites = invites
                )

                val workspaces = buildList {
                    add(
                        WorkspaceOption(
                            ownerUid = currentUserId,
                            firmName = if (ownerId == currentUserId) {
                                core.profile.firmName.ifBlank { "My Practice Workspace" }
                            } else {
                                "My Practice Workspace"
                            },
                            role = UserRole.ADMIN,
                            isPersonal = true
                        )
                    )
                    invites
                        .filter { it.active && it.workspaceOwnerId != currentUserId }
                        .forEach { invite ->
                            add(
                                WorkspaceOption(
                                    ownerUid = invite.workspaceOwnerId,
                                    firmName = invite.firmName.ifBlank { "Shared Workspace" },
                                    role = if (MemberIdentityUtils.isSuperAdminEmail(currentUserEmail)) {
                                        UserRole.ADMIN
                                    } else {
                                        invite.parsedRole
                                    },
                                    isPersonal = false
                                )
                            )
                        }
                }

                val dueRetainers = recurringRetainers.filter { it.isDue(today) }

                BillingSnapshot(
                    workspaceOwnerId = ownerId,
                    currentUserId = currentUserId,
                    currentRole = resolvedRole,
                    availableWorkspaces = workspaces,
                    firmProfile = core.profile,
                    clients = core.clients,
                    invoices = core.invoices,
                    payments = core.payments,
                    expenses = expenses,
                    teamMembers = teamMembers,
                    recurringRetainers = recurringRetainers,
                    dueRetainers = dueRetainers,
                    dueReminderInvoices = dueReminders,
                    metrics = metrics
                )
            }
                .map<BillingSnapshot, UiState<BillingSnapshot>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing billing data for workspace=$ownerId", rootError)
                    if (ownerId != currentUserId) {
                        // Fall back cleanly to personal workspace if access to shared workspace was revoked
                        _activeWorkspaceOwnerId.value = currentUserId
                        _events.tryEmit("Workspace access changed — switched back to your workspace")
                    } else {
                        emit(UiState.Error(rootError.localizedMessage ?: "Failed to sync billing records"))
                    }
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private fun resolveCurrentRole(
        workspaceOwnerId: String,
        teamMembers: List<TeamMember>,
        invites: List<MemberInvite>
    ): UserRole {
        if (workspaceOwnerId == currentUserId || MemberIdentityUtils.isSuperAdminEmail(currentUserEmail)) {
            return UserRole.ADMIN
        }
        val normalizedEmail = currentUserEmail?.let { MemberIdentityUtils.normalizeEmail(it) }.orEmpty()
        val normalizedPhone = currentUserPhone?.let { MemberIdentityUtils.normalizePhoneE164(it) }.orEmpty()
        val matchedMember = teamMembers.firstOrNull { member ->
            member.active && (
                (normalizedEmail.isNotBlank() && member.memberKey.equals(normalizedEmail, ignoreCase = true)) ||
                    (normalizedPhone.isNotBlank() && member.memberKey == normalizedPhone)
                )
        }
        if (matchedMember != null) return matchedMember.parsedRole
        val matchedInvite = invites.firstOrNull { it.active && it.workspaceOwnerId == workspaceOwnerId }
        return matchedInvite?.parsedRole ?: UserRole.VIEWER
    }

    private fun currentWorkspaceOwner(): String = _activeWorkspaceOwnerId.value

    private fun currentActorName(): String =
        currentUserName?.trim()?.takeIf { it.isNotBlank() }
            ?: currentUserEmail?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: currentUserPhone?.takeIf { it.isNotBlank() }
            ?: "Team Member"

    private fun currentActorContact(): String =
        currentUserEmail?.takeIf { it.isNotBlank() }
            ?: currentUserPhone.orEmpty()

    fun switchWorkspace(option: WorkspaceOption) {
        if (_activeWorkspaceOwnerId.value == option.ownerUid) return
        _activeWorkspaceOwnerId.value = option.ownerUid
        _events.tryEmit("Switched to ${option.firmName} (${option.role.label})")
    }

    // --- Firm Profile ---

    fun saveFirmProfile(profile: FirmProfile, onSuccess: () -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveFirmProfile(ownerId, profile)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Firm profile updated")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save firm profile")
            }
        }
    }

    // --- Clients ---

    fun saveClient(client: Client, onSuccess: (String) -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val isNew = client.id.isBlank()
            val result = repository.saveClient(ownerId, client)
            _busy.value = false
            result.onSuccess { id ->
                _events.tryEmit(if (isNew) "Client added to register" else "Client updated")
                onSuccess(id)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save client")
            }
        }
    }

    fun deleteClient(clientId: String, hasInvoices: Boolean, onSuccess: () -> Unit = {}) {
        if (hasInvoices) {
            _events.tryEmit("Cannot delete client with existing invoices")
            return
        }
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.deleteClient(ownerId, clientId)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Client removed")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to delete client")
            }
        }
    }

    // --- Invoices & Payments ---

    fun createInvoice(
        invoice: Invoice,
        profile: FirmProfile,
        incrementSerial: Boolean,
        onSuccess: (String) -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.createInvoice(ownerId, invoice, profile, incrementSerial)
            _busy.value = false
            result.onSuccess { id ->
                val verb = if (invoice.parsedStatus == InvoiceStatus.DRAFT) "Draft saved" else "Invoice issued"
                _events.tryEmit("$verb: ${invoice.invoiceNumber}")
                onSuccess(id)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save invoice")
            }
        }
    }

    fun updateInvoice(invoice: Invoice, onSuccess: () -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.updateUnpaidInvoice(ownerId, invoice)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Invoice ${invoice.invoiceNumber} updated")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to update invoice")
            }
        }
    }

    fun issueDraftInvoice(invoiceId: String) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.issueDraftInvoice(ownerId, invoiceId)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Invoice marked as Issued")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to issue invoice")
            }
        }
    }

    fun cancelInvoice(invoiceId: String) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.cancelInvoice(ownerId, invoiceId)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Invoice cancelled")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to cancel invoice")
            }
        }
    }

    fun deleteInvoice(invoiceId: String, onSuccess: () -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.deleteInvoice(ownerId, invoiceId)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Invoice deleted")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to delete invoice")
            }
        }
    }

    fun recordPayment(
        invoice: Invoice,
        amountReceivedPaise: Long,
        tdsDeductedPaise: Long,
        paymentMode: PaymentMode,
        referenceNo: String,
        paymentDate: String,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.recordPayment(
                workspaceOwnerId = ownerId,
                invoice = invoice,
                amountReceivedPaise = amountReceivedPaise,
                tdsDeductedPaise = tdsDeductedPaise,
                paymentMode = paymentMode,
                referenceNo = referenceNo,
                paymentDate = paymentDate,
                notes = notes
            )
            _busy.value = false
            result.onSuccess {
                val settled = (invoice.amountPaidPaise + amountReceivedPaise + invoice.tdsDeductedPaise + tdsDeductedPaise) >= invoice.grandTotalPaise
                val msg = if (settled) {
                    "Full payment recorded — reminders stopped for ${invoice.invoiceNumber}"
                } else {
                    "Receipt recorded for ${invoice.invoiceNumber}"
                }
                _events.tryEmit(msg)
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to record payment")
            }
        }
    }

    fun undoPayment(
        invoice: Invoice,
        payment: PaymentRecord,
        onSuccess: () -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.undoPayment(
                workspaceOwnerId = ownerId,
                invoice = invoice,
                payment = payment
            )
            _busy.value = false
            result.onSuccess { newStatus ->
                val msg = if (newStatus == InvoiceStatus.ISSUED) {
                    "Payment undone — ${invoice.invoiceNumber} is back to Issued (Unpaid)"
                } else {
                    "Payment undone — ${invoice.invoiceNumber} updated to Partially Paid"
                }
                _events.tryEmit(msg)
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to undo payment")
            }
        }
    }

    fun resetInvoiceToUnpaid(
        invoice: Invoice,
        payments: List<PaymentRecord>,
        onSuccess: () -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.resetInvoiceToUnpaid(
                workspaceOwnerId = ownerId,
                invoice = invoice,
                payments = payments
            )
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("All payments undone — ${invoice.invoiceNumber} is marked Unpaid")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to reset invoice to unpaid")
            }
        }
    }

    fun markInitialEmailSent(invoice: Invoice, recipientEmail: String) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            repository.recordInitialEmailSent(ownerId, invoice, recipientEmail)
                .onSuccess {
                    _events.tryEmit("Invoice mail logged for ${invoice.invoiceNumber}")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "Unable to log invoice email")
                }
        }
    }

    fun markPaymentReminderSent(invoice: Invoice, recipientEmail: String) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            repository.recordPaymentReminderSent(ownerId, invoice, recipientEmail)
                .onSuccess {
                    val count = invoice.reminderCount + 1L
                    _events.tryEmit("Reminder #$count logged for ${invoice.invoiceNumber}")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "Unable to log reminder")
                }
        }
    }

    fun updateInvoiceReminderSettings(invoice: Invoice, enabled: Boolean, intervalDays: Long) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            repository.updateInvoiceReminderSettings(ownerId, invoice, enabled, intervalDays)
                .onSuccess {
                    val msg = if (enabled) {
                        "Payment reminders active (every $intervalDays day${if (intervalDays == 1L) "" else "s"})"
                    } else {
                        "Payment reminders paused for ${invoice.invoiceNumber}"
                    }
                    _events.tryEmit(msg)
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "Unable to update reminder settings")
                }
        }
    }

    // --- Expense Tracking & Admin Approval ---

    fun saveExpense(expense: Expense, onSuccess: () -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val isNew = expense.id.isBlank()
            val result = repository.saveExpense(
                workspaceOwnerId = ownerId,
                expense = expense,
                submitterName = currentActorName(),
                submitterContact = currentActorContact()
            )
            _busy.value = false
            result.onSuccess {
                _events.tryEmit(if (isNew) "Expense submitted for Admin approval" else "Expense updated")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save expense")
            }
        }
    }

    fun reviewExpense(
        expense: Expense,
        approve: Boolean,
        approvalNotes: String,
        onSuccess: () -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.reviewExpense(
                workspaceOwnerId = ownerId,
                expenseId = expense.id,
                approve = approve,
                reviewerName = currentActorName(),
                approvalNotes = approvalNotes
            )
            _busy.value = false
            result.onSuccess {
                _events.tryEmit(if (approve) "Expense approved" else "Expense rejected")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Only Admins can approve or reject expenses")
            }
        }
    }

    fun reopenRejectedExpense(expense: Expense) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.reopenRejectedExpense(ownerId, expense.id)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Expense reopened to Pending Approval")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to reopen expense")
            }
        }
    }

    fun deleteExpense(expense: Expense) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.deleteExpense(ownerId, expense.id)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Expense deleted")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to delete expense")
            }
        }
    }

    // --- Multi-User Team & Access Control ---

    fun saveTeamMember(
        firmName: String,
        displayName: String,
        email: String,
        phone: String,
        role: UserRole,
        active: Boolean,
        existingMemberKey: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val isNew = existingMemberKey.isNullOrBlank()
            val result = repository.saveTeamMember(
                workspaceOwnerId = ownerId,
                firmName = firmName,
                displayName = displayName,
                email = email,
                phone = phone,
                role = role,
                active = active,
                existingMemberKey = existingMemberKey
            )
            _busy.value = false
            result.onSuccess {
                _events.tryEmit(
                    if (isNew) "$displayName added as ${role.label}"
                    else "${displayName}'s access updated (${role.label})"
                )
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save team member")
            }
        }
    }

    fun removeTeamMember(member: TeamMember) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.removeTeamMember(ownerId, member.memberKey)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("${member.displayName} removed from workspace")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to remove team member")
            }
        }
    }

    // --- 2-Step Login OTP (Authenticator TOTP) ---

    fun saveTotpSecurity(enabled: Boolean, secret: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveTotpConfig(enabled, secret)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit(
                    if (enabled) "2-Step Login OTP enabled for your account"
                    else "2-Step Login OTP turned off"
                )
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to update OTP security")
            }
        }
    }

    fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    // --- Recurring Retainer Invoices ---

    fun saveRecurringRetainer(retainer: RecurringRetainer, onSuccess: () -> Unit = {}) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val isNew = retainer.id.isBlank()
            val result = repository.saveRecurringRetainer(ownerId, retainer)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit(if (isNew) "Recurring retainer scheduled" else "Retainer schedule updated")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to save retainer schedule")
            }
        }
    }

    fun toggleRetainerActive(retainer: RecurringRetainer, active: Boolean) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            val result = repository.toggleRetainerActive(ownerId, retainer.id, active)
            result.onSuccess {
                _events.tryEmit(if (active) "Retainer resumed" else "Retainer paused")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to update retainer status")
            }
        }
    }

    fun deleteRecurringRetainer(retainer: RecurringRetainer) {
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.deleteRecurringRetainer(ownerId, retainer.id)
            _busy.value = false
            result.onSuccess {
                _events.tryEmit("Retainer schedule deleted")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to delete retainer")
            }
        }
    }

    fun generateInvoiceFromRetainer(
        retainer: RecurringRetainer,
        clients: List<Client>,
        firmProfile: FirmProfile,
        issueImmediately: Boolean = false,
        onGenerated: (String) -> Unit = {}
    ) {
        val client = clients.firstOrNull { it.id == retainer.clientId }
        if (client == null) {
            _events.tryEmit("Client record not found for ${retainer.clientName}")
            return
        }
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            val result = repository.generateInvoiceFromRetainer(
                workspaceOwnerId = ownerId,
                retainer = retainer,
                client = client,
                fallbackProfile = firmProfile,
                issueImmediately = issueImmediately
            )
            _busy.value = false
            result.onSuccess { (invoiceId, invoiceNo) ->
                val verb = if (issueImmediately) "Issued" else "Draft created"
                _events.tryEmit("$verb: $invoiceNo — next cycle scheduled")
                onGenerated(invoiceId)
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Unable to generate retainer invoice")
            }
        }
    }

    fun generateAllDueRetainers(
        dueRetainers: List<RecurringRetainer>,
        clients: List<Client>,
        firmProfile: FirmProfile
    ) {
        if (dueRetainers.isEmpty()) {
            _events.tryEmit("No retainers are due right now")
            return
        }
        val ownerId = currentWorkspaceOwner()
        viewModelScope.launch {
            _busy.value = true
            var created = 0
            for (retainer in dueRetainers) {
                val client = clients.firstOrNull { it.id == retainer.clientId } ?: continue
                val res = repository.generateInvoiceFromRetainer(
                    workspaceOwnerId = ownerId,
                    retainer = retainer,
                    client = client,
                    fallbackProfile = firmProfile,
                    issueImmediately = false
                )
                if (res.isSuccess) created++
            }
            _busy.value = false
            if (created > 0) {
                _events.tryEmit("Created $created draft invoice${if (created == 1) "" else "s"} from due retainers")
            } else {
                _events.tryEmit("Could not generate retainer invoices — check client records")
            }
        }
    }

    private data class CoreBillingData(
        val profile: FirmProfile,
        val clients: List<Client>,
        val invoices: List<Invoice>,
        val payments: List<PaymentRecord>
    )

    private companion object {
        const val TAG = "BillingVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
