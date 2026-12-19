package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Immutable
data class AetherExtendedColors(
    val cyanGlow: Color = CyanPrimary,
    val electricBlue: Color = ElectricBlueSecondary,
    val ecoMint: Color = EcoMint,
    val glassSurface: Color = SurfaceNavy,
    val glassBorder: Color = OutlineCyanVariant,
    val subtleGridLine: Color = OutlineCyanVariant
)

val LocalAetherColors = staticCompositionLocalOf { AetherExtendedColors() }

private val AlphaPureBlackColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = OnCyanPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = ElectricBlueSecondary,
    onSecondary = OnElectricBlue,
    secondaryContainer = BlueContainer,
    onSecondaryContainer = OnBlueContainer,
    tertiary = IceTealTertiary,
    onTertiary = OnIceTeal,
    tertiaryContainer = TealContainer,
    onTertiaryContainer = OnTealContainer,
    background = DeepVoid,
    onBackground = TextPrimary,
    surface = DeepVoid,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceNavyHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = DeepVoid,
    surfaceContainerLow = DeepNavy,
    surfaceContainer = SurfaceNavy,
    surfaceContainerHigh = SurfaceNavyHigh,
    surfaceContainerHighest = SurfaceNavyHighest,
    outline = OutlineCyan,
    outlineVariant = OutlineCyanVariant,
    error = CoralError,
    onError = DeepVoid,
    errorContainer = CoralErrorContainer,
    onErrorContainer = OnCoralErrorContainer
)

@Composable
fun AetherTheme(
    useWallpaperDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = if (useWallpaperDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context)
    } else {
        AlphaPureBlackColorScheme
    }

    val extendedColors = AetherExtendedColors(
        cyanGlow = colorScheme.primary,
        electricBlue = colorScheme.secondary,
        ecoMint = EcoMint,
        glassSurface = colorScheme.surfaceContainer,
        glassBorder = colorScheme.outlineVariant,
        subtleGridLine = colorScheme.outlineVariant
    )

    CompositionLocalProvider(LocalAetherColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AetherShapes,
            content = content
        )
    }
}
