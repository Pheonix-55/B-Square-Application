package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class BSquareSemanticColors(
    val gold: Color,
    val goldContainer: Color,
    val paid: Color,
    val paidContainer: Color,
    val partial: Color,
    val partialContainer: Color,
    val issued: Color,
    val issuedContainer: Color,
    val overdue: Color,
    val overdueContainer: Color,
    val draft: Color,
    val draftContainer: Color,
    val heroBanner: Color,
    val heroOnBanner: Color,
    val ledgerHairline: Color
)

private val LightSemanticColors = BSquareSemanticColors(
    gold = AntiqueGold,
    goldContainer = AntiqueGoldSoft,
    paid = PaidEmerald,
    paidContainer = PaidEmeraldContainer,
    partial = PartialAmber,
    partialContainer = PartialAmberContainer,
    issued = IssuedIndigo,
    issuedContainer = IssuedIndigoContainer,
    overdue = OverdueCrimson,
    overdueContainer = OverdueCrimsonContainer,
    draft = DraftSlate,
    draftContainer = DraftSlateContainer,
    heroBanner = HeritageNavy,
    heroOnBanner = PaperWhite,
    ledgerHairline = LedgerBorder
)

private val DarkSemanticColors = BSquareSemanticColors(
    gold = AntiqueGoldBright,
    goldContainer = Color(0xFF3A2D11),
    paid = PaidEmeraldDark,
    paidContainer = PaidEmeraldContainerDark,
    partial = PartialAmberDark,
    partialContainer = PartialAmberContainerDark,
    issued = IssuedIndigoDark,
    issuedContainer = IssuedIndigoContainerDark,
    overdue = OverdueCrimsonDark,
    overdueContainer = OverdueCrimsonContainerDark,
    draft = DraftSlateDark,
    draftContainer = DraftSlateContainerDark,
    heroBanner = HeritageNavyDark,
    heroOnBanner = DarkTextPrimary,
    ledgerHairline = DarkBorder
)

val LocalBSquareColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = HeritageNavy,
    onPrimary = PaperWhite,
    primaryContainer = Color(0xFFD6E3F0),
    onPrimaryContainer = HeritageNavyDark,
    secondary = AntiqueGold,
    onSecondary = PaperWhite,
    secondaryContainer = AntiqueGoldSoft,
    onSecondaryContainer = AntiqueGoldMuted,
    tertiary = PaidEmerald,
    onTertiary = PaperWhite,
    tertiaryContainer = PaidEmeraldContainer,
    onTertiaryContainer = Color(0xFF0B3D26),
    background = WarmAlabaster,
    onBackground = InkPrimary,
    surface = PaperWhite,
    onSurface = InkPrimary,
    surfaceVariant = WarmStone,
    onSurfaceVariant = InkSecondary,
    outline = LedgerBorder,
    outlineVariant = Color(0xFFE9E4D9),
    error = OverdueCrimson,
    onError = PaperWhite,
    errorContainer = OverdueCrimsonContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColorScheme = darkColorScheme(
    primary = AntiqueGoldBright,
    onPrimary = HeritageNavyDark,
    primaryContainer = HeritageNavyLight,
    onPrimaryContainer = DarkTextPrimary,
    secondary = Color(0xFF8CB4DC),
    onSecondary = HeritageNavyDark,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = PaidEmeraldDark,
    onTertiary = HeritageNavyDark,
    tertiaryContainer = PaidEmeraldContainerDark,
    onTertiaryContainer = PaidEmeraldDark,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF1F354C),
    error = OverdueCrimsonDark,
    onError = HeritageNavyDark,
    errorContainer = OverdueCrimsonContainerDark,
    onErrorContainer = OverdueCrimsonDark
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun BSquareTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalBSquareColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
