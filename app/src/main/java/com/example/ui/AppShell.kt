package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.BillingRepository
import com.example.data.Client
import com.example.data.Expense
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.UserSecurityConfig
import com.example.data.WorkspaceOption
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.mail.InvoiceEmailKind
import com.example.mail.PaymentReminderScheduler
import com.example.mail.ReminderNotificationHelper
import com.example.mail.WhatsAppShareManager
import com.example.pdf.PdfExportOptions
import com.example.ui.components.InvoiceEmailSheet
import com.example.ui.components.RevenueExcelExportDialog
import com.example.ui.components.UpiPaymentQrDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ClientEditorDialog
import com.example.ui.screens.ClientsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExpenseEditorDialog
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.FirmSettingsScreen
import com.example.ui.screens.GeminiChatScreen
import com.example.ui.screens.InvoiceDetailScreen
import com.example.ui.screens.InvoiceEditorScreen
import com.example.ui.screens.InvoicePdfPreviewScreen
import com.example.ui.screens.InvoicesScreen
import com.example.ui.screens.OtpLockScreen
import com.example.ui.screens.RecurringRetainersScreen
import com.example.ui.screens.RoleBadge
import com.example.ui.screens.TeamManagementScreen
import com.example.ui.theme.LocalBSquareColors
import com.example.viewmodel.BillingSnapshot
import com.example.viewmodel.BillingViewModel
import com.example.viewmodel.GeminiChatViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("Overview", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    INVOICES("Invoices", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    EXPENSES("Expenses", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    CLIENTS("Clients", Icons.Filled.Groups, Icons.Outlined.Groups),
    PRACTICE("Firm", Icons.Filled.Business, Icons.Outlined.Business)
}

private sealed interface SubScreen {
    data object None : SubScreen
    data class InvoiceDetail(val invoiceId: String) : SubScreen
    data class InvoicePdfPreview(val invoiceId: String, val returnToDetail: Boolean) : SubScreen
    data class InvoiceEditor(val invoiceId: String? = null, val preselectedClientId: String? = null) : SubScreen
    data object TeamManagement : SubScreen
    data object GeminiChat : SubScreen
    data object RecurringRetainers : SubScreen
}

private data class EmailSheetRequest(
    val invoiceId: String,
    val kind: InvoiceEmailKind,
    val pdfOptions: PdfExportOptions = PdfExportOptions()
)

private data class UpiQrDialogRequest(
    val invoice: Invoice? = null,
    val initialAmountPaise: Long? = null,
    val clientName: String = "",
    val note: String = ""
)

@Composable
fun AppContent(
    deepLinkReminderInvoiceId: String? = null,
    openRemindersRequested: Boolean = false,
    onConsumeDeepLink: () -> Unit = {},
    auth: FirebaseAuth = Firebase.auth
) {
    var currentUser by remember(auth) { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedBillingShell(
                currentUserId = user.uid,
                userEmail = user.email,
                userPhone = user.phoneNumber,
                userDisplayName = user.displayName,
                deepLinkReminderInvoiceId = deepLinkReminderInvoiceId,
                openRemindersRequested = openRemindersRequested,
                onConsumeDeepLink = onConsumeDeepLink
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedBillingShell(
    currentUserId: String,
    userEmail: String?,
    userPhone: String?,
    userDisplayName: String?,
    deepLinkReminderInvoiceId: String?,
    openRemindersRequested: Boolean,
    onConsumeDeepLink: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BillingViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                BillingViewModel(
                    repository = BillingRepository(db),
                    currentUserId = currentUserId,
                    currentUserEmail = userEmail,
                    currentUserPhone = userPhone,
                    currentUserName = userDisplayName
                )
            }
        }
    )
    val geminiChatViewModel: GeminiChatViewModel = viewModel(key = "gemini_$currentUserId")

    val securityState by viewModel.securityConfigState.collectAsStateWithLifecycle()
    var otpVerifiedThisSession by rememberSaveable(currentUserId) { mutableStateOf(false) }

    val accountLabel = remember(userEmail, userPhone, userDisplayName) {
        userEmail?.takeIf { it.isNotBlank() }
            ?: userPhone?.takeIf { it.isNotBlank() }
            ?: userDisplayName?.takeIf { it.isNotBlank() }
            ?: "B Square User"
    }

    val performSignOut: () -> Unit = {
        PaymentReminderScheduler.cancelScheduledCheck(context)
        signOutUser(credentialManager, scope)
    }

    // 2-Step Login OTP Gate (RFC 6238 Authenticator)
    when (val secState = securityState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return
        }
        is UiState.Success -> {
            val secConfig = secState.data
            if (secConfig.totpEnabled && secConfig.totpSecret.isNotBlank() && !otpVerifiedThisSession) {
                OtpLockScreen(
                    accountLabel = accountLabel,
                    totpSecret = secConfig.totpSecret,
                    onVerified = { otpVerifiedThisSession = true },
                    onSignOut = performSignOut
                )
                return
            }
        }
        is UiState.Error -> Unit
    }

    val activeSecurityConfig = (securityState as? UiState.Success)?.data
        ?: UserSecurityConfig(userId = currentUserId)

    val uiState by viewModel.billingState.collectAsStateWithLifecycle()
    val isBusy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var notificationsEnabled by remember {
        mutableStateOf(ReminderNotificationHelper.hasNotificationPermission(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsEnabled = granted || ReminderNotificationHelper.hasNotificationPermission(context)
        if (granted) {
            PaymentReminderScheduler.scheduleDailyCheck(context)
            viewModel.emitMessage("Daily payment reminder alerts enabled")
        } else {
            viewModel.emitMessage("Notification permission denied — reminders still show on Overview")
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            notificationsEnabled = true
            PaymentReminderScheduler.scheduleDailyCheck(context)
        }
    }

    LaunchedEffect(currentUserId) {
        PaymentReminderScheduler.scheduleDailyCheck(context)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var currentTabName by rememberSaveable { mutableStateOf(MainTab.OVERVIEW.name) }
    val currentTab = remember(currentTabName) {
        MainTab.entries.firstOrNull { it.name == currentTabName } ?: MainTab.OVERVIEW
    }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var editingClientDialog by remember { mutableStateOf<Client?>(null) }
    var showClientDialog by remember { mutableStateOf(false) }
    var editingExpenseDialog by remember { mutableStateOf<Expense?>(null) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var upiQrDialogRequest by remember { mutableStateOf<UpiQrDialogRequest?>(null) }
    var showExcelExportDialog by remember { mutableStateOf(false) }
    var emailSheetRequest by remember { mutableStateOf<EmailSheetRequest?>(null) }

    when (val state = uiState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Loading B Square billing ledger...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Unable to sync billing records",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        is UiState.Success -> {
            val snapshot = state.data

            LaunchedEffect(snapshot.dueReminderInvoices.size) {
                if (snapshot.dueReminderInvoices.isEmpty()) {
                    ReminderNotificationHelper.cancelNotification(context)
                }
            }

            LaunchedEffect(deepLinkReminderInvoiceId, openRemindersRequested, snapshot.invoices) {
                if (!deepLinkReminderInvoiceId.isNullOrBlank()) {
                    val target = snapshot.invoices.firstOrNull { it.id == deepLinkReminderInvoiceId }
                    if (target != null) {
                        subScreen = SubScreen.InvoiceDetail(target.id)
                        if (target.isUnpaidOpen && snapshot.currentRole.canManageBilling) {
                            emailSheetRequest = EmailSheetRequest(
                                invoiceId = target.id,
                                kind = InvoiceEmailKind.PAYMENT_REMINDER
                            )
                        }
                        onConsumeDeepLink()
                    }
                } else if (openRemindersRequested) {
                    currentTabName = MainTab.OVERVIEW.name
                    subScreen = SubScreen.None
                    onConsumeDeepLink()
                }
            }

            when (val activeSub = subScreen) {
                is SubScreen.TeamManagement -> {
                    TeamManagementScreen(
                        firmName = snapshot.firmProfile.firmName,
                        ownerContactLabel = snapshot.firmProfile.email.ifBlank { accountLabel },
                        teamMembers = snapshot.teamMembers,
                        currentRole = snapshot.currentRole,
                        isBusy = isBusy,
                        onBack = { subScreen = SubScreen.None },
                        onSaveMember = { name, email, phone, role, active, existingKey ->
                            viewModel.saveTeamMember(
                                firmName = snapshot.firmProfile.firmName,
                                displayName = name,
                                email = email,
                                phone = phone,
                                role = role,
                                active = active,
                                existingMemberKey = existingKey
                            )
                        },
                        onRemoveMember = { member ->
                            viewModel.removeTeamMember(member)
                        }
                    )
                }

                is SubScreen.GeminiChat -> {
                    GeminiChatScreen(
                        snapshot = snapshot,
                        chatViewModel = geminiChatViewModel,
                        onBack = { subScreen = SubScreen.None },
                        onShowMessage = { msg -> viewModel.emitMessage(msg) }
                    )
                }

                is SubScreen.RecurringRetainers -> {
                    RecurringRetainersScreen(
                        retainers = snapshot.recurringRetainers,
                        dueRetainers = snapshot.dueRetainers,
                        clients = snapshot.clients,
                        firmProfile = snapshot.firmProfile,
                        canManageBilling = snapshot.currentRole.canManageBilling,
                        isBusy = isBusy,
                        onBack = { subScreen = SubScreen.None },
                        onSaveRetainer = { retainer -> viewModel.saveRecurringRetainer(retainer) },
                        onToggleActive = { retainer, active -> viewModel.toggleRetainerActive(retainer, active) },
                        onDeleteRetainer = { retainer -> viewModel.deleteRecurringRetainer(retainer) },
                        onGenerateInvoice = { retainer, issueNow ->
                            viewModel.generateInvoiceFromRetainer(
                                retainer = retainer,
                                clients = snapshot.clients,
                                firmProfile = snapshot.firmProfile,
                                issueImmediately = issueNow
                            ) { generatedInvoiceId ->
                                subScreen = SubScreen.InvoiceDetail(generatedInvoiceId)
                            }
                        },
                        onGenerateAllDue = {
                            viewModel.generateAllDueRetainers(
                                dueRetainers = snapshot.dueRetainers,
                                clients = snapshot.clients,
                                firmProfile = snapshot.firmProfile
                            )
                        }
                    )
                }

                is SubScreen.InvoiceEditor -> {
                    val existing = activeSub.invoiceId?.let { id ->
                        snapshot.invoices.firstOrNull { it.id == id }
                    }
                    InvoiceEditorScreen(
                        firmProfile = snapshot.firmProfile,
                        clients = snapshot.clients,
                        existingInvoice = existing,
                        preselectedClientId = activeSub.preselectedClientId,
                        isBusy = isBusy,
                        onBack = { subScreen = SubScreen.None },
                        onQuickAddClient = {
                            editingClientDialog = null
                            showClientDialog = true
                        },
                        onSaveInvoice = { invoice, incrementSerial, triggerEmailAfterSave ->
                            if (existing != null) {
                                viewModel.updateInvoice(invoice) {
                                    subScreen = SubScreen.InvoiceDetail(existing.id)
                                    if (triggerEmailAfterSave) {
                                        emailSheetRequest = EmailSheetRequest(
                                            invoiceId = existing.id,
                                            kind = InvoiceEmailKind.INITIAL_INVOICE
                                        )
                                    }
                                }
                            } else {
                                viewModel.createInvoice(invoice, snapshot.firmProfile, incrementSerial) { newId ->
                                    subScreen = SubScreen.InvoiceDetail(newId)
                                    if (triggerEmailAfterSave) {
                                        emailSheetRequest = EmailSheetRequest(
                                            invoiceId = newId,
                                            kind = InvoiceEmailKind.INITIAL_INVOICE
                                        )
                                    }
                                }
                            }
                        }
                    )
                }

                is SubScreen.InvoiceDetail -> {
                    val invoice = snapshot.invoices.firstOrNull { it.id == activeSub.invoiceId }
                    if (invoice == null) {
                        LaunchedEffect(Unit) { subScreen = SubScreen.None }
                    } else {
                        val invoicePayments = remember(snapshot.payments, invoice.id) {
                            snapshot.payments.filter { it.invoiceId == invoice.id }
                        }
                        val resolvedClient = remember(invoice, snapshot.clients) {
                            snapshot.clients.firstOrNull { it.id == invoice.clientId }
                        }
                        val resolvedEmail = remember(invoice, snapshot.clients) {
                            invoice.resolvedClientEmail(snapshot.clients)
                        }
                        InvoiceDetailScreen(
                            firmProfile = snapshot.firmProfile,
                            invoice = invoice,
                            client = resolvedClient,
                            clientEmail = resolvedEmail,
                            payments = invoicePayments,
                            currentRole = snapshot.currentRole,
                            isBusy = isBusy,
                            onBack = { subScreen = SubScreen.None },
                            onEdit = { subScreen = SubScreen.InvoiceEditor(invoiceId = invoice.id) },
                            onOpenPdfPreview = {
                                subScreen = SubScreen.InvoicePdfPreview(
                                    invoiceId = invoice.id,
                                    returnToDetail = true
                                )
                            },
                            onSendInvoiceEmail = {
                                emailSheetRequest = EmailSheetRequest(
                                    invoiceId = invoice.id,
                                    kind = InvoiceEmailKind.INITIAL_INVOICE
                                )
                            },
                            onSendPaymentReminder = {
                                emailSheetRequest = EmailSheetRequest(
                                    invoiceId = invoice.id,
                                    kind = InvoiceEmailKind.PAYMENT_REMINDER
                                )
                            },
                            onLogWhatsAppReminder = {
                                viewModel.markPaymentReminderSent(invoice, resolvedEmail)
                            },
                            onUpdateReminderSettings = { enabled, intervalDays ->
                                viewModel.updateInvoiceReminderSettings(invoice, enabled, intervalDays)
                            },
                            onIssueDraft = {
                                viewModel.issueDraftInvoice(invoice.id)
                                if (snapshot.firmProfile.autoEmailOnIssue) {
                                    emailSheetRequest = EmailSheetRequest(
                                        invoiceId = invoice.id,
                                        kind = InvoiceEmailKind.INITIAL_INVOICE
                                    )
                                }
                            },
                            onCancelInvoice = { viewModel.cancelInvoice(invoice.id) },
                            onDeleteInvoice = {
                                viewModel.deleteInvoice(invoice.id) {
                                    subScreen = SubScreen.None
                                }
                            },
                            onRecordPayment = { cash, tds, mode, ref, date, note ->
                                viewModel.recordPayment(
                                    invoice = invoice,
                                    amountReceivedPaise = cash,
                                    tdsDeductedPaise = tds,
                                    paymentMode = mode,
                                    referenceNo = ref,
                                    paymentDate = date,
                                    notes = note
                                )
                            },
                            onUndoPayment = { payment ->
                                viewModel.undoPayment(invoice = invoice, payment = payment)
                            },
                            onResetInvoiceUnpaid = {
                                viewModel.resetInvoiceToUnpaid(invoice = invoice, payments = invoicePayments)
                            },
                            onSaveQuickUpiId = { newUpiId ->
                                viewModel.saveFirmProfile(snapshot.firmProfile.copy(upiId = newUpiId.trim()))
                            },
                            onShowMessage = { msg -> viewModel.emitMessage(msg) }
                        )
                    }
                }

                is SubScreen.InvoicePdfPreview -> {
                    val invoice = snapshot.invoices.firstOrNull { it.id == activeSub.invoiceId }
                    if (invoice == null) {
                        LaunchedEffect(Unit) { subScreen = SubScreen.None }
                    } else {
                        InvoicePdfPreviewScreen(
                            firmProfile = snapshot.firmProfile,
                            invoice = invoice,
                            onBack = {
                                subScreen = if (activeSub.returnToDetail) {
                                    SubScreen.InvoiceDetail(invoice.id)
                                } else {
                                    SubScreen.None
                                }
                            },
                            onEmailPdf = { pdfOpts ->
                                emailSheetRequest = EmailSheetRequest(
                                    invoiceId = invoice.id,
                                    kind = if (invoice.initialEmailSentDate.isNotBlank() && invoice.isUnpaidOpen) {
                                        InvoiceEmailKind.PAYMENT_REMINDER
                                    } else {
                                        InvoiceEmailKind.INITIAL_INVOICE
                                    },
                                    pdfOptions = pdfOpts
                                )
                            },
                            onShowMessage = { msg -> viewModel.emitMessage(msg) }
                        )
                    }
                }

                SubScreen.None -> {
                    MainAdaptiveScaffold(
                        snapshot = snapshot,
                        currentTab = currentTab,
                        userAccountLabel = accountLabel,
                        securityConfig = activeSecurityConfig,
                        isBusy = isBusy,
                        notificationsEnabled = notificationsEnabled,
                        snackbarHostState = snackbarHostState,
                        onSelectTab = { currentTabName = it.name },
                        onRequestNotificationPermission = requestNotificationPermission,
                        onSwitchWorkspace = { option -> viewModel.switchWorkspace(option) },
                        onOpenTeamManagement = { subScreen = SubScreen.TeamManagement },
                        onOpenAiChat = { subScreen = SubScreen.GeminiChat },
                        onOpenRetainers = { subScreen = SubScreen.RecurringRetainers },
                        onSaveTotpSecurity = { enabled, secret ->
                            viewModel.saveTotpSecurity(enabled, secret) {
                                if (enabled) {
                                    otpVerifiedThisSession = true
                                }
                            }
                        },
                        onSendReminderMail = { inv ->
                            emailSheetRequest = EmailSheetRequest(
                                invoiceId = inv.id,
                                kind = InvoiceEmailKind.PAYMENT_REMINDER
                            )
                        },
                        onSendWhatsAppReminder = { inv ->
                            val targetClient = snapshot.clients.firstOrNull { it.id == inv.clientId }
                            val resolvedEmail = inv.resolvedClientEmail(snapshot.clients)
                            WhatsAppShareManager.shareInvoicePdfViaWhatsApp(
                                context = context,
                                firm = snapshot.firmProfile,
                                invoice = inv,
                                client = targetClient,
                                isReminder = true
                            ).onSuccess {
                                viewModel.markPaymentReminderSent(inv, resolvedEmail)
                            }.onFailure { err ->
                                viewModel.emitMessage(err.localizedMessage ?: "Unable to share WhatsApp reminder")
                            }
                        },
                        onNewInvoice = { preClientId ->
                            subScreen = SubScreen.InvoiceEditor(preselectedClientId = preClientId)
                        },
                        onOpenInvoice = { inv ->
                            subScreen = SubScreen.InvoiceDetail(inv.id)
                        },
                        onOpenPdf = { inv ->
                            subScreen = SubScreen.InvoicePdfPreview(
                                invoiceId = inv.id,
                                returnToDetail = false
                            )
                        },
                        onAddExpense = {
                            editingExpenseDialog = null
                            showExpenseDialog = true
                        },
                        onOpenUpiQr = {
                            upiQrDialogRequest = UpiQrDialogRequest()
                        },
                        onOpenInvoiceUpiQr = { inv ->
                            upiQrDialogRequest = UpiQrDialogRequest(invoice = inv)
                        },
                        onOpenClientUpiQr = { client, duePaise ->
                            upiQrDialogRequest = UpiQrDialogRequest(
                                initialAmountPaise = duePaise.takeIf { it > 0L },
                                clientName = client.name,
                                note = if (duePaise > 0L) "Balance Due - ${client.name}" else "Payment - ${client.name}"
                            )
                        },
                        onExportRevenueExcel = {
                            showExcelExportDialog = true
                        },
                        onEditExpense = { exp ->
                            editingExpenseDialog = exp
                            showExpenseDialog = true
                        },
                        onApproveOrRejectExpense = { exp, approve, notes ->
                            viewModel.reviewExpense(exp, approve, notes)
                        },
                        onReopenExpense = { exp ->
                            viewModel.reopenRejectedExpense(exp)
                        },
                        onDeleteExpense = { exp ->
                            viewModel.deleteExpense(exp)
                        },
                        onAddClient = {
                            editingClientDialog = null
                            showClientDialog = true
                        },
                        onEditClient = { client ->
                            editingClientDialog = client
                            showClientDialog = true
                        },
                        onDeleteClient = { client, hasInvoices ->
                            viewModel.deleteClient(client.id, hasInvoices)
                        },
                        onSaveFirmProfile = { profile ->
                            viewModel.saveFirmProfile(profile)
                        },
                        onShowMessage = { msg -> viewModel.emitMessage(msg) },
                        onSignOut = performSignOut
                    )
                }
            }

            // Branded Email Dispatch & Payment Reminder Sheet
            val pendingEmail = emailSheetRequest
            if (pendingEmail != null) {
                val targetInvoice = snapshot.invoices.firstOrNull { it.id == pendingEmail.invoiceId }
                if (targetInvoice != null) {
                    val targetClient = snapshot.clients.firstOrNull { it.id == targetInvoice.clientId }
                    InvoiceEmailSheet(
                        kind = pendingEmail.kind,
                        firmProfile = snapshot.firmProfile,
                        invoice = targetInvoice,
                        client = targetClient,
                        pdfOptions = pendingEmail.pdfOptions,
                        onDismiss = { emailSheetRequest = null },
                        onEmailDispatched = { dispatchedKind, recipientEmail ->
                            when (dispatchedKind) {
                                InvoiceEmailKind.INITIAL_INVOICE ->
                                    viewModel.markInitialEmailSent(targetInvoice, recipientEmail)
                                InvoiceEmailKind.PAYMENT_REMINDER ->
                                    viewModel.markPaymentReminderSent(targetInvoice, recipientEmail)
                            }
                        },
                        onError = { msg -> viewModel.emitMessage(msg) }
                    )
                }
            }

            if (showClientDialog) {
                ClientEditorDialog(
                    initialClient = editingClientDialog,
                    defaultStateName = snapshot.firmProfile.stateName.ifBlank { "Maharashtra" },
                    defaultStateCode = snapshot.firmProfile.stateCode.ifBlank { "27" },
                    onDismiss = {
                        showClientDialog = false
                        editingClientDialog = null
                    },
                    onSave = { client ->
                        viewModel.saveClient(client) { newId ->
                            showClientDialog = false
                            editingClientDialog = null
                            if (subScreen is SubScreen.InvoiceEditor) {
                                val ed = subScreen as SubScreen.InvoiceEditor
                                if (ed.invoiceId == null) {
                                    subScreen = SubScreen.InvoiceEditor(preselectedClientId = newId)
                                }
                            }
                        }
                    }
                )
            }

            if (showExpenseDialog) {
                ExpenseEditorDialog(
                    initialExpense = editingExpenseDialog,
                    clients = snapshot.clients,
                    isBusy = isBusy,
                    onDismiss = {
                        showExpenseDialog = false
                        editingExpenseDialog = null
                    },
                    onSave = { expense ->
                        viewModel.saveExpense(expense) {
                            showExpenseDialog = false
                            editingExpenseDialog = null
                        }
                    }
                )
            }

            val qrReq = upiQrDialogRequest
            if (qrReq != null) {
                UpiPaymentQrDialog(
                    firmProfile = snapshot.firmProfile,
                    invoice = qrReq.invoice,
                    initialAmountPaise = qrReq.initialAmountPaise,
                    initialClientName = qrReq.clientName,
                    initialNote = qrReq.note,
                    canEditFirmSettings = snapshot.currentRole.canEditFirmSettings,
                    isBusy = isBusy,
                    onSaveQuickUpiId = { newUpiId ->
                        viewModel.saveFirmProfile(snapshot.firmProfile.copy(upiId = newUpiId.trim()))
                    },
                    onDismiss = { upiQrDialogRequest = null },
                    onShowMessage = { msg -> viewModel.emitMessage(msg) }
                )
            }

            if (showExcelExportDialog) {
                RevenueExcelExportDialog(
                    snapshot = snapshot,
                    onDismiss = { showExcelExportDialog = false },
                    onShowMessage = { msg -> viewModel.emitMessage(msg) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAdaptiveScaffold(
    snapshot: BillingSnapshot,
    currentTab: MainTab,
    userAccountLabel: String,
    securityConfig: UserSecurityConfig,
    isBusy: Boolean,
    notificationsEnabled: Boolean,
    snackbarHostState: SnackbarHostState,
    onSelectTab: (MainTab) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSwitchWorkspace: (WorkspaceOption) -> Unit,
    onOpenTeamManagement: () -> Unit,
    onOpenAiChat: () -> Unit,
    onOpenRetainers: () -> Unit,
    onSaveTotpSecurity: (Boolean, String) -> Unit,
    onSendReminderMail: (Invoice) -> Unit,
    onSendWhatsAppReminder: (Invoice) -> Unit,
    onNewInvoice: (String?) -> Unit,
    onOpenInvoice: (Invoice) -> Unit,
    onOpenPdf: (Invoice) -> Unit,
    onAddExpense: () -> Unit,
    onOpenUpiQr: () -> Unit,
    onOpenInvoiceUpiQr: (Invoice) -> Unit,
    onOpenClientUpiQr: (Client, Long) -> Unit,
    onExportRevenueExcel: () -> Unit,
    onEditExpense: (Expense) -> Unit,
    onApproveOrRejectExpense: (Expense, Boolean, String) -> Unit,
    onReopenExpense: (Expense) -> Unit,
    onDeleteExpense: (Expense) -> Unit,
    onAddClient: () -> Unit,
    onEditClient: (Client) -> Unit,
    onDeleteClient: (Client, Boolean) -> Unit,
    onSaveFirmProfile: (FirmProfile) -> Unit,
    onShowMessage: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val role = snapshot.currentRole
    val pendingApprovalBadge = if (role.canApproveExpenses) snapshot.metrics.pendingExpenseCount else 0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight(),
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    MainTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onSelectTab(tab) },
                            icon = {
                                TabIconWithBadge(
                                    tab = tab,
                                    selected = selected,
                                    badgeCount = if (tab == MainTab.EXPENSES) pendingApprovalBadge else 0
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (currentTab != MainTab.OVERVIEW) {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        text = when (currentTab) {
                                            MainTab.INVOICES -> "Invoices & Bills"
                                            MainTab.EXPENSES -> "Expenses & Approvals"
                                            MainTab.CLIENTS -> "Client Register"
                                            MainTab.PRACTICE -> "Firm & Access"
                                            MainTab.OVERVIEW -> snapshot.firmProfile.firmName
                                        },
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = snapshot.firmProfile.firmName.ifBlank { "B Square and Associates" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LocalBSquareColors.current.gold
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = onOpenAiChat,
                                    modifier = Modifier.testTag("topbar_gemini_chat_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = "Open B Square Gemini AI Chat",
                                        tint = LocalBSquareColors.current.gold
                                    )
                                }
                                Box(modifier = Modifier.padding(end = 12.dp)) {
                                    RoleBadge(role = role)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    }
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onSelectTab(tab) },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            selected = selected,
                                            badgeCount = if (tab == MainTab.EXPENSES) pendingApprovalBadge else 0
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    when (currentTab) {
                        MainTab.OVERVIEW, MainTab.INVOICES -> {
                            if (role.canManageBilling) {
                                ExtendedFloatingActionButton(
                                    onClick = { onNewInvoice(null) },
                                    icon = { Icon(Icons.Filled.Add, contentDescription = "New Invoice") },
                                    text = { Text("New Invoice") },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_new_invoice")
                                )
                            }
                        }
                        MainTab.EXPENSES -> {
                            if (role.canSubmitExpenses) {
                                ExtendedFloatingActionButton(
                                    onClick = onAddExpense,
                                    icon = { Icon(Icons.Filled.Add, contentDescription = "Add Expense") },
                                    text = { Text("Add Expense") },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_add_expense")
                                )
                            }
                        }
                        MainTab.CLIENTS -> {
                            if (role.canManageBilling) {
                                ExtendedFloatingActionButton(
                                    onClick = onAddClient,
                                    icon = { Icon(Icons.Filled.PersonAdd, contentDescription = "Add Client") },
                                    text = { Text("Add Client") },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_add_client")
                                )
                            }
                        }
                        MainTab.PRACTICE -> Unit
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) {
                        when (currentTab) {
                            MainTab.OVERVIEW -> DashboardScreen(
                                snapshot = snapshot,
                                notificationsEnabled = notificationsEnabled,
                                onRequestNotificationPermission = onRequestNotificationPermission,
                                onSendReminderMail = onSendReminderMail,
                                onSendWhatsAppReminder = onSendWhatsAppReminder,
                                onNewInvoice = { onNewInvoice(null) },
                                onAddClient = onAddClient,
                                onAddExpense = onAddExpense,
                                onOpenUpiQr = onOpenUpiQr,
                                onOpenAiChat = onOpenAiChat,
                                onOpenRetainers = onOpenRetainers,
                                onExportRevenueExcel = onExportRevenueExcel,
                                onOpenExpenses = { onSelectTab(MainTab.EXPENSES) },
                                onOpenTeam = onOpenTeamManagement,
                                onSwitchWorkspace = onSwitchWorkspace,
                                onOpenFirmSettings = { onSelectTab(MainTab.PRACTICE) },
                                onViewAllInvoices = { onSelectTab(MainTab.INVOICES) },
                                onInvoiceClick = onOpenInvoice,
                                onOpenPdf = onOpenPdf
                            )
                            MainTab.INVOICES -> InvoicesScreen(
                                invoices = snapshot.invoices,
                                dueRetainerCount = snapshot.dueRetainers.size,
                                canManageBilling = role.canManageBilling,
                                onInvoiceClick = onOpenInvoice,
                                onOpenPdf = onOpenPdf,
                                onOpenUpiQr = onOpenInvoiceUpiQr,
                                onNewInvoice = { onNewInvoice(null) },
                                onOpenRetainers = onOpenRetainers,
                                onExportRevenueExcel = onExportRevenueExcel
                            )
                            MainTab.EXPENSES -> ExpensesScreen(
                                expenses = snapshot.expenses,
                                currentUserId = snapshot.currentUserId,
                                currentRole = role,
                                isBusy = isBusy,
                                onAddExpense = onAddExpense,
                                onEditExpense = onEditExpense,
                                onApproveOrReject = onApproveOrRejectExpense,
                                onReopenExpense = onReopenExpense,
                                onDeleteExpense = onDeleteExpense
                            )
                            MainTab.CLIENTS -> ClientsScreen(
                                firmProfile = snapshot.firmProfile,
                                clients = snapshot.clients,
                                invoices = snapshot.invoices,
                                payments = snapshot.payments,
                                canManageBilling = role.canManageBilling,
                                canDeleteClients = role.canRecordPayments,
                                onAddClient = onAddClient,
                                onEditClient = onEditClient,
                                onDeleteClient = onDeleteClient,
                                onCreateInvoiceForClient = { client -> onNewInvoice(client.id) },
                                onOpenClientUpiQr = onOpenClientUpiQr,
                                onInvoiceClick = onOpenInvoice,
                                onShowMessage = onShowMessage
                            )
                            MainTab.PRACTICE -> FirmSettingsScreen(
                                firmProfile = snapshot.firmProfile,
                                userAccountLabel = userAccountLabel,
                                currentRole = role,
                                activeWorkspaceOwnerId = snapshot.workspaceOwnerId,
                                availableWorkspaces = snapshot.availableWorkspaces,
                                teamMemberCount = snapshot.teamMembers.size,
                                securityConfig = securityConfig,
                                isBusy = isBusy,
                                notificationsEnabled = notificationsEnabled,
                                onRequestNotificationPermission = onRequestNotificationPermission,
                                onSwitchWorkspace = onSwitchWorkspace,
                                onOpenTeamManagement = onOpenTeamManagement,
                                onSaveTotpSecurity = onSaveTotpSecurity,
                                onSaveProfile = onSaveFirmProfile,
                                onShowMessage = onShowMessage,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: MainTab,
    selected: Boolean,
    badgeCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (badgeCount > 9) "9+" else badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}
