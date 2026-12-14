// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「学习会话」的数据层——取一组今日队列的卡、读字段、按检测结果结账。
//
// 与「小测」不同，学习会话**会写调度**：一组词先逐个看卡（看词→释义→例句），
// 组内做一遍 4 选 1 检测，检测通过按 GOOD 结账、没通过按 AGAIN 结账并进错题本。
// 队列来自「今日学习」筛牌组（VikiPlan.prepareStudyDeck 已经把该牌组选中）。
package com.ichi2.anki.viki

import anki.scheduler.CardAnswer.Rating
import anki.scheduler.QueuedCards
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.viki.ui.markWordDone
import com.ichi2.anki.viki.ui.vikiGoalNew
import com.ichi2.anki.viki.ui.wordsDoneToday
import timber.log.Timber

/** 一张待学/待复习的卡，字段已按 note 布局解好（0 Word / 1 IPA / 2 POS / 3 CN / 4-5 例句 / 6 Image / 7-8 音频 / 12 IPAUS） */
data class StudyWord(
    val cardId: Long,
    val word: String,
    val ipa: String,
    val ipaUs: String,
    /** note 第 10 字段：音节拆分（Mon-day），没有就空 */
    val syllable: String,
    val pos: String,
    val cn: String,
    val exampleEn: String,
    val exampleCn: String,
    val image: String,
    val bookCode: String,
    val isNew: Boolean,
    /** note 第 14 字段：词形变化（watches::第三人称单数，换行分隔多条） */
    val form: String = "",
    /** note 第 15 字段：常搭配（watch TV::看电视，换行分隔多条） */
    val collocation: String = "",
    /** note 第 16 字段：易混词（look::看（静态），换行分隔多条） */
    val confusable: String = "",
)

/**
 * 只读单词卡要展示的补充信息（词形 / 常搭配 / 易混），原始串保持 note 里的换行 + `::` 写法，
 * 由界面侧用同一套 parse 逻辑拆条，避免两处各写一份解析。
 */
data class StudyPhrases(
    val form: String = "",
    val collocation: String = "",
    val confusable: String = "",
) {
    val filledCount: Int
        get() = listOf(form, collocation, confusable).count { it.isNotBlank() }

    val isEmpty: Boolean get() = filledCount == 0
}

/**
 * 只读单词卡要展示的整条内容，全部来自 note 的同一行——释义按词性分行、例句 1–3 条、三字段，
 * 口径与学习卡背面完全一致（学习卡走 [StudyWord]，词书预览走这里）。
 *
 * 词库资产 `viki_library.json` 的 pos/cn 仍是词典口径单条，但例句与三字段自 2026-12-07 起
 * 已由 tools/sync_library.py 从 wordbank 回灌（st/sc 三行、fo/co/cf 多行），所以预览卡
 * 仍以 note 为准，note 缺才回落到资产——两边现在同口径，回落也不会掉内容。
 */
data class StudyDetail(
    val pos: String = "",
    val cn: String = "",
    /** 第 5 字段：例句英文，多行 */
    val exampleEn: String = "",
    /** 第 6 字段：例句中文，与英文行一一对应 */
    val exampleCn: String = "",
    val form: String = "",
    val collocation: String = "",
    val confusable: String = "",
) {
    val phrases: StudyPhrases get() = StudyPhrases(form, collocation, confusable)

    /** 内容完整度：同词跨册时用来挑「字段最全」的那条笔记 */
    val filledCount: Int
        get() =
            listOf(pos, cn, exampleEn, exampleCn, form, collocation, confusable)
                .count { it.isNotBlank() }

    val isEmpty: Boolean get() = cn.isBlank() && exampleEn.isBlank() && phrases.isEmpty
}

/** 首页三个入口：新词优先 / 复习优先 / 正常（正常＝到期复习先清，余下的名额补新词） */
enum class StudyMode { NORMAL, NEW_FIRST, REVIEW_FIRST }
/** 一组词的取词顺序 */
enum class BatchOrder {
    /** 新卡排前面（「新词」入口） */
    NEW_FIRST,

    /** 按队列原顺序，不重排（「复习」入口） */
    QUEUE_AS_IS,

    /** 到期/学习中排前面，新卡放最后（「开始学习」入口：先清复习，再补新词） */
    DUE_FIRST,
}

object VikiStudy {
    /** 一组多少词：默认 7（和小测的 10 题错开，节奏像百词斩的「一组过一遍」）；设置里可改成 5/7/10/15/20 */
    const val BATCH_SIZE = 7

    /** 设置项 key：一组取几个词 */
    const val BATCH_SIZE_KEY = "viki_batch_size"

    /** 判断「字段更全」用的 note 字段下标：2 词性 / 3 释义 / 4-5 例句 / 6 配图 / 13-15 三字段 */
    private val NOTE_CONTENT_FIELDS = listOf(2, 3, 4, 5, 6, 13, 14, 15)

    /** 读设置里「一组几个词」，缺省 / 非法值回落默认 7 */
    fun batchSize(ctx: android.content.Context): Int =
        androidx.preference.PreferenceManager
            .getDefaultSharedPreferences(ctx)
            .getString(BATCH_SIZE_KEY, BATCH_SIZE.toString())
            ?.toIntOrNull()
            ?.coerceIn(3, 30)
            ?: BATCH_SIZE

    /**
     * 取下一组词。
     *
     * @param order 取词顺序：新词优先 / 原队列 / 到期优先（「开始学习」默认）
     * @param onlyNew true = 只要新卡（「只看新词」入口，排掉混进来的到期卡）
     * @param onlyDue true = 只要到期/学习中（「今日到期」入口，排掉补位的新卡）
     */
    suspend fun nextBatch(
        order: BatchOrder = BatchOrder.NEW_FIRST,
        size: Int = BATCH_SIZE,
        onlyNew: Boolean = false,
        onlyDue: Boolean = false,
        /** DUE_FIRST 下给新词留的名额（默认 0 = 不保底）：到期再多也至少留这么多位置给新词 */
        newQuota: Int = 0,
        /** 读目标键用；为空时不按目标内剩余压配额（指定词集路径不经过这里） */
        ctx: android.content.Context? = null,
    ): List<StudyWord> =
        runCatching {
            withCol {
                val queued = backend.getQueuedCards(fetchLimit = size * 8, intradayLearningOnly = false).cardsList
                val filtered =
                    if (!onlyNew && !onlyDue) {
                        queued
                    } else {
                        queued.filter { q ->
                            val isNew = q.queue == QueuedCards.Queue.NEW
                            if (onlyNew) isNew else !isNew
                        }
                    }
                val ordered =
                    when (order) {
                        // 新卡排最前
                        BatchOrder.NEW_FIRST -> filtered.sortedBy { q -> if (q.queue == QueuedCards.Queue.NEW) 0 else 1 }
                        // 不动队列顺序（Anki 自己按期排的那套）
                        BatchOrder.QUEUE_AS_IS -> filtered
                        // 到期卡（含学习中）排前，新卡垫底：一组里先把该复习的还掉，名额不够才补新词
                        BatchOrder.DUE_FIRST -> filtered.sortedBy { q -> if (q.queue == QueuedCards.Queue.NEW) 1 else 0 }
                    }
                // 保底新词位：新旧都有时，到期卡最多占 size-quota，其余位置让给新词。
                // 目的只有一个——复习堆得再高，也别让孩子一天一个新词都学不到。
                // 保底位不能超过「今天目标内还能学的新词」：目标学满后不再给新词保底（到期卡占满本组），
                // 目标内剩余不足配额时按实际剩余给位（P1-4）。超额新词不占保底，由主动继续时自然带出。
                val quota =
                    if (ctx != null) {
                        val remainingGoalNew = (vikiGoalNew(ctx) - newAnsweredToday()).coerceAtLeast(0)
                        minOf(newQuota, remainingGoalNew)
                    } else {
                        newQuota
                    }
                val picked =
                    if (order == BatchOrder.DUE_FIRST && quota > 0) {
                        val newPool = ordered.filter { it.queue == QueuedCards.Queue.NEW }
                        val duePool = ordered.filter { it.queue != QueuedCards.Queue.NEW }
                        if (newPool.isNotEmpty() && duePool.isNotEmpty()) {
                            duePool.take((size - quota).coerceAtLeast(0)) + newPool.take(quota)
                        } else {
                            ordered
                        }
                    } else {
                        ordered
                    }
                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                // 先按配额挑，不够再按原顺序补齐（noteId 去重，重复的会被跳过）
                for (qc in picked + ordered) {
                    if (out.size >= size) break
                    if (!seenNotes.add(qc.card.noteId)) continue
                    val card = Card(qc.card)
                    val f = card.note(this).fields
                    out.add(studyWordOf(qc.card.id, f, qc.queue == QueuedCards.Queue.NEW) ?: continue)
                }
                out
            }
        }.getOrElse { emptyList() }

    /**
     * 把一张卡解成 [StudyWord]。抽出来给「今日队列」和「指定词集」两条取词路径共用，
     * 字段口径只有这一处，别各写一份。
     *
     * 整句词条（如「Hi My name is Lingling.」）没有中文释义，组内检测出不了选项，
     * 这类卡不放进学习会话，留给复习卡自己翻——返回 null。
     */
    private fun com.ichi2.anki.libanki.Collection.studyWordOf(
        cardId: Long,
        f: List<String>,
        isNew: Boolean,
    ): StudyWord? {
        val word = f.getOrNull(0).orEmpty().trim()
        if (word.isBlank()) return null
        val cn = f.getOrNull(3).orEmpty().trim()
        if (cn.isBlank()) return null
        return StudyWord(
            cardId = cardId,
            word = word,
            ipa = f.getOrNull(1).orEmpty().trim(),
            ipaUs = if (f.size > 12) f[12].trim() else "",
            syllable = f.getOrNull(9).orEmpty().trim(),
            pos = f.getOrNull(2).orEmpty().trim(),
            cn = cn,
            exampleEn = f.getOrNull(4).orEmpty().trim(),
            exampleCn = f.getOrNull(5).orEmpty().trim(),
            image = f.getOrNull(6).orEmpty().trim(),
            bookCode = f.getOrNull(10).orEmpty().trim(),
            isNew = isNew,
            form = f.getOrNull(13).orEmpty().trim(),
            collocation = f.getOrNull(14).orEmpty().trim(),
            confusable = f.getOrNull(15).orEmpty().trim(),
        )
    }

    /**
     * 指定词集里取下一组词（错题本 / 我的词本用）。
     *
     * 和首页取词走同一套口径：卡是 new 的进「看卡」阶段，学过的（learn/review）直接进检测；
     * 顺序按 DUE_FIRST，先安排已学的、新词垫底。范围外的词一律不取。
     *
     * 同一个词可能躺在好几册（甚至旧版百词斩包里）的笔记里（全库 394 个跨册重名），
     * 以前按 flds 头扫到哪条算哪条，会抽到字段空着的旧笔记，学习卡背就少内容。
     * 这里按分数挑一条：**在当前学习计划里（或就在「今日学习」筛牌组里）> 字段更全 > 内容更长**，
     * 每个词只留一条笔记，之后取卡也只用这些笔记。
     *
     * @param words 范围内的词（大小写不敏感）
     * @param ctx 传了就按「当前学习计划各册」加权；不传只看字段完整度
     */
    suspend fun nextBatchInWords(
        words: Set<String>,
        order: BatchOrder = BatchOrder.DUE_FIRST,
        size: Int = BATCH_SIZE,
        ctx: android.content.Context? = null,
    ): List<StudyWord> =
        runCatching {
            withCol {
                val keys = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                if (keys.isEmpty()) return@withCol emptyList<StudyWord>()

                val planNames =
                    if (ctx == null) {
                        emptyList()
                    } else {
                        runCatching {
                            with(VikiPlan) { deckNamesForPlan(ctx, books(ctx)) }
                        }.getOrDefault(emptyList())
                    }

                // 每个词挑一条笔记：nid -> 分数
                val bestByWord = HashMap<String, Pair<Long, Int>>()
                db.query(
                    "select n.id, n.flds, d.name from notes n " +
                        "join cards c on c.nid = n.id join decks d on d.id = c.did",
                ).use { cur ->
                    while (cur.moveToNext()) {
                        val fields = (cur.getString(1) ?: "").split('\u001f')
                        val key = fields.firstOrNull()?.trim()?.lowercase().orEmpty()
                        if (key !in keys) continue
                        val deck = cur.getString(2) ?: ""
                        val inPlan = deck == VikiPlan.STUDY_DECK_NAME || planNames.any { deck.contains(it) }
                        val richness =
                            NOTE_CONTENT_FIELDS.count { fields.getOrNull(it).orEmpty().isNotBlank() }
                        val length =
                            NOTE_CONTENT_FIELDS.sumOf { fields.getOrNull(it).orEmpty().trim().length }
                        // 档位压过内容：计划内哪怕内容少也不换册——换册等于把进度算到另一本书的卡上
                        val score = (if (inPlan) 1_000_000 else 0) + richness * 1_000 + length
                        val prev = bestByWord[key]
                        if (prev == null || score > prev.second) bestByWord[key] = cur.getLong(0) to score
                    }
                }
                if (bestByWord.isEmpty()) return@withCol emptyList<StudyWord>()

                val noteIds = bestByWord.values.map { it.first }.distinct()
                // cardId / nid / due / 是否新卡（type == 0）
                val rows = mutableListOf<LongArray>()
                db.query(
                    "select id, nid, type, due from cards where nid in (${noteIds.joinToString(",")})",
                ).use { cur ->
                    while (cur.moveToNext()) {
                        rows.add(longArrayOf(cur.getLong(0), cur.getLong(1), cur.getInt(2).toLong(), cur.getLong(3)))
                    }
                }
                if (rows.isEmpty()) return@withCol emptyList<StudyWord>()

                val isNewOf: (LongArray) -> Boolean = { it[2] == 0L }
                val ordered =
                    when (order) {
                        BatchOrder.NEW_FIRST -> rows.sortedWith(compareBy({ if (isNewOf(it)) 0 else 1 }, { it[3] }))
                        BatchOrder.QUEUE_AS_IS -> rows.sortedBy { it[3] }
                        BatchOrder.DUE_FIRST -> rows.sortedWith(compareBy({ if (isNewOf(it)) 1 else 0 }, { it[3] }))
                    }

                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                for (row in ordered) {
                    if (out.size >= size) break
                    if (!seenNotes.add(row[1])) continue
                    val card = Card(this, row[0])
                    val note = card.note(this)
                    out.add(studyWordOf(row[0], note.fields, isNewOf(row)) ?: continue)
                }
                out
            }
        }.getOrElse { emptyList() }

    /** 指定词集里有几个**不同的词**（界面上「本范围共 N 个词」用；一个词多册只算一次） */
    suspend fun countInWords(words: Set<String>): Int =
        runCatching {
            withCol {
                val keys = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                if (keys.isEmpty()) return@withCol 0
                val hits = HashSet<String>()
                db.query("select flds from notes").use { cur ->
                    while (cur.moveToNext()) {
                        val head =
                            (cur.getString(0) ?: "")
                                .split('\u001f')
                                .firstOrNull()
                                .orEmpty()
                                .trim()
                        val key = head.lowercase()
                        if (key in keys) hits.add(key)
                    }
                }
                hits.size
            }
        }.getOrDefault(0)

    /**
     * 只读单词卡的整条内容（词性/释义 / 例句 / 词形 / 常搭配 / 易混），取自 note 同一行，
     * 和学习卡背面共用字段口径。
     *
     * 同一个词可能同时躺在好几册（甚至旧版百词斩包里）的笔记里，所以不能拿到第一条就用：
     * [deckHint] 给了就优先同册牌组（牌组名含该册名）的笔记，再优先字段更全的那条。
     */
    suspend fun detailOf(
        word: String,
        deckHint: String? = null,
    ): StudyDetail =
        runCatching {
            withCol {
                val key = word.trim().lowercase()
                if (key.isEmpty()) return@withCol StudyDetail()
                var best = StudyDetail()
                var bestScore = -1
                db.query(
                    "select n.flds, d.name from notes n " +
                        "join cards c on c.nid = n.id join decks d on d.id = c.did",
                ).use { cur ->
                    while (cur.moveToNext()) {
                        val fields = (cur.getString(0) ?: "").split('\u001f')
                        if (fields.firstOrNull()?.trim()?.lowercase() != key) continue
                        val cand =
                            StudyDetail(
                                pos = fields.getOrNull(2).orEmpty().trim(),
                                cn = fields.getOrNull(3).orEmpty().trim(),
                                exampleEn = fields.getOrNull(4).orEmpty().trim(),
                                exampleCn = fields.getOrNull(5).orEmpty().trim(),
                                form = fields.getOrNull(13).orEmpty().trim(),
                                collocation = fields.getOrNull(14).orEmpty().trim(),
                                confusable = fields.getOrNull(15).orEmpty().trim(),
                            )
                        if (cand.isEmpty) continue
                        val deck = cur.getString(1) ?: ""
                        val sameBook = deckHint != null && deckHint.isNotBlank() && deck.contains(deckHint)
                        val score = (if (sameBook) 100 else 0) + cand.filledCount
                        if (score > bestScore) {
                            best = cand
                            bestScore = score
                        }
                    }
                }
                best
            }
        }.getOrElse { StudyDetail() }

    /** 只读卡的三字段（[detailOf] 的子集，保留这个入口给只需要三字段的地方） */
    suspend fun phrasesOf(
        word: String,
        deckHint: String? = null,
    ): StudyPhrases = detailOf(word, deckHint).phrases

    /**
     * 今日队列还剩多少个**词**（去重，不含卡重），用于「本组学完，还剩 N 个」。
     *
     * 为什么按词不按张（2026-12-08 改）：
     * - 同一词在多册各有一张卡，`counts()` 给的是「张」，会把 48 个词说成 60 张；
     * - 目标 R 的口径是「词」，队列也要同单位，否则「目标 20 个 / 还剩 60 张」根本不是一套账。
     *
     * 新词侧受当天硬上限 20 封顶；复习侧受当天硬上限 100 封顶（2026-12-14 拍板口径）。
     * 目标段 N / R 由达标账本另算，这里只负责「今天队列里还能继续学几个」。
     */
    suspend fun remaining(ctx: android.content.Context): Int =
        runCatching {
            withCol {
                val learnedNew = newAnsweredToday()
                val newCap = (VikiPlan.HARD_CAP_NEW - learnedNew).coerceAtLeast(0)
                val learnedRev = wordsDoneToday(ctx)
                val revCap = (VikiPlan.HARD_CAP_REVIEW - learnedRev).coerceAtLeast(0)
                val queued = backend.getQueuedCards(fetchLimit = 800, intradayLearningOnly = false).cardsList
                val seen = HashSet<Long>()
                var newLeft = 0
                var revLeft = 0
                for (q in queued) {
                    if (!seen.add(q.card.noteId)) continue
                    if (q.queue == QueuedCards.Queue.NEW) newLeft++ else revLeft++
                }
                minOf(newCap, newLeft) + minOf(revCap, revLeft)
            }
        }.getOrDefault(0)

    /** 今天已学过几个新词：按卡去重（`count(distinct cid)`），不是行数 */
    private fun com.ichi2.anki.libanki.Collection.newAnsweredToday(): Int {
        val start = (sched.dayCutoff - 86_400L) * 1000L
        return db.queryScalar("select count(distinct cid) from revlog where id > ? and type = 0", start)
    }

    /**
     * 结账一张卡。
     *
     * 评级按「题型给出的证据强度」给（2026-12-05 定稿）：
     * - 识别类答对 → GOOD（2026-12 口径调整：原先给 HARD，导致复习间隔涨不动、到期雪球）；
     * - 产出类（拼写 / 听写）答对 → GOOD：写得出，才配拉长间隔；
     * - 回炉后才答对 → HARD：错过一次，间隔别猛拉；
     * - 答错 → AGAIN（今天会再来一次）＋ 进错题本。
     *
     * @param produced 这道题是不是产出型（拼写 / 听写）
     * @param afterFail 这个词本轮已经答错过（回炉重考才对）
     */
    suspend fun settle(
        ctx: android.content.Context,
        word: StudyWord,
        correct: Boolean,
        produced: Boolean = false,
        afterFail: Boolean = false,
    ): Boolean =
        runCatching {
            // 调度与记账分开兜（2026-12-08 真机回归）：
            // 原来两步挤在同一个 runCatching 里，answerCard 一抛异常（卡不在队列 / 已答过 / 卡 id 失效）
            // 记账就整段被跳过——表现是「题答了、进度没涨」。真机上 through 就是这么漏掉的：
            // 它的 revlog 里没有今天的行，gdone 也没有它，只剩界面上的 4/5。
            val scheduled =
                runCatching {
                    withCol {
                        val card = Card(this, word.cardId)
                        sched.answerCard(card, ratingOf(correct, produced, afterFail))
                    }
                    true
                }.onFailure {
                    Timber.w(it, "VikiStudy: 结账时调度失败 cardId=${word.cardId} word=${word.word}")
                }.getOrDefault(false)
            // 目标进度按「词」记账：复习词答完就记一个，同一个词一天只算一次（见 VikiGoal）
            // 调度失败也照记：孩子确实过了这个词，进度不该因为一次写入失败倒退
            if (!word.isNew) markWordDone(ctx, word.word)
            if (!correct) {
                // 答错统一进错题本；产出型与识别型走的打标口径不同（产出型额外清计数，见 VikiWeak）
                if (produced) VikiWeak.markOutputWrong(ctx, word.word) else VikiWeak.markRecognizedWrong(ctx, word.word)
            }
            true
        }.getOrDefault(false)

    /** 评级映射，学习会话与小测共用这一处 */
    internal fun ratingOf(
        correct: Boolean,
        produced: Boolean,
        afterFail: Boolean = false,
    ): Rating =
        if (!correct) {
            Rating.AGAIN
        } else if (produced) {
            Rating.GOOD
        } else if (afterFail) {
            // 回炉重考才对：给 HARD，间隔小幅增长
            Rating.HARD
        } else {
            // 识别类一次答对：给 GOOD，间隔正常增长（不再像以前那样永远只涨一点）
            Rating.GOOD
        }

    /**
     * 按单词结账（小测用：小测只有词，没有 cardId）。
     *
     * 一个词可能在多册里各有一张卡，只答其中一张，否则同一次作答会被记两遍。
     * 优先答「已经不是新卡」的那张，没有才走新卡 —— 新卡答完即从「新」里毕业，
     * 这样老师留词、自建词本里没学过的词也能通过小测正式入学。
     */
    suspend fun settleByWord(
        ctx: android.content.Context,
        word: String,
        correct: Boolean,
        produced: Boolean = false,
    ): Int =
        runCatching {
            val nids = VikiWeak.noteIdsOf(word)
            val answered =
                withCol {
                    val cids = mutableListOf<Pair<Long, Int>>()
                    nids.forEach { nid ->
                        db.query("select id, type from cards where nid = $nid").use { cur ->
                            while (cur.moveToNext()) cids.add(cur.getLong(0) to cur.getInt(1))
                        }
                    }
                    // -1 = 没有卡可答（withCol 的返回类型要 Int，不能用 false 占位）
                    if (cids.isEmpty()) return@withCol -1
                    val target = cids.firstOrNull { it.second != 0 } ?: cids.first()
                    // 调度单兜一层：答不进去也要把「这个词今天过了」记下来（同 settle）
                    runCatching { sched.answerCard(Card(this, target.first), ratingOf(correct, produced)) }
                        .onFailure { Timber.w(it, "VikiStudy: 小测结账调度失败 word=$word cardId=${target.first}") }
                    // 第二项是卡 type：0 = 新卡，其余都算复习词
                    target.second
                }
            if (answered < 0) return@runCatching -1
            if (answered != 0) markWordDone(ctx, word)
            if (!correct) {
                if (produced) VikiWeak.markOutputWrong(ctx, word) else VikiWeak.markRecognizedWrong(ctx, word)
            }
            // 返回卡 type：0 = 新卡（小测不算新词完成），其余 = 复习词（要记一笔完成）
            answered
        }.getOrDefault(-1)
}
