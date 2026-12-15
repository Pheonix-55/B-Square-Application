package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import com.example.upi.UpiQrGenerator
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Compact inline Dynamic UPI QR payment card displayed inside open/unpaid Invoice Details.
 */
@Composable
fun InvoiceUpiQrCard(
    firmProfile: FirmProfile,
    invoice: Invoice,
    canEditFirmSettings: Boolean,
    onExpandFullQr: () -> Unit,
    onSetupUpiId: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = LocalBSquareColors.current
    val hasValidUpi = UpiQrGenerator.isValidUpiId(firmProfile.upiId)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("invoice_upi_qr_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = null,
                        tint = semantic.gold,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "DYNAMIC UPI PAYMENT QR",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.gold,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (hasValidUpi) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = semantic.paidContainer
                    ) {
                        Text(
                            text = "LIVE AMOUNT",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.paid,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (!hasValidUpi) {
                Text(
                    text = "Add your firm's UPI ID to generate an instant dynamic payment QR code locked to ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)} on this screen and on printed PDF invoices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onSetupUpiId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("invoice_setup_upi_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (canEditFirmSettings) "Add Your UPI ID Now" else "View UPI Setup")
                }
            } else {
                val upiUri = remember(firmProfile.upiId, firmProfile.firmName, invoice.balanceDuePaise, invoice.invoiceNumber, invoice.clientName) {
                    UpiQrGenerator.buildInvoiceUpiUri(firmProfile, invoice)
                }
                val qrBitmap = remember(upiUri) {
                    UpiQrGenerator.generateQrBitmap(upiUri, sizePx = 360)
                }
                DisposableEffect(qrBitmap) {
                    onDispose {
                        if (qrBitmap != null && !qrBitmap.isRecycled) {
                            qrBitmap.recycle()
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onExpandFullQr)
                            .testTag("invoice_upi_qr_thumbnail"),
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(1.5.dp, semantic.gold.copy(alpha = 0.75f))
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Dynamic UPI QR code for ${invoice.invoiceNumber}",
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Payable via UPI",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = CurrencyFormatter.formatInr(invoice.balanceDuePaise),
                            style = FinancialTypography.figureLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = firmProfile.upiId.trim(),
                            style = FinancialTypography.codeLabel,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "GPay • PhonePe • Paytm • BHIM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExpandFullQr,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("invoice_upi_qr_expand_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Filled.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Show Full QR", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            UpiQrGenerator.shareUpiQrCard(
                                context = context,
                                firm = firmProfile,
                                amountPaise = invoice.balanceDuePaise,
                                referenceLabel = invoice.invoiceNumber,
                                clientName = invoice.clientName,
                                note = "Invoice ${invoice.invoiceNumber} - ${invoice.clientName}"
                            ).onFailure { err ->
                                onShowMessage(err.localizedMessage ?: "Failed to share UPI QR")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("invoice_upi_qr_share_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share QR", maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Full-screen executive Dynamic UPI Payment QR Dialog supporting both:
 * 1) Invoice-linked Dynamic QR (locked to invoice balance, or optional custom partial amount)
 * 2) Ad-hoc Quick Collect Dynamic QR (type any custom amount + note, or leave blank for open QR)
 * Includes inline UPI ID setup if the firm hasn't saved a UPI ID yet.
 */
@Composable
fun UpiPaymentQrDialog(
    firmProfile: FirmProfile,
    invoice: Invoice? = null,
    overrideUpiId: String? = null,
    initialAmountPaise: Long? = null,
    initialClientName: String = "",
    initialNote: String = "",
    canEditFirmSettings: Boolean,
    isBusy: Boolean = false,
    onSaveQuickUpiId: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalBSquareColors.current

    val effectiveUpiId = (overrideUpiId?.trim().takeUnless { it.isNullOrBlank() } ?: firmProfile.upiId.trim())
    val effectiveFirm = remember(firmProfile, effectiveUpiId) {
        firmProfile.copy(upiId = effectiveUpiId)
    }
    val hasValidUpi = UpiQrGenerator.isValidUpiId(effectiveUpiId)

    val seedAmountPaise = when {
        invoice != null && invoice.balanceDuePaise > 0L -> invoice.balanceDuePaise
        initialAmountPaise != null && initialAmountPaise > 0L -> initialAmountPaise
        else -> null
    }

    var quickUpiDraft by remember(effectiveUpiId) { mutableStateOf(effectiveUpiId) }
    var customAmountText by remember(invoice?.id, seedAmountPaise) {
        mutableStateOf(
            if (seedAmountPaise != null && seedAmountPaise > 0L) {
                String.format(Locale.US, "%.2f", seedAmountPaise / 100.0)
            } else {
                ""
            }
        )
    }
    var customNote by remember(invoice?.id, initialNote, initialClientName) {
        mutableStateOf(
            when {
                invoice != null -> "Invoice ${invoice.invoiceNumber} - ${invoice.clientName}"
                initialNote.isNotBlank() -> initialNote
                initialClientName.isNotBlank() -> "Balance Due - $initialClientName"
                else -> ""
            }
        )
    }
    var editingInvoiceAmount by remember { mutableStateOf(false) }

    val parsedAmountPaise: Long? = remember(customAmountText) {
        val clean = customAmountText.trim()
        if (clean.isEmpty()) {
            null
        } else {
            val rupees = clean.toDoubleOrNull()
            if (rupees != null && rupees > 0.0) (rupees * 100.0).roundToLong() else null
        }
    }

    val referenceLabel = invoice?.invoiceNumber.orEmpty()
    val clientName = invoice?.clientName?.takeIf { it.isNotBlank() } ?: initialClientName.trim()

    val upiUri = remember(effectiveUpiId, effectiveFirm.firmName, parsedAmountPaise, referenceLabel, customNote) {
        if (!hasValidUpi) {
            ""
        } else {
            UpiQrGenerator.buildUpiPaymentUri(
                upiId = effectiveUpiId,
                payeeName = effectiveFirm.firmName.ifBlank { "B Square and Associates" },
                amountPaise = parsedAmountPaise,
                transactionRef = referenceLabel,
                transactionNote = customNote.ifBlank {
                    if (referenceLabel.isNotBlank()) "Payment for $referenceLabel" else "Professional Fee Payment"
                }
            )
        }
    }

    val qrBitmap: Bitmap? = remember(upiUri) {
        if (upiUri.isBlank()) null else UpiQrGenerator.generateQrBitmap(upiUri, sizePx = 560)
    }
    DisposableEffect(qrBitmap) {
        onDispose {
            if (qrBitmap != null && !qrBitmap.isRecycled) {
                qrBitmap.recycle()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 440.dp)
                .testTag("upi_qr_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Executive Navy Letterhead Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(semantic.heroBanner)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.8f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_bsquare_mark),
                            contentDescription = "B Square Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (invoice != null) "Invoice Dynamic UPI QR" else "Collect via Dynamic UPI QR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = semantic.heroOnBanner
                        )
                        Text(
                            text = effectiveFirm.firmName.ifBlank { "B Square and Associates" },
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("upi_qr_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close UPI QR",
                            tint = semantic.heroOnBanner
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(semantic.gold)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!hasValidUpi) {
                        Icon(
                            imageVector = Icons.Filled.QrCode2,
                            contentDescription = null,
                            tint = semantic.gold,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Configure Your UPI ID",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (canEditFirmSettings && onSaveQuickUpiId != null) {
                                "Enter your business or bank UPI ID (VPA) below to activate Dynamic Payment QR codes across invoices, PDFs, and quick collections."
                            } else {
                                "Ask a Workspace Admin to add the firm's UPI ID under Firm Settings → Bank & UPI Remittance."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        if (canEditFirmSettings && onSaveQuickUpiId != null) {
                            val draftValid = UpiQrGenerator.isValidUpiId(quickUpiDraft)
                            OutlinedTextField(
                                value = quickUpiDraft,
                                onValueChange = { quickUpiDraft = it.trim().take(100) },
                                label = { Text("Your UPI ID (VPA) *") },
                                placeholder = { Text("e.g. bsquare@okicici") },
                                singleLine = true,
                                isError = quickUpiDraft.isNotBlank() && !draftValid,
                                supportingText = {
                                    Text(
                                        text = when {
                                            quickUpiDraft.isBlank() -> "Format: name@bankhandle (e.g. firm@hdfcbank, 9876543210@ybl)"
                                            draftValid -> "Valid UPI ID format — ready to generate Dynamic QR"
                                            else -> "Enter a valid UPI ID containing '@' (e.g. name@okaxis)"
                                        },
                                        color = if (draftValid) semantic.paid else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("upi_qr_quick_setup_input")
                            )
                            Button(
                                onClick = { onSaveQuickUpiId(quickUpiDraft.trim()) },
                                enabled = draftValid && !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("upi_qr_quick_save_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save UPI ID & Generate QR")
                            }
                        }
                    } else {
                        // Amount Header Pill
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = semantic.goldContainer.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (parsedAmountPaise != null) {
                                        "DYNAMIC AMOUNT LOCKED"
                                    } else {
                                        "OPEN AMOUNT UPI QR"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.gold,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (parsedAmountPaise != null) {
                                        CurrencyFormatter.formatInr(parsedAmountPaise)
                                    } else {
                                        "Payer Enters Amount"
                                    },
                                    style = FinancialTypography.figureLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (invoice != null) {
                                    Text(
                                        text = "${invoice.invoiceNumber} • ${invoice.clientName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (clientName.isNotBlank()) {
                                    Text(
                                        text = clientName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Dynamic Amount & Note Controls
                        if (invoice == null || editingInvoiceAmount) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customAmountText,
                                    onValueChange = { raw ->
                                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                                        if (cleaned.count { it == '.' } <= 1 && cleaned.length <= 12) {
                                            customAmountText = cleaned
                                        }
                                    },
                                    label = { Text("Amount (₹)") },
                                    placeholder = { Text("Any amount") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("upi_qr_amount_input")
                                )
                                OutlinedTextField(
                                    value = customNote,
                                    onValueChange = { customNote = it.take(60) },
                                    label = { Text("Client / Note") },
                                    placeholder = { Text("Retainer / Audit Fee") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .testTag("upi_qr_note_input")
                                )
                            }
                        } else {
                            TextButton(
                                onClick = { editingInvoiceAmount = true },
                                modifier = Modifier.testTag("upi_qr_customize_amount_button")
                            ) {
                                Text("Customize partial amount or note")
                            }
                        }

                        // High-Contrast Scannable QR Frame
                        Surface(
                            modifier = Modifier
                                .size(228.dp)
                                .testTag("upi_qr_code_image"),
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            shadowElevation = 4.dp
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Scannable UPI Payment QR code for $effectiveUpiId",
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp)
                                )
                            }
                        }

                        // UPI ID Chip
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "UPI ID: $effectiveUpiId",
                                    style = FinancialTypography.codeLabel,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Text(
                            text = "Scan with Google Pay • PhonePe • Paytm • BHIM • Any UPI App",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Primary Share QR Card CTA
                        Button(
                            onClick = {
                                UpiQrGenerator.shareUpiQrCard(
                                    context = context,
                                    firm = effectiveFirm,
                                    amountPaise = parsedAmountPaise,
                                    referenceLabel = referenceLabel,
                                    clientName = clientName,
                                    note = customNote
                                ).onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Unable to share UPI QR card")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("upi_qr_share_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share Payment QR Card")
                        }

                        // Secondary Actions: Copy UPI ID & Open UPI App
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("UPI ID", effectiveUpiId))
                                    onShowMessage("UPI ID copied: $effectiveUpiId")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("upi_qr_copy_id_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy UPI ID", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    UpiQrGenerator.openInUpiApp(context, upiUri)
                                        .onFailure {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("UPI Payment Link", upiUri))
                                            onShowMessage("No UPI app found on this device — UPI payment link copied")
                                        }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("upi_qr_open_app_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pay / Test App", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
