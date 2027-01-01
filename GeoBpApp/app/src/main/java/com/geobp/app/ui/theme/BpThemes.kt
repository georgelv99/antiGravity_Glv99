package com.geobp.app.ui.theme

import androidx.compose.ui.graphics.Color

data class BpPalette(
    val key: String,
    val name: String,
    val headerBg: Color,
    val headerContent: Color,
    val bg: Color,
    val card: Color = Color(0xFFFFFFFF),
    val surfaceSoft: Color,
    val text: Color = Color(0xFF262B33),
    val muted: Color = Color(0xFF757D8A),
    val primary: Color,
    val primarySoft: Color,
    val border: Color,
    val fabBg: Color,
    val fabText: Color,
    val editBg: Color,
    val editBorder: Color,
    val sysColor: Color,
    val diaColor: Color,
    val red: Color = Color(0xFFC94A4A),
    val green: Color = Color(0xFF2E9672)
)

object BpThemes {
    // 1. 霧海藍（柔和低飽和海洋藍）
    val MistBlue = BpPalette(
        key = "blue",
        name = "霧海藍",
        headerBg = Color(0xFFEDF2F8),
        headerContent = Color(0xFF243447),
        bg = Color(0xFFF4F7FB),
        surfaceSoft = Color(0xFFEDF2F8),
        primary = Color(0xFF4A6FA5),
        primarySoft = Color(0xFFE3ECF7),
        border = Color(0xFFE1E9F4),
        fabBg = Color(0xFF4A6FA5),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFEDF3FA),
        editBorder = Color(0xFFD2E0F2),
        sysColor = Color(0xFF4A6FA5),
        diaColor = Color(0xFF5690A6)
    )

    // 2. 森苔綠（柔和鼠尾草橄欖綠）
    val SageGreen = BpPalette(
        key = "green",
        name = "森苔綠",
        headerBg = Color(0xFFEEF3EC),
        headerContent = Color(0xFF2B3A29),
        bg = Color(0xFFF5F8F4),
        surfaceSoft = Color(0xFFEEF3EC),
        primary = Color(0xFF5B7A58),
        primarySoft = Color(0xFFE4EDE2),
        border = Color(0xFFE2EADF),
        fabBg = Color(0xFF5B7A58),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFEFF5EE),
        editBorder = Color(0xFFD2E0CF),
        sysColor = Color(0xFF5B7A58),
        diaColor = Color(0xFF5E8899)
    )

    // 3. 暮光紫（柔和莫蘭迪薰衣草）
    val DuskPurple = BpPalette(
        key = "purple",
        name = "暮光紫",
        headerBg = Color(0xFFF2EFF8),
        headerContent = Color(0xFF332944),
        bg = Color(0xFFF8F6FB),
        surfaceSoft = Color(0xFFF2EFF8),
        primary = Color(0xFF7B639C),
        primarySoft = Color(0xFFEBE5F5),
        border = Color(0xFFE8E2F2),
        fabBg = Color(0xFF7B639C),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFF3EFF9),
        editBorder = Color(0xFFDED4EE),
        sysColor = Color(0xFF7B639C),
        diaColor = Color(0xFFB5728E)
    )

    // 4. 晨霧灰（沉穩北歐石岩灰）
    val MorningSlate = BpPalette(
        key = "slate",
        name = "晨霧灰",
        headerBg = Color(0xFFEEF0F3),
        headerContent = Color(0xFF272E38),
        bg = Color(0xFFF5F6F8),
        surfaceSoft = Color(0xFFEEF0F3),
        primary = Color(0xFF566374),
        primarySoft = Color(0xFFE4E8ED),
        border = Color(0xFFE2E6EC),
        fabBg = Color(0xFF566374),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFF0F2F5),
        editBorder = Color(0xFFD6DCE4),
        sysColor = Color(0xFF566374),
        diaColor = Color(0xFF5A8A86)
    )

    // 5. 燕麥奶茶（溫潤護眼暖米棕 - 新增）
    val OatLatte = BpPalette(
        key = "oat",
        name = "燕麥奶茶",
        headerBg = Color(0xFFF4EFE8),
        headerContent = Color(0xFF3D3229),
        bg = Color(0xFFFAF7F2),
        surfaceSoft = Color(0xFFF4EFE8),
        primary = Color(0xFF937356),
        primarySoft = Color(0xFFEEE5DA),
        border = Color(0xFFECE4D9),
        fabBg = Color(0xFF937356),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFF6F1EA),
        editBorder = Color(0xFFE3D7C7),
        sysColor = Color(0xFF937356),
        diaColor = Color(0xFFB68F6B)
    )

    // 6. 櫻霧粉（淡雅煙燻玫瑰粉 - 新增）
    val SakuraMist = BpPalette(
        key = "sakura",
        name = "櫻霧粉",
        headerBg = Color(0xFFF7EEF0),
        headerContent = Color(0xFF422C33),
        bg = Color(0xFFFCF6F7),
        surfaceSoft = Color(0xFFF7EEF0),
        primary = Color(0xFFB26E7D),
        primarySoft = Color(0xFFF4E4E8),
        border = Color(0xFFF1E2E6),
        fabBg = Color(0xFFB26E7D),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFFAF0F2),
        editBorder = Color(0xFFEAD4DA),
        sysColor = Color(0xFFB26E7D),
        diaColor = Color(0xFF8B7DA6)
    )

    // 7. 青瓷玉（靜謐青瓷薄荷茶 - 新增）
    val CeladonTea = BpPalette(
        key = "celadon",
        name = "青瓷玉",
        headerBg = Color(0xFFECF4F3),
        headerContent = Color(0xFF233938),
        bg = Color(0xFFF4F9F8),
        surfaceSoft = Color(0xFFECF4F3),
        primary = Color(0xFF45827E),
        primarySoft = Color(0xFFDFEEEC),
        border = Color(0xFFDFECEA),
        fabBg = Color(0xFF45827E),
        fabText = Color(0xFFFFFFFF),
        editBg = Color(0xFFEDF6F5),
        editBorder = Color(0xFFCEE3E1),
        sysColor = Color(0xFF45827E),
        diaColor = Color(0xFF5D86A8)
    )

    val ordered: List<BpPalette> = listOf(
        MistBlue,
        SageGreen,
        DuskPurple,
        MorningSlate,
        OatLatte,
        SakuraMist,
        CeladonTea
    )

    fun byKey(key: String): BpPalette = ordered.firstOrNull { it.key == key } ?: MistBlue

    fun nextKey(currentKey: String): String {
        val idx = ordered.indexOfFirst { it.key == currentKey }.coerceAtLeast(0)
        return ordered[(idx + 1) % ordered.size].key
    }
}
