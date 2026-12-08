package com.ichi2.anki.viki.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.ichi2.anki.viki.ui.TabPath
import com.ichi2.anki.viki.ui.tabGlyph

/**
 * 首页四格 + 词本入口的双色图标（2026-12-08，用户选定「第 1 组：实心 + 深描边」）。
 *
 * 画法与底栏 [VikiTabIcons] 完全同源：三层叠画 —— fill（浅/主色实心）+ line（深一档描边和深色块）
 * + detail（白色细节）。所有主体统一装在 3..21 的 18×18 方格（圆角 3.6、描边 2.1），
 * 避免出现「有的细细长长」的比例不齐。
 */
object VikiEntryIcons {
    private const val STROKE = 2.1f
    private const val DETAIL_STROKE = 2.1f

    // 圆角方体（18×18，圆角 3.6）
    private const val BODY =
        "M6.60 3.00 H17.40 Q21.00 3.00 21.00 6.60 V17.40 Q21.00 21.00 17.40 21.00 H6.60 Q3.00 21.00 " +
            "3.00 17.40 V6.60 Q3.00 3.00 6.60 3.00 Z"

    // 板夹（略矮，顶部留给夹子）
    private const val CLIP =
        "M6.60 5.20 H17.40 Q21.00 5.20 21.00 8.80 V17.20 Q21.00 20.80 17.40 20.80 H6.60 Q3.00 20.80 " +
            "3.00 17.20 V8.80 Q3.00 5.20 6.60 5.20 Z"

    private const val CLIP_TAB =
        "M10.60 2.00 H13.40 Q15.20 2.00 15.20 3.80 V5.20 Q15.20 7.00 13.40 7.00 H10.60 Q8.80 7.00 " +
            "8.80 5.20 V3.80 Q8.80 2.00 10.60 2.00 Z"

    // 错题本的左侧装订条
    private const val SPINE =
        "M4.20 3.40 H5.20 Q6.40 3.40 6.40 4.60 V19.40 Q6.40 20.60 5.20 20.60 H4.20 Q3.00 20.60 " +
            "3.00 19.40 V4.60 Q3.00 3.40 4.20 3.40 Z"

    private const val CLOCK_OUT =
        "M3.40 12.00 a8.60 8.60 0 1 1 17.20 0 a8.60 8.60 0 1 1 -17.20 0Z"

    private const val CLOCK_IN =
        "M6.60 12.00 a5.40 5.40 0 1 1 10.80 0 a5.40 5.40 0 1 1 -10.80 0Z"

    /** 翻开书（我的词本）：两页 + 中缝，底边带一点翻书的弧。 */
    private const val BOOK =
        "M3 6.6C3 5.2 4.1 4.7 5.4 4.9L10.6 5.9C11.3 6.0 11.7 6.3 12 6.7C12.3 6.3 12.7 6.0 13.4 " +
            "5.9L18.6 4.9C19.9 4.7 21 5.2 21 6.6V17.6C21 19.0 19.9 19.5 18.6 19.1L13.5 18.1C12.8 " +
            "18.0 12.4 18.3 12 18.7C11.6 18.3 11.2 18.0 10.5 18.1L5.4 19.1C4.1 19.5 3 19.0 3 17.6Z"

    private const val BOOK_MARK = "M13.5 6.1L16.4 6.6V13.2L14.95 11.7L13.5 13.1Z"

    val newWord: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_entry_new", listOf(TabPath(BODY, filled = true))),
            line = tabGlyph("viki_entry_new_line", listOf(TabPath(BODY, stroke = STROKE))),
            detail =
                tabGlyph(
                    "viki_entry_new_detail",
                    listOf(TabPath("M7.6 8.2 H16.4 M7.6 12 H16.4 M7.6 15.8 H16.4", stroke = DETAIL_STROKE)),
                ),
        )
    }

    /** 今天到期：表盘（白脸 + 深色指针），不用「钟摆」那条多余的尾巴。 */
    val due: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_entry_due", listOf(TabPath(CLOCK_OUT, filled = true))),
            detail = tabGlyph("viki_entry_due_detail", listOf(TabPath(CLOCK_IN, filled = true))),
            line =
                tabGlyph(
                    "viki_entry_due_line",
                    listOf(
                        TabPath(CLOCK_OUT, stroke = STROKE),
                        TabPath("M12 12 V7.4 M12 12 H15.6", stroke = 1.9f),
                    ),
                ),
        )
    }

    val quiz: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_entry_quiz", listOf(TabPath(CLIP, filled = true))),
            line =
                tabGlyph(
                    "viki_entry_quiz_line",
                    listOf(
                        TabPath(CLIP_TAB, filled = true),
                        TabPath(CLIP, stroke = STROKE),
                        TabPath(CLIP_TAB, stroke = STROKE),
                    ),
                ),
            detail = tabGlyph("viki_entry_quiz_detail", listOf(TabPath("M6.9 13.0 L10.3 16.4 L17.2 9.2", stroke = 2.6f))),
        )
    }

    val wrong: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_entry_wrong", listOf(TabPath(BODY, filled = true))),
            line =
                tabGlyph(
                    "viki_entry_wrong_line",
                    listOf(TabPath(SPINE, filled = true), TabPath(BODY, stroke = STROKE)),
                ),
            detail =
                tabGlyph(
                    "viki_entry_wrong_detail",
                    listOf(TabPath("M10.2 9.4 L16.4 15.8 M16.4 9.4 L10.2 15.8", stroke = 2.4f)),
                ),
        )
    }

    /** 我的词本：与底栏「词书」同一套书形，只换色。 */
    val library: VikiTabGlyph by lazy {
        VikiTabGlyph(
            fill = tabGlyph("viki_entry_library", listOf(TabPath(BOOK, filled = true))),
            line = tabGlyph("viki_entry_library_line", listOf(TabPath(BOOK, stroke = STROKE))),
            detail = tabGlyph("viki_entry_library_detail", listOf(TabPath(BOOK_MARK, filled = true))),
        )
    }

}
