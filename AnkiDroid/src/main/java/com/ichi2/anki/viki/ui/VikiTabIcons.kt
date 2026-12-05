package com.ichi2.anki.viki.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 一个 tab 图标最多四层，每层单独染色后叠画：
 * [fill] 填充（选中橙 / 未选中深底）、[door] 首页门（浅色）、[line] 描边、[detail] 页线这类细节。
 * ref-01 的底栏不是纯色块，是「浅色填充 + 深色描边」，所以不能用一个 Icon + tint 画。
 */
class VikiTabGlyph(
    val fill: ImageVector,
    val door: ImageVector? = null,
    val line: ImageVector? = null,
    val detail: ImageVector? = null,
)

private class TabPath(
    val d: String,
    val filled: Boolean = false,
    val stroke: Float = 0f,
    val evenOdd: Boolean = false,
)

private fun tabGlyph(name: String, paths: List<TabPath>): ImageVector {
    val builder =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
    paths.forEach { p ->
        builder.addPath(
            pathData = PathParser().parsePathString(p.d).toNodes(),
            pathFillType = if (p.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            fill = if (p.filled) SolidColor(Color.Black) else null,
            stroke = if (p.stroke > 0f) SolidColor(Color.Black) else null,
            strokeLineWidth = p.stroke,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

/**
 * 底部导航四个 tab 的 ref-01 版图标（24 网格）。
 * 形状取自 `docs/viki/design/mockups/ref-01-home.png` 底栏：实心房子带门、翻开书、三柱 + 粗基线、八齿齿轮。
 * 齿轮按 45° 均分参数化生成（平顶齿 12°、齿根圆弧 17.5°~29°），保证八个齿完全对称、圆心居中。
 */
object VikiTabIcons {
    // 首页：实心房子（ref-01 的房子没有独立描边，只在同色系上加了一道深边）
    private const val HOME_BODY =
        "M12 3.1c0.35 0 0.68 0.12 0.94 0.35l7.55 6.55c0.42 0.37 0.17 1.05-0.39 1.05h-1.5v8.05c0 "
            + "0.8-0.65 1.45-1.45 1.45H6.85c-0.8 0-1.45-0.65-1.45-1.45V11.05h-1.5c-0.56 "
            + "0-0.81-0.68-0.39-1.05l7.55-6.55C11.32 3.22 11.65 3.1 12 3.1z"
    private const val HOME_DOOR = "M10.15 15.0h3.7c0.66 0 1.2 0.54 1.2 1.2v3.1h-6.1v-3.1c0-0.66 0.54-1.2 1.2-1.2z"

    // 词书：翻开书，整本一个轮廓 + 中缝 + 两页页线
    private const val BOOK_BODY =
        "M3.9 5.7c0-0.66 0.5-1.2 1.15-1.24 2.35-0.28 4.85 0.28 6.55 1.62l0.4 0.32 0.4-0.32c1.7-1.34 "
            + "4.2-1.9 6.55-1.62 0.65 0.04 1.15 0.58 1.15 1.24v12.35c0 0.7-0.56 1.24-1.26 1.18-2.3-0.22-4.75 "
            + "0.34-6.4 1.62l-0.44 0.35-0.44-0.35c-1.65-1.28-4.1-1.84-6.4-1.62-0.7 0.06-1.26-0.48-1.26-1.18z"
    private const val BOOK_SPINE = "M12 6.15v14"
    private const val BOOK_LINES =
        "M6.0 8.0c1.05-0.25 2.1-0.1 3.0 0.4M6.0 10.9c0.95-0.2 1.95-0.05 2.75 0.35M18.0 "
            + "8.0c-1.05-0.25-2.1-0.1-3.0 0.4M18.0 10.9c-0.95-0.2-1.95-0.05-2.75 0.35"

    // 报告：三根圆角柱 + 一条粗基线
    private const val CHART_BARS =
        "M4.10 13.20h2.00a1.20 1.20 0 0 1 1.20 1.20v4.30a1.20 1.20 0 0 1 -1.20 1.20h-2.00a1.20 1.20 0 "
            + "0 1 -1.20 -1.20v-4.30a1.20 1.20 0 0 1 1.20 -1.20ZM11.00 9.00h2.00a1.20 1.20 0 0 1 1.20 "
            + "1.20v8.50a1.20 1.20 0 0 1 -1.20 1.20h-2.00a1.20 1.20 0 0 1 -1.20 -1.20v-8.50a1.20 1.20 0 0 1 "
            + "1.20 -1.20ZM17.90 4.60h2.00a1.20 1.20 0 0 1 1.20 1.20v12.90a1.20 1.20 0 0 1 -1.20 "
            + "1.20h-2.00a1.20 1.20 0 0 1 -1.20 -1.20v-12.90a1.20 1.20 0 0 1 1.20 -1.20Z"
    private const val CHART_BASE =
        "M3.20 19.40h17.60a1.00 1.00 0 0 1 1.00 1.00v0.20a1.00 1.00 0 0 1 -1.00 1.00h-17.60a1.00 1.00 "
            + "0 0 1 -1.00 -1.00v-0.20a1.00 1.00 0 0 1 1.00 -1.00Z"

    // 设置：八齿齿轮（45° 均分参数化生成，齿顶圆弧过渡，八个齿完全对称）
    private const val GEAR =
        "M10.17 2.58Q12.00 1.85 13.83 2.58L13.64 4.78A7.40 7.40 0 0 1 15.94 5.74L17.37 4.04L17.37 "
            + "4.04Q19.18 4.82 19.96 6.63L18.26 8.06A7.40 7.40 0 0 1 19.22 10.36L21.42 10.17L21.42 "
            + "10.17Q22.15 12.00 21.42 13.83L19.22 13.64A7.40 7.40 0 0 1 18.26 15.94L19.96 17.37L19.96 "
            + "17.37Q19.18 19.18 17.37 19.96L15.94 18.26A7.40 7.40 0 0 1 13.64 19.22L13.83 21.42L13.83 "
            + "21.42Q12.00 22.15 10.17 21.42L10.36 19.22A7.40 7.40 0 0 1 8.06 18.26L6.63 19.96L6.63 "
            + "19.96Q4.82 19.18 4.04 17.37L5.74 15.94A7.40 7.40 0 0 1 4.78 13.64L2.58 13.83L2.58 13.83Q1.85 "
            + "12.00 2.58 10.17L4.78 10.36A7.40 7.40 0 0 1 5.74 8.06L4.04 6.63L4.04 6.63Q4.82 4.82 6.63 "
            + "4.04L8.06 5.74A7.40 7.40 0 0 1 10.36 4.78L10.17 2.58Z"
    private const val GEAR_HOLE = "M8.70 12.00a3.30 3.30 0 1 0 6.60 0a3.30 3.30 0 1 0 -6.60 0Z"
    private const val STROKE = 1.3f
    private const val DETAIL_STROKE = 0.85f

    val home: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_tab_home", listOf(TabPath(HOME_BODY, filled = true))),
            door = tabGlyph("viki_tab_home_door", listOf(TabPath(HOME_DOOR, filled = true))),
            // ref-01 的房子沿边有一道同色系的深边，压一层描边让它在深色主题下也有轮廓
            line = tabGlyph("viki_tab_home_line", listOf(TabPath(HOME_BODY, stroke = STROKE))),
        )
    }

    val book: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_tab_book", listOf(TabPath(BOOK_BODY, filled = true))),
            line =
                tabGlyph(
                    "viki_tab_book_line",
                    listOf(TabPath(BOOK_BODY, stroke = STROKE), TabPath(BOOK_SPINE, stroke = STROKE)),
                ),
            detail = tabGlyph("viki_tab_book_detail", listOf(TabPath(BOOK_LINES, stroke = DETAIL_STROKE))),
        )
    }

    val chart: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_tab_chart", listOf(TabPath(CHART_BARS + CHART_BASE, filled = true))),
            line = tabGlyph("viki_tab_chart_line", listOf(TabPath(CHART_BARS + CHART_BASE, stroke = STROKE))),
        )
    }

    val gear: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_tab_gear", listOf(TabPath(GEAR + GEAR_HOLE, filled = true, evenOdd = true))),
            line = tabGlyph("viki_tab_gear_line", listOf(TabPath(GEAR + GEAR_HOLE, stroke = STROKE))),
        )
    }
}
