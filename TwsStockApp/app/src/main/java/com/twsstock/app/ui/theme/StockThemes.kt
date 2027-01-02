package com.twsstock.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.twsstock.app.data.FontScaleOption

@Immutable
data class LuxuryStockPalette(
    val id: String,
    val name: String,
    val subtitle: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val cardBorder: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroText: Color,
    val heroSubText: Color,
    val primary: Color,
    val onPrimary: Color,
    val accentGold: Color,
    val accentSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val upColor: Color,       // Taiwan bull market RED
    val upBg: Color,
    val downColor: Color,     // Taiwan bear market GREEN
    val downBg: Color,
    val flatColor: Color,
    val warningColor: Color,
    val warningBg: Color,
    val navBarBg: Color
)

object StockThemes {

    val IvoryGold = LuxuryStockPalette(
        id = "ivory_gold",
        name = "象牙金韻",
        subtitle = "私人銀行白金亮色（預設）",
        isDark = false,
        background = Color(0xFFF6F4EE),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFFAF8F3),
        cardBorder = Color(0xFFE5DFCE),
        heroStart = Color(0xFF13203A),
        heroEnd = Color(0xFF1F345C),
        heroText = Color(0xFFFDFBF7),
        heroSubText = Color(0xFFC5D0E6),
        primary = Color(0xFF182B4D),
        onPrimary = Color(0xFFFFFFFF),
        accentGold = Color(0xFFB8923A),
        accentSoft = Color(0xFFF3EBDA),
        textPrimary = Color(0xFF141B29),
        textSecondary = Color(0xFF5D6778),
        upColor = Color(0xFFD62B2B),
        upBg = Color(0xFFFEEEEE),
        downColor = Color(0xFF148547),
        downBg = Color(0xFFEAF8F0),
        flatColor = Color(0xFF6B7280),
        warningColor = Color(0xFFB45309),
        warningBg = Color(0xFFFEF3C7),
        navBarBg = Color(0xFFFFFFFF)
    )

    val ObsidianGold = LuxuryStockPalette(
        id = "obsidian_gold",
        name = "黑金尊榮",
        subtitle = "曜石黑搭香檳金暗色",
        isDark = true,
        background = Color(0xFF0B0F17),
        surface = Color(0xFF141B27),
        surfaceElevated = Color(0xFF1B2434),
        cardBorder = Color(0xFF283347),
        heroStart = Color(0xFF1A2233),
        heroEnd = Color(0xFF111827),
        heroText = Color(0xFFF8F6F0),
        heroSubText = Color(0xFFA7B3C7),
        primary = Color(0xFFD4AF54),
        onPrimary = Color(0xFF141820),
        accentGold = Color(0xFFE2C16B),
        accentSoft = Color(0xFF272216),
        textPrimary = Color(0xFFF3F5F8),
        textSecondary = Color(0xFF9CA8BC),
        upColor = Color(0xFFFF5A5F),
        upBg = Color(0xFF33181C),
        downColor = Color(0xFF2ED573),
        downBg = Color(0xFF122C1F),
        flatColor = Color(0xFF94A3B8),
        warningColor = Color(0xFFF5B041),
        warningBg = Color(0xFF302412),
        navBarBg = Color(0xFF111722)
    )

    val MidnightSapphire = LuxuryStockPalette(
        id = "midnight_sapphire",
        name = "午夜藍鑽",
        subtitle = "深海藍寶石機構風",
        isDark = true,
        background = Color(0xFF081224),
        surface = Color(0xFF101E38),
        surfaceElevated = Color(0xFF16294B),
        cardBorder = Color(0xFF243B64),
        heroStart = Color(0xFF162C52),
        heroEnd = Color(0xFF0C1A33),
        heroText = Color(0xFFF4F8FF),
        heroSubText = Color(0xFFA4BADF),
        primary = Color(0xFF6BA6FF),
        onPrimary = Color(0xFF091529),
        accentGold = Color(0xFFD9B86C),
        accentSoft = Color(0xFF192B4D),
        textPrimary = Color(0xFFEEF4FF),
        textSecondary = Color(0xFF99B0D4),
        upColor = Color(0xFFFF6369),
        upBg = Color(0xFF341824),
        downColor = Color(0xFF34D399),
        downBg = Color(0xFF112D2B),
        flatColor = Color(0xFF93A8C8),
        warningColor = Color(0xFFFBBF24),
        warningBg = Color(0xFF2D2518),
        navBarBg = Color(0xFF0C182E)
    )

    val SlateEmerald = LuxuryStockPalette(
        id = "slate_emerald",
        name = "霧岩青黛",
        subtitle = "沉穩翡翠私募亮色",
        isDark = false,
        background = Color(0xFFF1F5F3),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFF7FAF8),
        cardBorder = Color(0xFFD7E2DD),
        heroStart = Color(0xFF123B36),
        heroEnd = Color(0xFF1E564E),
        heroText = Color(0xFFF6FBF9),
        heroSubText = Color(0xFFB8D8D2),
        primary = Color(0xFF164A43),
        onPrimary = Color(0xFFFFFFFF),
        accentGold = Color(0xFFA88339),
        accentSoft = Color(0xFFE7F0EC),
        textPrimary = Color(0xFF12211F),
        textSecondary = Color(0xFF536965),
        upColor = Color(0xFFD62B2B),
        upBg = Color(0xFFFEEEEE),
        downColor = Color(0xFF148547),
        downBg = Color(0xFFEAF8F0),
        flatColor = Color(0xFF64748B),
        warningColor = Color(0xFFB45309),
        warningBg = Color(0xFFFEF3C7),
        navBarBg = Color(0xFFFFFFFF)
    )

    val WarmCashmere = LuxuryStockPalette(
        id = "warm_cashmere",
        name = "溫潤羊絨",
        subtitle = "暖砂奶茶低眩光護眼",
        isDark = false,
        background = Color(0xFFF6F0E8),
        surface = Color(0xFFFFFDFA),
        surfaceElevated = Color(0xFFFAF5EE),
        cardBorder = Color(0xFFE6DAC9),
        heroStart = Color(0xFF3A2622),
        heroEnd = Color(0xFF573B34),
        heroText = Color(0xFFFFFAF4),
        heroSubText = Color(0xFFDECBC2),
        primary = Color(0xFF4A302A),
        onPrimary = Color(0xFFFFFFFF),
        accentGold = Color(0xFFB58638),
        accentSoft = Color(0xFFF2E8DC),
        textPrimary = Color(0xFF231815),
        textSecondary = Color(0xFF6F5D56),
        upColor = Color(0xFFD02B2B),
        upBg = Color(0xFFFDEEEE),
        downColor = Color(0xFF158046),
        downBg = Color(0xFFEBF7F0),
        flatColor = Color(0xFF78716C),
        warningColor = Color(0xFFB45309),
        warningBg = Color(0xFFFEF3C7),
        navBarBg = Color(0xFFFFFDFA)
    )

    val all: List<LuxuryStockPalette> = listOf(
        IvoryGold,
        ObsidianGold,
        MidnightSapphire,
        SlateEmerald,
        WarmCashmere
    )

    fun byId(id: String?): LuxuryStockPalette =
        all.firstOrNull { it.id == id } ?: IvoryGold
}

val LocalStockPalette = staticCompositionLocalOf { StockThemes.IvoryGold }
val LocalFontScale = staticCompositionLocalOf { FontScaleOption.LARGE }

@Composable
fun TwsStockTheme(
    palette: LuxuryStockPalette,
    fontScale: FontScaleOption,
    content: @Composable () -> Unit
) {
    val m = fontScale.multiplier

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.accentGold,
            onSecondary = palette.onPrimary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.cardBorder
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.accentGold,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.cardBorder
        )
    }

    val typography = Typography(
        headlineMedium = TextStyle(
            fontSize = (24f * m).sp,
            lineHeight = (31f * m).sp,
            fontWeight = FontWeight.Bold
        ),
        headlineSmall = TextStyle(
            fontSize = (21f * m).sp,
            lineHeight = (28f * m).sp,
            fontWeight = FontWeight.Bold
        ),
        titleLarge = TextStyle(
            fontSize = (19f * m).sp,
            lineHeight = (26f * m).sp,
            fontWeight = FontWeight.Bold
        ),
        titleMedium = TextStyle(
            fontSize = (17f * m).sp,
            lineHeight = (23f * m).sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleSmall = TextStyle(
            fontSize = (15f * m).sp,
            lineHeight = (21f * m).sp,
            fontWeight = FontWeight.SemiBold
        ),
        bodyLarge = TextStyle(
            fontSize = (16f * m).sp,
            lineHeight = (23f * m).sp,
            fontWeight = FontWeight.Normal
        ),
        bodyMedium = TextStyle(
            fontSize = (15f * m).sp,
            lineHeight = (21f * m).sp,
            fontWeight = FontWeight.Normal
        ),
        bodySmall = TextStyle(
            fontSize = (13.5f * m).sp,
            lineHeight = (19f * m).sp,
            fontWeight = FontWeight.Normal
        ),
        labelLarge = TextStyle(
            fontSize = (15f * m).sp,
            lineHeight = (20f * m).sp,
            fontWeight = FontWeight.SemiBold
        ),
        labelMedium = TextStyle(
            fontSize = (13.5f * m).sp,
            lineHeight = (18f * m).sp,
            fontWeight = FontWeight.Medium
        ),
        labelSmall = TextStyle(
            fontSize = (12.5f * m).sp,
            lineHeight = (16f * m).sp,
            fontWeight = FontWeight.Medium
        )
    )

    CompositionLocalProvider(
        LocalStockPalette provides palette,
        LocalFontScale provides fontScale
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
