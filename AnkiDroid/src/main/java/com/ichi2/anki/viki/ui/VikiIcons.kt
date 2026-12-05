// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words 自绘图标：路径原样取自设计稿的 SVG symbol（`docs/viki/design/mockups/v14.html` / `gen_lib.py`），
// 24 / 32 网格、统一 2.2–2.6 线宽、圆头圆角。禁止再用 emoji 或 Material 系统图标（UI_SPEC §6.5）。

package com.ichi2.anki.viki.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private class SvgPath(
    val d: String,
    val filled: Boolean = false,
    /** 0 = 不描边 */
    val stroke: Float = 0f,
    val fillAlpha: Float = 1f,
    val strokeAlpha: Float = 1f,
    /** 需要挖洞（如实心图标里的白线）时用 EvenOdd */
    val evenOdd: Boolean = false,
)

private fun vikiIcon(
    name: String,
    size: Float,
    paths: List<SvgPath>,
): ImageVector {
    val builder =
        ImageVector.Builder(
            name = name,
            defaultWidth = size.dp,
            defaultHeight = size.dp,
            viewportWidth = size,
            viewportHeight = size,
        )
    paths.forEach { p ->
        builder.addPath(
            pathData = PathParser().parsePathString(p.d).toNodes(),
            fill = if (p.filled) SolidColor(Color.Black) else null,
            pathFillType = if (p.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            fillAlpha = p.fillAlpha,
            stroke = if (p.stroke > 0f) SolidColor(Color.Black) else null,
            strokeAlpha = p.strokeAlpha,
            strokeLineWidth = p.stroke,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

/** 全站图标。用 `Icon(VikiIcons.book, tint = ...)`，尺寸默认 24dp，按需 `Modifier.size()`。 */
object VikiIcons {
    // ---------- 24 网格：导航与通用
    val home: ImageVector by lazy {
        vikiIcon("viki_home", 24f, listOf(SvgPath("M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-5h-6v5H5a1 1 0 0 1-1-1z", stroke = 1.7f)))
    }
    val homeFilled: ImageVector by lazy {
        vikiIcon("viki_home_filled", 24f, listOf(SvgPath("M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-5h-6v5H5a1 1 0 0 1-1-1z", filled = true)))
    }
    val book: ImageVector by lazy {
        vikiIcon(
            "viki_book",
            24f,
            listOf(SvgPath("M4 5.5A2 2 0 0 1 6 4h5v15H6A2 2 0 0 0 4 21zM20 5.5A2 2 0 0 0 18 4h-5v15h5A2 2 0 0 1 20 21z", stroke = 1.7f)),
        )
    }
    val chart: ImageVector by lazy {
        vikiIcon("viki_chart", 24f, listOf(SvgPath("M4 20V10M10 20V6M16 20v-7M22 20H2", stroke = 1.7f)))
    }
    val gear: ImageVector by lazy {
        vikiIcon(
            "viki_gear",
            24f,
            listOf(
                SvgPath("M12 8.8a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4z", stroke = 1.7f),
                SvgPath(
                    "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M18.4 5.6l-2.1 2.1M7.7 16.3L5.6 18.4",
                    stroke = 1.7f,
                ),
            ),
        )
    }

    // ---------- 实心版（ref-01 底部导航用）：整块填色，细节用 EvenOdd 挖白
    /** 实心翻开书（tab「词书」）：两页实心 + 三条书页线挖空 + 中缝留白。 */
    val bookSolid: ImageVector by lazy {
        vikiIcon(
            "viki_book_solid",
            24f,
            listOf(
                SvgPath(
                    "M4.2 5.4a1.6 1.6 0 0 1 1.8-1.6c2.4.2 4.6.8 6 1.9v13.6c-1.4-1.1-3.6-1.7-6-1.9a1.6 1.6 0 0 0-1.8 1.6z" +
                        "M19.8 5.4a1.6 1.6 0 0 0-1.8-1.6c-2.4.2-4.6.8-6 1.9v13.6c1.4-1.1 3.6-1.7 6-1.9a1.6 1.6 0 0 1 1.8 1.6z" +
                        "M6.5 7.6h3.9v1.1H6.5zM6.5 10.3h2.8v1.1H6.5z" +
                        "M13.6 7.6h3.9v1.1h-3.9zM14.7 10.3h2.8v1.1h-2.8z",
                    filled = true,
                    evenOdd = true,
                ),
            ),
        )
    }
    /** 实心柱状图（tab「报告」）：四根圆头柱 + 底部粗基线。 */
    val chartSolid: ImageVector by lazy {
        vikiIcon(
            "viki_chart_solid",
            24f,
            listOf(
                SvgPath(
                    "M3.4 14.2h2.9v5.2H3.4zM8.3 10.2h2.9v9.2H8.3zM13.2 12.6h2.9v6.8h-2.9zM18.1 6.2h2.9v13.2h-2.9z" +
                        "M2.6 19.6h18.8v1.9H2.6z",
                    filled = true,
                ),
            ),
        )
    }
    /** 实心齿轮（tab「设置」）：八齿 + 中心孔（EvenOdd）。 */
    val gearSolid: ImageVector by lazy {
        vikiIcon(
            "viki_gear_solid",
            24f,
            listOf(
                SvgPath(
                    "M20.3 13.2a8.4 8.4 0 0 0 0-2.4l1.7-1.3a0.5 0.5 0 0 0 0.1-0.6l-1.6-2.8a0.5 0.5 0 0 0-0.6-0.2l-2 0.8a7.6 7.6 0 0 0-2-1.2l-0.3-2.1a0.5 0.5 0 0 0-0.5-0.4h-3.2a0.5 0.5 0 0 0-0.5 0.4l-0.3 2.1a7.6 7.6 0 0 0-2 1.2l-2-0.8a0.5 0.5 0 0 0-0.6 0.2L3.9 8.9a0.5 0.5 0 0 0 0.1 0.6l1.7 1.3a8.4 8.4 0 0 0 0 2.4l-1.7 1.3a0.5 0.5 0 0 0-0.1 0.6l1.6 2.8a0.5 0.5 0 0 0 0.6 0.2l2-0.8a7.6 7.6 0 0 0 2 1.2l0.3 2.1a0.5 0.5 0 0 0 0.5 0.4h3.2a0.5 0.5 0 0 0 0.5-0.4l0.3-2.1a7.6 7.6 0 0 0 2-1.2l2 0.8a0.5 0.5 0 0 0 0.6-0.2l1.6-2.8a0.5 0.5 0 0 0-0.1-0.6z" +
                        "M12 15.4a3.4 3.4 0 1 1 0-6.8 3.4 3.4 0 0 1 0 6.8z",
                    filled = true,
                    evenOdd = true,
                ),
            ),
        )
    }
    /**
     * 合上的书（设计稿 01 首页「新词」入口）：封面 + 书脊 + 书签。
     * 和 [book] 区分：那个是「词书」tab 用的翻开书。
     */
    val bookClosed: ImageVector by lazy {
        vikiIcon(
            "viki_book_closed",
            24f,
            listOf(
                SvgPath("M6 4.5h11.5a1.5 1.5 0 0 1 1.5 1.5v13.5H7.5A1.5 1.5 0 0 1 6 18V4.5z", stroke = 1.7f),
                SvgPath("M9.6 4.5v15", stroke = 1.5f),
                SvgPath("M15.2 4.5v5.2l-1.7-1.4-1.7 1.4V4.5", stroke = 1.5f),
            ),
        )
    }

    /** 循环箭头（设计稿 01 首页「复习」入口） */
    val refresh: ImageVector by lazy {
        vikiIcon(
            "viki_refresh",
            24f,
            listOf(
                SvgPath("M20 12a8 8 0 1 1-2.4-5.7", stroke = 1.8f),
                SvgPath("M20 3.6v4.8h-4.8", stroke = 1.8f),
            ),
        )
    }

    /** 带勾的写字板（设计稿 01 首页「小测」入口） */
    val clipboard: ImageVector by lazy {
        vikiIcon(
            "viki_clipboard",
            24f,
            listOf(
                SvgPath(
                    "M8.8 5.4H7.5A1.5 1.5 0 0 0 6 6.9v12.6A1.5 1.5 0 0 0 7.5 21h9a1.5 1.5 0 0 0 1.5-1.5V6.9a1.5 1.5 0 0 0-1.5-1.5h-1.3",
                    stroke = 1.7f,
                ),
                SvgPath("M9.2 3.8h5.6v3.2H9.2z", stroke = 1.6f),
                SvgPath("M9.2 13.1l2 2 3.8-3.9", stroke = 1.9f),
            ),
        )
    }

    val flame: ImageVector by lazy {
        vikiIcon(
            "viki_flame",
            24f,
            listOf(
                SvgPath(
                    "M12 21.2c4 0 6.6-2.5 6.6-6 0-2.5-1.3-4.3-2.7-5.9-.6 1.1-1.3 1.8-2.2 2.2.2-2.7-.9-5.4-3.4-7.4.1 2.7-1.4 4-2.6 5.6-.9 1.2-1.8 2.7-1.8 4.6 0 4.4 2.7 6.9 6.1 6.9z",
                    filled = true,
                ),
            ),
        )
    }
    val star: ImageVector by lazy {
        vikiIcon(
            "viki_star",
            24f,
            listOf(SvgPath("M12 3.5l2.6 5.6 6.1.7-4.6 4.1 1.3 6-5.4-3.1-5.4 3.1 1.3-6-4.6-4.1 6.1-.7z", stroke = 1.7f)),
        )
    }
    val starFilled: ImageVector by lazy {
        vikiIcon(
            "viki_star_filled",
            24f,
            listOf(SvgPath("M12 3.5l2.6 5.6 6.1.7-4.6 4.1 1.3 6-5.4-3.1-5.4 3.1 1.3-6-4.6-4.1 6.1-.7z", filled = true)),
        )
    }
    val back: ImageVector by lazy {
        vikiIcon("viki_back", 24f, listOf(SvgPath("M15 5l-7 7 7 7", stroke = 2.2f)))
    }
    val chevron: ImageVector by lazy {
        vikiIcon("viki_chevron", 24f, listOf(SvgPath("M9 5l7 7-7 7", stroke = 2.2f)))
    }
    val close: ImageVector by lazy {
        vikiIcon("viki_close", 24f, listOf(SvgPath("M7 7l10 10M17 7L7 17", stroke = 2.2f)))
    }
    val check: ImageVector by lazy {
        vikiIcon("viki_check", 24f, listOf(SvgPath("M5 12.8l4.6 4.4L19 6.6", stroke = 2.6f)))
    }
    val plus: ImageVector by lazy {
        vikiIcon("viki_plus", 24f, listOf(SvgPath("M12 5v14M5 12h14", stroke = 2.4f)))
    }
    val moon: ImageVector by lazy {
        vikiIcon("viki_moon", 24f, listOf(SvgPath("M20 14.5A8.5 8.5 0 0 1 9.5 4 8.6 8.6 0 1 0 20 14.5z", stroke = 1.7f)))
    }
    val lock: ImageVector by lazy {
        vikiIcon(
            "viki_lock",
            24f,
            listOf(
                SvgPath("M5.5 10.5h13a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z", stroke = 1.7f),
                SvgPath("M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5", stroke = 1.7f),
            ),
        )
    }

    // ---------- 32 网格：贴纸类
    val sprout: ImageVector by lazy {
        vikiIcon(
            "viki_sprout",
            32f,
            listOf(
                SvgPath("M16 27V15", stroke = 2.4f),
                SvgPath("M16 16c0-5.6 3.4-9 9.4-9.4C25.4 12.4 22 16 16 16z", filled = true, stroke = 2.2f, fillAlpha = 0.22f),
                SvgPath("M16 19.5c0-4.6-2.9-7.4-7.9-7.7C8.1 16 11 19.5 16 19.5z", filled = true, stroke = 2.2f, fillAlpha = 0.22f),
                SvgPath("M11.4 27h9.2", stroke = 2.2f),
            ),
        )
    }
    val hourglass: ImageVector by lazy {
        vikiIcon(
            "viki_hourglass",
            32f,
            listOf(
                SvgPath("M9 4h14M9 28h14", stroke = 2.4f),
                SvgPath("M10.4 4.6v3.1c0 3.2 5.6 5.4 5.6 8.3 0 2.9-5.6 5.1-5.6 8.3v3.1", stroke = 2.3f),
                SvgPath("M21.6 4.6v3.1c0 3.2-5.6 5.4-5.6 8.3 0 2.9 5.6 5.1 5.6 8.3v3.1", stroke = 2.3f),
                SvgPath("M13.1 9.6h5.8c-.8 1.9-2.1 3-2.9 3.7-.8-.7-2.1-1.8-2.9-3.7z", filled = true, fillAlpha = 0.30f),
                SvgPath("M13.1 22.4h5.8c-.8-1.9-2.1-3-2.9-3.7-.8.7-2.1 1.8-2.9 3.7z", filled = true, fillAlpha = 0.22f),
            ),
        )
    }
    val pencil: ImageVector by lazy {
        vikiIcon(
            "viki_pencil",
            32f,
            listOf(
                SvgPath(
                    "M6.2 25.8l1.1-5.3 12-12a2.4 2.4 0 0 1 3.4 0l1.5 1.5a2.4 2.4 0 0 1 0 3.4l-12 12-6 1.4z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.18f,
                ),
                SvgPath("M8.4 18.6l5 5M17.6 10.4l4.7 4.7", stroke = 2.2f),
            ),
        )
    }
    val search: ImageVector by lazy {
        vikiIcon(
            "viki_search",
            32f,
            listOf(
                SvgPath("M14 5.6a8.4 8.4 0 1 0 0 16.8 8.4 8.4 0 0 0 0-16.8z", stroke = 2.6f),
                SvgPath("M20.4 20.4 27 27", stroke = 2.8f),
            ),
        )
    }
    val wrong: ImageVector by lazy {
        vikiIcon(
            "viki_wrong",
            32f,
            listOf(
                SvgPath(
                    "M7 6.4A1.6 1.6 0 0 1 8.6 4.8h14.8a1.6 1.6 0 0 1 1.6 1.6v18.4a1.6 1.6 0 0 1-1.6 1.6H8.6A1.6 1.6 0 0 1 7 24.8z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.16f,
                ),
                SvgPath("M7 10.4h5.4M7 14.6h5.4M7 18.8h5.4", stroke = 2f, strokeAlpha = 0.55f),
                SvgPath("M17.6 11.2l5.4 5.4M23 11.2l-5.4 5.4", stroke = 2.6f),
            ),
        )
    }
    val fav: ImageVector by lazy {
        vikiIcon(
            "viki_fav",
            32f,
            listOf(
                SvgPath(
                    "M6.4 5.6A1.6 1.6 0 0 1 8 4h16a1.6 1.6 0 0 1 1.6 1.6v22.2L16 22.2l-9.6 5.6z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.14f,
                ),
                SvgPath("M16 8.6l1.9 3.9 4.3.6-3.1 3 .7 4.3-3.8-2-3.8 2 .7-4.3-3.1-3 4.3-.6z", filled = true),
            ),
        )
    }
    val speaker: ImageVector by lazy {
        vikiIcon(
            "viki_speaker",
            32f,
            listOf(
                SvgPath(
                    "M6 12.6h4.2L16 7.4v17.2l-5.8-5.2H6z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.2f,
                ),
                SvgPath("M20 11.6c1.9 1.2 3 3 3 4.9s-1.1 3.7-3 4.9", stroke = 2.2f),
                SvgPath("M23.4 8.2c3 2 4.6 4.9 4.6 8.3s-1.6 6.3-4.6 8.3", stroke = 2.2f),
            ),
        )
    }
    val badge: ImageVector by lazy {
        vikiIcon(
            "viki_badge",
            32f,
            listOf(
                SvgPath("M16 5a8 8 0 1 0 0 16 8 8 0 0 0 0-16z", filled = true, stroke = 2.2f, fillAlpha = 0.16f),
                SvgPath("M11.4 19.6L9 28l7-3.6L23 28l-2.4-8.4", stroke = 2.2f),
                SvgPath("M16 8.8l1.5 3.1 3.4.5-2.5 2.4.6 3.4-3-1.6-3 1.6.6-3.4-2.5-2.4 3.4-.5z", filled = true),
            ),
        )
    }
    val clock: ImageVector by lazy {
        vikiIcon(
            "viki_clock",
            32f,
            listOf(
                SvgPath("M16 5a11 11 0 1 0 0 22 11 11 0 0 0 0-22z", filled = true, stroke = 2.4f, fillAlpha = 0.12f),
                SvgPath("M16 9.5V16l4.4 2.6", stroke = 2.4f),
            ),
        )
    }
    val sun: ImageVector by lazy {
        vikiIcon(
            "viki_sun",
            32f,
            listOf(
                SvgPath("M16 10a6 6 0 1 0 0 12 6 6 0 0 0 0-12z", filled = true, stroke = 2.2f, fillAlpha = 0.18f),
                SvgPath(
                    "M16 4v3M16 25v3M4 16h3M25 16h3M7.5 7.5l2.1 2.1M22.4 22.4l2.1 2.1M24.5 7.5l-2.1 2.1M9.6 22.4l-2.1 2.1",
                    stroke = 2.2f,
                ),
            ),
        )
    }
    val grid: ImageVector by lazy {
        vikiIcon(
            "viki_grid",
            32f,
            listOf(
                SvgPath(
                    "M7.8 6h4.2a2.2 2.2 0 0 1 2.2 2.2v4.2a2.2 2.2 0 0 1-2.2 2.2H7.8a2.2 2.2 0 0 1-2.2-2.2V8.2A2.2 2.2 0 0 1 7.8 6z",
                    stroke = 2.2f,
                ),
                SvgPath(
                    "M20 6h4.2a2.2 2.2 0 0 1 2.2 2.2v4.2a2.2 2.2 0 0 1-2.2 2.2H20a2.2 2.2 0 0 1-2.2-2.2V8.2A2.2 2.2 0 0 1 20 6z",
                    stroke = 2.2f,
                ),
                SvgPath(
                    "M7.8 17.4h4.2a2.2 2.2 0 0 1 2.2 2.2v4.2a2.2 2.2 0 0 1-2.2 2.2H7.8a2.2 2.2 0 0 1-2.2-2.2v-4.2a2.2 2.2 0 0 1 2.2-2.2z",
                    stroke = 2.2f,
                ),
                SvgPath(
                    "M20 17.4h4.2a2.2 2.2 0 0 1 2.2 2.2v4.2a2.2 2.2 0 0 1-2.2 2.2H20a2.2 2.2 0 0 1-2.2-2.2v-4.2a2.2 2.2 0 0 1 2.2-2.2z",
                    stroke = 2.2f,
                ),
            ),
        )
    }
    val syllable: ImageVector by lazy {
        vikiIcon(
            "viki_syllable",
            32f,
            listOf(
                SvgPath(
                    "M7.2 7h6.6a2.2 2.2 0 0 1 2.2 2.2v.6a2.2 2.2 0 0 1-2.2 2.2H7.2A2.2 2.2 0 0 1 5 9.8v-.6A2.2 2.2 0 0 1 7.2 7z",
                    filled = true,
                    stroke = 2f,
                    fillAlpha = 0.2f,
                ),
                SvgPath(
                    "M20.2 7H25a2.2 2.2 0 0 1 2.2 2.2v.6A2.2 2.2 0 0 1 25 12h-4.8a2.2 2.2 0 0 1-2.2-2.2v-.6A2.2 2.2 0 0 1 20.2 7z",
                    stroke = 2f,
                ),
                SvgPath(
                    "M7.2 14h3.6a2.2 2.2 0 0 1 2.2 2.2v.6a2.2 2.2 0 0 1-2.2 2.2H7.2A2.2 2.2 0 0 1 5 16.8v-.6A2.2 2.2 0 0 1 7.2 14z",
                    stroke = 2f,
                ),
                SvgPath(
                    "M16 14h11a2.2 2.2 0 0 1 2.2 2.2v.6a2.2 2.2 0 0 1-2.2 2.2H16a2.2 2.2 0 0 1-2.2-2.2v-.6A2.2 2.2 0 0 1 16 14z",
                    filled = true,
                    stroke = 2f,
                    fillAlpha = 0.2f,
                ),
                SvgPath(
                    "M7.2 21h4.8a2.2 2.2 0 0 1 2.2 2.2v.6A2.2 2.2 0 0 1 12 26H7.2A2.2 2.2 0 0 1 5 23.8v-.6A2.2 2.2 0 0 1 7.2 21z",
                    stroke = 2f,
                ),
                SvgPath(
                    "M18.2 21H25a2.2 2.2 0 0 1 2.2 2.2v.6A2.2 2.2 0 0 1 25 26h-6.8a2.2 2.2 0 0 1-2.2-2.2v-.6A2.2 2.2 0 0 1 18.2 21z",
                    stroke = 2f,
                ),
            ),
        )
    }
    val shuffle: ImageVector by lazy {
        vikiIcon(
            "viki_shuffle",
            32f,
            listOf(
                SvgPath(
                    "M7.4 6h5.2a2.4 2.4 0 0 1 2.4 2.4v4.2A2.4 2.4 0 0 1 12.6 15H7.4A2.4 2.4 0 0 1 5 12.6V8.4A2.4 2.4 0 0 1 7.4 6z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.16f,
                ),
                SvgPath(
                    "M19.4 6h5.2A2.4 2.4 0 0 1 27 8.4v4.2a2.4 2.4 0 0 1-2.4 2.4h-5.2a2.4 2.4 0 0 1-2.4-2.4V8.4A2.4 2.4 0 0 1 19.4 6z",
                    stroke = 2.2f,
                ),
                SvgPath(
                    "M7.4 18h5.2A2.4 2.4 0 0 1 15 20.4v5.2A2.4 2.4 0 0 1 12.6 28H7.4A2.4 2.4 0 0 1 5 25.6v-5.2A2.4 2.4 0 0 1 7.4 18z",
                    stroke = 2.2f,
                ),
                SvgPath(
                    "M19.4 18h5.2a2.4 2.4 0 0 1 2.4 2.4v5.2a2.4 2.4 0 0 1-2.4 2.4h-5.2a2.4 2.4 0 0 1-2.4-2.4v-5.2A2.4 2.4 0 0 1 19.4 18z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.16f,
                ),
            ),
        )
    }

    /** 看图选词：相框内一幅小山水（§6.5 自绘，32 网格） */
    val picture: ImageVector by lazy {
        vikiIcon(
            "viki_picture",
            32f,
            listOf(
                SvgPath(
                    "M7.6 6h16.8A2.6 2.6 0 0 1 27 8.6v14.8a2.6 2.6 0 0 1-2.6 2.6H7.6A2.6 2.6 0 0 1 5 23.4V8.6A2.6 2.6 0 0 1 7.6 6z",
                    stroke = 2.2f,
                ),
                SvgPath("M9.5 21l6-7 4 4.6 3-3.2 3 5.6z", filled = true, stroke = 2.2f, fillAlpha = 0.16f),
                SvgPath("M11.8 11.2a1.5 1.5 0 1 0 0 .1z", filled = true, fillAlpha = 0.35f),
            ),
        )
    }
    val leaf: ImageVector by lazy {
        vikiIcon(
            "viki_leaf",
            32f,
            listOf(
                SvgPath("M25 6C15 6 7 11 7 20c0 3 2 5 5 5 9 0 13-8 13-19z", filled = true, stroke = 2.2f, fillAlpha = 0.16f),
                SvgPath("M8 27C11 20 16 15 23 11", stroke = 2.2f),
            ),
        )
    }
    val copy: ImageVector by lazy {
        vikiIcon(
            "viki_copy",
            32f,
            listOf(
                SvgPath(
                    "M10.6 8h13.8a2.6 2.6 0 0 1 2.6 2.6v13.8a2.6 2.6 0 0 1-2.6 2.6H10.6A2.6 2.6 0 0 1 8 24.4V10.6A2.6 2.6 0 0 1 10.6 8z",
                    filled = true,
                    stroke = 2.2f,
                    fillAlpha = 0.12f,
                ),
                SvgPath("M12 8V6.4A1.4 1.4 0 0 1 13.4 5H24a1.4 1.4 0 0 1 1.4 1.4V21", stroke = 2.2f),
            ),
        )
    }
    val minus: ImageVector by lazy {
        vikiIcon(
            "viki_minus",
            32f,
            listOf(
                SvgPath("M16 5.5a10.5 10.5 0 1 0 0 21 10.5 10.5 0 0 0 0-21z", stroke = 2.2f),
                SvgPath("M11 16h10", stroke = 2.4f),
            ),
        )
    }
}
