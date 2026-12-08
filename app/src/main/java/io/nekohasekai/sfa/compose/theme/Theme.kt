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
        onPrimary = Color(0xFF002F4F),
        primaryContainer = Color(0xFF12456B),
        onPrimaryContainer = Color(0xFFD0E9FF),

        secondary = SingBoxPrimaryLight,
        onSecondary = Color(0xFF00344F),

        tertiary = LogBlue,
        onTertiary = Color(0xFF00344F),

        background = AetherBackground,
        onBackground = AetherText,

        surface = AetherSurface,
        onSurface = AetherText,

        surfaceVariant = AetherSurfaceVariant,
        onSurfaceVariant = AetherTextMuted,

        outline = AetherOutline,
        outlineVariant = AetherOutlineVariant,

        error = Color(0xFFFF8A80),
        onError = Color(0xFF5F0000),
    )

private val LightColorScheme =
    lightColorScheme(
        primary = SingBoxPrimaryDark,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD3E9FF),
        onPrimaryContainer = Color(0xFF002F4F),

        secondary = Color(0xFF347EAE),
        onSecondary = Color.White,

        tertiary = Color(0xFF397EAC),
        onTertiary = Color.White,

        background = Color(0xFFF4F8FC),
        onBackground = Color(0xFF142638),

        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF142638),

        surfaceVariant = Color(0xFFE7EFF7),
        onSurfaceVariant = Color(0xFF526B80),

        outline = Color(0xFF7892A8),
        outlineVariant = Color(0xFFC6D5E3),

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
        good = Color(0xFF7CB89E),
        medium = Color(0xFFD3A45E),
        bad = Color(0xFFDB8A62),
        info = Color(0xFF8FB4D6),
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