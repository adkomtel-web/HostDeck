package pl.adkomtel.hostdeck

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class AppThemeMode(val code: String) {
    LIGHT("light"),
    DARK("dark"),
    OCEAN("ocean"),
    BW("bw");

    companion object {
        fun fromCode(code: String?): AppThemeMode {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DARK
        }
    }
}

enum class AppAccentColor(val code: String, val hex: Long) {
    CYAN("cyan", 0xFF00ACC1),
    BLUE("blue", 0xFF2196F3),
    PURPLE("purple", 0xFF9C27B0),
    GREEN("green", 0xFF2E7D32),
    ORANGE("orange", 0xFFEF6C00),
    RED("red", 0xFFE53935),
    PINK("pink", 0xFFD81B60),
    GRAY("gray", 0xFF9E9E9E),
    SLATE("slate", 0xFF607D8B),
    TEAL("teal", 0xFF009688),
    INDIGO("indigo", 0xFF3F51B5),
    LIME("lime", 0xFF8BC34A),
    GOLD("gold", 0xFFFFB300),
    CORAL("coral", 0xFFFF7043),
    MAGENTA("magenta", 0xFFE040FB);

    companion object {
        fun fromCode(code: String?): AppAccentColor {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: CYAN
        }
    }
}

data class AppPalette(
    val colorScheme: ColorScheme,
    val accent: Color,
    val accentSecondary: Color,
    val surfaceCard: Color,
    val topBarBg: Color,
    val drawerBg: Color,
    val dividerColor: Color,
    val borderColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val isLight: Boolean
)

fun buildAppPalette(mode: AppThemeMode, accentChoice: AppAccentColor): AppPalette {
    val accentColor = if (mode == AppThemeMode.BW) Color.White else Color(accentChoice.hex)
    val accentLight = if (mode == AppThemeMode.BW) Color(0xFFE0E0E0) else Color(accentChoice.hex).copy(alpha = 0.85f)

    return when (mode) {
        AppThemeMode.LIGHT -> {
            val primary = Color(accentChoice.hex)
            val scheme = lightColorScheme(
                primary = primary,
                onPrimary = Color.White,
                secondary = primary.copy(alpha = 0.82f),
                onSecondary = Color.White,
                background = Color(0xFFF3F5F8),
                onBackground = Color(0xFF111418),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF111418),
                surfaceVariant = Color(0xFFE5E9F0),
                onSurfaceVariant = Color(0xFF3A424E),
                outline = Color(0xFFB8C0CC)
            )
            AppPalette(
                colorScheme = scheme,
                accent = primary,
                accentSecondary = primary.copy(alpha = 0.82f),
                surfaceCard = Color(0xFFFFFFFF),
                topBarBg = Color(0xFFE9EDF3),
                drawerBg = Color(0xFFF7F9FC),
                dividerColor = Color(0xFFD4DCE6),
                borderColor = Color(0xFFCBD4E0),
                textPrimary = Color(0xFF111418),
                textSecondary = Color(0xFF556070),
                isLight = true
            )
        }

        AppThemeMode.DARK -> {
            val primary = Color(accentChoice.hex)
            val scheme = darkColorScheme(
                primary = primary,
                onPrimary = Color.White,
                secondary = primary.copy(alpha = 0.85f),
                onSecondary = Color.White,
                background = Color(0xFF101215),
                onBackground = Color(0xFFF1F3F5),
                surface = Color(0xFF1A1D21),
                onSurface = Color(0xFFF1F3F5),
                surfaceVariant = Color(0xFF232830),
                onSurfaceVariant = Color(0xFFC5CCD6),
                outline = Color(0xFF3A414C)
            )
            AppPalette(
                colorScheme = scheme,
                accent = primary,
                accentSecondary = primary.copy(alpha = 0.85f),
                surfaceCard = Color(0xFF1C2026),
                topBarBg = Color(0xFF16191D),
                drawerBg = Color(0xFF16191D),
                dividerColor = Color(0xFF2C323B),
                borderColor = Color(0xFF2C323B),
                textPrimary = Color(0xFFF1F3F5),
                textSecondary = Color(0xFF9AA3B2),
                isLight = false
            )
        }

        AppThemeMode.OCEAN -> {
            val primary = Color(accentChoice.hex)
            val scheme = darkColorScheme(
                primary = primary,
                onPrimary = Color.White,
                secondary = primary.copy(alpha = 0.85f),
                onSecondary = Color.White,
                background = Color(0xFF071923),
                onBackground = Color(0xFFE9F7FC),
                surface = Color(0xFF0D2532),
                onSurface = Color(0xFFFFFFFF),
                surfaceVariant = Color(0xFF153644),
                onSurfaceVariant = Color(0xFFC7E0E9),
                outline = Color(0xFF315767)
            )
            AppPalette(
                colorScheme = scheme,
                accent = primary,
                accentSecondary = primary.copy(alpha = 0.85f),
                surfaceCard = Color(0xFF102B39),
                topBarBg = Color(0xFF0A202C),
                drawerBg = Color(0xFF0A202C),
                dividerColor = Color(0xFF1A3B4B),
                borderColor = Color(0xFF244859),
                textPrimary = Color(0xFFE9F7FC),
                textSecondary = Color(0xFF9BBBC8),
                isLight = false
            )
        }

        AppThemeMode.BW -> {
            val scheme = darkColorScheme(
                primary = Color.White,
                onPrimary = Color.Black,
                secondary = Color(0xFFD0D0D0),
                onSecondary = Color.Black,
                background = Color(0xFF000000),
                onBackground = Color.White,
                surface = Color(0xFF0C0C0C),
                onSurface = Color.White,
                surfaceVariant = Color(0xFF1A1A1A),
                onSurfaceVariant = Color(0xFFE0E0E0),
                outline = Color(0xFF4A4A4A)
            )
            AppPalette(
                colorScheme = scheme,
                accent = accentColor,
                accentSecondary = accentLight,
                surfaceCard = Color(0xFF0E0E0E),
                topBarBg = Color(0xFF060606),
                drawerBg = Color(0xFF080808),
                dividerColor = Color(0xFF333333),
                borderColor = Color(0xFF555555),
                textPrimary = Color.White,
                textSecondary = Color(0xFFB5B5B5),
                isLight = false
            )
        }
    }
}
