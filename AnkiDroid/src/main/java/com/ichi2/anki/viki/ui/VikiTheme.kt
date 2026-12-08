// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme

/**
 * Viki Words 品牌主题（v2.3 暖橙卡片化）。
 *
 * 依据 `docs/viki/docs/UI_SPEC.md`：§2 画布栅格、§3 色彩令牌、§4 字体阶梯、§5 间距圆角描边阴影。
 * 页面里只允许用语义 token（`MaterialTheme.vikiColors / vikiType / vikiDimens`），不要写字面值。
 *
 * 设计稿画布 1080×2400，1rem = 10dp，所以稿上的 `4rem` 直接就是 40dp。
 */
@Immutable
data class VikiColors(
    // —— 底与卡
    val background: Color,
    val surface: Color,
    val outline: Color,
    /** 选中 / 当前态描边（首页今日目标卡、当前词书卡） */
    val outlineStrong: Color,
    /** 「厚纸片」近层阴影 0 5dp 0 */
    val shadowHard: Color,
    /** 远层柔光阴影 */
    val shadowSoft: Color,
    // —— 文字四档
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    /** 最浅一档：占位字、单位、时间戳 */
    val textQuaternary: Color,
    // —— 品牌橙
    val primary: Color,
    val primaryDark: Color,
    /** 按钮渐变上端 */
    val primaryLight: Color,
    /** 浅橙底（进度轨道、当前项底色） */
    val primarySoft: Color,
    /** 进度轨道 */
    val track: Color,
    /** 底部 sheet 底色：设计稿是暖米白 #FFFBF4，不是纯白，和卡片区分开 */
    val sheetBg: Color,
    /** 高亮卡底 */
    val highlight: Color,
    /** 例句块底 / 边 */
    val exampleBg: Color,
    val exampleBorder: Color,
    // —— 语义组（底 / 边 / 字 / 深字）
    val greenBg: Color,
    val greenBorder: Color,
    val green: Color,
    val greenDark: Color,
    val yellowBg: Color,
    val yellowBorder: Color,
    val yellow: Color,
    val yellowDark: Color,
    val purpleBg: Color,
    val purpleBorder: Color,
    val purple: Color,
    val purpleDark: Color,
    val blueBg: Color,
    val blueBorder: Color,
    val blue: Color,
    val blueDark: Color,
    val coralBg: Color,
    val coralBorder: Color,
    val coral: Color,
    val coralDark: Color,
    /** 字标厚纸卡的米白卡面（首页 logo / 页头胶囊同族） */
    val logoCream: Color,
    /** 字标卡框与硬投影色，页头胶囊的描边与文字也用它 */
    val logoFrame: Color,
    // —— 中性浅底
    val neutralSoft: Color,
    val neutralMid: Color,
    // —— 兼容旧命名（四档调度条）
    val ratingAgain: Color,
    val ratingHard: Color,
    val ratingGood: Color,
    val ratingEasy: Color,
    val isLight: Boolean,
) {
    // 旧字段别名：早期页面按这些名字取值，统一映射到新令牌，避免两套色
    val accentYellow: Color get() = yellow
    val accentGreen: Color get() = green
    val accentBlue: Color get() = blue
    val errorSoft: Color get() = coral
}

val VikiLightColors =
    VikiColors(
        background = Color(0xFFFFF8EC),
        surface = Color(0xFFFFFFFF),
        outline = Color(0xFFF6D8C0),
        outlineStrong = Color(0xFFFFC79E),
        shadowHard = Color(0xFFF7E3D2),
        shadowSoft = Color(0x1AC88C5A),
        textPrimary = Color(0xFF4A3428),
        textSecondary = Color(0xFF8A6A55),
        textTertiary = Color(0xFF9A8676),
        textQuaternary = Color(0xFFB49B87),
        primary = Color(0xFFFF7A3C),
        primaryDark = Color(0xFFE0631F),
        primaryLight = Color(0xFFFF9558),
        primarySoft = Color(0xFFFFDCC4),
        track = Color(0xFFF6E3D4),
        sheetBg = Color(0xFFFFFBF4),
        highlight = Color(0xFFFFF6EE),
        exampleBg = Color(0xFFFFF3E6),
        exampleBorder = Color(0xFFF9E0C8),
        greenBg = Color(0xFFEAF7EA),
        greenBorder = Color(0xFFCFE7C8),
        green = Color(0xFF3F8F4C),
        greenDark = Color(0xFF357A40),
        yellowBg = Color(0xFFFFF0DB),
        yellowBorder = Color(0xFFF6DCB4),
        yellow = Color(0xFFA8741F),
        yellowDark = Color(0xFF8A5C13),
        purpleBg = Color(0xFFF0ECFF),
        purpleBorder = Color(0xFFD8CFF8),
        purple = Color(0xFF5B4BC4),
        purpleDark = Color(0xFF4A3CA8),
        blueBg = Color(0xFFEAF3FF),
        blueBorder = Color(0xFFCFE2F8),
        blue = Color(0xFF2F6FB5),
        blueDark = Color(0xFF22548B),
        coralBg = Color(0xFFFFEDED),
        coralBorder = Color(0xFFF8CFCF),
        coral = Color(0xFFD94848),
        coralDark = Color(0xFFB23434),
        logoCream = Color(0xFFFDF6E9),
        logoFrame = Color(0xFF8A5F45),
        neutralSoft = Color(0xFFF4E6D9),
        neutralMid = Color(0xFFEFE2D4),
        ratingAgain = Color(0xFFFFEDED),
        ratingHard = Color(0xFFF4F0EA),
        ratingGood = Color(0xFFEAF7EA),
        ratingEasy = Color(0xFFEAF3FF),
        isLight = true,
    )

val VikiDarkColors =
    VikiColors(
        background = Color(0xFF1A1512),
        surface = Color(0xFF261E19),
        outline = Color(0xFF42332A),
        outlineStrong = Color(0xFF6B4A33),
        shadowHard = Color(0xFF120D0A),
        shadowSoft = Color(0x33000000),
        textPrimary = Color(0xFFF3E6DA),
        textSecondary = Color(0xFFC9B4A3),
        textTertiary = Color(0xFFA99584),
        textQuaternary = Color(0xFF8C7A6B),
        primary = Color(0xFFFF9558),
        primaryDark = Color(0xFFE0631F),
        primaryLight = Color(0xFFFFAE7A),
        primarySoft = Color(0xFF3A2A20),
        track = Color(0xFF3B2E26),
        sheetBg = Color(0xFF241C17),
        highlight = Color(0xFF2E241D),
        exampleBg = Color(0xFF2E241D),
        exampleBorder = Color(0xFF3F3128),
        greenBg = Color(0xFF22301F),
        greenBorder = Color(0xFF33482F),
        green = Color(0xFF9BD3A0),
        greenDark = Color(0xFF7FBF87),
        yellowBg = Color(0xFF332818),
        yellowBorder = Color(0xFF4A3A22),
        yellow = Color(0xFFE8C077),
        yellowDark = Color(0xFFD9AE5E),
        purpleBg = Color(0xFF282340),
        purpleBorder = Color(0xFF3A3358),
        purple = Color(0xFFB7ACF2),
        purpleDark = Color(0xFF9C8FE0),
        blueBg = Color(0xFF1F2A38),
        blueBorder = Color(0xFF2D3D50),
        blue = Color(0xFF9CC6EF),
        blueDark = Color(0xFF7FAEE0),
        coralBg = Color(0xFF38211F),
        coralBorder = Color(0xFF4E2E2B),
        coral = Color(0xFFF19A9A),
        coralDark = Color(0xFFE07F7F),
        logoCream = Color(0xFF2E241D),
        logoFrame = Color(0xFFE0B08F),
        neutralSoft = Color(0xFF33281F),
        neutralMid = Color(0xFF3B2E24),
        ratingAgain = Color(0xFF38211F),
        ratingHard = Color(0xFF302821),
        ratingGood = Color(0xFF22301F),
        ratingEasy = Color(0xFF1F2A38),
        isLight = false,
    )

/** Provided by [VikiTheme]; the default only shows up in previews and tests. */
val LocalVikiColors = staticCompositionLocalOf { VikiLightColors }

/**
 * 字体阶梯（§4，2026-12-08 收敛为 9 档 + 3 字重）。
 *
 * **新代码只用下面 t56…t12 这 9 个基础 token 与 nav / pill / tag / button 四个派生**；
 * 下半部分是旧命名（`wordLarge / h1…h5 / b1…b3 …`），值已冻结，只等第 3 步逐页替换后删除。
 * 单位用 sp，但数值直接取设计稿 dp 值（1080 宽画布按 1:1 映射）。
 */
@Immutable
data class VikiType(
    /** T0 单词主字 56 / 800 */
    val t56: TextStyle = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 60.sp),
    /** T1 页面大标题 40 / 800 */
    val t40: TextStyle = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 44.sp),
    /** T2 二级大字 30 / 800 */
    val t30: TextStyle = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 36.sp),
    /** T3 释义强调 24 / 800 */
    val t24: TextStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp),
    /** T4 卡标题 20 / 800 */
    val t20: TextStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 26.sp),
    /** T5 强调正文 18 / 800 */
    val t18: TextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 25.sp),
    /** T6 正文 16 / 400（标题用 copy(fontWeight = ExtraBold)） */
    val t16: TextStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp),
    /** T7 辅助 13.5 / 400 */
    val t135: TextStyle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    /** T8 微字 12 / 400 */
    val t12: TextStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    /** 底部导航：T6 16 / 700（选中再叠 800） */
    val nav: TextStyle = t16.copy(fontWeight = FontWeight.Bold),

    // —— 旧命名（2026-12-08 冻结：值不再改动，逐页替换后删除）
    /** H0 单词主字 52–62 / 800 */
    val wordLarge: TextStyle = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 60.sp),
    /** H1 页面大标题 40 / 800 */
    val h1: TextStyle = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 44.sp),
    /** H2 大数字 54 / 800 */
    val h2: TextStyle = TextStyle(fontSize = 54.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 50.sp),
    /** H3 卡标题 20.5 / 800 */
    val h3: TextStyle = TextStyle(fontSize = 20.5.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 27.sp),
    /** H4 分组标题 20 / 800 */
    val h4: TextStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 26.sp),
    /** H5 正文强调 19 / 800 */
    val h5: TextStyle = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 27.sp),
    /** B1 正文 16 */
    val b1: TextStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp),
    /** B2 辅助 13.5 */
    val b2: TextStyle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    /** B3 微字 12 */
    val b3: TextStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    /** 按钮字 24 / 800 */
    val button: TextStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp),
    /** 胶囊字 13.5 / 700 */
    val pill: TextStyle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp),
    /** 标签字 12 / 800 */
    val tag: TextStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 16.sp),
    // —— 旧命名（其余页面仍在用）
    val wordMedium: TextStyle = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 36.sp),
    val pageTitle: TextStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 34.sp),
    val definition: TextStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium, lineHeight = 30.sp),
    val exampleEn: TextStyle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal, lineHeight = 25.sp),
    val exampleCn: TextStyle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    val ipa: TextStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, fontFamily = FontFamily.Serif),
    val caption: TextStyle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    val ratingHint: TextStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
)

/** 间距与尺寸（§2 / §5）。1rem = 10dp。 */
@Immutable
data class VikiDimens(
    /** 页面左右边距 20dp */
    val screenEdge: Dp = 20.dp,
    /** 同级卡间距 9dp */
    val cardGap: Dp = 9.dp,
    /** 段间距 15dp */
    val sectionGap: Dp = 15.dp,
    val space4: Dp = 4.dp,
    val space8: Dp = 8.dp,
    val space12: Dp = 12.dp,
    val space16: Dp = 16.dp,
    val space20: Dp = 20.dp,
    val space24: Dp = 24.dp,
    /** 常规卡内边 15/17 */
    val cardPadding: Dp = 15.dp,
    val cardPaddingH: Dp = 17.dp,
    /** 大卡内边 24 */
    val bigCardPadding: Dp = 24.dp,
    val touchMin: Dp = 56.dp,
    val primaryButtonHeight: Dp = 76.dp,
    val secondaryButtonHeight: Dp = 64.dp,
    val compactButtonHeight: Dp = 54.dp,
    val toolButtonHeight: Dp = 38.dp,
    val navHeight: Dp = 76.dp,
    val statusBarHeight: Dp = 26.dp,
    val inputHeight: Dp = 58.dp,
    val pillHeight: Dp = 44.dp,
    val chipHeight: Dp = 56.dp,
    val tagHeight: Dp = 30.dp,
    val rowHeight: Dp = 57.dp,
    val progressHeight: Dp = 11.dp,
    val cardCorner: Dp = 24.dp,
    val bigCorner: Dp = 32.dp,
    val smallCorner: Dp = 18.dp,
    val pillCorner: Dp = 99.dp,
    val border: Dp = 1.8.dp,
    val borderThin: Dp = 1.2.dp,
    /** 「厚纸片」近层阴影偏移 5dp */
    val shadowOffset: Dp = 5.dp,
    /** 旧字段别名 */
    val cardCornerSmall: Dp = 18.dp,
    val innerCorner: Dp = 18.dp,
    val buttonCorner: Dp = 99.dp,
    val tagCorner: Dp = 8.dp,
)

val LocalVikiDimens = staticCompositionLocalOf { VikiDimens() }

val VikiShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(18.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(32.dp),
        // 24 = 弹层口径（§6.9）。Material3 的 AlertDialog / ModalBottomSheet 都默认取 extraLarge，
        // 这里一旦放成 99（胶囊值），全站默认弹层会变成「近乎半圆」的大圆角。胶囊请各自用 99dp。
        extraLarge = RoundedCornerShape(24.dp),
    )

private val VikiTypeTokens = VikiType()

val VikiTypography: Typography =
    Typography().let { base ->
        base.copy(
            displayLarge = VikiTypeTokens.wordLarge,
            headlineLarge = VikiTypeTokens.h1,
            titleLarge = VikiTypeTokens.h3,
            bodyLarge = VikiTypeTokens.definition,
            labelLarge = VikiTypeTokens.button,
            bodySmall = VikiTypeTokens.b2,
        )
    }

/** Access tokens: `MaterialTheme.vikiColors`, `MaterialTheme.vikiType`, `MaterialTheme.vikiDimens`. */
val MaterialTheme.vikiColors: VikiColors
    @Composable
    @ReadOnlyComposable
    get() = LocalVikiColors.current

val MaterialTheme.vikiType: VikiType
    @Composable
    @ReadOnlyComposable
    get() = VikiTypeTokens

val MaterialTheme.vikiDimens: VikiDimens
    @Composable
    @ReadOnlyComposable
    get() = LocalVikiDimens.current

/** 深色判定：跟随设置页的「深色模式」（Anki `appTheme`），跟随系统时读系统。 */
@Composable
fun isVikiDarkTheme(): Boolean =
    when (Prefs.appTheme) {
        AppTheme.DAY -> false
        AppTheme.NIGHT -> true
        AppTheme.FOLLOW_SYSTEM -> isSystemInDarkTheme()
    }

@Composable
fun VikiTheme(
    darkTheme: Boolean = isVikiDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) VikiDarkColors else VikiLightColors
    val scheme = remember(darkTheme) { colors.toVikiColorScheme() }
    CompositionLocalProvider(LocalVikiColors provides colors, LocalVikiDimens provides VikiDimens()) {
        MaterialTheme(colorScheme = scheme, typography = VikiTypography, shapes = VikiShapes, content = content)
    }
}

private fun VikiColors.toVikiColorScheme(): ColorScheme {
    val base = if (isLight) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primarySoft,
        onPrimaryContainer = if (isLight) primaryDark else textPrimary,
        secondary = yellow,
        onSecondary = textPrimary,
        secondaryContainer = yellowBg,
        onSecondaryContainer = textPrimary,
        tertiary = blue,
        onTertiary = Color.White,
        error = coral,
        onError = Color.White,
        errorContainer = coralBg,
        onErrorContainer = coralDark,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = highlight,
        onSurfaceVariant = textSecondary,
        outline = outline,
        outlineVariant = outline,
        surfaceContainerLowest = background,
        surfaceContainerLow = if (isLight) Color(0xFFFFFCF6) else Color(0xFF2B231E),
        surfaceContainer = surface,
        surfaceContainerHigh = if (isLight) highlight else Color(0xFF33291F),
        surfaceContainerHighest = if (isLight) primarySoft else Color(0xFF3B2F24),
    )
}
