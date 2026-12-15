package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.Invoice
import com.example.data.InvoiceStatus
import com.example.ui.theme.FinancialTypography
import com.example.ui.theme.LocalBSquareColors

@Composable
fun InvoiceStatusChip(
    invoice: Invoice,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    val overdue = invoice.isOverdue()
    val status = invoice.parsedStatus

    val (label, fg, bg, icon) = when {
        overdue -> Quad("Overdue", semantic.overdue, semantic.overdueContainer, Icons.Filled.ErrorOutline)
        status == InvoiceStatus.PAID -> Quad("Paid", semantic.paid, semantic.paidContainer, Icons.Filled.CheckCircle)
        status == InvoiceStatus.PARTIALLY_PAID -> Quad("Partial", semantic.partial, semantic.partialContainer, Icons.Outlined.Payments)
        status == InvoiceStatus.ISSUED -> Quad("Issued", semantic.issued, semantic.issuedContainer, Icons.Filled.Schedule)
        status == InvoiceStatus.CANCELLED -> Quad("Cancelled", semantic.overdue, semantic.overdueContainer, Icons.Outlined.Block)
        else -> Quad("Draft", semantic.draft, semantic.draftContainer, Icons.Outlined.Description)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = LocalBSquareColors.current.gold,
            fontWeight = FontWeight.Bold
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun FirmHeroBanner(
    firmName: String,
    subtitle: String,
    financialYear: String,
    outstandingPaise: Long,
    collectedPaise: Long,
    billedPaise: Long,
    overdueCount: Int,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    val progress = if (billedPaise > 0L) {
        ((billedPaise - outstandingPaise).toFloat() / billedPaise.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(semantic.heroBanner)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_firm_banner_1796895035384),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .scale(1.14f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                semantic.heroBanner.copy(alpha = 0.92f),
                                semantic.heroBanner.copy(alpha = 0.72f),
                                semantic.heroBanner.copy(alpha = 0.55f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.6f))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_bsquare_mark),
                                contentDescription = "B Square Associates Logo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(44.dp)
                                    .padding(2.dp)
                            )
                        }
                        Column {
                            Text(
                                text = firmName.ifBlank { "B Square and Associates" },
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MaterialTheme.typography.headlineMedium.fontFamily
                                ),
                                color = semantic.heroOnBanner,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle.ifBlank { "Tax & Management Services" }.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.gold
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = financialYear,
                            style = FinancialTypography.codeLabel,
                            color = semantic.heroOnBanner,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "OUTSTANDING RECEIVABLES",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.heroOnBanner.copy(alpha = 0.72f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = CurrencyFormatter.formatInr(outstandingPaise),
                        style = FinancialTypography.figureHero,
                        color = semantic.heroOnBanner
                    )
                    if (overdueCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = semantic.overdue.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, semantic.overdue.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = "$overdueCount Overdue",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Realization Progress Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(semantic.gold)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Billed: ${CurrencyFormatter.formatCompactInr(billedPaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.heroOnBanner.copy(alpha = 0.8f)
                    )
                    Text(
                        text = "Collected: ${CurrencyFormatter.formatCompactInr(collectedPaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.gold
                    )
                }
            }
        }
    }
}

@Composable
fun KpiMetricCard(
    label: String,
    value: String,
    sublabel: String,
    icon: ImageVector,
    accentColor: Color,
    accentContainer: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accentContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = value,
                style = FinancialTypography.figureLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = sublabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InvoiceRowCard(
    invoice: Invoice,
    onClick: () -> Unit,
    onPdfClick: (() -> Unit)? = null,
    onUpiQrClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("invoice_card_${invoice.id}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = semantic.gold,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = invoice.invoiceNumber,
                        style = FinancialTypography.codeLabel,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                InvoiceStatusChip(invoice = invoice)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = invoice.clientName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            val firstWork = invoice.items.firstOrNull()?.description.orEmpty()
            val extraCount = (invoice.items.size - 1).coerceAtLeast(0)
            val workSummary = if (extraCount > 0) "$firstWork +$extraCount more" else firstWork
            if (workSummary.isNotBlank()) {
                Text(
                    text = workSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Issued ${DateUtils.formatDisplay(invoice.issueDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (invoice.balanceDuePaise > 0L && invoice.parsedStatus != InvoiceStatus.CANCELLED) {
                        Text(
                            text = "Due ${DateUtils.formatDisplay(invoice.dueDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (invoice.isOverdue()) semantic.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (invoice.isOverdue()) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = CurrencyFormatter.formatInr(invoice.grandTotalPaise),
                        style = FinancialTypography.figureMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val discPaise = invoice.effectiveDiscountPaise()
                    if (discPaise > 0L) {
                        Text(
                            text = "Disc: -${CurrencyFormatter.formatInr(discPaise, false)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                    when {
                        invoice.parsedStatus == InvoiceStatus.PARTIALLY_PAID -> {
                            Text(
                                text = "Bal: ${CurrencyFormatter.formatInr(invoice.balanceDuePaise)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.partial
                            )
                        }
                        invoice.tdsDeductedPaise > 0L -> {
                            Text(
                                text = "Incl. TDS ${CurrencyFormatter.formatCompactInr(invoice.tdsDeductedPaise)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.paid
                            )
                        }
                    }
                    val showQrChip = onUpiQrClick != null &&
                        invoice.balanceDuePaise > 0L &&
                        invoice.parsedStatus != InvoiceStatus.CANCELLED
                    if (onPdfClick != null || showQrChip) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showQrChip) {
                                Surface(
                                    modifier = Modifier
                                        .testTag("invoice_row_qr_${invoice.id}")
                                        .clickable(onClick = onUpiQrClick!!),
                                    shape = RoundedCornerShape(8.dp),
                                    color = semantic.paidContainer.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, semantic.paid.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.QrCode2,
                                            contentDescription = "Dynamic UPI QR for ${invoice.invoiceNumber}",
                                            tint = semantic.paid,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "UPI QR",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = semantic.paid,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            if (onPdfClick != null) {
                                Surface(
                                    modifier = Modifier
                                        .testTag("invoice_row_pdf_${invoice.id}")
                                        .clickable(onClick = onPdfClick),
                                    shape = RoundedCornerShape(8.dp),
                                    color = semantic.goldContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PictureAsPdf,
                                            contentDescription = "Preview PDF for ${invoice.invoiceNumber}",
                                            tint = semantic.gold,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "PDF",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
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
}

@Composable
fun EmptyLedgerState(
    icon: ImageVector,
    title: String,
    message: String,
    ctaLabel: String? = null,
    onCtaClick: (() -> Unit)? = null,
    ctaTestTag: String = "empty_state_cta",
    modifier: Modifier = Modifier
) {
    val semantic = LocalBSquareColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(semantic.goldContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = semantic.gold,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (ctaLabel != null && onCtaClick != null) {
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onCtaClick,
                    modifier = Modifier.testTag(ctaTestTag),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(ctaLabel)
                }
            }
        }
    }
}
