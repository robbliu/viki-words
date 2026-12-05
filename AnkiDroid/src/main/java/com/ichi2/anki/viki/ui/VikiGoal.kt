// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：每日学习目标（2026-12-04 口径）
//
// 目标 = 今天到期要复习的词（最多 R 个）+ 今天该学的新词（N 个），以"过完这些词"为达标；
// 学多久只记录、不考核。连续天数按"达标天数"算，不是"打开过 App 的天数"。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.preference.PreferenceManager

/** 每天新词目标（个），默认 1 组 = 7 */
const val VIKI_GOAL_NEW_KEY = "viki_goal_new"
const val VIKI_GOAL_NEW_DEFAULT = 7

/** 每天复习上限（个），0 = 不限；默认 20 */
const val VIKI_GOAL_REVIEW_KEY = "viki_goal_review"
const val VIKI_GOAL_REVIEW_DEFAULT = 20

private const val GOAL_MET_PREFIX = "goalmet_"

fun vikiGoalNew(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_GOAL_NEW_KEY, VIKI_GOAL_NEW_DEFAULT)
    }.getOrDefault(VIKI_GOAL_NEW_DEFAULT).coerceAtLeast(1)

fun vikiGoalReview(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_GOAL_REVIEW_KEY, VIKI_GOAL_REVIEW_DEFAULT)
    }.getOrDefault(VIKI_GOAL_REVIEW_DEFAULT).coerceAtLeast(0)

/**
 * 时长估算的统一口径（首页两格「约 N 分钟」与学习卡「今天还剩 N 分钟」共用）：
 * 新词 45 秒、复习 30 秒。两处若各写一套常量，同一天同一批词会给出两个数。
 */
const val VIKI_ETA_SEC_NEW = 45
const val VIKI_ETA_SEC_REVIEW = 30

/** 按词类分别估时，向上取整到分钟；0 个词给 0 分钟 */
fun etaMinutesFor(
    newWords: Int,
    revWords: Int,
): Int {
    val sec = newWords.coerceAtLeast(0) * VIKI_ETA_SEC_NEW + revWords.coerceAtLeast(0) * VIKI_ETA_SEC_REVIEW
    if (sec <= 0) return 0
    return (sec + 59) / 60
}

/**
 * 今日目标进度快照。
 *
 * - [newTarget] 今天该学的新词数，[newDone] 今天实际答过的新卡数（可能超额，显示 8 / 7 没关系）
 * - [revTarget] 今天要复习的词数（到期数封顶到设置里的上限），[revDone] 今天已复习数
 * - [total] = newTarget + revTarget：今天要"过完"的词总量
 * - [netLearned] 今天真正学会的新词数（新卡今天答对 ≥2 次），只作展示、不设目标
 */
data class VikiGoalPlan(
    val newDone: Int,
    val newTarget: Int,
    val revDone: Int,
    val revTarget: Int,
    val netLearned: Int,
) {
    val total: Int get() = newTarget + revTarget

    /** 计入进度时超额不封顶（8 / 7 满了就是满） */
    val done: Int get() = minOf(newDone, newTarget) + minOf(revDone, revTarget)

    val remaining: Int get() = (total - done).coerceAtLeast(0)

    val percent: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)

    val met: Boolean get() = total > 0 && done >= total

    /** 今天没有任何待办（词书学完 / 刚开学都是这种） */
    val empty: Boolean get() = total <= 0
}

fun vikiGoalPlan(
    ctx: Context,
    stats: VikiStats?,
): VikiGoalPlan? {
    if (stats == null) return null
    val newTarget = vikiGoalNew(ctx)
    val revCap = vikiGoalReview(ctx)
    val revAll = stats.dueLrn + stats.dueRev + stats.todayRev
    val revTarget = if (revCap <= 0) revAll else minOf(revCap, revAll)
    return VikiGoalPlan(
        newDone = stats.todayNew,
        newTarget = newTarget,
        revDone = minOf(stats.todayRev, revTarget),
        revTarget = revTarget,
        netLearned = stats.todayNetLearned,
    )
}

/** 达标日记一笔（只写不清，撤销不了：今天完成过就算完成） */
fun markGoalMet(
    ctx: Context,
    dateKey: String,
    met: Boolean,
) {
    if (!met) return
    runCatching {
        PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .edit()
            .putBoolean(GOAL_MET_PREFIX + dateKey, true)
            .apply()
    }
}

/**
 * 连续达标天数。今天还没达标时从昨天往前数，所以白天不显示 0；
 * 今天达标就含今天。最多往回看 400 天。
 */
fun goalStreakDays(
    ctx: Context,
    todayKey: String,
    todayMet: Boolean,
    daysAgoKey: (Int) -> String,
): Int {
    val prefs = runCatching { PreferenceManager.getDefaultSharedPreferences(ctx) }.getOrNull() ?: return 0
    var streak = 0
    var start = if (todayMet) 0 else 1
    while (start <= 400) {
        val key = GOAL_MET_PREFIX + daysAgoKey(start)
        if (!prefs.getBoolean(key, false)) break
        streak++
        start++
    }
    if (streak == 0) return 0
    return streak
}

/** 设置里改目标后，首页/徽章读到的都是新值；不需要额外刷新逻辑。 */
fun setVikiGoalNew(
    ctx: Context,
    value: Int,
) {
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .edit()
        .putInt(VIKI_GOAL_NEW_KEY, value.coerceAtLeast(1))
        .apply()
}

fun setVikiGoalReview(
    ctx: Context,
    value: Int,
) {
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .edit()
        .putInt(VIKI_GOAL_REVIEW_KEY, value.coerceAtLeast(0))
        .apply()
}
