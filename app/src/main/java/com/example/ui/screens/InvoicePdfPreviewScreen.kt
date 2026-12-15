package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FirmProfile
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.data.TaxMode
import com.example.pdf.InvoicePdfGenerator
import com.example.pdf.PdfExportOptions
import com.example.upi.UpiQrGenerator
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoicePdfPreviewScreen(
    firmProfile: FirmProfile,
    invoice: Invoice,
    onBack: () -> Unit,
    onEmailPdf: (PdfExportOptions) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalBSquareColors.current

    var options by remember { mutableStateOf(PdfExportOptions()) }
    var renderedPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var isRendering by remember { mutableStateOf(true) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var zoomed by remember { mutableStateOf(false) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    InvoicePdfGenerator.writeInvoicePdfToUri(context, uri, firmProfile, invoice, options)
                }
                result.onSuccess {
                    onShowMessage("Saved ${InvoicePdfGenerator.suggestedFileName(invoice)}")
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "Failed to save PDF")
                }
            }
        }
    }

    LaunchedEffect(firmProfile, invoice, options) {
        isRendering = true
        renderError = null
        val previousBitmaps = renderedPages
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = InvoicePdfGenerator.generateInvoicePdf(context, firmProfile, invoice, options)
                InvoicePdfGenerator.renderPdfPagesToBitmaps(file, targetWidthPx = 1190)
            }
        }
        result.onSuccess { newBitmaps ->
            renderedPages = newBitmaps
            previousBitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }.onFailure { err ->
            renderError = err.localizedMessage ?: "Failed to render PDF preview"
        }
        isRendering = false
    }

    DisposableEffect(Unit) {
        onDispose {
            renderedPages.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "PDF Invoice Preview",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${invoice.invoiceNumber} • ${firmProfile.firmName.ifBlank { "B Square and Associates" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_preview_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { zoomed = !zoomed },
                        modifier = Modifier.testTag("pdf_preview_zoom_button")
                    ) {
                        Icon(
                            imageVector = if (zoomed) Icons.Filled.ZoomOut else Icons.Filled.ZoomIn,
                            contentDescription = if (zoomed) "Fit page width" else "Zoom in"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            savePdfLauncher.launch(InvoicePdfGenerator.suggestedFileName(invoice))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pdf_save_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            InvoicePdfGenerator.printInvoicePdf(context, firmProfile, invoice, options)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Print failed")
                                }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pdf_print_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Print", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            InvoicePdfGenerator.shareInvoicePdf(context, firmProfile, invoice, options)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Share failed")
                                }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pdf_share_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", maxLines = 1)
                    }

                    Button(
                        onClick = { onEmailPdf(options) },
                        modifier = Modifier
                            .weight(1.15f)
                            .height(48.dp)
                            .testTag("pdf_email_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Email", maxLines = 1)
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
        ) {
            // PDF Section Inclusion Toggles
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "opt_bank") {
                    FilterChip(
                        selected = options.includeBankDetails,
                        onClick = { options = options.copy(includeBankDetails = !options.includeBankDetails) },
                        label = { Text("Bank Details") },
                        modifier = Modifier.testTag("pdf_opt_bank")
                    )
                }
                if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                    item(key = "opt_upi_qr") {
                        val hasValidUpi = UpiQrGenerator.isValidUpiId(firmProfile.upiId)
                        FilterChip(
                            selected = options.includeUpiQr && hasValidUpi,
                            onClick = {
                                if (!hasValidUpi) {
                                    onShowMessage("Add your UPI ID under Firm Settings → Bank & UPI Remittance to print Dynamic UPI QR")
                                } else {
                                    options = options.copy(includeUpiQr = !options.includeUpiQr)
                                }
                            },
                            label = { Text(if (hasValidUpi) "Dynamic UPI QR" else "UPI QR (Add ID)") },
                            modifier = Modifier.testTag("pdf_opt_upi_qr")
                        )
                    }
                }
                if (invoice.parsedTaxMode != TaxMode.NON_GST) {
                    item(key = "opt_sac") {
                        FilterChip(
                            selected = options.includeSacTaxSummary,
                            onClick = { options = options.copy(includeSacTaxSummary = !options.includeSacTaxSummary) },
                            label = { Text("SAC Tax Table") },
                            modifier = Modifier.testTag("pdf_opt_sac")
                        )
                    }
                }
                item(key = "opt_sig") {
                    FilterChip(
                        selected = options.includeSignatoryBlock,
                        onClick = { options = options.copy(includeSignatoryBlock = !options.includeSignatoryBlock) },
                        label = { Text("Signatory") },
                        modifier = Modifier.testTag("pdf_opt_signatory")
                    )
                }
            }

            when {
                isRendering -> {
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
                                text = "Generating A4 letterhead PDF...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                renderError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = renderError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item(key = "page_hint") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "A4 PRINT-READY • ${renderedPages.size} PAGE${if (renderedPages.size == 1) "" else "S"}",
                                    style = FinancialTypography.codeLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (zoomed) "Tap page to fit" else "Tap page to zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.gold
                                )
                            }
                        }

                        itemsIndexed(renderedPages, key = { idx, _ -> "pdf_page_$idx" }) { idx, bitmap ->
                            val horizontalScroll = rememberScrollState()
                            Box(
                                modifier = if (zoomed) {
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(horizontalScroll)
                                } else {
                                    Modifier.fillMaxWidth()
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                Card(
                                    modifier = Modifier
                                        .then(if (zoomed) Modifier.width(620.dp) else Modifier.fillMaxWidth())
                                        .aspectRatio(595f / 842f)
                                        .testTag("pdf_rendered_page_${idx + 1}")
                                        .clickable { zoomed = !zoomed },
                                    shape = RoundedCornerShape(8.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Invoice PDF page ${idx + 1} of ${renderedPages.size}",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
