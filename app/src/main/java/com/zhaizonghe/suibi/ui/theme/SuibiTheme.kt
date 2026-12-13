package com.zhaizonghe.suibi.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhaizonghe.suibi.data.*

val LocalStyle = staticCompositionLocalOf { Style.CARD }

val Style.corner get() = RoundedCornerShape(when (this) {
    Style.CARD -> 20.dp
    Style.MINIMAL -> 0.dp
    Style.PAPER -> 32.dp
})

val Style.heading @Composable get() = MaterialTheme.typography.titleLarge.copy(
    fontFamily = if (this == Style.PAPER) FontFamily.Serif else FontFamily.Default,
    fontWeight = FontWeight.SemiBold
)

fun Seed.swatch() = when (this) {
    Seed.PURPLE, Seed.DYNAMIC -> Color(0xFF6850A4)
    Seed.BLUE -> Color(0xFF215EAC)
    Seed.TEAL -> Color(0xFF006B60)
    Seed.ORANGE -> Color(0xFFA34B06)
    Seed.PINK -> Color(0xFFA33569)
}

private fun palette(seed: Seed, dark: Boolean): ColorScheme {
    val ink = seed.swatch()
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val primary = if (dark) lerp(ink, Color.White, .65f) else ink
    val onPrimary = if (dark) lerp(ink, Color.Black, .62f) else Color.White
    val container = if (dark) lerp(ink, Color.Black, .3f) else lerp(ink, Color.White, .84f)
    val onContainer = if (dark) lerp(ink, Color.White, .91f) else lerp(ink, Color.Black, .55f)
    val background = if (dark) lerp(ink, Color(0xFF0E0F12), .94f) else lerp(ink, Color.White, .945f)
    return base.copy(
        primary = primary, onPrimary = onPrimary, surfaceTint = primary,
        primaryContainer = container, onPrimaryContainer = onContainer,
        secondary = primary, onSecondary = onPrimary,
        secondaryContainer = container, onSecondaryContainer = onContainer,
        surface = background, background = background,
        surfaceContainer = lerp(background, primary, .055f),
        surfaceContainerLow = if (dark) lerp(background, primary, .08f) else Color.White,
        surfaceContainerHigh = lerp(background, primary, .09f),
        surfaceContainerHighest = lerp(background, primary, .12f),
    )
}

@Composable
fun SuibiTheme(settings: Settings, content: @Composable (Boolean) -> Unit) {
    val dark = when (settings.night) {
        Night.SYSTEM -> isSystemInDarkTheme()
        Night.LIGHT -> false
        Night.DARK -> true
    }
    val context = LocalContext.current
    val colors = if (settings.seed == Seed.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else palette(settings.seed, dark)
    val scheme = if (settings.style == Style.PAPER) {
        val surface = if (dark) Color(0xFF201C18) else Color(0xFFF6EDDD)
        colors.copy(
            background = surface, surface = surface,
            surfaceContainerLow = if (dark) Color(0xFF302924) else Color(0xFFFFFAF1),
            surfaceContainer = if (dark) Color(0xFF382F27) else Color(0xFFF0E4D2),
            surfaceContainerHigh = if (dark) Color(0xFF423930) else Color(0xFFEADCC6),
            surfaceContainerHighest = if (dark) Color(0xFF493E34) else Color(0xFFE7D7C0),
            onSurface = if (dark) Color(0xFFF4E9DA) else Color(0xFF31261B),
        )
    } else colors
    CompositionLocalProvider(LocalStyle provides settings.style) {
        MaterialTheme(colorScheme = scheme) { content(dark) }
    }
}
