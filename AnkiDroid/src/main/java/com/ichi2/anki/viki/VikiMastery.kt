// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：掌握程度（自动判断，不做自评）。
//
// 口径（2026-12-05 定稿；2026-12-08 加「半级」记分）：
//   III 会写   = 写作分 ≥ sessionLimit×2（默认 2 次 → 4 分）**且**至少一次真产出（写死）
//                产出（拼写 / 听写）跨天 +2 分；轻量输出（乱序 / 音节）跨天 +1 分（= 半次）
//   II  认出   = 识别类题跨天答对过 1 次，或已攒到半分（点块拼对也算认得出）
//   II＋       = 停在 II 但已有写作分（`levelPlus`）；当前没有页面做词粒度角标，UI 暂未接
//   I   看过   = 在学习会话里把卡片翻到过背面（只在学习会话计，搜索/弹层不算）
//   0   未学   = 以上都没有
//
// 答错一律把两个计数器清零（等级回 I，`seen` 不清）。
// 等级是**派生量**：每次现算，不单独存等级值，因此改口径不需要迁移数据。
package com.ichi2.anki.viki

import android.content.Context
import androidx.preference.PreferenceManager

object VikiMastery {
    /** 未学 */
    const val NONE = 0

    /** 看过（曝光） */
    const val SEEN = 1

    /** 认得出 */
    const val KNOWN = 2

    /** 会写 */
    const val WRITTEN = 3

    /** 卡片翻到过背面 */
    private const val SEEN_PREFIX = "viki_m_seen_"

    /**
     * 「写」得分（半次单位：1 = 0.5 次）。2026-12-08 起判定「会写」不再只用次数：
     * 产出（拼写/听写）跨天答对 +2，轻量输出（乱序/音节）跨天答对 +1，升 III 需要 sessionLimit×2 分，
     * 且**必须至少有一次真产出**（写死，不给设置项）。
     */
    private const val SCORE_PREFIX = "viki_m_wscore_"

    /** 上面那次得分落在哪个 Anki day */
    private const val SCOREDAY_PREFIX = "viki_m_wscoreday_"

    /** 当天已记的分数（半次单位），用来做「同天取最高、只补差」 */
    private const val DAYMAX_PREFIX = "viki_m_wscoremax_"

    /** 识别类跨天答对次数（只用到 0/1，留着计数便于以后细化） */
    private const val REC_PREFIX = "viki_m_rec_"

    /** 上面那次计数落在哪个 Anki day，用于「同一天只计 1 次」 */
    private const val RECDAY_PREFIX = "viki_m_recday_"

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    private fun keyOf(
        prefix: String,
        word: String,
    ) = prefix + word.lowercase()

    private fun seen(
        ctx: Context,
        word: String,
    ): Boolean = prefs(ctx).getInt(keyOf(SEEN_PREFIX, word), 0) > 0

    private fun recognizeHits(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(REC_PREFIX, word), 0)

    private fun recognizeDay(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(RECDAY_PREFIX, word), -1)

    /** 写得分（半次单位），纯读 */
    fun scoreOf(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(SCORE_PREFIX, word), 0)

    /**
     * 记一次「写」的得分。
     *
     * @param weight 2 = 产出（拼写/听写）；1 = 轻量输出（乱序/音节）
     *
     * 同一天同一个词只取当天最高的一次：先乱序（+0.5）后拼写（+1.0）当天只补 0.5，
     * 不会出现「一天刷两种题型攒 1.5 分」。
     */
    suspend fun markWriteScore(
        ctx: Context,
        word: String,
        weight: Int,
    ) {
        if (weight <= 0) return
        val day = VikiWeak.dayNow(ctx)
        val sameDay = prefs(ctx).getInt(keyOf(SCOREDAY_PREFIX, word), -1) == day
        val dayMax = if (sameDay) prefs(ctx).getInt(keyOf(DAYMAX_PREFIX, word), 0) else 0
        val nextMax = maxOf(dayMax, weight)
        if (nextMax <= dayMax && sameDay) return
        val delta = nextMax - dayMax
        prefs(ctx)
            .edit()
            .putInt(keyOf(SCORE_PREFIX, word), scoreOf(ctx, word) + delta)
            .putInt(keyOf(SCOREDAY_PREFIX, word), day)
            .putInt(keyOf(DAYMAX_PREFIX, word), nextMax)
            .apply()
    }

    /**
     * 等级：0/1/2/3。纯读，不写。
     *
     * 产出计数直接用错题本那份进度（[VikiWeak.progressOf]），两边共用一个门槛，
     * 保证不会出现「已经会写了却还挂在错题本里」这种自相矛盾的状态。
     */
    fun level(
        ctx: Context,
        word: String,
    ): Int {
        val goal = VikiWeak.sessionLimit(ctx)
        // III 会写：分数够（sessionLimit×2）**且**至少有一次真产出（写死，不给设置项）
        if (goal > 0 &&
            scoreOf(ctx, word) >= goal * 2 &&
            VikiWeak.progressOf(ctx, word) >= 1
        ) {
            return WRITTEN
        }
        // II 认出：识别答对过，或已经拿了半分（点块拼对也算「认得出」）
        if (recognizeHits(ctx, word) >= 1 || scoreOf(ctx, word) >= 1) return KNOWN
        if (seen(ctx, word)) return SEEN
        return NONE
    }

    /**
     * 「认出 ＋」：停在 II 但已经有写作分（但还没够 / 或还没有真产出）。
     * 数据能力先留着；当前没有页面做词粒度的档位角标（词表按设计稿不放），UI 暂不接。
     */
    fun levelPlus(
        ctx: Context,
        word: String,
    ): Boolean = level(ctx, word) == KNOWN && scoreOf(ctx, word) >= 1

    /** 卡片翻到背面：只点亮「看过」，不影响认/写两个计数器 */
    fun markSeen(
        ctx: Context,
        word: String,
    ) {
        val key = keyOf(SEEN_PREFIX, word)
        if (prefs(ctx).getInt(key, 0) > 0) return
        prefs(ctx).edit().putInt(key, 1).apply()
    }

    /**
     * 识别类题答对：跨天只计 1 次（同一天反复答对不再累加）。
     * 达到 1 次就够升 II，所以这里不需要更大的数。
     */
    suspend fun markRecognizeRight(
        ctx: Context,
        word: String,
    ) {
        val day = VikiWeak.dayNow(ctx)
        if (recognizeDay(ctx, word) == day) return
        prefs(ctx)
            .edit()
            .putInt(keyOf(REC_PREFIX, word), recognizeHits(ctx, word) + 1)
            .putInt(keyOf(RECDAY_PREFIX, word), day)
            .apply()
    }

    /**
     * 答错：识别计数与写作分一起清零（产出次数由 [VikiWeak] 那边清）。
     * 写作分不清零会让「答错过的词」留着旧分，下次随便拼对一个就跳到会写，等于白答错。
     */
    fun clearRecognize(
        ctx: Context,
        word: String,
    ) {
        prefs(ctx)
            .edit()
            .remove(keyOf(REC_PREFIX, word))
            .remove(keyOf(RECDAY_PREFIX, word))
            .remove(keyOf(SCORE_PREFIX, word))
            .remove(keyOf(SCOREDAY_PREFIX, word))
            .remove(keyOf(DAYMAX_PREFIX, word))
            .apply()
    }

    /**
     * 批量算等级：一次读 `prefs.all`，避免整张词表逐个 getInt。
     * 口径与 [level] 完全一致（共用同一份派生规则），列表页只走这里。
     */
    fun levels(
        ctx: Context,
        words: Collection<String>,
    ): Map<String, Int> {
        if (words.isEmpty()) return emptyMap()
        val all = prefs(ctx).all
        val goal = VikiWeak.sessionLimit(ctx)
        val out = HashMap<String, Int>(words.size * 2)
        for (word in words) {
            val lower = word.lowercase()
            val written = (all[VikiWeak.streakKey(lower)] as? Int) ?: 0
            val score = (all[keyOf(SCORE_PREFIX, lower)] as? Int) ?: 0
            val recognized = (all[keyOf(REC_PREFIX, lower)] as? Int) ?: 0
            val seen = ((all[keyOf(SEEN_PREFIX, lower)] as? Int) ?: 0) > 0
            val lv =
                when {
                    goal > 0 && score >= goal * 2 && written >= 1 -> WRITTEN
                    recognized >= 1 || score >= 1 -> KNOWN
                    seen -> SEEN
                    else -> NONE
                }
            // 调用方给的 key 可能大小写不一（库里「Apple」、卡里「apple」），统一回填两种，取用更省心
            out[word] = lv
            if (lower != word) out[lower] = lv
        }
        return out
    }

    /** 四个档位各有多少词，返回 index 0..3 = 0/看过/认出/会写 */
    fun counts(
        ctx: Context,
        words: Collection<String>,
    ): IntArray {
        val out = IntArray(4)
        val levels = levels(ctx, words)
        for (word in words) out[(levels[word] ?: NONE).coerceIn(0, 3)]++
        return out
    }

    /** 家长手动重置一个词的掌握状态（错题本「移除」等处复用） */
    fun reset(
        ctx: Context,
        word: String,
    ) {
        prefs(ctx)
            .edit()
            .remove(keyOf(SEEN_PREFIX, word))
            .remove(keyOf(REC_PREFIX, word))
            .remove(keyOf(RECDAY_PREFIX, word))
            .remove(keyOf(SCORE_PREFIX, word))
            .remove(keyOf(SCOREDAY_PREFIX, word))
            .remove(keyOf(DAYMAX_PREFIX, word))
            .apply()
    }
}
