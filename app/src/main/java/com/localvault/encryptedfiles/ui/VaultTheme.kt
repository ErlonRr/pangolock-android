package com.localvault.encryptedfiles.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VaultColors {
    val Background = Color(0xFF090D14)
    val Surface = Color(0xFF111827)
    val SurfaceElevated = Color(0xFF182234)
    val Border = Color(0xFF243147)
    val Primary = Color(0xFF2DD4BF)
    val PrimaryAccent = Color(0xFF38BDF8)
    val PrimaryDark = Color(0xFF0F3A3D)
    val OnPrimary = Color(0xFF042628)
    val TextPrimary = Color(0xFFF3F7FC)
    val TextSecondary = Color(0xFF94A3B8)
    val Danger = Color(0xFFFB7185)

    val VideoBadge = Color(0xFF60A5FA)
    val AudioBadge = Color(0xFFC084FC)
    val ImageBadge = Color(0xFF34D399)
    val FileBadge = Color(0xFFFBBF24)
    val FolderAccent = Color(0xFF2DD4BF)

    val HeroGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF111C2D), Color(0xFF0E2C36))
    )
    val AccentGradient = Brush.linearGradient(
        colors = listOf(Primary, PrimaryAccent)
    )
}

private val VaultDarkScheme = darkColorScheme(
    primary = VaultColors.Primary,
    onPrimary = VaultColors.OnPrimary,
    primaryContainer = VaultColors.PrimaryDark,
    onPrimaryContainer = VaultColors.Primary,
    secondary = VaultColors.PrimaryAccent,
    background = VaultColors.Background,
    onBackground = VaultColors.TextPrimary,
    surface = VaultColors.Surface,
    onSurface = VaultColors.TextPrimary,
    surfaceVariant = VaultColors.SurfaceElevated,
    onSurfaceVariant = VaultColors.TextSecondary,
    outline = VaultColors.Border,
    error = VaultColors.Danger,
    onError = Color.Black
)

private val VaultTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun EncryptedFilesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VaultDarkScheme,
        typography = VaultTypography,
        content = content
    )
}
