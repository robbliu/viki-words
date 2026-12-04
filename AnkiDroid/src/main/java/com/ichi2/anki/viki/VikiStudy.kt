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
     */
    suspend fun nextBatch(
        order: BatchOrder = BatchOrder.NEW_FIRST,
        size: Int = BATCH_SIZE,
    ): List<StudyWord> =
        runCatching {
            withCol {
                val queued = backend.getQueuedCards(fetchLimit = size * 4, intradayLearningOnly = false).cardsList
                val ordered =
                    when (order) {
                        // 新卡排最前
                        BatchOrder.NEW_FIRST -> queued.sortedBy { q -> if (q.queue == QueuedCards.Queue.NEW) 0 else 1 }
                        // 不动队列顺序（Anki 自己按期排的那套）
                        BatchOrder.QUEUE_AS_IS -> queued
                        // 到期卡（含学习中）排前，新卡垫底：一组里先把该复习的还掉，名额不够才补新词
                        BatchOrder.DUE_FIRST -> queued.sortedBy { q -> if (q.queue == QueuedCards.Queue.NEW) 1 else 0 }
                    }
                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                for (qc in ordered) {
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
     * @param words 范围内的词（大小写不敏感）
     */
    suspend fun nextBatchInWords(
        words: Set<String>,
        order: BatchOrder = BatchOrder.DUE_FIRST,
        size: Int = BATCH_SIZE,
    ): List<StudyWord> =
        runCatching {
            withCol {
                val keys = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                if (keys.isEmpty()) return@withCol emptyList<StudyWord>()

                // 按 Word 字段（flds 的第一段）挑 note：一个词可能出现在多册里，所以是复数的
                val noteIds = mutableListOf<Long>()
                db.query("select id, flds from notes").use { cur ->
                    while (cur.moveToNext()) {
                        val head =
                            (cur.getString(1) ?: "")
                                .split('\u001f')
                                .firstOrNull()
                                .orEmpty()
                                .trim()
                        if (head.lowercase() in keys) noteIds.add(cur.getLong(0))
                    }
                }
                if (noteIds.isEmpty()) return@withCol emptyList<StudyWord>()

                // cardId / due / 是否新卡（type == 0）
                val rows = mutableListOf<Triple<Long, Long, Boolean>>()
                db.query("select id, type, due from cards where nid in (${noteIds.joinToString(",")})").use { cur ->
                    while (cur.moveToNext()) {
                        rows.add(Triple(cur.getLong(0), cur.getLong(2), cur.getInt(1) == 0))
                    }
                }
                if (rows.isEmpty()) return@withCol emptyList<StudyWord>()

                val ordered =
                    when (order) {
                        BatchOrder.NEW_FIRST -> rows.sortedWith(compareBy({ if (it.third) 0 else 1 }, { it.second }))
                        BatchOrder.QUEUE_AS_IS -> rows.sortedBy { it.second }
                        BatchOrder.DUE_FIRST -> rows.sortedWith(compareBy({ if (it.third) 1 else 0 }, { it.second }))
                    }

                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                for (row in ordered) {
                    if (out.size >= size) break
                    val card = Card(this, row.first)
                    val note = card.note(this)
                    if (!seenNotes.add(note.id)) continue
                    out.add(studyWordOf(row.first, note.fields, row.third) ?: continue)
                }
                out
            }
        }.getOrElse { emptyList() }

    /** 指定词集里有几条词条（界面上「本范围共 N 个词」用） */
    suspend fun countInWords(words: Set<String>): Int =
        runCatching {
            withCol {
                val keys = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                if (keys.isEmpty()) return@withCol 0
                var notes = 0
                db.query("select flds from notes").use { cur ->
                    while (cur.moveToNext()) {
                        val head =
                            (cur.getString(0) ?: "")
                                .split('\u001f')
                                .firstOrNull()
                                .orEmpty()
                                .trim()
                        if (head.lowercase() in keys) notes++
                    }
                }
                notes
            }
        }.getOrDefault(0)

    /**
     * 今日队列还剩多少张（含新卡/学习中/待复习），用于「本组学完，还剩 N 张」。
     *
     * 筛牌组会按每日上限重新收卡（1429 张新卡永远能收满 20），所以 `counts().new` 不反映
     * 「今天还能学几个新词」。这里按 daily.new 减去今天已答过的新卡数（revlog type=0）再封顶。
     */
    suspend fun remaining(ctx: android.content.Context): Int =
        runCatching {
            withCol {
                val c = sched.counts()
                val learned = newAnsweredToday()
                val left = (VikiPlan.newPerDay(ctx) - learned).coerceAtLeast(0)
                left.coerceAtMost(c.new) + c.lrn + c.rev
            }
        }.getOrDefault(0)

    /** 今天已经答过的新卡数：revlog 里 type=0 的行，一行就是一次新卡作答 */
    private fun com.ichi2.anki.libanki.Collection.newAnsweredToday(): Int {
        val start = (sched.dayCutoff - 86_400L) * 1000L
        return db.queryScalar("select count(*) from revlog where id > ? and type = 0", start)
    }

    /**
     * 结账一张卡：检测通过 → GOOD，没通过 → AGAIN（今天会再来一次）＋ 进错题本。
     * AGAIN 不额外改到期日，交给调度器自己按「今天再来」处理。
     */
    suspend fun settle(
        ctx: android.content.Context,
        word: StudyWord,
        correct: Boolean,
    ): Boolean =
        runCatching {
            withCol {
                val card = Card(this, word.cardId)
                sched.answerCard(card, if (correct) Rating.GOOD else Rating.AGAIN)
            }
            if (!correct) {
                // 答错只打标、不动出本进度；答对若出的是拼写 / 听写 / 乱序拼词，
                // 由界面侧调 VikiWeak.markOutputRight 推进「移出错题本」次数（与小测同一口径，见规格 §3）
                VikiWeak.markRecognizedWrong(ctx, word.word)
            }
            true
        }.getOrDefault(false)
}

