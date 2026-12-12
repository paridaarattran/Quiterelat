package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val QuietRelayDarkColorScheme = darkColorScheme(
    primary = EmeraldSignal,
    onPrimary = OnEmeraldSignal,
    primaryContainer = EmeraldBrightContainer,
    onPrimaryContainer = EmeraldSignal,
    secondary = CyanPulse,
    onSecondary = ObsidianVoid,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = CyanPulse,
    tertiary = AmberUrgent,
    onTertiary = ObsidianVoid,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberUrgent,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonAlert,
    background = ObsidianVoid,
    onBackground = ChalkWhite,
    surface = CarbonSurface,
    onSurface = ChalkWhite,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = PewterMuted,
    outline = SlateOutline,
    outlineVariant = Color(0xFF1F2736)
)

private val QuietRelayLightColorScheme = lightColorScheme(
    primary = ForestEmerald,
    onPrimary = Color.White,
    primaryContainer = MintLightContainer,
    onPrimaryContainer = Color(0xFF003824),
    secondary = RoyalCyan,
    onSecondary = Color.White,
    secondaryContainer = RoyalCyanContainer,
    onSecondaryContainer = Color(0xFF0B2C66),
    tertiary = OchreAmber,
    onTertiary = Color.White,
    tertiaryContainer = OchreContainer,
    onTertiaryContainer = Color(0xFF4A2A00),
    error = RoseCrimson,
    onError = Color.White,
    errorContainer = RoseContainer,
    onErrorContainer = Color(0xFF630A18),
    background = AlabasterCanvas,
    onBackground = InkDark,
    surface = CrispWhite,
    onSurface = InkDark,
    surfaceVariant = MistSurface,
    onSurfaceVariant = InkMuted,
    outline = Color(0xFFCCD6E3),
    outlineVariant = Color(0xFFE2E8F0)
)

val QuietRelayShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun QuietRelayTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) QuietRelayDarkColorScheme else QuietRelayLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = QuietRelayShapes,
        content = content
    )
}
