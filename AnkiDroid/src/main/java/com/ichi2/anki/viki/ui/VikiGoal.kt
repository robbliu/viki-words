// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：每日学习目标（2026-12-04 口径）
//
// 目标 = 今天到期要复习的词（最多 R 个）+ 今天该学的新词（N 个），以"过完这些词"为达标；
// 学多久只记录、不考核。连续天数按"达标天数"算，不是"打开过 App 的天数"。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.preference.PreferenceManager
import com.ichi2.anki.report.WordReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 每天新词目标（个），默认 1 组 = 7 */
const val VIKI_GOAL_NEW_KEY = "viki_goal_new"
const val VIKI_GOAL_NEW_DEFAULT = 7

/**
 * 每天复习目标（个）——语义是「至少做到这么多」，不是「到此为止」。
 * 达成后继续学是加分项（孩子主动要继续，鼓励）；0 = 不限。
 */
const val VIKI_GOAL_REVIEW_KEY = "viki_goal_review"
const val VIKI_GOAL_REVIEW_DEFAULT = 20

private const val GOAL_MET_PREFIX = "goalmet_"

/**
 * 今天「过过」的词（去重）。目标进度的**唯一口径**，不再从 revlog 行数反推。
 *
 * 为什么换：revlog 一行是「一次作答」，不是「一个词」。新词第二题落的是 learning 行、
 * 补答/回炉也落 learning，全被算成「复习」，结果目标提前达成（详见 UI_SPEC §9.17）。
 * 这里按词记 dayKey，同一个词一天只算一个，跨天自动失效。
 */
private const val DONE_PREFIX = "viki_gdone_"

/** 今天（按设备本地日历日）的键，与达标日记账 `goalmet_` 同构 */
fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

/** 记「这个词今天过了」；同一个词重复调只保留一条 */
fun markWordDone(
    ctx: Context,
    word: String,
) {
    val w = word.trim().lowercase()
    if (w.isEmpty()) return
    runCatching {
        PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .edit()
            .putString(DONE_PREFIX + w, todayKey())
            .apply()
    }
}

/** 今天过了多少个**不同的**词（目标进度） */
fun wordsDoneToday(
    ctx: Context,
    dayKey: String = todayKey(),
): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).all.entries.count { (k, v) ->
            k.startsWith(DONE_PREFIX) && v == dayKey
        }
    }.getOrDefault(0)

/** 这个词今天是不是已经算过了（页面判重、避免重复记账用） */
fun isWordDoneToday(
    ctx: Context,
    word: String,
    dayKey: String = todayKey(),
): Boolean =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getString(DONE_PREFIX + word.trim().lowercase(), null) == dayKey
    }.getOrDefault(false)

fun vikiGoalNew(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_GOAL_NEW_KEY, VIKI_GOAL_NEW_DEFAULT)
    }.getOrDefault(VIKI_GOAL_NEW_DEFAULT).coerceAtLeast(1)

fun vikiGoalReview(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_GOAL_REVIEW_KEY, VIKI_GOAL_REVIEW_DEFAULT)
    }.getOrDefault(VIKI_GOAL_REVIEW_DEFAULT).coerceAtLeast(0)

/**
 * 一组里给新词留的名额（默认 2）：到期卡再多，只要还有新词，一组里至少留这么多给新词，
 * 防止「复习永远清不完，结果一个新词也学不到」。0 = 不保底。
 */
const val VIKI_MIX_NEW_QUOTA_KEY = "viki_mix_new_quota"
const val VIKI_MIX_NEW_QUOTA_DEFAULT = 2

/**
 * 答错后原地补答几次（默认 2，0 = 不补）。只对复习词的产出题（拼写 / 听写）生效：
 * 一次没拼出来不等于不认识，补答时提示递进，补对了不降掌握档。
 */
const val VIKI_ANSWER_RETRY_KEY = "viki_answer_retry"
const val VIKI_ANSWER_RETRY_DEFAULT = 2

/**
 * 当天「额外强制重来」次数（默认 1，0 = 不额外拉回）：答错时除了调度器自己的重学步长
 * （`lapse.delays`）之外，还能把卡强行改到今天到期、再被 7 词组抽到几次。
 * **语义是「额外」，不是「当天总共被考几次」**——孩子当天挨的遍数 =
 * 首答 1 + 补答（最多 2）+ 重学步长自动次数 + 这里的额外次数。
 */
const val VIKI_FORCE_RETRY_KEY = "viki_force_retry"
const val VIKI_FORCE_RETRY_DEFAULT = 1

fun vikiMixNewQuota(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_MIX_NEW_QUOTA_KEY, VIKI_MIX_NEW_QUOTA_DEFAULT)
    }.getOrDefault(VIKI_MIX_NEW_QUOTA_DEFAULT).coerceIn(0, 3)

fun vikiAnswerRetry(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_ANSWER_RETRY_KEY, VIKI_ANSWER_RETRY_DEFAULT)
    }.getOrDefault(VIKI_ANSWER_RETRY_DEFAULT).coerceIn(0, 3)

fun vikiForceRetry(ctx: Context): Int =
    runCatching {
        PreferenceManager.getDefaultSharedPreferences(ctx).getInt(VIKI_FORCE_RETRY_KEY, VIKI_FORCE_RETRY_DEFAULT)
    }.getOrDefault(VIKI_FORCE_RETRY_DEFAULT).coerceIn(0, 3)

fun setVikiForceRetry(
    ctx: Context,
    value: Int,
) {
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .edit()
        .putInt(VIKI_FORCE_RETRY_KEY, value.coerceIn(0, 3))
        .apply()
}

fun setVikiMixNewQuota(
    ctx: Context,
    value: Int,
) {
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .edit()
        .putInt(VIKI_MIX_NEW_QUOTA_KEY, value.coerceIn(0, 3))
        .apply()
}

fun setVikiAnswerRetry(
    ctx: Context,
    value: Int,
) {
    PreferenceManager
        .getDefaultSharedPreferences(ctx)
        .edit()
        .putInt(VIKI_ANSWER_RETRY_KEY, value.coerceIn(0, 3))
        .apply()
}

/**
 * 时长估算的统一口径（首页两格「约 N 分钟」与学习卡「今天还剩 N 分钟」共用）：
 * 新词 45 秒、复习 30 秒。两处若各写一套常量，同一天同一批词会给出两个数。
 */
// 新词 55 秒：卡面 + 两道题（识别 + 轻量输出）；原来 45 秒是按「1 道题」估的，加一道点块拼词约 +10s
const val VIKI_ETA_SEC_NEW = 55
const val VIKI_ETA_SEC_REVIEW = 30

/**
 * 小测单题估时（选择题页签的「约 M 分钟」用）：20 秒。
 * 比学习卡少，是因为小测不进「认识/不认识」两轮，答完就走；听音题重播会拉长，算进这 20 秒里。
 */
const val VIKI_ETA_SEC_QUIZ_Q = 20

/** 按词类分别估时，向上取整到分钟；0 个词给 0 分钟 */
fun etaMinutesFor(
    newWords: Int,
    revWords: Int,
): Int = ceilMinutes(newWords.coerceAtLeast(0) * VIKI_ETA_SEC_NEW + revWords.coerceAtLeast(0) * VIKI_ETA_SEC_REVIEW)

/** 小测 N 道题估时，向上取整到分钟；0 道给 0 分钟 */
fun etaMinutesForQuiz(questions: Int): Int = ceilMinutes(questions.coerceAtLeast(0) * VIKI_ETA_SEC_QUIZ_Q)

/** 秒 → 分钟，向上取整；0 秒给 0 */
private fun ceilMinutes(sec: Int): Int = if (sec <= 0) 0 else (sec + 59) / 60

/**
 * 今日目标进度快照。
 *
 * - [newTarget] 今天该学的新词数，[newDone] 今天实际答过的新卡数（可能超额，显示 8 / 7 没关系）
 * - [revTarget] 今天要复习的词数（到期数封顶到设置里的上限），[revDone] 今天已复习数
 * - [total] = newTarget + revTarget：今天要"过完"的词总量
 * - [newKnown] 今天的新词里升到「认得出」及以上的个数（掌握档口径），只作展示、不设目标
 */
data class VikiGoalPlan(
    val newDone: Int,
    val newTarget: Int,
    val revDone: Int,
    val revTarget: Int,
    val newKnown: Int,
    /** 今天实际到期的总数（不受目标封顶）。> revTarget 时说明「目标之外还有想练就能练的」 */
    val dueTotal: Int = 0,
) {
    /** 复习继续段：目标 R 之外、还能主动练的到期复习词数（当天累计封顶 100 在取词层管） */
    val extraReview: Int get() = (dueTotal - revTarget).coerceAtLeast(0)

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
    // 新词目标与复习目标对称：按当日可用库存收窄，库存空就落到 0，
    // 不能挂着一个凑不出来的设置值当分母（复习侧 revTarget 早已这么做）。
    val newTarget = minOf(vikiGoalNew(ctx), stats.dueNew.coerceAtLeast(0))
    val revCap = vikiGoalReview(ctx)
    // 到期数按「张」来自后端（同一词多册会多卡），已过数按「词」来自自己的账本；
    // 两者相加是「今天总共要碰多少个词」，再用目标封顶。
    val dueNow = stats.dueLrn + stats.dueRev
    val doneToday = wordsDoneToday(ctx)
    val want = dueNow + doneToday
    val revTarget = if (revCap <= 0) want else minOf(revCap, want)
    // 顺手把「首页这两个目标数」落一份当天快照，给上报用（守护端拿不到目标值）。
    // 只在这里写：全 App 的今日目标都从 vikiGoalPlan 出，写一处就不会有两套数。
    runCatching { WordReport.noteGoalSnapshot(ctx, newTarget, revTarget) }
    // A2：计划算完即把今日目标（收窄后）作为 plan 包上报守护端；0 也要发。
    runCatching { WordReport.sendPlan(ctx, newTarget, revTarget) }
    return VikiGoalPlan(
        newDone = stats.todayNew,
        newTarget = newTarget,
        revDone = minOf(doneToday, revTarget),
        revTarget = revTarget,
        newKnown = stats.todayNewKnown,
        // 到期总数只算「还没过」的（dueLrn + dueRev），不含今天已复习过的，
        // 否则「达标后还剩 X 张」会把已经做完的也算进去
        dueTotal = dueNow,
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
 * 最近 N 天（含今天）达标的天数，按达标日记账 `goalmet_` 数。
 *
 * 注意**不能**拿学习时长 ≥ 20 分钟来算：真实达标口径是「过完当天该过完的词」，
 * 时长只记录、不考核（见本文件头注释与 UI_SPEC §9.17）。
 */
fun goalMetDaysRecent(
    ctx: Context,
    days: Int = 7,
): Int {
    if (days <= 0) return 0
    val prefs = runCatching { PreferenceManager.getDefaultSharedPreferences(ctx) }.getOrNull() ?: return 0
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val cal = java.util.Calendar.getInstance()
    var n = 0
    repeat(days) {
        if (prefs.getBoolean(GOAL_MET_PREFIX + fmt.format(cal.time), false)) n++
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
    }
    return n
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
