// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：成就徽章体系。
//
// 设计口径：
// - 八个维度：原有七个维度各三档（Ⅰ/Ⅱ/Ⅲ），另加「跟读」维度 5 枚，共 26 枚；
// - 判定全部由本地统计算出，不联网；
// - 一旦点亮就**永久保留**（写 prefs 集合 viki_badges），连续打卡断了也不会把已得的勋章收回。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.preference.PreferenceManager

/** 一档徽章：同一个维度下分 1/2/3 级 */
data class VikiBadge(
    val id: String,
    val group: String,
    val tier: Int,
    val title: String,
    val desc: String,
    val target: Int,
    /** true = 越小越好（速度类），进度条与达标判定都要反过来算 */
    val lowerIsBetter: Boolean = false,
    /** 当前进度值（用于展示「62 / 200」和判定是否达标） */
    val current: (VikiStats) -> Int,
) {
    /** 是否达标：越大越好走 ≥ target，越小越好走 ≤ target（0 视为还没数据） */
    fun reached(stats: VikiStats): Boolean {
        val v = current(stats)
        return if (lowerIsBetter) v > 0 && v <= target else v >= target
    }
}

private const val KEY_UNLOCKED = "viki_badges"

/** 维度顺序 + 展示名（报告页与徽章页共用） */
val VIKI_BADGE_GROUPS: List<String> =
    listOf("坚持", "学习天数", "掌握词量", "答题总量", "学习时长", "准确", "速度", "跟读")

/** 26 枚徽章定义（目标值即达标线） */
val VIKI_BADGES: List<VikiBadge> =
    buildList {
        // 1. 坚持：连续达标天数（今天把目标过完才算一天；Ⅰ 档 2 天，新用户一周内就能拿到第一枚）
        add(VikiBadge("streak1", "坚持", 1, "两天不掉队", "连续达标 2 天", 2) { it.streakDays })
        add(VikiBadge("streak2", "坚持", 2, "一周不断", "连续达标 7 天", 7) { it.streakDays })
        add(VikiBadge("streak3", "坚持", 3, "雷打不动", "连续达标 30 天", 30) { it.streakDays })
        // 2. 学习天数：累计有作答的天数
        add(VikiBadge("days1", "学习天数", 1, "学了三天", "累计学习 3 天", 3) { it.studyDays })
        add(VikiBadge("days2", "学习天数", 2, "累计三十天", "累计学习 30 天", 30) { it.studyDays })
        add(VikiBadge("days3", "学习天数", 3, "学海无涯", "累计学习 100 天", 100) { it.studyDays })
        // 3. 掌握词量：间隔 ≥ 21 天的卡（进入长时记忆）
        add(VikiBadge("master1", "掌握词量", 1, "十个词", "掌握 10 个词", 10) { it.masteredCards })
        add(VikiBadge("master2", "掌握词量", 2, "五十词", "掌握 50 个词", 50) { it.masteredCards })
        add(VikiBadge("master3", "掌握词量", 3, "两百词库", "掌握 200 个词", 200) { it.masteredCards })
        // 4. 答题总量：累计作答次数
        add(VikiBadge("total1", "答题总量", 1, "三十题起步", "累计答题 30 题", 30) { it.totalAnswered })
        add(VikiBadge("total2", "答题总量", 2, "五百题", "累计答题 500 题", 500) { it.totalAnswered })
        add(VikiBadge("total3", "答题总量", 3, "两千题", "累计答题 2000 题", 2000) { it.totalAnswered })
        // 5. 学习时长：累计计分分钟（WordReport 的 daysec_ 汇总）
        add(VikiBadge("time1", "学习时长", 1, "十分钟", "累计学习 10 分钟", 10) { it.totalMinutes })
        add(VikiBadge("time2", "学习时长", 2, "一小时", "累计学习 60 分钟", 60) { it.totalMinutes })
        add(VikiBadge("time3", "学习时长", 3, "五小时", "累计学习 300 分钟", 300) { it.totalMinutes })
        // 6. 准确：累计答对题数（ease > 1 的作答，排除手动改到期）
        add(VikiBadge("right1", "准确", 1, "答对 50 题", "累计答对 50 题", 50) { it.totalCorrect })
        add(VikiBadge("right2", "准确", 2, "答对 200 题", "累计答对 200 题", 200) { it.totalCorrect })
        add(VikiBadge("right3", "准确", 3, "答对 500 题", "累计答对 500 题", 500) { it.totalCorrect })
        // 7. 速度：最快的一组里「平均每题」的秒数，越小越好。
        //    组大小是设置项（默认 7，可改 3~30），所以阈值按「每题」给，不写死整组多少题：
        //    原来写「6 分钟内学完一组 10 题」在设成 7 词一组时根本不成立。
        add(
            VikiBadge("fast1", "速度", 1, "一题半分钟", "学完一组，平均每题在 36 秒内", 36, lowerIsBetter = true) {
                it.fastestGroupSec
            },
        )
        add(
            VikiBadge("fast2", "速度", 2, "一题二十七秒", "学完一组，平均每题在 27 秒内", 27, lowerIsBetter = true) {
                it.fastestGroupSec
            },
        )
        add(
            VikiBadge("fast3", "速度", 3, "一题十八秒", "学完一组，平均每题在 18 秒内", 18, lowerIsBetter = true) {
                it.fastestGroupSec
            },
        )
        // 8. 跟读：只统计 DONE（跳过 / 没听到声音不计），按「学习日 + 题目」去重
        add(VikiBadge("pron1", "跟读", 1, "第一次开口", "完成第 1 次跟读", 1) { it.pronDoneTotal })
        add(VikiBadge("pronPerfect", "跟读", 1, "发音新星", "首次拿到 Perfect（90 分及以上）", 1) { it.pronPerfectTotal })
        add(VikiBadge("pron20", "跟读", 2, "跟读小蜜蜂", "累计完成 20 次跟读", 20) { it.pronDoneTotal })
        add(VikiBadge("pronStreak", "跟读", 2, "连续跟读", "连续 3 天有跟读", 3) { it.pronStreakDays })
        add(VikiBadge("pronSentence5", "跟读", 3, "例句高手", "例句跟读 5 次达到 Great 及以上", 5) { it.pronSentenceGreatTotal })
    }

/** 按 id 取定义 */
fun vikiBadgeOf(id: String): VikiBadge? = VIKI_BADGES.firstOrNull { it.id == id }

/** 读已点亮的徽章 id（永久集合） */
fun unlockedBadges(ctx: Context): Set<String> =
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .getStringSet(KEY_UNLOCKED, emptySet())
        ?.toSet()
        ?: emptySet()

/**
 * 用当前统计刷新一次解锁集合：新达标的并进去，旧的一律保留（不回收）。
 *
 * @return 更新后的完整解锁集合
 */
fun refreshBadges(
    ctx: Context,
    stats: VikiStats,
): Set<String> {
    val old = unlockedBadges(ctx)
    val now = VIKI_BADGES.filter { it.reached(stats) }.map { it.id }.toSet()
    val merged = old + now
    if (merged.size != old.size) {
        PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .edit()
            .putStringSet(KEY_UNLOCKED, merged)
            .apply()
    }
    return merged
}
