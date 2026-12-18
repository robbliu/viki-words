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

internal class TabPath(
    val d: String,
    val filled: Boolean = false,
    val stroke: Float = 0f,
    val evenOdd: Boolean = false,
)

internal fun tabGlyph(
    name: String,
    paths: List<TabPath>,
): ImageVector {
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
    // 首页：实心房子（ref-01 无独立描边，只在同色系上加一道深边）；按 ref 量出的宽高比放大 1.26×1.15
    private const val HOME_BODY =
        "M12.00 1.77 c0.44 0.00 0.86 0.14 1.18 0.40 l9.51 7.53 c0.53 0.43 0.21 1.21 -0.49 1.21 " +
            "h-1.89 v9.26 c0.00 0.92 -0.82 1.67 -1.83 1.67 H5.51 c-1.01 0.00 -1.83 -0.75 -1.83 -1.67 " +
            "V10.91 h-1.89 c-0.71 0.00 -1.02 -0.78 -0.49 -1.21 l9.51 -7.53 C11.14 1.90 11.56 1.77 12.00 " +
            "1.77 z"

    private const val HOME_DOOR =
        "M9.42 14.70 h5.17 c1.08 0.00 1.95 0.80 1.95 1.78 v4.08 h-9.07 v-4.08 c0.00 -0.98 0.87 -1.78 " +
            "1.95 -1.78 z"

    // 词书：翻开书（外轮廓圆角），整本一个轮廓 + 中缝 + 两页页线；ref 的书更宽，横向放大 1.35
    private const val BOOK_BODY =
        "M12.00 5.27 C9.84 3.62 5.65 3.15 3.22 3.68 C1.74 3.98 1.13 4.68 1.13 5.63 V18.61 C1.13 " +
            "19.73 1.94 20.32 3.22 20.14 C5.65 19.79 9.84 20.50 12.00 22.15 C14.16 20.50 18.34 19.79 " +
            "20.77 20.14 C22.06 20.32 22.87 19.73 22.87 18.61 V5.63 C22.87 4.68 22.26 3.98 20.77 3.68 " +
            "C18.34 3.15 14.16 3.62 12.00 5.27 Z"

    private const val BOOK_SPINE = "M12.00 5.39 v16.40"

    private const val BOOK_LINES =
        "M4.30 7.40 c1.42 -0.35 2.84 -0.18 4.05 0.47 M4.30 10.94 c1.28 -0.29 2.63 -0.12 3.71 0.41 " +
            "M19.70 7.40 c-1.42 -0.35 -2.84 -0.18 -4.05 0.47 M19.70 10.94 c-1.28 -0.29 -2.63 -0.12 -3.71 " +
            "0.41"

    // 报告：三根圆角柱 + 一条细基线
    private const val CHART_BARS =
        "M3.71 13.34 h2.10 a1.26 1.34 0 0 1 1.26 1.34 v4.82 a1.26 1.34 0 0 1 -1.26 1.34 h-2.10 a1.26 " +
            "1.34 0 0 1 -1.26 -1.34 v-4.82 a1.26 1.34 0 0 1 1.26 -1.34 ZM10.95 8.64 h2.10 a1.26 1.34 0 0 " +
            "1 1.26 1.34 v9.52 a1.26 1.34 0 0 1 -1.26 1.34 h-2.10 a1.26 1.34 0 0 1 -1.26 -1.34 v-9.52 " +
            "a1.26 1.34 0 0 1 1.26 -1.34 ZM18.20 3.71 h2.10 a1.26 1.34 0 0 1 1.26 1.34 v14.45 a1.26 1.34 " +
            "0 0 1 -1.26 1.34 h-2.10 a1.26 1.34 0 0 1 -1.26 -1.34 v-14.45 a1.26 1.34 0 0 1 1.26 -1.34 Z"

    private const val CHART_BASE =
        "M2.50 20.40 h19.01 a0.79 0.84 0 0 1 0.79 0.84 v0.28 a0.79 0.84 0 0 1 -0.79 0.84 h-19.01 " +
            "a0.79 0.84 0 0 1 -0.79 -0.84 v-0.28 a0.79 0.84 0 0 1 0.79 -0.84 Z"

    // 设置：八齿齿轮（45° 均分取点后统一倒圆角，八齿对称、圆心居中）
    private const val GEAR =
        "M9.98 2.01 Q9.93 1.39 10.58 1.39 L13.42 1.39 Q14.07 1.39 14.02 2.01 L13.93 3.27 Q13.88 3.89 " +
            "14.49 4.12 L16.11 4.77 Q16.71 5.01 17.14 4.53 L18.01 3.58 Q18.44 3.11 18.90 3.55 L20.90 " +
            "5.45 Q21.37 5.89 20.87 6.29 L19.87 7.12 Q19.37 7.53 19.62 8.10 L20.29 9.64 Q20.54 10.21 " +
            "21.20 10.17 L22.52 10.08 Q23.17 10.03 23.17 10.66 L23.17 13.34 Q23.17 13.97 22.52 13.92 " +
            "L21.20 13.83 Q20.54 13.79 20.29 14.36 L19.62 15.90 Q19.37 16.47 19.87 16.88 L20.87 17.71 " +
            "Q21.37 18.11 20.90 18.55 L18.90 20.45 Q18.44 20.89 18.01 20.42 L17.14 19.47 Q16.71 18.99 " +
            "16.11 19.23 L14.49 19.88 Q13.88 20.11 13.93 20.73 L14.02 21.99 Q14.07 22.61 13.42 22.61 " +
            "L10.58 22.61 Q9.93 22.61 9.98 21.99 L10.07 20.73 Q10.12 20.11 9.51 19.88 L7.89 19.23 Q7.29 " +
            "18.99 6.86 19.47 L5.99 20.42 Q5.56 20.89 5.10 20.45 L3.10 18.55 Q2.63 18.11 3.13 17.71 " +
            "L4.13 16.88 Q4.63 16.47 4.38 15.90 L3.71 14.36 Q3.46 13.79 2.80 13.83 L1.48 13.92 Q0.83 " +
            "13.97 0.83 13.34 L0.83 10.66 Q0.83 10.03 1.48 10.08 L2.80 10.17 Q3.46 10.21 3.71 9.64 L4.38 " +
            "8.10 Q4.63 7.53 4.13 7.12 L3.13 6.29 Q2.63 5.89 3.10 5.45 L5.10 3.55 Q5.56 3.11 5.99 3.58 " +
            "L6.86 4.53 Q7.29 5.01 7.89 4.77 L9.51 4.12 Q10.12 3.89 10.07 3.27 Z"

    private const val GEAR_HOLE = "M8.65 12.00a3.35 3.35 0 1 0 6.70 0a3.35 3.35 0 1 0 -6.70 0Z"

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
