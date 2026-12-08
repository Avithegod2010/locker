package app.locker.vault.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.locker.vault.R
import app.locker.vault.core.Accent
import app.locker.vault.core.AppSettings
import app.locker.vault.core.CustomTheme
import app.locker.vault.core.CustomThemes
import app.locker.vault.core.ThemeIds
import app.locker.vault.core.ThemeMode

val BrandBlue = Color(0xFF5B9CFF)
val BrandMint = Color(0xFF57D9A3)
val BrandAmber = Color(0xFFFFB968)
val BrandViolet = Color(0xFFB69CFF)
val BrandCoral = Color(0xFFFF8F7A)

/**
 * Static accent themes. Each entry recolors the primary family of the base scheme; dynamic
 * wallpaper colors override all of them when enabled.
 */
data class AccentTheme(
    val id: String,
    val label: String,
    val swatch: Color,
    val darkPrimary: Color,
    val darkContainer: Color,
    val darkOnContainer: Color,
    val lightPrimary: Color,
    val lightContainer: Color,
    val lightOnContainer: Color
)

val AccentThemes = listOf(
    AccentTheme(
        Accent.ID_DEFAULT, "Locker Blue", Color(0xFF5B9CFF),
        Color(0xFF6EA8FF), Color(0xFF1B3E70), Color(0xFFD6E4FF),
        Color(0xFF2F6FEA), Color(0xFFD9E5FF), Color(0xFF001B3E)
    ),
    AccentTheme(
        "violet", "Violet", Color(0xFFB69CFF),
        Color(0xFFB69CFF), Color(0xFF472A80), Color(0xFFEBDDFF),
        Color(0xFF7452E0), Color(0xFFE7DCFF), Color(0xFF251058)
    ),
    AccentTheme(
        "mint", "Mint", Color(0xFF57D9A3),
        Color(0xFF5FE0A4), Color(0xFF0E4C30), Color(0xFFAFF5CF),
        Color(0xFF178F5D), Color(0xFFC3F1D8), Color(0xFF00391F)
    ),
    AccentTheme(
        "coral", "Coral", Color(0xFFFF8F7A),
        Color(0xFFFF9E8C), Color(0xFF6E1F12), Color(0xFFFFDAD4),
        Color(0xFFCB4227), Color(0xFFFFDAD2), Color(0xFF550500)
    ),
    AccentTheme(
        "amber", "Amber", Color(0xFFFFB968),
        Color(0xFFFFC978), Color(0xFF5C420B), Color(0xFFFFE191),
        Color(0xFF8A5708), Color(0xFFFFE0AC), Color(0xFF2A1800)
    ),
    AccentTheme(
        "rose", "Rose", Color(0xFFFF7FA8),
        Color(0xFFFF8FBB), Color(0xFF761B44), Color(0xFFFFD9E5),
        Color(0xFFC13E63), Color(0xFFFFD9E1), Color(0xFF51031E)
    ),
    AccentTheme(
        "ice", "Ice", Color(0xFF7BD5E5),
        Color(0xFF86DBE9), Color(0xFF0E4A57), Color(0xFFC2F3FF),
        Color(0xFF0B7D91), Color(0xFFBEEFF7), Color(0xFF003441)
    ),
    AccentTheme(
        "lime", "Lime", Color(0xFFC4E86B),
        Color(0xFFCDEE7C), Color(0xFF46531A), Color(0xFFE7F8B3),
        Color(0xFF5C7211), Color(0xFFE7F2B8), Color(0xFF1A2300)
    )
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6EA8FF),
    onPrimary = Color(0xFF002E62),
    primaryContainer = Color(0xFF1B3E70),
    onPrimaryContainer = Color(0xFFD6E4FF),
    inversePrimary = Color(0xFF2C64B8),
    secondary = Color(0xFF98D7B5),
    onSecondary = Color(0xFF003825),
    secondaryContainer = Color(0xFF17402E),
    onSecondaryContainer = Color(0xFFB6F2CF),
    tertiary = Color(0xFFFFCA7D),
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF5D420E),
    onTertiaryContainer = Color(0xFFFFE2B3),
    background = Color(0xFF0B0F12),
    onBackground = Color(0xFFE7EDF1),
    surface = Color(0xFF0B0F12),
    onSurface = Color(0xFFE7EDF1),
    surfaceVariant = Color(0xFF1C252A),
    onSurfaceVariant = Color(0xFFA9B6BE),
    surfaceTint = Color(0xFF6EA8FF),
    surfaceContainerLowest = Color(0xFF070A0C),
    surfaceContainerLow = Color(0xFF11171A),
    surfaceContainer = Color(0xFF161D21),
    surfaceContainerHigh = Color(0xFF1D262B),
    surfaceContainerHighest = Color(0xFF253139),
    outline = Color(0xFF3B484F),
    outlineVariant = Color(0xFF253036),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF561F1D),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE7EDF1),
    inverseOnSurface = Color(0xFF1B2327)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2F6FEA),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9E5FF),
    onPrimaryContainer = Color(0xFF001B3E),
    inversePrimary = Color(0xFFA9C7FF),
    secondary = Color(0xFF2A7D5B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFBDF0D6),
    onSecondaryContainer = Color(0xFF002114),
    tertiary = Color(0xFF865300),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB3),
    onTertiaryContainer = Color(0xFF2A1700),
    background = Color(0xFFF6F8FB),
    onBackground = Color(0xFF11181D),
    surface = Color(0xFFF6F8FB),
    onSurface = Color(0xFF11181D),
    surfaceVariant = Color(0xFFE7EEF4),
    onSurfaceVariant = Color(0xFF4D5B65),
    surfaceTint = Color(0xFF2F6FEA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEBF1F7),
    surfaceContainerHighest = Color(0xFFDDE5ED),
    outline = Color(0xFFB6C3CE),
    outlineVariant = Color(0xFFDCE4EB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF263238),
    inverseOnSurface = Color(0xFFEDF3F8)
)

data class ThemePalette(
    val id: String,
    val label: String,
    val isDark: Boolean,
    val scheme: ColorScheme,
    val custom: Boolean = false
)

/** Every built-in palette is a complete Material 3 scheme, not just a primary colour. */
val BuiltInThemes: List<ThemePalette> = listOf(
    ThemePalette(ThemeIds.DAYLIGHT, "Daylight", false, LightColors),
    ThemePalette(ThemeIds.MIDNIGHT, "Midnight", true, DarkColors),
    ThemePalette(
        "paper", "Paper", false,
        LightColors.copy(
            primary = Color(0xFFB1532E),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFF7DDD1),
            onPrimaryContainer = Color(0xFF3A0D00),
            inversePrimary = Color(0xFFD98A6B),
            secondary = Color(0xFF6D7A55),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDDE8C8),
            onSecondaryContainer = Color(0xFF1B250C),
            tertiary = Color(0xFF8A5A12),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF7E0B5),
            onTertiaryContainer = Color(0xFF2B1800),
            background = Color(0xFFF8F3E8),
            onBackground = Color(0xFF2A2118),
            surface = Color(0xFFF8F3E8),
            onSurface = Color(0xFF2A2118),
            surfaceVariant = Color(0xFFEDE4D4),
            onSurfaceVariant = Color(0xFF5F5344),
            surfaceTint = Color(0xFFB1532E),
            surfaceContainerLowest = Color(0xFFFFFDF7),
            surfaceContainerLow = Color(0xFFFFFBF2),
            surfaceContainer = Color(0xFFFFFBF2),
            surfaceContainerHigh = Color(0xFFF1E9DA),
            surfaceContainerHighest = Color(0xFFE7DCC9),
            outline = Color(0xFFC7B8A2),
            outlineVariant = Color(0xFFE2D6C3)
        )
    ),
    ThemePalette(
        "sand", "Sand", false,
        LightColors.copy(
            primary = Color(0xFF8A6A38),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFF4E2BE),
            onPrimaryContainer = Color(0xFF2B1D00),
            inversePrimary = Color(0xFFD9B87A),
            secondary = Color(0xFF6B7A58),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDDE8CB),
            onSecondaryContainer = Color(0xFF1B2508),
            tertiary = Color(0xFF9A5B3F),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF6DDD3),
            onTertiaryContainer = Color(0xFF3A0B00),
            background = Color(0xFFF3EADA),
            onBackground = Color(0xFF2B241B),
            surface = Color(0xFFF3EADA),
            onSurface = Color(0xFF2B241B),
            surfaceVariant = Color(0xFFEADFCB),
            onSurfaceVariant = Color(0xFF5C5140),
            surfaceTint = Color(0xFF8A6A38),
            surfaceContainerLowest = Color(0xFFFFFCF6),
            surfaceContainerLow = Color(0xFFFFFAF0),
            surfaceContainer = Color(0xFFFFFAF0),
            surfaceContainerHigh = Color(0xFFECE2D1),
            surfaceContainerHighest = Color(0xFFE0D3BC),
            outline = Color(0xFFC8B89D),
            outlineVariant = Color(0xFFE4D8C3)
        )
    ),
    ThemePalette(
        "cloud", "Cloud", false,
        LightColors.copy(
            primary = Color(0xFF4A6FA5),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD8E4F7),
            onPrimaryContainer = Color(0xFF0A1E3A),
            inversePrimary = Color(0xFF9DB9E0),
            secondary = Color(0xFF5F7D7A),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFD4E8E3),
            onSecondaryContainer = Color(0xFF102A26),
            tertiary = Color(0xFF7C6E9E),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE8E0F8),
            onTertiaryContainer = Color(0xFF241635),
            background = Color(0xFFF1F4F7),
            onBackground = Color(0xFF1A2228),
            surface = Color(0xFFF1F4F7),
            onSurface = Color(0xFF1A2228),
            surfaceVariant = Color(0xFFE5EBF1),
            onSurfaceVariant = Color(0xFF4B5964),
            surfaceTint = Color(0xFF4A6FA5),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFBFCFE),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFE9EFF4),
            surfaceContainerHighest = Color(0xFFDDE5ED),
            outline = Color(0xFFB9C5D0),
            outlineVariant = Color(0xFFDCE4EB)
        )
    ),
    ThemePalette(
        "sky", "Sky", false,
        LightColors.copy(
            primary = Color(0xFF2F7FD1),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD3E7FF),
            onPrimaryContainer = Color(0xFF001C38),
            inversePrimary = Color(0xFF8FBFF2),
            secondary = Color(0xFF367E87),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFC6EDF2),
            onSecondaryContainer = Color(0xFF002F35),
            tertiary = Color(0xFF6367C9),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE0E0FF),
            onTertiaryContainer = Color(0xFF101244),
            background = Color(0xFFECF5FF),
            onBackground = Color(0xFF0E2236),
            surface = Color(0xFFF8FBFF),
            onSurface = Color(0xFF0E2236),
            surfaceVariant = Color(0xFFDFECF9),
            onSurfaceVariant = Color(0xFF435666),
            surfaceTint = Color(0xFF2F7FD1),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF8FBFF),
            surfaceContainer = Color(0xFFF8FBFF),
            surfaceContainerHigh = Color(0xFFEFF7FF),
            surfaceContainerHighest = Color(0xFFE1EFFC),
            outline = Color(0xFFAFC4D6),
            outlineVariant = Color(0xFFD5E5F2)
        )
    ),
    ThemePalette(
        "espresso", "Espresso", true,
        DarkColors.copy(
            primary = Color(0xFFD9A066),
            onPrimary = Color(0xFF3A2000),
            primaryContainer = Color(0xFF5C3A16),
            onPrimaryContainer = Color(0xFFFFE0B8),
            inversePrimary = Color(0xFF8A5A2C),
            secondary = Color(0xFFA8B08A),
            onSecondary = Color(0xFF1E2A00),
            secondaryContainer = Color(0xFF3A4525),
            onSecondaryContainer = Color(0xFFD9E7B8),
            tertiary = Color(0xFFC97B63),
            onTertiary = Color(0xFF3A0E00),
            tertiaryContainer = Color(0xFF5C2A1C),
            onTertiaryContainer = Color(0xFFFFD9CE),
            background = Color(0xFF15110D),
            onBackground = Color(0xFFF1E7DB),
            surface = Color(0xFF15110D),
            onSurface = Color(0xFFF1E7DB),
            surfaceVariant = Color(0xFF2A231C),
            onSurfaceVariant = Color(0xFFBCAF9F),
            surfaceTint = Color(0xFFD9A066),
            surfaceContainerLowest = Color(0xFF0F0C09),
            surfaceContainerLow = Color(0xFF1A1511),
            surfaceContainer = Color(0xFF211B16),
            surfaceContainerHigh = Color(0xFF2A231C),
            surfaceContainerHighest = Color(0xFF342C24),
            outline = Color(0xFF4A3B2D),
            outlineVariant = Color(0xFF33281E)
        )
    ),
    ThemePalette(
        "mono", "Almost monochrome", true,
        DarkColors.copy(
            primary = Color(0xFFC9CED6),
            onPrimary = Color(0xFF1E2227),
            primaryContainer = Color(0xFF41474D),
            onPrimaryContainer = Color(0xFFE2E6EB),
            inversePrimary = Color(0xFF8E949B),
            secondary = Color(0xFFA2A8B0),
            onSecondary = Color(0xFF23272B),
            secondaryContainer = Color(0xFF3A3F45),
            onSecondaryContainer = Color(0xFFE1E5E9),
            tertiary = Color(0xFFB4BAC2),
            onTertiary = Color(0xFF23272B),
            tertiaryContainer = Color(0xFF4A5056),
            onTertiaryContainer = Color(0xFFE7EAED),
            background = Color(0xFF101112),
            onBackground = Color(0xFFE8EAED),
            surface = Color(0xFF101112),
            onSurface = Color(0xFFE8EAED),
            surfaceVariant = Color(0xFF232528),
            onSurfaceVariant = Color(0xFFA9AFB6),
            surfaceTint = Color(0xFFC9CED6),
            surfaceContainerLowest = Color(0xFF0B0C0D),
            surfaceContainerLow = Color(0xFF151618),
            surfaceContainer = Color(0xFF1B1D1F),
            surfaceContainerHigh = Color(0xFF232528),
            surfaceContainerHighest = Color(0xFF2C2F33),
            outline = Color(0xFF4A4F55),
            outlineVariant = Color(0xFF2C3034)
        )
    ),
    ThemePalette(
        "rosewood", "Rosewood", true,
        DarkColors.copy(
            primary = Color(0xFFE39AA8),
            onPrimary = Color(0xFF46131F),
            primaryContainer = Color(0xFF5E2532),
            onPrimaryContainer = Color(0xFFFFD9DF),
            inversePrimary = Color(0xFFA85C6C),
            secondary = Color(0xFFC4A39A),
            onSecondary = Color(0xFF3A211B),
            secondaryContainer = Color(0xFF4E342D),
            onSecondaryContainer = Color(0xFFFFDBCF),
            tertiary = Color(0xFFD08C7A),
            onTertiary = Color(0xFF3F140A),
            tertiaryContainer = Color(0xFF5B2E24),
            onTertiaryContainer = Color(0xFFFFD9CE),
            background = Color(0xFF1A1113),
            onBackground = Color(0xFFF4E4E6),
            surface = Color(0xFF1A1113),
            onSurface = Color(0xFFF4E4E6),
            surfaceVariant = Color(0xFF2A1D21),
            onSurfaceVariant = Color(0xFFC9AFB4),
            surfaceTint = Color(0xFFE39AA8),
            surfaceContainerLowest = Color(0xFF130C0E),
            surfaceContainerLow = Color(0xFF22171A),
            surfaceContainer = Color(0xFF2A1D21),
            surfaceContainerHigh = Color(0xFF332428),
            surfaceContainerHighest = Color(0xFF3E2C31),
            outline = Color(0xFF54403F),
            outlineVariant = Color(0xFF3A2A2B)
        )
    ),
    ThemePalette(
        "citrus-noir", "Citrus Noir", true,
        DarkColors.copy(
            primary = Color(0xFFD7E36A),
            onPrimary = Color(0xFF2A3000),
            primaryContainer = Color(0xFF475015),
            onPrimaryContainer = Color(0xFFEEF7A3),
            inversePrimary = Color(0xFF9AA63F),
            secondary = Color(0xFFC9B96A),
            onSecondary = Color(0xFF2F2B00),
            secondaryContainer = Color(0xFF4A4118),
            onSecondaryContainer = Color(0xFFF5E6A6),
            tertiary = Color(0xFFE39A5C),
            onTertiary = Color(0xFF3F1D00),
            tertiaryContainer = Color(0xFF5A3413),
            onTertiaryContainer = Color(0xFFFFDCC2),
            background = Color(0xFF12130D),
            onBackground = Color(0xFFEEF0DC),
            surface = Color(0xFF12130D),
            onSurface = Color(0xFFEEF0DC),
            surfaceVariant = Color(0xFF272B1B),
            onSurfaceVariant = Color(0xFFBFC5A4),
            surfaceTint = Color(0xFFD7E36A),
            surfaceContainerLowest = Color(0xFF0D0E09),
            surfaceContainerLow = Color(0xFF181A11),
            surfaceContainer = Color(0xFF1F2216),
            surfaceContainerHigh = Color(0xFF272B1B),
            surfaceContainerHighest = Color(0xFF31361F),
            outline = Color(0xFF464A2E),
            outlineVariant = Color(0xFF2E3220)
        )
    ),
    ThemePalette(
        "lavender-night", "Lavender Night", true,
        DarkColors.copy(
            primary = Color(0xFFB9A6FF),
            onPrimary = Color(0xFF27164D),
            primaryContainer = Color(0xFF413175),
            onPrimaryContainer = Color(0xFFE7DEFF),
            inversePrimary = Color(0xFF7E6ACB),
            secondary = Color(0xFF8FA6E8),
            onSecondary = Color(0xFF1C2C55),
            secondaryContainer = Color(0xFF33456F),
            onSecondaryContainer = Color(0xFFD9E3FF),
            tertiary = Color(0xFFE0A6D8),
            onTertiary = Color(0xFF48123F),
            tertiaryContainer = Color(0xFF5B2B55),
            onTertiaryContainer = Color(0xFFFFD7F3),
            background = Color(0xFF121018),
            onBackground = Color(0xFFEBE5F5),
            surface = Color(0xFF121018),
            onSurface = Color(0xFFEBE5F5),
            surfaceVariant = Color(0xFF272137),
            onSurfaceVariant = Color(0xFFBDB4CC),
            surfaceTint = Color(0xFFB9A6FF),
            surfaceContainerLowest = Color(0xFF0D0B12),
            surfaceContainerLow = Color(0xFF181521),
            surfaceContainer = Color(0xFF1F1A2B),
            surfaceContainerHigh = Color(0xFF272137),
            surfaceContainerHighest = Color(0xFF322A45),
            outline = Color(0xFF4A4258),
            outlineVariant = Color(0xFF302A3B)
        )
    )
)

private fun blend(a: Color, b: Color, amount: Float): Color = Color(
    red = a.red + (b.red - a.red) * amount,
    green = a.green + (b.green - a.green) * amount,
    blue = a.blue + (b.blue - a.blue) * amount,
    alpha = 1f
)

private fun onColor(background: Color): Color =
    if (background.luminance() > 0.5f) Color(0xFF14171A) else Color.White

/** WCAG-style contrast ratio, used by the custom theme editor. */
fun contrastRatio(foreground: Color, background: Color): Float {
    val first = foreground.luminance()
    val second = background.luminance()
    val lighter = maxOf(first, second)
    val darker = minOf(first, second)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/** Builds a complete, readable scheme from the four roles a person chooses. */
fun customScheme(theme: CustomTheme): ColorScheme {
    val background = Color(theme.background)
    val surface = Color(theme.surface)
    val accent = Color(theme.accent)
    val text = Color(theme.text)
    val primaryContainer = blend(accent, background, 0.72f)
    val secondary = blend(accent, text, 0.35f)
    val secondaryContainer = blend(accent, background, 0.80f)
    val tertiary = blend(accent, text, 0.60f)
    val tertiaryContainer = blend(accent, background, 0.86f)
    val base = if (theme.isDark) DarkColors else LightColors
    return base.copy(
        primary = accent,
        onPrimary = onColor(accent),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onColor(primaryContainer),
        inversePrimary = blend(accent, text, 0.40f),
        secondary = secondary,
        onSecondary = onColor(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onColor(secondaryContainer),
        tertiary = tertiary,
        onTertiary = onColor(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onColor(tertiaryContainer),
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = blend(surface, text, 0.10f),
        onSurfaceVariant = blend(text, background, 0.35f),
        surfaceTint = accent,
        surfaceContainerLowest = if (theme.isDark) {
            blend(surface, Color.Black, 0.20f)
        } else {
            blend(surface, Color.White, 0.35f)
        },
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = blend(surface, text, 0.06f),
        surfaceContainerHighest = blend(surface, text, 0.12f),
        outline = blend(text, background, 0.70f),
        outlineVariant = blend(text, background, 0.85f)
    )
}

fun themePalettes(settings: AppSettings): List<ThemePalette> {
    val customs = CustomThemes.parse(settings.customThemesJson).map { custom ->
        ThemePalette(
            id = custom.id,
            label = custom.name,
            isDark = custom.isDark,
            scheme = customScheme(custom),
            custom = true
        )
    }
    return BuiltInThemes + customs
}

fun resolveTheme(settings: AppSettings, systemDark: Boolean): ThemePalette {
    val palettes = themePalettes(settings)
    val wanted = if (settings.followSystem) {
        if (systemDark) settings.darkThemeId else settings.lightThemeId
    } else {
        settings.themeId
    }
    return palettes.firstOrNull { it.id == wanted }
        ?: palettes.firstOrNull {
            it.id == if (systemDark) ThemeIds.MIDNIGHT else ThemeIds.DAYLIGHT
        }
        ?: BuiltInThemes.first { it.id == ThemeIds.MIDNIGHT }
}

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: Int): Font = Font(
    resId = R.font.plus_jakarta_sans,
    weight = FontWeight(weight),
    style = FontStyle.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

@OptIn(ExperimentalTextApi::class)
val LockerFontFamily = FontFamily(
    jakarta(400),
    jakarta(500),
    jakarta(600),
    jakarta(700),
    jakarta(800)
)

private val LockerTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.2).sp
    ),
    displayMedium = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp
    ),
    bodySmall = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = LockerFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun LockerTheme(
    settings: AppSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val palette = resolveTheme(settings, systemDark)
    val dark = palette.isDark
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        else -> palette.scheme
    }
    var colors = base
    if (dark && settings.trueBlack) {
        colors = colors.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceTint = colors.surfaceTint,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF070707),
            surfaceContainer = Color(0xFF0C0C0C),
            surfaceContainerHigh = Color(0xFF141414),
            surfaceContainerHighest = Color(0xFF1D1D1D),
            outlineVariant = Color(0xFF262626)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = LockerTypography,
        shapes = androidx.compose.material3.Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
        ),
        content = content
    )
}
