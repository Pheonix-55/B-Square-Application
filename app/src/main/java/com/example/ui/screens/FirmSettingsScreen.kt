package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppUpdateCheckState
import com.example.data.AppUpdateChecker
import com.example.data.FirmProfile
import com.example.data.IndianStates
import com.example.data.ReminderCadence
import com.example.data.TotpHelper
import com.example.data.UserRole
import com.example.data.UserSecurityConfig
import com.example.data.WorkspaceOption
import com.example.ui.components.UpiPaymentQrDialog
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import com.example.upi.UpiQrGenerator
import kotlinx.coroutines.launch

@Composable
fun FirmSettingsScreen(
    firmProfile: FirmProfile,
    userAccountLabel: String,
    currentRole: UserRole,
    activeWorkspaceOwnerId: String,
    availableWorkspaces: List<WorkspaceOption>,
    teamMemberCount: Int,
    securityConfig: UserSecurityConfig,
    isBusy: Boolean,
    notificationsEnabled: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSwitchWorkspace: (WorkspaceOption) -> Unit,
    onOpenTeamManagement: () -> Unit,
    onSaveTotpSecurity: (enabled: Boolean, secret: String) -> Unit,
    onSaveProfile: (FirmProfile) -> Unit,
    onShowMessage: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = LocalBSquareColors.current
    val canEditFirm = currentRole.canEditFirmSettings

    var firmName by remember { mutableStateOf(firmProfile.firmName) }
    var subtitle by remember { mutableStateOf(firmProfile.subtitle) }
    var partnerName by remember { mutableStateOf(firmProfile.partnerName) }
    var membershipNo by remember { mutableStateOf(firmProfile.membershipNo) }
    var frn by remember { mutableStateOf(firmProfile.frn) }
    var gstin by remember { mutableStateOf(firmProfile.gstin) }
    var pan by remember { mutableStateOf(firmProfile.pan) }
    var address by remember { mutableStateOf(firmProfile.address) }
    var stateName by remember { mutableStateOf(firmProfile.stateName) }
    var stateCode by remember { mutableStateOf(firmProfile.stateCode) }
    var phone by remember { mutableStateOf(firmProfile.phone) }
    var email by remember { mutableStateOf(firmProfile.email) }
    var bankName by remember { mutableStateOf(firmProfile.bankName) }
    var accountNo by remember { mutableStateOf(firmProfile.accountNo) }
    var ifscCode by remember { mutableStateOf(firmProfile.ifscCode) }
    var upiId by remember { mutableStateOf(firmProfile.upiId) }
    var invoicePrefix by remember { mutableStateOf(firmProfile.invoicePrefix) }
    var nextInvoiceNumber by remember { mutableStateOf(firmProfile.nextInvoiceNumber.toString()) }
    var defaultGstPercent by remember { mutableStateOf(firmProfile.defaultGstPercent.toString()) }
    var defaultPaymentTerms by remember { mutableStateOf(firmProfile.defaultPaymentTerms) }
    var gstEnabled by remember { mutableStateOf(firmProfile.gstEnabled) }
    var autoEmailOnIssue by remember { mutableStateOf(firmProfile.autoEmailOnIssue) }
    var defaultReminderEnabled by remember { mutableStateOf(firmProfile.defaultReminderEnabled) }
    var defaultReminderIntervalDays by remember { mutableStateOf(firmProfile.defaultReminderIntervalDays) }
    var stateMenuExpanded by remember { mutableStateOf(false) }

    // 2-Step Login OTP Setup / Disable Dialog State
    var showTotpSetupDialog by remember { mutableStateOf(false) }
    var showTotpDisableConfirm by remember { mutableStateOf(false) }
    var draftTotpSecret by remember { mutableStateOf("") }
    var draftVerifyCode by remember { mutableStateOf("") }
    var totpSetupError by remember { mutableStateOf<String?>(null) }
    var showUpiQrPreviewDialog by remember { mutableStateOf(false) }
    var showAppUpdateDialog by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var githubRepoUrl by remember { mutableStateOf(AppUpdateChecker.getSavedRepoUrl(context)) }
    var updateCheckState by remember { mutableStateOf<AppUpdateCheckState>(AppUpdateCheckState.Idle) }

    fun triggerGitHubUpdateCheck(openDialog: Boolean) {
        val cleaned = AppUpdateChecker.saveRepoUrl(context, githubRepoUrl)
        githubRepoUrl = cleaned
        if (openDialog) showAppUpdateDialog = true
        updateCheckState = AppUpdateCheckState.Checking
        coroutineScope.launch {
            updateCheckState = AppUpdateChecker.checkForUpdate(cleaned)
        }
    }

    LaunchedEffect(Unit) {
        if (githubRepoUrl.isNotBlank()) {
            updateCheckState = AppUpdateChecker.checkForUpdate(githubRepoUrl)
        }
    }

    LaunchedEffect(firmProfile) {
        firmName = firmProfile.firmName
        subtitle = firmProfile.subtitle
        partnerName = firmProfile.partnerName
        membershipNo = firmProfile.membershipNo
        frn = firmProfile.frn
        gstin = firmProfile.gstin
        pan = firmProfile.pan
        address = firmProfile.address
        stateName = firmProfile.stateName
        stateCode = firmProfile.stateCode
        phone = firmProfile.phone
        email = firmProfile.email
        bankName = firmProfile.bankName
        accountNo = firmProfile.accountNo
        ifscCode = firmProfile.ifscCode
        upiId = firmProfile.upiId
        invoicePrefix = firmProfile.invoicePrefix
        nextInvoiceNumber = firmProfile.nextInvoiceNumber.toString()
        defaultGstPercent = firmProfile.defaultGstPercent.toString()
        defaultPaymentTerms = firmProfile.defaultPaymentTerms
        gstEnabled = firmProfile.gstEnabled
        autoEmailOnIssue = firmProfile.autoEmailOnIssue
        defaultReminderEnabled = firmProfile.defaultReminderEnabled
        defaultReminderIntervalDays = firmProfile.defaultReminderIntervalDays
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Identity Header + Role Badge
        item(key = "firm_header") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_bsquare_mark),
                            contentDescription = "B Square Associates Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = firmName.ifBlank { "B Square and Associates" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = userAccountLabel.ifBlank { "Signed-in account" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        RoleBadge(role = currentRole)
                    }

                    if (availableWorkspaces.size > 1) {
                        Text(
                            text = "SWITCH WORKSPACE",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(availableWorkspaces, key = { it.ownerUid }) { option ->
                                FilterChip(
                                    selected = option.ownerUid == activeWorkspaceOwnerId,
                                    onClick = { onSwitchWorkspace(option) },
                                    label = { Text("${option.firmName} (${option.role.label})") }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Team & Role Access Control Navigation Card
        item(key = "section_team_access") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_team_button")
                    .clickable(onClick = onOpenTeamManagement),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.goldContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = null,
                                tint = semantic.heroBanner,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Team & Role Access Control",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (currentRole.canManageTeam) {
                                "$teamMemberCount assigned user${if (teamMemberCount == 1) "" else "s"} • Add Admin, Accountant, Manager, Staff, Viewer"
                            } else {
                                "$teamMemberCount team member${if (teamMemberCount == 1) "" else "s"} • View workspace roles"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open team access control",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2-Step Login OTP (Authenticator TOTP) Security Card
        item(key = "section_login_otp") {
            SettingsCard(title = "LOGIN OTP SECURITY (2-STEP AUTHENTICATOR)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = if (securityConfig.totpEnabled) semantic.paid else semantic.gold,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = if (securityConfig.totpEnabled) "2-Step Login OTP Active" else "Require 6-Digit OTP on Login",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (securityConfig.totpEnabled) {
                                    "Your account requires a 6-digit Authenticator OTP code at sign-in."
                                } else {
                                    "Add a 6-digit Authenticator OTP lock (Google Authenticator / Authy) for extra login protection."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (securityConfig.totpEnabled) {
                    OutlinedButton(
                        onClick = { showTotpDisableConfirm = true },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_disable_totp_button")
                    ) {
                        Text("Disable 2-Step Login OTP")
                    }
                } else {
                    Button(
                        onClick = {
                            draftTotpSecret = TotpHelper.generateSecret()
                            draftVerifyCode = ""
                            totpSetupError = null
                            showTotpSetupDialog = true
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_setup_totp_button")
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enable 2-Step Login OTP")
                    }
                }
            }
        }

        if (!canEditFirm) {
            item(key = "non_admin_notice") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "Letterhead, bank account, and invoice defaults are read-only for ${currentRole.label} role. Contact a Workspace Admin to update firm settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Firm Identity & Registration
        item(key = "section_practice") {
            SettingsCard(title = "FIRM IDENTITY & REGISTRATION") {
                OutlinedTextField(
                    value = firmName,
                    onValueChange = { firmName = it.take(120) },
                    enabled = canEditFirm,
                    label = { Text("Firm Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_firm_name_input")
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it.take(100) },
                    enabled = canEditFirm,
                    label = { Text("Service Tagline / Subtitle") },
                    placeholder = { Text("Tax & Management Services") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = partnerName,
                        onValueChange = { partnerName = it.take(100) },
                        enabled = canEditFirm,
                        label = { Text("Proprietor / Signatory") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = membershipNo,
                        onValueChange = { membershipNo = it.take(40) },
                        enabled = canEditFirm,
                        label = { Text("Practitioner ID") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                OutlinedTextField(
                    value = frn,
                    onValueChange = { frn = it.uppercase().take(40) },
                    enabled = canEditFirm,
                    label = { Text("Firm Reg. / Udyam No. (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Tax & Office Details
        item(key = "section_tax") {
            SettingsCard(title = "GST REGISTRATION & REGISTERED OFFICE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GST Registered Firm",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (gstEnabled) {
                                "Active — issues GST Tax Invoices (CGST+SGST / IGST) with your GSTIN"
                            } else {
                                "Not registered under GST — issues Non-GST Professional Fee Bills (0% GST). Turn on anytime after GST registration."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = gstEnabled,
                        enabled = canEditFirm,
                        onCheckedChange = { enabled ->
                            gstEnabled = enabled
                            if (enabled && (defaultGstPercent.toLongOrNull() ?: 0L) == 0L) {
                                defaultGstPercent = "18"
                            } else if (!enabled) {
                                defaultGstPercent = "0"
                            }
                        },
                        modifier = Modifier.testTag("settings_gst_registered_switch")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (gstEnabled) {
                        OutlinedTextField(
                            value = gstin,
                            onValueChange = { raw ->
                                val clean = raw.uppercase().take(15)
                                gstin = clean
                                if (clean.length >= 2) {
                                    IndianStates.list.firstOrNull { it.code == clean.take(2) }?.let { st ->
                                        stateCode = st.code
                                        stateName = st.name
                                    }
                                }
                                if (clean.length >= 12 && pan.isBlank()) {
                                    pan = clean.substring(2, 12)
                                }
                            },
                            enabled = canEditFirm,
                            label = { Text("Firm GSTIN") },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                    OutlinedTextField(
                        value = pan,
                        onValueChange = { pan = it.uppercase().take(10) },
                        enabled = canEditFirm,
                        label = { Text("Firm PAN") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { stateMenuExpanded = true },
                        enabled = canEditFirm,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Home State: $stateName ($stateCode)")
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
                    value = address,
                    onValueChange = { address = it.take(300) },
                    enabled = canEditFirm,
                    label = { Text("Office Address") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.take(30) },
                        enabled = canEditFirm,
                        label = { Text("Office Phone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(120) },
                        enabled = canEditFirm,
                        label = { Text("Billing / Support Email") },
                        placeholder = { Text(FirmProfile.SUPPORT_EMAIL) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Bank & UPI Details
        item(key = "section_bank") {
            SettingsCard(title = "BANK & UPI REMITTANCE (PRINTED ON PDF)") {
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it.take(100) },
                    enabled = canEditFirm,
                    label = { Text("Bank & Branch Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = accountNo,
                        onValueChange = { accountNo = it.take(40) },
                        enabled = canEditFirm,
                        label = { Text("Account Number") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = ifscCode,
                        onValueChange = { ifscCode = it.uppercase().take(20) },
                        enabled = canEditFirm,
                        label = { Text("IFSC Code") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                val upiTrimmed = upiId.trim()
                val isUpiValid = UpiQrGenerator.isValidUpiId(upiTrimmed)
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it.take(100) },
                    enabled = canEditFirm,
                    label = { Text("UPI ID (VPA) for Dynamic QR") },
                    placeholder = { Text("e.g. bsquare@hdfcbank") },
                    singleLine = true,
                    isError = upiTrimmed.isNotEmpty() && !isUpiValid,
                    supportingText = {
                        Text(
                            text = when {
                                upiTrimmed.isEmpty() -> "Used to auto-generate Dynamic UPI QR codes on every invoice & PDF"
                                isUpiValid -> "Valid UPI ID — Dynamic QR enabled for invoices, PDFs & quick collect"
                                else -> "Enter a valid UPI ID with '@' (e.g. name@okicici or 9876543210@ybl)"
                            },
                            color = if (isUpiValid) semantic.paid else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_upi_id_input")
                )
                OutlinedButton(
                    onClick = { showUpiQrPreviewDialog = true },
                    enabled = isUpiValid,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_open_upi_qr_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Preview / Collect via Dynamic UPI QR")
                }
            }
        }

        // Invoice Defaults
        item(key = "section_defaults") {
            SettingsCard(
                title = if (gstEnabled) "INVOICE SERIES & GST DEFAULTS" else "INVOICE SERIES & BILLING DEFAULTS"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = invoicePrefix,
                        onValueChange = { invoicePrefix = it.take(30) },
                        enabled = canEditFirm,
                        label = { Text("Invoice Prefix") },
                        singleLine = true,
                        modifier = Modifier.weight(1.1f)
                    )
                    OutlinedTextField(
                        value = nextInvoiceNumber,
                        onValueChange = { if (it.all { ch -> ch.isDigit() } && it.length <= 6) nextInvoiceNumber = it },
                        enabled = canEditFirm,
                        label = { Text("Next #") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.6f)
                    )
                    if (gstEnabled) {
                        OutlinedTextField(
                            value = defaultGstPercent,
                            onValueChange = { if (it.all { ch -> ch.isDigit() } && it.length <= 2) defaultGstPercent = it },
                            enabled = canEditFirm,
                            label = { Text("GST %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                }

                Text(
                    text = "Next bill preview: ${invoicePrefix.ifBlank { "BSA/" }}${(nextInvoiceNumber.toLongOrNull() ?: 1L).toString().padStart(3, '0')}",
                    style = FinancialTypography.codeLabel,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = defaultPaymentTerms,
                    onValueChange = { defaultPaymentTerms = it.take(200) },
                    enabled = canEditFirm,
                    label = { Text("Default Terms & TDS Note") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Email Dispatch & Payment Reminder Defaults
        item(key = "section_email_reminders") {
            SettingsCard(title = "EMAIL DISPATCH & PAYMENT REMINDERS") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Email invoice on issue",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Automatically open PDF email composer when an invoice is issued",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoEmailOnIssue,
                        enabled = canEditFirm,
                        onCheckedChange = { autoEmailOnIssue = it },
                        modifier = Modifier.testTag("settings_auto_email_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable reminders until paid",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Schedule follow-up reminder mails on new invoices until full payment is received",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = defaultReminderEnabled,
                        enabled = canEditFirm,
                        onCheckedChange = { defaultReminderEnabled = it },
                        modifier = Modifier.testTag("settings_default_reminder_switch")
                    )
                }

                if (defaultReminderEnabled) {
                    Text(
                        text = "Default reminder interval",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReminderCadence.options, key = { it.first }) { (days, label) ->
                            FilterChip(
                                selected = defaultReminderIntervalDays == days,
                                enabled = canEditFirm,
                                onClick = { defaultReminderIntervalDays = days },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Daily reminder notifications",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (notificationsEnabled) {
                                "Active — notifies you when unpaid invoices are due for reminder mail"
                            } else {
                                "Allow notifications so you never miss sending a due payment reminder"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!notificationsEnabled) {
                        OutlinedButton(
                            onClick = onRequestNotificationPermission,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("settings_enable_notif_button")
                        ) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Allow")
                        }
                    }
                }
            }
        }

        // Windows Laptop Connected Server Sync Card
        item(key = "section_windows_companion") {
            val appVersionLabel = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
            val setupSummary = buildString {
                appendLine("B Square — Windows Desktop App ($appVersionLabel)")
                appendLine("1. Extract windows-app\\BSquare-Windows-App.zip and run Install-BSquare-Windows.bat.")
                appendLine("2. Click Update App or open About & Updates in the Windows app to configure your GitHub repo or synced folder for automatic one-touch updates.")
                appendLine("3. Launches http://localhost:4800 in a standalone desktop window.")
                appendLine("4. Sign in with: $userAccountLabel")
                append("All invoices, clients, payments, expenses & retainers sync live both ways.")
            }
            SettingsCard(title = "WINDOWS LAPTOP CONNECTED SERVER") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.heroBanner,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Computer,
                                contentDescription = "Windows laptop companion",
                                tint = semantic.goldContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Real-Time Two-Way Desktop Sync",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Synced Release $appVersionLabel • $userAccountLabel",
                            style = FinancialTypography.codeLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Every release updates Android & Windows together. Use the Update App button or About & Updates tab on Windows for automatic one-touch upgrades.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            tint = semantic.paid,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Cloud Sync Active • Same Google account & version channel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("B Square Windows Setup", setupSummary))
                        onShowMessage("Windows laptop setup instructions copied!")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_copy_windows_setup_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Windows Laptop Setup Info")
                }
            }
        }

        // Support & Help Desk Card
        item(key = "section_support") {
            val supportEmail = FirmProfile.SUPPORT_EMAIL
            SettingsCard(title = "SUPPORT & HELP DESK") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.goldContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.SupportAgent,
                                contentDescription = "Support desk",
                                tint = semantic.heroBanner,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Official Support Mail",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = supportEmail,
                            style = FinancialTypography.codeLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "For billing queries, GST invoices, or account access assistance",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:$supportEmail")
                                putExtra(Intent.EXTRA_SUBJECT, "Support Request — B Square Billing")
                            }
                            try {
                                context.startActivity(Intent.createChooser(mailIntent, "Email Support"))
                            } catch (_: Exception) {
                                onShowMessage("No email app found — copy $supportEmail")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_email_support_button")
                    ) {
                        Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Email Support")
                    }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Support Email", supportEmail))
                            onShowMessage("Support email copied: $supportEmail")
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_copy_support_email_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Email")
                    }
                }
            }
        }

        // About & App Updates Card
        item(key = "section_about_app") {
            val installedVersionLabel = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
            SettingsCard(title = "ABOUT & APP UPDATES") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_bsquare_mark),
                        contentDescription = "B Square Associates emblem",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = firmName.ifBlank { "B Square and Associates" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subtitle.ifBlank { "Tax & Management Services" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = semantic.goldContainer
                        ) {
                            Text(
                                text = "Release $installedVersionLabel",
                                style = FinancialTypography.codeLabel,
                                color = semantic.heroBanner,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                AboutInfoRow(
                    label = "Practice Suite",
                    value = "Invoicing, Payments, TDS 194J, Ledgers, Expenses & Retainers"
                )
                AboutInfoRow(
                    label = "Authorized Signatory",
                    value = partnerName.ifBlank { "Balamuruga B" }
                )
                AboutInfoRow(
                    label = "Signed-in Role",
                    value = currentRole.label
                )
                AboutInfoRow(
                    label = "Desktop Sync",
                    value = "Synced with Windows Desktop ($installedVersionLabel)"
                )
                AboutInfoRow(
                    label = "Official Support",
                    value = FirmProfile.SUPPORT_EMAIL
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                OutlinedTextField(
                    value = githubRepoUrl,
                    onValueChange = { githubRepoUrl = it },
                    label = { Text("GitHub Release Repo URL (for Update Alerts)") },
                    placeholder = { Text("https://github.com/your-user/your-repo") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_github_repo_input")
                )

                when (val state = updateCheckState) {
                    is AppUpdateCheckState.UpdateAvailable -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = semantic.goldContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "New Release Available: v${state.latestVersionName} (Build ${state.latestVersionCode})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.heroBanner
                                )
                                if (state.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = state.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.heroBanner
                                    )
                                }
                            }
                        }
                    }

                    is AppUpdateCheckState.UpToDate -> {
                        Text(
                            text = "Up to date with GitHub (v${state.latestVersionName} • Build ${state.latestVersionCode}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.paid,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    is AppUpdateCheckState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    else -> Unit
                }

                Button(
                    onClick = { triggerGitHubUpdateCheck(openDialog = true) },
                    enabled = updateCheckState !is AppUpdateCheckState.Checking,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_check_updates_button")
                ) {
                    if (updateCheckState is AppUpdateCheckState.Checking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Checking GitHub...")
                    } else {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Check for App Updates")
                    }
                }
            }
        }

        // Save (Admin only) & Sign Out Buttons
        item(key = "section_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (canEditFirm) {
                    Button(
                        onClick = {
                            onSaveProfile(
                                firmProfile.copy(
                                    firmName = firmName.trim().ifEmpty { "B Square and Associates" },
                                    subtitle = subtitle.trim().ifEmpty { "Tax & Management Services" },
                                    partnerName = partnerName.trim(),
                                    membershipNo = membershipNo.trim(),
                                    frn = frn.trim().uppercase(),
                                    gstin = if (gstEnabled) gstin.trim().uppercase() else "",
                                    pan = pan.trim().uppercase(),
                                    address = address.trim(),
                                    stateName = stateName,
                                    stateCode = stateCode,
                                    phone = phone.trim(),
                                    email = email.trim(),
                                    bankName = bankName.trim(),
                                    accountNo = accountNo.trim(),
                                    ifscCode = ifscCode.trim().uppercase(),
                                    upiId = upiId.trim(),
                                    invoicePrefix = invoicePrefix.trim().ifEmpty { "BSA/26-27/" },
                                    nextInvoiceNumber = (nextInvoiceNumber.toLongOrNull() ?: 1L).coerceIn(1L, 999999L),
                                    defaultGstPercent = if (gstEnabled) (defaultGstPercent.toLongOrNull() ?: 18L).coerceIn(0L, 28L) else 0L,
                                    defaultPaymentTerms = defaultPaymentTerms.trim(),
                                    gstEnabled = gstEnabled,
                                    autoEmailOnIssue = autoEmailOnIssue,
                                    defaultReminderEnabled = defaultReminderEnabled,
                                    defaultReminderIntervalDays = defaultReminderIntervalDays.coerceIn(1L, 30L)
                                )
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("settings_save_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Practice Settings")
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_sign_out_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }

        item(key = "bottom_space") {
            Spacer(modifier = Modifier.height(72.dp))
        }
    }

    // 2-Step Authenticator Setup Dialog
    if (showTotpSetupDialog) {
        val formattedSecret = remember(draftTotpSecret) { TotpHelper.formatSecretForDisplay(draftTotpSecret) }
        AlertDialog(
            onDismissRequest = { showTotpSetupDialog = false },
            title = { Text("Set Up 2-Step Login OTP", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "1. Add this setup key to Google Authenticator, Microsoft Authenticator, or Authy:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = formattedSecret,
                            style = FinancialTypography.codeLabel,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("B Square OTP Key", draftTotpSecret))
                                onShowMessage("Authenticator key copied to clipboard")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Key", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                val uri = TotpHelper.buildOtpAuthUri(userAccountLabel, draftTotpSecret)
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                                } catch (_: Exception) {
                                    onShowMessage("No authenticator app found — copy the key above and add it manually")
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open App", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = "2. Enter the 6-digit OTP code shown in your authenticator app to confirm:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (totpSetupError != null) {
                        Text(
                            text = totpSetupError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = draftVerifyCode,
                        onValueChange = { raw ->
                            totpSetupError = null
                            draftVerifyCode = raw.filter { it.isDigit() }.take(6)
                        },
                        label = { Text("6-Digit Verification OTP") },
                        placeholder = { Text("000000") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("totp_setup_verify_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (TotpHelper.verifyCode(draftTotpSecret, draftVerifyCode)) {
                            onSaveTotpSecurity(true, draftTotpSecret)
                            showTotpSetupDialog = false
                        } else {
                            totpSetupError = "Code does not match. Check your authenticator app and try again."
                        }
                    },
                    enabled = draftVerifyCode.length == 6 && !isBusy,
                    modifier = Modifier.testTag("totp_setup_confirm_button")
                ) {
                    Text("Verify & Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTotpSetupDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showTotpDisableConfirm) {
        AlertDialog(
            onDismissRequest = { showTotpDisableConfirm = false },
            title = { Text("Disable 2-Step Login OTP?") },
            text = {
                Text("Future logins will no longer ask for a 6-digit Authenticator OTP code.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTotpDisableConfirm = false
                        onSaveTotpSecurity(false, "")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Disable OTP")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTotpDisableConfirm = false }) {
                    Text("Keep Active")
                }
            }
        )
    }

    if (showUpiQrPreviewDialog) {
        UpiPaymentQrDialog(
            firmProfile = firmProfile.copy(
                firmName = firmName.trim().ifEmpty { "B Square and Associates" },
                subtitle = subtitle.trim().ifEmpty { "Tax & Management Services" }
            ),
            overrideUpiId = upiId.trim(),
            canEditFirmSettings = canEditFirm,
            isBusy = isBusy,
            onSaveQuickUpiId = { newUpi ->
                upiId = newUpi
                onSaveProfile(firmProfile.copy(upiId = newUpi))
            },
            onDismiss = { showUpiQrPreviewDialog = false },
            onShowMessage = onShowMessage
        )
    }

    if (showAppUpdateDialog) {
        val versionSummary = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
        val checkState = updateCheckState
        AlertDialog(
            onDismissRequest = { showAppUpdateDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = "App update details",
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("App Updates & Release Info", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Installed Version: $versionSummary",
                                style = FinancialTypography.codeLabel,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Synchronized with B Square Windows Desktop Console.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    when (checkState) {
                        is AppUpdateCheckState.Checking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Checking GitHub for the latest release...",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        is AppUpdateCheckState.UpdateAvailable -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = semantic.goldContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "New Version Available: v${checkState.latestVersionName} (Build ${checkState.latestVersionCode})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.heroBanner
                                    )
                                    if (checkState.releaseNotes.isNotBlank()) {
                                        Text(
                                            text = checkState.releaseNotes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.heroBanner
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Update your Android app from your app store listing or install the latest exported APK from AI Studio / GitHub. All cloud billing data stays synced.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        is AppUpdateCheckState.UpToDate -> {
                            Text(
                                text = "You are running the latest release (v${checkState.latestVersionName} • Build ${checkState.latestVersionCode}).",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.paid
                            )
                            if (checkState.releaseNotes.isNotBlank()) {
                                Text(
                                    text = "Release notes: ${checkState.releaseNotes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is AppUpdateCheckState.Error -> {
                            Text(
                                text = checkState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        AppUpdateCheckState.Idle -> {
                            Text(
                                text = "Paste your public GitHub repository URL in About & App Updates and tap Check for App Updates to receive live release alerts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                when (checkState) {
                    is AppUpdateCheckState.UpdateAvailable -> {
                        Button(
                            onClick = {
                                showAppUpdateDialog = false
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(checkState.repoWebUrl)))
                                } catch (_: Exception) {
                                    onShowMessage("Open ${checkState.repoWebUrl} in your browser to view the new release.")
                                }
                            },
                            modifier = Modifier.testTag("app_update_dialog_github_button")
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open GitHub")
                        }
                    }

                    is AppUpdateCheckState.Error -> {
                        Button(
                            onClick = { triggerGitHubUpdateCheck(openDialog = true) },
                            modifier = Modifier.testTag("app_update_dialog_retry_button")
                        ) {
                            Text("Retry Check")
                        }
                    }

                    else -> {
                        Button(
                            onClick = {
                                showAppUpdateDialog = false
                                val storeUri = Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}")
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, storeUri))
                                } catch (_: Exception) {
                                    onShowMessage("You are running $versionSummary.")
                                }
                            },
                            modifier = Modifier.testTag("app_update_dialog_store_button")
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Store")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAppUpdateDialog = false },
                    modifier = Modifier.testTag("app_update_dialog_close_button")
                ) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = LocalBSquareColors.current.gold,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}
