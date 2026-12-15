package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.ApkSigningFingerprints
import com.example.data.FirmProfile
import com.example.data.attemptAutoSignIn
import com.example.data.checkPendingBrowserSignIn
import com.example.data.onGoogleBrowserSignInClicked
import com.example.data.onGoogleSignInClicked
import com.example.data.readInstalledApkFingerprints
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import kotlinx.coroutines.Job

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val semantic = LocalBSquareColors.current

    var isGoogleLoading by remember { mutableStateOf(false) }
    var isBrowserLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }
    var showFingerprintInfo by remember { mutableStateOf(false) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }
    val apkFingerprints = remember(context) { readInstalledApkFingerprints(context) }

    val anyLoading = isGoogleLoading || isBrowserLoading

    // Complete pending browser OAuth or run non-blocking silent auto sign-in
    LaunchedEffect(Unit) {
        checkPendingBrowserSignIn(
            onAuthSuccess = onAuthSuccess,
            onAuthError = { msg -> errorMessage = msg },
            onNoPending = {
                autoSignInJob = attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = onAuthSuccess,
                    onUnauthenticated = {},
                    scope = scope
                )
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Executive Brand Letterhead Card featuring official B Square Associates logo
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, semantic.gold.copy(alpha = 0.45f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .background(semantic.heroBanner)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(semantic.gold)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_bsquare_logo_full),
                            contentDescription = "B Square Associates Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(76.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = semantic.goldContainer
                        ) {
                            Text(
                                text = stringResource(R.string.firm_default_subtitle).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.heroBanner,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "Secure Practice Sign-In",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Sign in with your Google email account to access B Square billing, revenue Excel exports, Dynamic UPI QR, and team access control.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (errorMessage != null) {
                val errText = errorMessage.orEmpty()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .testTag("auth_error_banner"),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = errText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (apkFingerprints != null) {
                    SigningFingerprintHelperCard(
                        fingerprints = apkFingerprints,
                        copiedNotice = copiedNotice,
                        onCopy = { label, value ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                            copiedNotice = "$label copied"
                        }
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Primary Google Sign-In Button (Jetpack Credential Manager)
            Button(
                onClick = {
                    autoSignInJob?.cancel()
                    autoSignInJob = null
                    errorMessage = null
                    isGoogleLoading = true
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isGoogleLoading = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isGoogleLoading = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = { hint ->
                            isGoogleLoading = false
                            if (!hint.isNullOrBlank()) {
                                errorMessage = hint
                            }
                        }
                    )
                },
                enabled = !anyLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_sign_in_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isGoogleLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Signing in with Google...",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.sign_in_with_google),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Secondary Browser Google Sign-In (works on custom APKs or devices without Play Services Credential Manager)
            OutlinedButton(
                onClick = {
                    autoSignInJob?.cancel()
                    autoSignInJob = null
                    errorMessage = null
                    isBrowserLoading = true
                    onGoogleBrowserSignInClicked(
                        context = context,
                        onAuthSuccess = {
                            isBrowserLoading = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isBrowserLoading = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = {
                            isBrowserLoading = false
                            errorMessage = "Browser sign-in was cancelled. Tap again to choose your Google account."
                        }
                    )
                },
                enabled = !anyLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("google_browser_sign_in_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isBrowserLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Opening Google Sign-In...",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign in with Google in Browser",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Compact Practice Highlights
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FeatureHighlightRow(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        title = "Professional Billing, PDF & Dynamic UPI QR",
                        description = "Branded B Square invoices with instant UPI QR & recurring due reminders"
                    )
                    FeatureHighlightRow(
                        icon = Icons.Filled.AccountBalance,
                        title = "Expense Tracking & Admin Approval",
                        description = "Log office or client expenses with strict Admin approval sign-off"
                    )
                    FeatureHighlightRow(
                        icon = Icons.Filled.AdminPanelSettings,
                        title = "Role-Based Multi-User Access",
                        description = "Assign Admin, Accountant, Manager, Staff, or Viewer permissions"
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Official Support Mail Contact
            OutlinedButton(
                onClick = {
                    val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:${FirmProfile.SUPPORT_EMAIL}")
                        putExtra(Intent.EXTRA_SUBJECT, "Support Request — B Square Billing")
                    }
                    try {
                        context.startActivity(Intent.createChooser(mailIntent, "Email Support"))
                    } catch (_: Exception) {
                        errorMessage = "Support email: ${FirmProfile.SUPPORT_EMAIL}"
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("auth_support_email_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Email,
                    contentDescription = "Support email",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Support: ${FirmProfile.SUPPORT_EMAIL}",
                    style = MaterialTheme.typography.labelMedium
                )
            }

            if (apkFingerprints != null && errorMessage == null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { showFingerprintInfo = !showFingerprintInfo },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("auth_toggle_signing_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = "App signing fingerprints",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showFingerprintInfo) "Hide APK Signing Fingerprints" else "APK Signing Fingerprints (SHA-1 / SHA-256)",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (showFingerprintInfo) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SigningFingerprintHelperCard(
                        fingerprints = apkFingerprints,
                        copiedNotice = copiedNotice,
                        onCopy = { label, value ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                            copiedNotice = "$label copied"
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val semantic = LocalBSquareColors.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(semantic.goldContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = semantic.gold,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SigningFingerprintHelperCard(
    fingerprints: ApkSigningFingerprints,
    copiedNotice: String?,
    onCopy: (label: String, value: String) -> Unit
) {
    val semantic = LocalBSquareColors.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_signing_fingerprint_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val buildLabel = if (fingerprints.isDebugBuild) "DEBUG BUILD" else "RELEASE BUILD"
            Text(
                text = "INSTALLED APK SIGNING FINGERPRINTS ($buildLabel)",
                style = MaterialTheme.typography.labelSmall,
                color = semantic.gold,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Add both fingerprints in Firebase Console → Project direct-pixel-167607 → Project Settings → Android app (${fingerprints.packageName}) → Add fingerprint, then retry sign-in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FingerprintCopyRow(
                label = "SHA-1",
                value = fingerprints.sha1,
                testTag = "auth_copy_sha1_button",
                onCopy = { onCopy("SHA-1", fingerprints.sha1) }
            )
            FingerprintCopyRow(
                label = "SHA-256",
                value = fingerprints.sha256,
                testTag = "auth_copy_sha256_button",
                onCopy = { onCopy("SHA-256", fingerprints.sha256) }
            )
            if (!copiedNotice.isNullOrBlank()) {
                Text(
                    text = copiedNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.paid,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun FingerprintCopyRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = value,
                    style = FinancialTypography.codeLabel,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            OutlinedButton(
                onClick = onCopy,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
