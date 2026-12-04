// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：掌握程度（自动判断，不做自评）。
//
// 口径（2026-12-05 定稿）：
//   III 会写   = 拼写 / 听写在不同天各答对一次，累计到「跨天写对几次算掌握」（viki_weak_limit，默认 2）
//   II  认出   = 识别类题跨天答对过 1 次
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
        if (goal > 0 && VikiWeak.progressOf(ctx, word) >= goal) return WRITTEN
        if (recognizeHits(ctx, word) >= 1) return KNOWN
        if (seen(ctx, word)) return SEEN
        return NONE
    }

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

    /** 答错：识别计数清零（产出计数由 [VikiWeak] 那边一起清） */
    fun clearRecognize(
        ctx: Context,
        word: String,
    ) {
        prefs(ctx)
            .edit()
            .remove(keyOf(REC_PREFIX, word))
            .remove(keyOf(RECDAY_PREFIX, word))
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
            val recognized = (all[keyOf(REC_PREFIX, lower)] as? Int) ?: 0
            val seen = ((all[keyOf(SEEN_PREFIX, lower)] as? Int) ?: 0) > 0
            val lv =
                when {
                    goal > 0 && written >= goal -> WRITTEN
                    recognized >= 1 -> KNOWN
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
            .apply()
    }
}
