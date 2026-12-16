// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：统一学习日口径（#81，2026-12-16 与守护端约定）
package com.ichi2.anki.viki

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 学习日口径：日界 = 内核 `dayCutoff`（默认 04:00）。
 *
 * 学习日窗口 [起点 04:00, 次日 04:00)。`dayKey` 取**学习日起始日期**：
 * 例 `2026-12-15` 表示 12-15 04:00 ～ 12-16 04:00（不是结束日期）。
 * 守护端 / 云端按这个 key 直接记账与展示，不再用本地自然日重算。
 *
 * 为什么这里能脱离 Collection 算：Viki 未暴露 cutoff 小时设置，与内核默认 4 点一致；
 * 本工具用本地时钟 + 固定 cutoff 小时推算。有 col 的统计链路（VikiStats 等）
 * 仍以 `sched.dayCutoff` 为准，两条路径在默认 4 点下结果一致。
 */
object VikiDay {
    private const val CUTOFF_HOUR = 4
    private const val DAY_MS = 86_400_000L
    private val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** 当前学习日起点毫秒（04:00）。 */
    fun learningStartMs(now: Long = System.currentTimeMillis()): Long {
        val cutoff =
            Calendar
                .getInstance()
                .apply {
                    timeInMillis = now
                    set(Calendar.HOUR_OF_DAY, CUTOFF_HOUR)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
        // now 还没到今天 04:00 → 属于前一个学习日（起点昨天 04:00）；否则起点今天 04:00
        return if (now < cutoff) cutoff - DAY_MS else cutoff
    }

    /** 学习日 dayKey = 起始日期 `yyyy-MM-dd`。 */
    fun learningDayKey(now: Long = System.currentTimeMillis()): String = fmt.format(Date(learningStartMs(now)))

    /** 往前数 [ago] 个学习日的 dayKey（ago=0 今天，1 昨天，依此类推）。 */
    fun dayKeyAgo(
        ago: Int,
        now: Long = System.currentTimeMillis(),
    ): String = fmt.format(Date(learningStartMs(now) - ago * DAY_MS))
}
