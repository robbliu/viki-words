// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：错题本（薄弱词）——方案 A：
// 打标 `viki_weak` 后，只有「输出型题」（拼写 / 听写 / 乱序拼词）答对才推进度，
// 同一 Anki day 只计 1 次，答错清零，跨天再拼对一次即毕业摘标。
// 识别型（选择 / 听音 / 看图 / 例句填空 / 看中文选词）及「音节拼词」答对只点亮「记住 ✓」，不推进出本进度。
package com.ichi2.anki.viki

import android.content.Context
import androidx.preference.PreferenceManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.sched.SetDueDateDays
import com.ichi2.anki.viki.ui.vikiForceRetry

/** 错题本列表的一行：单词 + 释义 + 进度（0/1）+ 是否已认出 */
data class WeakEntry(
    val word: String,
    val pos: String,
    val cn: String,
    /** 音标（note 第 2 字段），页面按设计稿在单词右侧展示 */
    val ipa: String = "",
    /** 出本进度：0 = 还差 2 次，1 = 还差 1 次。毕业即摘标，不会以 2 留存 */
    val progress: Int,
    /** 识别型答对过（列表里点亮「认出 ✓」） */
    val recognized: Boolean,
)

object VikiWeak {
    const val TAG = "viki_weak"

    /** 出本进度（0/1/2），每词一个 key */
    private const val STREAK_PREFIX = "viki_weak_streak_"

    /** 上次计入进度的那一天（Anki day），用于「同一天只计 1 次」 */
    private const val LASTDAY_PREFIX = "viki_weak_lastday_"

    /** 识别型答对计数，只做展示 */
    private const val RECOG_PREFIX = "viki_weak_recognized_"

    /** 当天额外强制重来的计数日（Anki day），与 [RETRYCNT_PREFIX] 配对使用 */
    private const val RETRYDAY_PREFIX = "viki_weak_retryday_"

    /** 当天已经额外强制重来了几次（到达上限就不再拉回，交给重学步长自己排） */
    private const val RETRYCNT_PREFIX = "viki_weak_retrycnt_"

    /** 累计答错次数（每词一个 key），结算页用「第 N 次错」区分「又错」 */
    private const val WRONG_PREFIX = "viki_weak_wrong_"

    /** 首次进错题本的那天（Anki day），用于页头统计卡的「本周新进」 */
    private const val FIRSTDAY_PREFIX = "viki_weak_firstday_"

    /** 累计毕业（摘标）词数，用于页头统计卡的「已毕业」 */
    private const val GRAD_COUNT = "viki_weak_grad_count"

    /** 一次「拼一拼」最多带几个词（§3.4） */
    const val BATCH_LIMIT = 10

    /** 输出型题跨天拼对几次算毕业（默认 2，设置项 viki_weak_limit 可改） */
    const val SESSION_LIMIT = 2

    /** 错题本默认勾选几个（0 = 全部），设置项 viki_weak_batch */
    const val BATCH_DEFAULT_KEY = "viki_weak_batch"

    /** 毕业所需次数：设置里可改 1/2/3，非法值回落 2 */
    fun sessionLimit(ctx: Context): Int =
        PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .getString("viki_weak_limit", SESSION_LIMIT.toString())
            ?.toIntOrNull()
            ?.coerceIn(1, 5)
            ?: SESSION_LIMIT

    /** 进错题本默认勾选的数量；0 表示「全部」 */
    fun defaultBatch(ctx: Context): Int =
        PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .getString(BATCH_DEFAULT_KEY, BATCH_LIMIT.toString())
            ?.toIntOrNull()
            ?.coerceIn(0, 100)
            ?: BATCH_LIMIT

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    /** 这个词累计答错过几次（小测结算页的「第 N 次错」口径） */
    fun wrongCount(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(WRONG_PREFIX + word.lowercase(), 0)

    private fun bumpWrong(
        ctx: Context,
        word: String,
    ) {
        val p = prefs(ctx)
        val k = WRONG_PREFIX + word.lowercase()
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply()
    }

    private fun keyOf(
        prefix: String,
        word: String,
    ) = prefix + word.lowercase()

    private fun progress(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(STREAK_PREFIX, word), 0)

    /**
     * 产出型（拼写 / 听写）跨天答对次数。
     *
     * 2026-12-05 起这里同时是「掌握程度」的 P 计数器：不再只服务错题本，
     * 全库的词都会累加，所以对外暴露给 [VikiMastery] 读。
     */
    /** 这个单词当前是不是挂在错题本里（结算页判「还差几次」用，不在本里就别提次数） */
    suspend fun contains(
        ctx: Context,
        word: String,
    ): Boolean = runCatching { isTagged(word) }.getOrDefault(false)

    fun progressOf(
        ctx: Context,
        word: String,
    ): Int = progress(ctx, word)

    /** 给 [VikiMastery] 批量读等级用：一次 prefs.all 就能算出整张词表的档位 */
    internal fun streakKey(word: String): String = keyOf(STREAK_PREFIX, word)

    private fun setProgress(
        ctx: Context,
        word: String,
        value: Int,
    ) {
        val editor = prefs(ctx).edit()
        val key = keyOf(STREAK_PREFIX, word)
        if (value <= 0) editor.remove(key) else editor.putInt(key, value)
        editor.apply()
    }

    private fun lastDay(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(LASTDAY_PREFIX, word), -1)

    private fun setLastDay(
        ctx: Context,
        word: String,
        day: Int,
    ) {
        val editor = prefs(ctx).edit()
        val key = keyOf(LASTDAY_PREFIX, word)
        if (day < 0) editor.remove(key) else editor.putInt(key, day)
        editor.apply()
    }

    private fun isRecognized(
        ctx: Context,
        word: String,
    ): Boolean = prefs(ctx).getInt(keyOf(RECOG_PREFIX, word), 0) > 0

    private fun firstDay(
        ctx: Context,
        word: String,
    ): Int = prefs(ctx).getInt(keyOf(FIRSTDAY_PREFIX, word), -1)

    private fun setFirstDay(
        ctx: Context,
        word: String,
        day: Int,
    ) {
        val editor = prefs(ctx).edit()
        val key = keyOf(FIRSTDAY_PREFIX, word)
        if (day < 0) editor.remove(key) else editor.putInt(key, day)
        editor.apply()
    }

    /** 页头统计卡：待复习 / 已毕业 / 本周新进 */
    data class WeakStats(
        val due: Int,
        val graduated: Int,
        val newThisWeek: Int,
    )

    /** 统计卡数据（本周 = 最近 7 个 Anki day，含今天） */
    suspend fun stats(ctx: Context): WeakStats {
        val today = today()
        val words = entries(ctx).map { it.word }
        val fresh =
            words.count { w ->
                val d = firstDay(ctx, w)
                d > 0 && today - d < 7 && d <= today
            }
        return WeakStats(
            due = words.size,
            graduated = prefs(ctx).getInt(GRAD_COUNT, 0),
            newThisWeek = fresh,
        )
    }

    private fun setRecognized(
        ctx: Context,
        word: String,
    ) {
        prefs(ctx).edit().putInt(keyOf(RECOG_PREFIX, word), 1).apply()
    }

    /** 按单词找 note id：Word 字段完全一致（忽略大小写）。同一单词可能出现在多册里，所以可能多个 */
    suspend fun noteIdsOf(word: String): List<Long> =
        runCatching {
            withCol {
                val ids = mutableListOf<Long>()
                db.query("select id, flds from notes").use { cur ->
                    while (cur.moveToNext()) {
                        val head = (cur.getString(1) ?: "").split('\u001f').firstOrNull().orEmpty()
                        if (head.equals(word, ignoreCase = true)) ids.add(cur.getLong(0))
                    }
                }
                ids
            }
        }.getOrDefault(emptyList())

    private suspend fun setTagged(
        word: String,
        tagged: Boolean,
    ) {
        val nids = noteIdsOf(word)
        if (nids.isEmpty()) {
            android.util.Log.w("VikiWeak", "找不到词条：$word")
            return
        }
        runCatching {
            withCol {
                nids.forEach { nid ->
                    val note = getNote(nid)
                    val tags = note.tags
                    val has = tags.contains(TAG)
                    if (tagged && !has) {
                        note.setTagsFromStr(this, (tags + TAG).joinToString(" "))
                        updateNote(note)
                    } else if (!tagged && has) {
                        note.setTagsFromStr(this, tags.filter { it != TAG }.joinToString(" "))
                        updateNote(note)
                    }
                }
            }
            android.util.Log.i("VikiWeak", "tag=$tagged word=$word notes=${nids.size}")
        }.onFailure { android.util.Log.w("VikiWeak", "打标签失败 word=$word", it) }
    }

    private suspend fun isTagged(word: String): Boolean {
        val nids = noteIdsOf(word)
        if (nids.isEmpty()) return false
        return runCatching {
            withCol { nids.any { nid -> getNote(nid).tags.contains(TAG) } }
        }.getOrDefault(false)
    }

    /** collection 的当日 Anki day（不用系统日期，避免改时间跨时区抖动，§3.1） */
    private suspend fun today(): Int = runCatching { withCol { sched.today } }.getOrDefault(0)

    /** 给 [VikiMastery] 用的当日 Anki day */
    suspend fun dayNow(ctx: Context): Int = today()

    /**
     * 产出型题（拼写 / 听写）答错：打标 + 两个计数器清零 + 卡片改到今天到期。
     * 「答错全清」是掌握程度的统一口径：识别计数、产出计数一起归零，等级回 I。
     */
    suspend fun markOutputWrong(
        ctx: Context,
        word: String,
    ) {
        if (!isTagged(word) && firstDay(ctx, word) < 0) setFirstDay(ctx, word, today())
        setProgress(ctx, word, 0)
        setLastDay(ctx, word, -1)
        VikiMastery.clearRecognize(ctx, word)
        setTagged(word, true)
        bumpWrong(ctx, word)
        dueNow(ctx, word)
    }

    /**
     * 产出型题（拼写 / 听写）答对。返回 true 表示这词刚好达标（调用方可以弹「××× 毕业啦」）。
     *
     * 规则（§3.2）：
     * - **不再要求先进错题本**：全库的词都累加，这个计数同时是掌握程度的 P（见 [VikiMastery]）；
     * - 同一天只计 1 次；
     * - 跨天凑够「跨天写对几次算掌握」（默认 2）即达标：达标后计数**停在目标值**不清零，
     *   否则等级会在达标瞬间掉回 I；如果它在错题本里，同时摘标。
     */
    suspend fun markOutputRight(
        ctx: Context,
        word: String,
    ): Boolean {
        val day = today()
        // 同一天重复拼对，不再推进进度
        if (lastDay(ctx, word) == day) return false
        val goal = sessionLimit(ctx).coerceAtLeast(1)
        val cur = progress(ctx, word)
        if (cur >= goal) return false
        val next = cur + 1
        setProgress(ctx, word, next)
        setLastDay(ctx, word, day)
        if (next < goal) return false
        // 达标：错题本这边同步毕业（摘标、计数 +1），掌握程度那边由进度值派生成 III
        if (!isTagged(word)) return false
        setFirstDay(ctx, word, -1)
        val p = prefs(ctx)
        p.edit().putInt(GRAD_COUNT, p.getInt(GRAD_COUNT, 0) + 1).apply()
        setTagged(word, false)
        android.util.Log.i("VikiWeak", "毕业 word=$word")
        return true
    }

    /** 识别型题（选择 / 听音 / 看图 / 例句填空）答对：只点亮「认出 ✓」，不推进出本 */
    suspend fun markRecognized(
        ctx: Context,
        word: String,
    ) {
        if (!isTagged(word)) return
        setRecognized(ctx, word)
    }

    /** 识别型题答错：打标 + 两个计数器清零（答错全清，等级回 I） */
    suspend fun markRecognizedWrong(
        ctx: Context,
        word: String,
    ) {
        if (!isTagged(word) && firstDay(ctx, word) < 0) setFirstDay(ctx, word, today())
        setProgress(ctx, word, 0)
        setLastDay(ctx, word, -1)
        VikiMastery.clearRecognize(ctx, word)
        setTagged(word, true)
        bumpWrong(ctx, word)
        dueNow(ctx, word)
    }

    /** 家长手动把词从错题本移除：摘标 + 清进度与识别状态 */
    suspend fun remove(
        ctx: Context,
        word: String,
    ) {
        setProgress(ctx, word, 0)
        setLastDay(ctx, word, -1)
        setFirstDay(ctx, word, -1)
        prefs(ctx).edit().remove(keyOf(RECOG_PREFIX, word)).apply()
        VikiMastery.reset(ctx, word)
        setTagged(word, false)
    }

    /** 把该词已经在按记忆曲线走的卡（复习/重学）改到今天到期；新卡和学卡本来就在今天队列里 */
    /**
     * 把卡强行改到今天到期，让后面的 7 词组还能抽到它。
     *
     * 受「当天额外强制重来次数」约束（[vikiForceRetry]，默认 1）：这个次数是
     * **在调度器自己的重学步长（`lapse.delays`）之外**额外拉回的次数，不是当天总次数。
     * 到达上限就不再改到期日，让卡按 lapse 步长自己排——否则一个错词能被无限次拉回来。
     */
    private suspend fun dueNow(
        ctx: Context,
        word: String,
    ) {
        val cap = vikiForceRetry(ctx)
        if (cap <= 0) return
        val nids = noteIdsOf(word)
        if (nids.isEmpty()) return
        val day = today()
        val p = prefs(ctx)
        val countedDay = p.getInt(keyOf(RETRYDAY_PREFIX, word), Int.MIN_VALUE)
        val used = if (countedDay == day) p.getInt(keyOf(RETRYCNT_PREFIX, word), 0) else 0
        if (used >= cap) return
        runCatching {
            withCol {
                val cids = mutableListOf<Long>()
                nids.forEach { nid ->
                    db.query("select id, type from cards where nid = $nid").use { cur ->
                        while (cur.moveToNext()) {
                            if (cur.getInt(1) != 0) cids.add(cur.getLong(0))
                        }
                    }
                }
                if (cids.isNotEmpty()) {
                    sched.setDueDate(cids, SetDueDateDays("0"))
                }
                android.util.Log.i("VikiWeak", "改到今天到期 word=$word cards=${cids.size}")
            }
            prefs(ctx)
                .edit()
                .putInt(keyOf(RETRYDAY_PREFIX, word), day)
                .putInt(keyOf(RETRYCNT_PREFIX, word), used + 1)
                .apply()
        }.onFailure { android.util.Log.w("VikiWeak", "改到期失败 word=$word", it) }
    }

    /** 错题本里的词条，带释义与进度，供列表页与「拼一拼」用（按最早到期排，错词优先） */
    suspend fun entries(
        ctx: Context,
        limit: Int = 200,
    ): List<WeakEntry> {
        val rows =
            runCatching {
                withCol {
                    val out = mutableListOf<List<String>>()
                    // 同一个词可能在多册各有一张 note，错题本按「词」展示，重复的只留最早到期的那条
                    val seen = mutableSetOf<String>()
                    db
                        .query(
                            """
                            select n.flds, min(c.due) as d from notes n
                            left join cards c on c.nid = n.id
                            where n.tags like '%$TAG%'
                            group by n.id
                            order by d asc, n.id asc
                            """.trimIndent(),
                        ).use { cur ->
                            while (cur.moveToNext() && out.size < limit) {
                                val f = (cur.getString(0) ?: "").split('\u001f')
                                val word = f.firstOrNull().orEmpty()
                                if (word.isBlank()) continue
                                if (!seen.add(word.lowercase())) continue
                                // 字段序：Word / IPA / POS / CN ...
                                out.add(listOf(word, f.getOrNull(1).orEmpty(), f.getOrNull(2).orEmpty(), f.getOrNull(3).orEmpty()))
                            }
                        }
                    out
                }
            }.getOrDefault(emptyList())
        return rows.map { f ->
            WeakEntry(
                word = f[0],
                pos = f[2],
                cn = f[3],
                ipa = f[1],
                progress = progress(ctx, f[0]),
                recognized = isRecognized(ctx, f[0]),
            )
        }
    }

    /** 错题本里的词（按 Word 字段），最多 limit 个 */
    suspend fun weakWords(
        ctx: Context,
        limit: Int = 200,
    ): List<String> = entries(ctx, limit).map { it.word }

    /** 错题本里的词数（按「词」去重，与列表页一致） */
    suspend fun count(): Int =
        runCatching {
            val words = mutableSetOf<String>()
            withCol {
                db.query("select flds from notes where tags like '%$TAG%'").use { cur ->
                    while (cur.moveToNext()) {
                        val word = (cur.getString(0) ?: "").split('\u001f').firstOrNull().orEmpty()
                        if (word.isNotBlank()) words.add(word.lowercase())
                    }
                }
            }
            words.size
        }.getOrDefault(0)
}


