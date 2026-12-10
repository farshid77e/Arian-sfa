package io.nekohasekai.sfa.compose.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme =
    darkColorScheme(
        primary = SingBoxPrimary,
        onPrimary = Color(0xFF002018),
        primaryContainer = Color(0xFF0C4A40),
        onPrimaryContainer = Color(0xFFB8FFEA),

        secondary = SingBoxPrimaryLight,
        onSecondary = Color(0xFF00382C),
        secondaryContainer = Color(0xFF103B34),
        onSecondaryContainer = Color(0xFFC4FFEF),

        tertiary = LogBlue,
        onTertiary = Color(0xFF00281F),

        background = AetherBackground,
        onBackground = AetherText,

        surface = AetherSurface,
        onSurface = AetherText,

        surfaceVariant = AetherSurfaceVariant,
        onSurfaceVariant = AetherTextMuted,

        surfaceDim = Color(0xFF04090B),
        surfaceBright = Color(0xFF1B3238),
        surfaceContainerLowest = Color(0xFF050D0F),
        surfaceContainerLow = Color(0xFF081417),
        surfaceContainer = Color(0xFF0B1A1D),
        surfaceContainerHigh = Color(0xFF102226),
        surfaceContainerHighest = Color(0xFF152A2E),

        outline = AetherOutline,
        outlineVariant = AetherOutlineVariant,

        error = Color(0xFFFF8A80),
        onError = Color(0xFF5F0000),
    )

private val LightColorScheme =
    lightColorScheme(
        primary = SingBoxPrimaryDark,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFC8FCEB),
        onPrimaryContainer = Color(0xFF00332A),

        secondary = Color(0xFF1B8F79),
        onSecondary = Color.White,

        tertiary = Color(0xFF2A8E7E),
        onTertiary = Color.White,

        background = Color(0xFFF4FBF9),
        onBackground = Color(0xFF0F2420),

        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0F2420),

        surfaceVariant = Color(0xFFE6F3F0),
        onSurfaceVariant = Color(0xFF4E6B65),

        outline = Color(0xFF72938C),
        outlineVariant = Color(0xFFC4D9D4),

        error = Color(0xFFBA1A1A),
        onError = Color.White,
    )

@Immutable
data class StatusColors(
    val good: Color,
    val medium: Color,
    val bad: Color,
    val info: Color,
)

private val DarkStatusColors =
    StatusColors(
        good = Color(0xFF4FE8B4),
        medium = Color(0xFFE8C063),
        bad = Color(0xFFFF8F6B),
        info = Color(0xFF74E6DE),
    )

private val LightStatusColors =
    StatusColors(
        good = Color(0xFF3D8168),
        medium = Color(0xFFA8742F),
        bad = Color(0xFFC25E32),
        info = Color(0xFF4A7BA6),
    )

val LocalStatusColors = staticCompositionLocalOf {
    LightStatusColors
}

@Composable
fun Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Keep the Arian brand colors consistent.
    // Dynamic system colors are disabled by default.
    val colorScheme =
        if (darkTheme) {
            DarkColorScheme
        } else {
            LightColorScheme
        }

    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
                ?: return@SideEffect

            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalStatusColors provides
            if (darkTheme) DarkStatusColors else LightStatusColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = Shapes,
            content = content,
        )
    }
}