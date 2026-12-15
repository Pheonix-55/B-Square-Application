package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.mail.InvoiceEmailDraft
import com.example.mail.InvoiceEmailKind
import com.example.mail.InvoiceEmailManager
import com.example.pdf.InvoicePdfGenerator
import com.example.pdf.PdfExportOptions
import com.example.ui.theme.LocalBSquareColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceEmailSheet(
    kind: InvoiceEmailKind,
    firmProfile: FirmProfile,
    invoice: Invoice,
    client: Client?,
    pdfOptions: PdfExportOptions = PdfExportOptions(),
    onDismiss: () -> Unit,
    onEmailDispatched: (InvoiceEmailKind, String) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val semantic = LocalBSquareColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialDraft = remember(kind, firmProfile, invoice, client) {
        InvoiceEmailManager.buildDraft(kind, firmProfile, invoice, client)
    }

    var toEmail by remember(initialDraft) { mutableStateOf(initialDraft.toEmail) }
    var ccEmail by remember(initialDraft) { mutableStateOf(initialDraft.ccEmail) }
    var subject by remember(initialDraft) { mutableStateOf(initialDraft.subject) }
    var body by remember(initialDraft) { mutableStateOf(initialDraft.body) }
    var attachPdf by remember(initialDraft) { mutableStateOf(initialDraft.attachPdf) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val isReminder = kind == InvoiceEmailKind.PAYMENT_REMINDER

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isReminder) semantic.partialContainer else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = if (isReminder) Icons.Filled.NotificationsActive else Icons.Filled.Email,
                        contentDescription = null,
                        tint = if (isReminder) semantic.partial else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isReminder) {
                            "Send Payment Reminder (#${invoice.reminderCount + 1})"
                        } else {
                            "Email Invoice to Client"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${invoice.invoiceNumber} • ${invoice.clientName} • ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (errorMsg != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            OutlinedTextField(
                value = toEmail,
                onValueChange = {
                    toEmail = it.take(120)
                    errorMsg = null
                },
                label = { Text("Client Email (To) *") },
                placeholder = { Text("accounts@clientcompany.com") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("email_sheet_to_input")
            )

            OutlinedTextField(
                value = ccEmail,
                onValueChange = { ccEmail = it.take(120) },
                label = { Text("CC (Firm Copy — Optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it.take(200) },
                label = { Text("Subject") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = body,
                onValueChange = { body = it.take(2500) },
                label = { Text("Message Body") },
                minLines = 6,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = null,
                            tint = semantic.gold,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Attach Branded A4 PDF",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = InvoicePdfGenerator.suggestedFileName(invoice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = attachPdf,
                        onCheckedChange = { attachPdf = it }
                    )
                }
            }

            Button(
                onClick = {
                    val cleanTo = toEmail.trim()
                    if (cleanTo.isEmpty() || !cleanTo.contains("@")) {
                        errorMsg = "Please enter a valid client email address."
                        return@Button
                    }
                    val draft = InvoiceEmailDraft(
                        kind = kind,
                        toEmail = cleanTo,
                        ccEmail = ccEmail.trim(),
                        subject = subject.trim().ifEmpty { initialDraft.subject },
                        body = body.trim().ifEmpty { initialDraft.body },
                        attachPdf = attachPdf
                    )
                    InvoiceEmailManager.launchEmailComposer(
                        context = context,
                        firm = firmProfile,
                        invoice = invoice,
                        draft = draft,
                        pdfOptions = pdfOptions
                    ).onSuccess {
                        onEmailDispatched(kind, cleanTo)
                        onDismiss()
                    }.onFailure { err ->
                        onError(err.localizedMessage ?: "No email app found on this device")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("email_sheet_send_button"),
                shape = RoundedCornerShape(12.dp),
                colors = if (isReminder) {
                    ButtonDefaults.buttonColors(containerColor = semantic.partial)
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isReminder) "Send Reminder via Email App" else "Send Invoice via Email App")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
