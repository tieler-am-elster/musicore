package com.vldrzh.musicore.ui

import android.app.Activity
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.vldrzh.musicore.AppSettingsViewModel
import com.vldrzh.musicore.R
import com.vldrzh.musicore.ThemeMode

private val Dark = darkColorScheme(
    background = Color(0xFF121318), onBackground = Color(0xFFE4E1E9),
    surface = Color(0xFF121318), onSurface = Color(0xFFE4E1E9), onSurfaceVariant = Color(0xFFC7C5D0),
    surfaceContainer = Color(0xFF1F1F25), surfaceContainerHigh = Color(0xFF292A2F),
    outline = Color(0xFF918F9A), outlineVariant = Color(0xFF46464F),
    primary = Color(0xFF9ECAFF), onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D), onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBBC7DB), secondaryContainer = Color(0xFF3B4858), onSecondaryContainer = Color(0xFFD7E3F8),
    tertiary = Color(0xFFE6BAD7), onTertiary = Color(0xFF44263E), tertiaryContainer = Color(0xFF5D3C55), onTertiaryContainer = Color(0xFFFFD7F1),
    onSecondary = Color(0xFF253140), surfaceVariant = Color(0xFF46464F), surfaceDim = Color(0xFF121318), surfaceBright = Color(0xFF38393F),
    surfaceContainerLowest = Color(0xFF0D0E13), surfaceContainerLow = Color(0xFF1B1B21), surfaceContainerHighest = Color(0xFF34343A),
    inverseSurface = Color(0xFFE4E1E9), inverseOnSurface = Color(0xFF303036), inversePrimary = Color(0xFF0061A4), surfaceTint = Color(0xFF9ECAFF),
)

private val Light = lightColorScheme(
    background = Color(0xFFFBF8FF), onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1B1B21), onSurfaceVariant = Color(0xFF46464F),
    surfaceContainer = Color(0xFFEFEDF4), surfaceContainerHigh = Color(0xFFE9E7EF),
    outline = Color(0xFF777680), outlineVariant = Color(0xFFC7C5D0),
    primary = Color(0xFF0061A4), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF), onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF535F70), secondaryContainer = Color(0xFFD7E3F8), onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF77536D), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFFFD7F1), onTertiaryContainer = Color(0xFF2D1228),
    onSecondary = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE3E1EC), surfaceDim = Color(0xFFDBD9E0), surfaceBright = Color(0xFFFBF8FF),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5F2FA), surfaceContainerHighest = Color(0xFFE3E1E9),
    inverseSurface = Color(0xFF303036), inverseOnSurface = Color(0xFFF2EFF7), inversePrimary = Color(0xFF9ECAFF), surfaceTint = Color(0xFF0061A4),
)

private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.Medium),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Medium),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** The four colours an accent sets; the rest of the palette stays as it is. */
class AccentColors(val primary: Color, val onPrimary: Color, val container: Color, val onContainer: Color)

/** The prototype's accent colours. [swatch] is what the picker shows. */
enum class Accent(@StringRes val label: Int, val swatch: Color, val dark: AccentColors, val light: AccentColors) {
    BLUE(
        R.string.accent_blue, Color(0xFF9ECAFF),
        AccentColors(Color(0xFF9ECAFF), Color(0xFF003258), Color(0xFF00497D), Color(0xFFD1E4FF)),
        AccentColors(Color(0xFF0061A4), Color(0xFFFFFFFF), Color(0xFFD1E4FF), Color(0xFF001D36)),
    ),
    INDIGO(
        R.string.accent_indigo, Color(0xFFBAC3FF),
        AccentColors(Color(0xFFBAC3FF), Color(0xFF08218A), Color(0xFF293CA0), Color(0xFFDEE0FF)),
        AccentColors(Color(0xFF4355B9), Color(0xFFFFFFFF), Color(0xFFDEE0FF), Color(0xFF00105C)),
    ),
    GREEN(
        R.string.accent_green, Color(0xFF9DD49D),
        AccentColors(Color(0xFF9DD49D), Color(0xFF003912), Color(0xFF1B5129), Color(0xFFB8F1B7)),
        AccentColors(Color(0xFF3A6A3F), Color(0xFFFFFFFF), Color(0xFFB8F1B7), Color(0xFF002107)),
    ),
    ORANGE(
        R.string.accent_orange, Color(0xFFFFB68A),
        AccentColors(Color(0xFFFFB68A), Color(0xFF502600), Color(0xFF723600), Color(0xFFFFDCC5)),
        AccentColors(Color(0xFF8F4C00), Color(0xFFFFFFFF), Color(0xFFFFDCC5), Color(0xFF301400)),
    ),
    PLUM(
        R.string.accent_plum, Color(0xFFE6BAD7),
        AccentColors(Color(0xFFE6BAD7), Color(0xFF44263E), Color(0xFF5D3C55), Color(0xFFFFD7F1)),
        AccentColors(Color(0xFF77536D), Color(0xFFFFFFFF), Color(0xFFFFD7F1), Color(0xFF2D1228)),
    ),
}

private fun ColorScheme.withAccent(colors: AccentColors) =
    copy(primary = colors.primary, onPrimary = colors.onPrimary, primaryContainer = colors.container, onPrimaryContainer = colors.onContainer)

/**
 * Material 3 Expressive. The wallpaper's colours on Android 12 and newer when [AppSettingsViewModel.wallpaperColours]
 * is on; otherwise the prototype's palette in the chosen accent. The theme follows the phone unless a choice was made.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicoreTheme(settings: AppSettingsViewModel, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.wallpaperColours.value) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        val accent = Accent.entries[settings.accent.coerceIn(Accent.entries.indices)]
        if (dark) Dark.withAccent(accent.dark) else Light.withAccent(accent.light)
    }
    // The system bars follow the app's theme, which may differ from the phone's.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialExpressiveTheme(colorScheme = colors, typography = Type, motionScheme = MotionScheme.expressive(), content = content)
}
