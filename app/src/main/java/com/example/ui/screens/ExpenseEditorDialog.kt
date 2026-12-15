package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.ReceiptScannerService
import com.example.ai.ScannedReceiptResult
import com.example.data.Client
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.Expense
import com.example.data.ExpenseCategory
import com.example.data.PaymentMode
import com.example.ui.theme.LocalBSquareColors
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

@Composable
fun ExpenseEditorDialog(
    initialExpense: Expense?,
    clients: List<Client>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Expense) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalBSquareColors.current
    val isEditing = initialExpense != null

    var title by remember { mutableStateOf(initialExpense?.title.orEmpty()) }
    var category by remember { mutableStateOf(initialExpense?.parsedCategory ?: ExpenseCategory.OFFICE_OVERHEAD) }
    var vendorName by remember { mutableStateOf(initialExpense?.vendorName.orEmpty()) }
    var selectedClientId by remember { mutableStateOf(initialExpense?.clientId.orEmpty()) }
    var selectedClientName by remember { mutableStateOf(initialExpense?.clientName.orEmpty()) }
    var amountText by remember {
        mutableStateOf(
            initialExpense?.amountPaise?.takeIf { it > 0L }?.let { CurrencyFormatter.paiseToEditableRupees(it) }.orEmpty()
        )
    }
    var gstText by remember {
        mutableStateOf(
            initialExpense?.gstPaise?.takeIf { it > 0L }?.let { CurrencyFormatter.paiseToEditableRupees(it) }.orEmpty()
        )
    }
    var expenseDate by remember { mutableStateOf(initialExpense?.expenseDate?.ifBlank { DateUtils.todayIso() } ?: DateUtils.todayIso()) }
    var paymentMode by remember { mutableStateOf(initialExpense?.parsedPaymentMode ?: PaymentMode.UPI) }
    var referenceNo by remember { mutableStateOf(initialExpense?.referenceNo.orEmpty()) }
    var notes by remember { mutableStateOf(initialExpense?.notes.orEmpty()) }
    var clientMenuExpanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    // AI Receipt Scanner State
    var receiptPreview by remember { mutableStateOf<Bitmap?>(null) }
    var isScanningReceipt by remember { mutableStateOf(false) }
    var scanStatusMessage by remember { mutableStateOf<String?>(null) }
    var scanErrorMessage by remember { mutableStateOf<String?>(null) }

    fun applyScannedReceipt(scanned: ScannedReceiptResult) {
        if (scanned.title.isNotBlank()) title = scanned.title
        if (scanned.vendorName.isNotBlank()) vendorName = scanned.vendorName
        if (scanned.amountRupees > 0.0) {
            val paise = (scanned.amountRupees * 100.0).roundToLong()
            amountText = CurrencyFormatter.paiseToEditableRupees(paise)
        }
        if (scanned.gstRupees > 0.0) {
            val gstPaise = (scanned.gstRupees * 100.0).roundToLong()
            gstText = CurrencyFormatter.paiseToEditableRupees(gstPaise)
        }
        if (DateUtils.isValidIsoDate(scanned.expenseDate)) {
            expenseDate = scanned.expenseDate
        }
        category = scanned.category
        paymentMode = scanned.paymentMode
        if (scanned.referenceNo.isNotBlank()) referenceNo = scanned.referenceNo
        if (scanned.notes.isNotBlank()) notes = scanned.notes
        validationError = null
    }

    fun runScanOnBitmap(bitmap: Bitmap) {
        receiptPreview = bitmap
        isScanningReceipt = true
        scanErrorMessage = null
        scanStatusMessage = null
        scope.launch {
            val result = ReceiptScannerService.scanReceipt(bitmap)
            isScanningReceipt = false
            result.onSuccess { scanned ->
                applyScannedReceipt(scanned)
                scanStatusMessage = "Receipt auto-filled by Gemini AI — review and submit."
            }.onFailure { err ->
                scanErrorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Could not scan this receipt. Please try a clearer photo or fill manually."
            }
        }
    }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isScanningReceipt = true
            scanErrorMessage = null
            scanStatusMessage = null
            scope.launch {
                val bitmap = ReceiptScannerService.decodeBitmapFromUri(context, uri)
                if (bitmap != null) {
                    runScanOnBitmap(bitmap)
                } else {
                    isScanningReceipt = false
                    scanErrorMessage = "Unable to open the selected image."
                }
            }
        }
    }

    // Zero-permission system camera snapshot
    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            runScanOnBitmap(bitmap)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Edit Expense" else "Record Expense",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 490.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Gemini AI Receipt Auto-Fill Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = semantic.goldContainer.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = semantic.gold,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Scan Receipt with AI",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.heroBanner,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Auto-fill vendor, amount, GST, date & ref from photo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.heroBanner.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isScanningReceipt && !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("expense_scan_gallery_button")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gallery", style = MaterialTheme.typography.labelMedium)
                            }
                            Button(
                                onClick = { cameraPreviewLauncher.launch(null) },
                                enabled = !isScanningReceipt && !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("expense_scan_camera_button")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Camera", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (receiptPreview != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    bitmap = receiptPreview!!.asImageBitmap(),
                                    contentDescription = "Selected receipt preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    if (isScanningReceipt) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = "Extracting bill details with Gemini...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantic.heroBanner
                                            )
                                        }
                                    } else if (scanStatusMessage != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = semantic.paid,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = scanStatusMessage.orEmpty(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.paid,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    } else if (scanErrorMessage != null) {
                                        Text(
                                            text = scanErrorMessage.orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        } else if (isScanningReceipt) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Reading receipt image...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.heroBanner
                                )
                            }
                        } else if (scanErrorMessage != null) {
                            Text(
                                text = scanErrorMessage.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = "New and edited expenses stay Pending until an Admin approves them.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (validationError != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        validationError = null
                        title = it.take(160)
                    },
                    label = { Text("Expense Description *") },
                    placeholder = { Text("e.g. MCA Challan Fee / Office Electricity") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_title_input")
                )

                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ExpenseCategory.entries, key = { it.name }) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            validationError = null
                            if (raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1) {
                                amountText = raw.take(12)
                            }
                        },
                        label = { Text("Total Amount (₹) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expense_amount_input")
                    )
                    OutlinedTextField(
                        value = gstText,
                        onValueChange = { raw ->
                            validationError = null
                            if (raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1) {
                                gstText = raw.take(10)
                            }
                        },
                        label = { Text("Input GST (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(0.85f)
                            .testTag("expense_gst_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vendorName,
                        onValueChange = { vendorName = it.take(120) },
                        label = { Text("Vendor / Payee") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("expense_vendor_input")
                    )
                    OutlinedTextField(
                        value = expenseDate,
                        onValueChange = { expenseDate = it.take(10) },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }

                // Optional client linkage for billable reimbursements / statutory fees
                if (clients.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { clientMenuExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (selectedClientName.isBlank()) {
                                    "Client: Firm Overhead (Optional)"
                                } else {
                                    "Client: $selectedClientName"
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = clientMenuExpanded,
                            onDismissRequest = { clientMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Firm Overhead (No Client)") },
                                onClick = {
                                    selectedClientId = ""
                                    selectedClientName = ""
                                    clientMenuExpanded = false
                                }
                            )
                            clients.forEach { client ->
                                DropdownMenuItem(
                                    text = { Text(client.name) },
                                    onClick = {
                                        selectedClientId = client.id
                                        selectedClientName = client.name
                                        clientMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Payment Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PaymentMode.entries, key = { it.name }) { mode ->
                        FilterChip(
                            selected = paymentMode == mode,
                            onClick = { paymentMode = mode },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = referenceNo,
                    onValueChange = { referenceNo = it.take(80) },
                    label = { Text("Bill / Voucher / UTR Ref.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(400) },
                    label = { Text("Remarks / Justification") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    val amountPaise = CurrencyFormatter.parseRupeesToPaise(amountText)
                    val gstPaise = CurrencyFormatter.parseRupeesToPaise(gstText)
                    val isoRegex = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
                    when {
                        cleanTitle.isEmpty() -> validationError = "Please enter an expense description."
                        amountPaise <= 0L -> validationError = "Enter an expense amount greater than zero."
                        gstPaise > amountPaise -> validationError = "Input GST cannot exceed total amount."
                        !isoRegex.matches(expenseDate.trim()) -> validationError = "Use YYYY-MM-DD format for date."
                        else -> {
                            onSave(
                                (initialExpense ?: Expense()).copy(
                                    title = cleanTitle,
                                    category = category.name,
                                    vendorName = vendorName.trim(),
                                    clientId = selectedClientId,
                                    clientName = selectedClientName,
                                    amountPaise = amountPaise,
                                    gstPaise = gstPaise,
                                    expenseDate = expenseDate.trim(),
                                    paymentMode = paymentMode.name,
                                    referenceNo = referenceNo.trim(),
                                    notes = notes.trim()
                                )
                            )
                        }
                    }
                },
                enabled = !isBusy && !isScanningReceipt,
                modifier = Modifier.testTag("expense_save_button")
            ) {
                Text(if (isEditing) "Update Expense" else "Submit Expense")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Cancel")
            }
        }
    )
}
