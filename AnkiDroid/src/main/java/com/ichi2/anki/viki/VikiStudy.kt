// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「学习会话」的数据层——取一组今日队列的卡、读字段、按检测结果结账。
//
// 与「小测」不同，学习会话**会写调度**：一组词先逐个看卡（看词→释义→例句），
// 组内做一遍 4 选 1 检测，检测通过按 GOOD 结账、没通过按 AGAIN 结账并进错题本。
// 队列来自计划册原册的直读 SQL（#130 根治：不再建分段筛牌组，见 VikiPlan.readyReviewCards / readyNewCards）。
package com.ichi2.anki.viki

import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.report.WordReport
import com.ichi2.anki.utils.ext.answerCard
import com.ichi2.anki.viki.ui.VikiLibrary
import com.ichi2.anki.viki.ui.cnOnly
import com.ichi2.anki.viki.ui.vikiGoalNew
import com.ichi2.anki.viki.ui.vikiMixNewQuota
import com.ichi2.anki.viki.ui.vikiReviewCap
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
    /**
     * 是否限定词集练习（错题本 / 词本 / 词书练这本）。true 时按题型分级结算：
     * 产出题（拼写 / 听写）照常写 Anki 调度；识别选择题不写调度、不计今日目标；
     * 新词（看卡→检测后）写调度，计划册外的只写调度不计新词进度。主会话为 false（一律写调度）。
     */
    val scopePractice: Boolean = false,
)

/** 结账结果：是否落库、以及这次该按哪一类计入今日目标（2026-12-18 口径） */
data class SettleOutcome(
    /** 卡 type：0=新卡，>0=已学，-1=没找到卡 */
    val cardType: Int = -1,
    /** 是否真的写了 Anki 调度（落库成功） */
    val scheduled: Boolean = false,
    /** 是否计入今日新词进度（计划册内新词、走完看卡→检测） */
    val countAsNew: Boolean = false,
    /** 是否计入今日已复习（必须是作答前属于今日到期盘的词） */
    val countAsReview: Boolean = false,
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
    /** 第 6 字段：图片文件名；只用词图，不再让旧资产的同名词条图抢走 */
    val image: String = "",
    val form: String = "",
    val collocation: String = "",
    val confusable: String = "",
) {
    val phrases: StudyPhrases get() = StudyPhrases(form, collocation, confusable)

    /** 内容完整度：同词跨册时用来挑「字段最全」的那条笔记 */
    val filledCount: Int
        get() =
            listOf(pos, cn, exampleEn, exampleCn, image, form, collocation, confusable)
                .count { it.isNotBlank() }

    val isEmpty: Boolean get() = cn.isBlank() && exampleEn.isBlank() && phrases.isEmpty
}

/** 首页三个入口：新词优先 / 复习优先 / 正常（正常＝目标池复习+新词混出） */
enum class StudyMode { NORMAL, NEW_FIRST, REVIEW_FIRST }

/** 主会话出词范围：开始学习混出 / 只看新词 / 该复习啦 */
enum class StudyFilter { MIXED, NEW_ONLY, REVIEW_ONLY }

/** 池分层：核心池＝目标内剩余；继续池＝两目标达成后的硬上限剩余（加分项） */
enum class PoolPhase { CORE, CONT }

/** 一组词的取词顺序（仅指定词集路径 nextBatchInWords 使用；主会话已改段枚举） */
enum class BatchOrder {
    /** 新卡排前面（「新词」入口） */
    NEW_FIRST,

    /** 按队列原顺序，不重排（「复习」入口） */
    QUEUE_AS_IS,

    /** 到期/学习中排前面，新卡垫底（错题本 / 词本限定词集用） */
    DUE_FIRST,
}

/**
 * 分段剩余账本（路线丙）：核心池 / 继续池 × 复习 / 新词，供段切换与四类结算判定。
 * 口径与 [nextBatch] 同一套预算，避免「还剩 N」和实际取词两套账（#72）。
 */
data class RemainingInfo(
    /** 核心池可取：复习目标内、且库存有货的个数（min(目标余量, 就绪库存)） */
    val revCore: Int,
    /** 核心池可取：新词目标内、且库存有货的个数（min(目标余量, 新卡库存)） */
    val newCore: Int,
    /** 继续池：复习硬上限内还能练几个 */
    val revCont: Int,
    /** 继续池：新词硬上限内还能练几个 */
    val newCont: Int,
    /** 复习目标余量：封顶目标 − 今日已复习；库存空不把余量压成 0（目标达没达只看余量） */
    val remRev: Int = 0,
    /** 新词目标余量：新词目标 − 今日已学新词 */
    val remNew: Int = 0,
) {
    /** 目标池是否已全部达成（按目标余量判定；不被库存空导致的可取数 0 误判清空） */
    val coreCleared: Boolean get() = remRev == 0 && remNew == 0

    /** 继续池是否掏空 */
    val contEmpty: Boolean get() = revCont == 0 && newCont == 0

    /** 全部掏空 */
    val allEmpty: Boolean get() = coreCleared && contEmpty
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
     * 取下一组词（2026-12-18 恢复原设计：目标池/继续池内复习与新词混出）。
     *
     * 组内配比按旧设置 `viki_mix_new_quota`（默认 2，一组给新词留几个位置）：
     *   n = min(新词可用, quota)，r = min(复习可用, size - n)，再按「先复习余量、后新词余量」
     * 把同一池凑满 size（绝不跨目标池/继续池）。
     * 目标池每侧可用 = 该侧剩余目标 ∩ 库存（复习目标=动态：当天到期数封顶，新词目标=每天新词数），
     * 所以清完目标池结算时正好双 100%、不超不少；继续池每侧可用 = 硬上限剩余 ∩ 库存，允许超目标。
     */
    suspend fun nextBatch(
        phase: PoolPhase = PoolPhase.CORE,
        filter: StudyFilter = StudyFilter.MIXED,
        size: Int = BATCH_SIZE,
        ctx: android.content.Context? = null,
    ): List<StudyWord> =
        try {
            if (ctx == null) return emptyList()
            Timber.w("VikiStudy: nextBatch begin phase=%s filter=%s", phase, filter)
            val lib = runCatching { VikiLibrary.read(ctx) }.getOrNull()
            Timber.w("VikiStudy: nextBatch lib ready cached=%b", lib != null)
            val mixQuota = vikiMixNewQuota(ctx)
            Timber.w("VikiStudy: nextBatch acquire col phase=%s filter=%s size=%d", phase, filter, size)
            withCol {
                Timber.w("VikiStudy: nextBatch col acquired phase=%s", phase)
                val learnedNew = settledNewToday(ctx)
                val learnedRev = settledRevToday(ctx)
                Timber.w("VikiStudy: nextBatch learned new=%d rev=%d", learnedNew, learnedRev)
                val newAvail: Int
                val revAvail: Int
                if (phase == PoolPhase.CORE) {
                    val remNew = (vikiGoalNew(ctx) - learnedNew).coerceAtLeast(0)
                    val remRev = (reviewGoal(ctx, learnedRev) - learnedRev).coerceAtLeast(0)
                    newAvail = minOf(remNew, VikiPlan.countPlanNew(this, ctx))
                    revAvail = minOf(remRev, VikiPlan.countDueReview(this, ctx))
                } else {
                    val newCapLeft = (VikiPlan.HARD_CAP_NEW - learnedNew).coerceAtLeast(0)
                    val revCapLeft = (VikiPlan.HARD_CAP_REVIEW - learnedRev).coerceAtLeast(0)
                    newAvail = minOf(newCapLeft, VikiPlan.countPlanNew(this, ctx))
                    revAvail = minOf(revCapLeft, VikiPlan.countDueReview(this, ctx))
                }
                Timber.w("VikiStudy: nextBatch avail new=%d rev=%d", newAvail, revAvail)
                val allowNew = filter != StudyFilter.REVIEW_ONLY
                val allowRev = filter != StudyFilter.NEW_ONLY
                var n = if (allowNew) minOf(newAvail, mixQuota) else 0
                var r = if (allowRev) minOf(revAvail, (size - n).coerceAtLeast(0)) else 0
                // 同一池内凑满整组：先补复习余量，再补新词余量（绝不跨池）
                if (allowRev && r + n < size) r += minOf((revAvail - r).coerceAtLeast(0), size - r - n)
                if (allowNew && r + n < size) n += minOf((newAvail - n).coerceAtLeast(0), size - r - n)
                if (r + n == 0) return@withCol emptyList<StudyWord>()

                val revPicked = if (r > 0) VikiPlan.readyReviewCards(this, ctx, r) else emptyList()
                val newPicked = if (n > 0) VikiPlan.readyNewCards(this, ctx, n) else emptyList()
                if (revPicked.isEmpty() && newPicked.isEmpty()) return@withCol emptyList<StudyWord>()

                val learnedHeads = if (newPicked.isNotEmpty()) learnedWordHeads() else emptySet()
                val allNids = (revPicked + newPicked).map { it.second }.distinct()
                val fields = HashMap<Long, List<String>>()
                db
                    .query(
                        "select id, flds from notes where id in (${allNids.joinToString(",")})",
                    ).use { cur ->
                        while (cur.moveToNext()) {
                            fields[cur.getLong(0)] = (cur.getString(1) ?: "").split('\u001f')
                        }
                    }
                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                // 组内顺序按旧口径：复习在前、新词在后
                for ((cid, nid) in revPicked) {
                    if (out.size >= size) break
                    if (!seenNotes.add(nid)) continue
                    val f = fields[nid] ?: continue
                    val sw = studyWordOf(cid, f, isNew = false, lib = lib) ?: continue
                    out.add(sw)
                }
                for ((cid, nid) in newPicked) {
                    if (out.size >= size) break
                    if (!seenNotes.add(nid)) continue
                    val f = fields[nid] ?: continue
                    val head =
                        f
                            .getOrNull(0)
                            .orEmpty()
                            .trim()
                            .lowercase()
                    if (head in learnedHeads) continue
                    val sw = studyWordOf(cid, f, isNew = true, lib = lib) ?: continue
                    out.add(sw)
                }
                Timber.w("VikiStudy: nextBatch picked n=%d r=%d out=%d", n, r, out.size)
                out
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.w(e, "VikiStudy: nextBatch failed")
            emptyList()
        }

    /**
     * 词级已学词头集合：任一册卡 `type≠0`（lrn / rev / 重学）即算该词已学（SPEC §9.3 口径 1）。
     * 供主会话新词段排除已学词的未学副本；指定词集 / 错题本路径不走这个过滤。
     */
    private fun com.ichi2.anki.libanki.Collection.learnedWordHeads(): Set<String> {
        val heads = HashSet<String>()
        db
            .query(
                "select distinct n.flds from notes n join cards c on c.nid = n.id where c.type != 0",
            ).use { cur ->
                while (cur.moveToNext()) {
                    val f = (cur.getString(0) ?: "").split('\u001f')
                    val h =
                        f
                            .firstOrNull()
                            ?.trim()
                            ?.lowercase()
                            .orEmpty()
                    if (h.isNotEmpty()) heads.add(h)
                }
            }
        return heads
    }

    /**
     * 词库条目是全库合并后的完整义项；存量 note 可能只带了其中一个义项（如 fine 只录了「罚款」）。
     * note 的释义正好是词库完整释义里的一个子项时，以词库为准补全，避免旧包/旧库只显示半个词。
     */
    internal fun richerLibraryMeaning(
        lib: VikiLibrary?,
        word: String,
        cn: String,
        pos: String,
    ): Pair<String, String> {
        val e = lib?.entryOf(word) ?: return pos to cn
        val libCn = e.cn.trim()
        if (libCn.isEmpty()) return pos to cn
        val noteBody = cnOnly(cn)
        val libBody = cnOnly(libCn)
        if (noteBody.isEmpty() || libBody.length <= noteBody.length || !libBody.contains(noteBody)) return pos to cn
        // libCn 自带 `adj.…；n.…` 词性标记，pos 留空交给 vikiSenses 按标记拆行；再塞一个 pos 会重复成「形容词 adj.…」
        return "" to libCn
    }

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
        lib: VikiLibrary? = null,
    ): StudyWord? {
        val word = f.getOrNull(0).orEmpty().trim()
        if (word.isBlank()) return null
        val cn = f.getOrNull(3).orEmpty().trim()
        if (cn.isBlank()) return null
        val (meaningPos, meaningCn) =
            richerLibraryMeaning(lib, word, cn, f.getOrNull(2).orEmpty().trim())
        return StudyWord(
            cardId = cardId,
            word = word,
            ipa = f.getOrNull(1).orEmpty().trim(),
            ipaUs = if (f.size > 12) f[12].trim() else "",
            syllable = f.getOrNull(9).orEmpty().trim(),
            pos = meaningPos,
            cn = meaningCn,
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
            val lib = ctx?.let { runCatching { VikiLibrary.read(it) }.getOrNull() }
            // 第一段：SQL 挑本批候选卡（nid 选优 + 排序），只算出候选 cid 集合
            var candNids: Set<Long> = emptySet()

            // 口径②（SPEC §9.3）：每词主卡（cid/nid/type），带出第二段直出。
            // 已学主卡可能未到期、不在后端就绪队列，错题本 / 词本仍要练它，不能退而取未学副本。
            class Primary(
                val cid: Long,
                val nid: Long,
                val type: Int,
            )
            val primaries = mutableListOf<Primary>()
            val candidateCids =
                withCol {
                    val keys = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                    if (keys.isEmpty()) return@withCol emptyList<Long>()

                    val planNames =
                        if (ctx == null) {
                            emptyList()
                        } else {
                            runCatching {
                                with(VikiPlan) { deckNamesForPlan(ctx, books(ctx)) }
                            }.getOrDefault(emptyList())
                        }

                    // 每个词收集跨册候选卡，挑主卡：已学(type≠0)优先 > 计划册内 > 字段更全/间隔更成熟
                    // （SPEC §9.3 口径 2：作答落主卡，不在未学副本上重复作答）。
                    data class Cand(
                        val cid: Long,
                        val nid: Long,
                        val type: Int,
                        val due: Long,
                        val ivl: Int,
                        val inPlan: Boolean,
                        val richness: Int,
                        val length: Int,
                    )
                    val byWord = HashMap<String, MutableList<Cand>>()
                    db
                        .query(
                            "select c.id, c.nid, c.type, c.due, c.ivl, n.flds, d.name from notes n " +
                                "join cards c on c.nid = n.id join decks d on d.id = c.did",
                        ).use { cur ->
                            while (cur.moveToNext()) {
                                val fields = (cur.getString(5) ?: "").split('\u001f')
                                val key =
                                    fields
                                        .firstOrNull()
                                        ?.trim()
                                        ?.lowercase()
                                        .orEmpty()
                                if (key !in keys) continue
                                val deck = cur.getString(6) ?: ""
                                val inPlan = VikiPlan.isStudyDeck(deck) || planNames.any { deck.contains(it) }
                                val richness =
                                    NOTE_CONTENT_FIELDS.count { fields.getOrNull(it).orEmpty().isNotBlank() }
                                val length =
                                    NOTE_CONTENT_FIELDS.sumOf {
                                        fields
                                            .getOrNull(it)
                                            .orEmpty()
                                            .trim()
                                            .length
                                    }
                                byWord.getOrPut(key) { mutableListOf() }.add(
                                    Cand(
                                        cur.getLong(0),
                                        cur.getLong(1),
                                        cur.getInt(2),
                                        cur.getLong(3),
                                        cur.getInt(4),
                                        inPlan,
                                        richness,
                                        length,
                                    ),
                                )
                            }
                        }
                    if (byWord.isEmpty()) return@withCol emptyList<Long>()

                    fun candRank(c: Cand): Int =
                        when {
                            c.type != 0 && c.inPlan -> 0
                            c.type != 0 -> 1
                            c.inPlan -> 2
                            else -> 3
                        }
                    val primaryCids = HashSet<Long>()
                    val rows = mutableListOf<LongArray>()
                    byWord.entries.forEach { (_, list) ->
                        list.sortWith(
                            compareBy({ candRank(it) }, { -it.ivl }, { -it.richness }, { -it.length }),
                        )
                        val main = list.first()
                        primaryCids.add(main.cid)
                        primaries.add(Primary(main.cid, main.nid, main.type))
                        list.forEach {
                            rows.add(longArrayOf(it.cid, it.nid, it.type.toLong(), it.due))
                        }
                    }

                    val isNewOf: (LongArray) -> Boolean = { it[2] == 0L }
                    val ordered =
                        when (order) {
                            BatchOrder.NEW_FIRST -> rows.sortedWith(compareBy({ if (isNewOf(it)) 0 else 1 }, { it[3] }))
                            BatchOrder.QUEUE_AS_IS -> rows.sortedBy { it[3] }
                            BatchOrder.DUE_FIRST -> rows.sortedWith(compareBy({ if (isNewOf(it)) 1 else 0 }, { it[3] }))
                        }

                    // nid 去重，主卡先入，同词其余卡排后兜底；按优先序多取一倍兜底不可学卡
                    val seenCandNids = HashSet<Long>()
                    val cids = mutableListOf<Long>()
                    for (cid in primaryCids) {
                        cids.add(cid)
                    }
                    for (row in ordered) {
                        if (!seenCandNids.add(row[1])) continue
                        if (row[0] in primaryCids) continue
                        cids.add(row[0])
                        if (cids.size >= size * 2) break
                    }
                    candNids = seenCandNids.toSet()
                    cids
                }
            if (candidateCids.isEmpty()) return@runCatching emptyList<StudyWord>()

            // #2026-12-18：不再把限定词集装进临时筛牌组（去顶部校验依赖）。
            // 主卡直出后结账走「清内核队列缓存 → CardAnswer 直交」同一条路（见 settle）。
            withCol {
                val seenNotes = HashSet<Long>()
                val out = mutableListOf<StudyWord>()
                for (p in primaries) {
                    if (out.size >= size) break
                    if (!seenNotes.add(p.nid)) continue
                    val card = Card(this, p.cid)
                    val f = card.note(this).fields
                    val sw = studyWordOf(p.cid, f, p.type == 0, lib = lib) ?: continue
                    out.add(sw.copy(scopePractice = true))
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
                db
                    .query(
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
                                    image = fields.getOrNull(6).orEmpty().trim(),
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
     * 分段剩余账本（复习/新词 × 核心/继续），用于段切换与四类结算判定。
     *
     * 为什么按词不按张（2026-12-08 改）：
     * - 同一词在多册各有一张卡，`counts()` 给的是「张」，会把 48 个词说成 60 张；
     * - 目标 R 的口径是「词」，队列也要同单位，否则「目标 20 个 / 还剩 60 张」根本不是一套账。
     *
     * 核心池按目标剩余封顶；继续池按硬上限（新词 20 / 复习 100）剩余封顶。
     * 与 [nextBatch] 同一套预算，避免「还剩 N」和实际取词两套账（#72）。
     */
    suspend fun remaining(ctx: android.content.Context): RemainingInfo =
        runCatching {
            withCol {
                val learnedNew = settledNewToday(ctx)
                val learnedRev = settledRevToday(ctx)
                val remNew = (vikiGoalNew(ctx) - learnedNew).coerceAtLeast(0)
                // 复习目标按复习盘子（剩余就绪 + 今日已复习）封顶；库存不足时目标随盘子收窄
                val remRev = (reviewGoal(ctx, learnedRev) - learnedRev).coerceAtLeast(0)
                val newCapLeft = (VikiPlan.HARD_CAP_NEW - learnedNew).coerceAtLeast(0)
                val revCapLeft = (VikiPlan.HARD_CAP_REVIEW - learnedRev).coerceAtLeast(0)
                // 剩余库存直接数库（计划册新卡 / 计划册内到期复习，#110 甲），不经过当前选中的分段临时快照：
                // 复习段快照是纯复习 deck，后端队列看不到新卡，若按队列统计 newLeft 会被压成 0，
                // 把新词核心剩余一并算成 0，结算页误判「目标全部达成」、挡住跨段进新词（#84）。
                val newLeft = VikiPlan.countPlanNew(this, ctx)
                val revLeft = VikiPlan.countDueReview(this, ctx)
                RemainingInfo(
                    revCore = minOf(remRev, revLeft),
                    newCore = minOf(remNew, newLeft),
                    revCont = minOf(revCapLeft, revLeft),
                    newCont = minOf(newCapLeft, newLeft),
                    remRev = remRev,
                    remNew = remNew,
                )
            }
        }.getOrDefault(RemainingInfo(0, 0, 0, 0))

    /** 今天已结算的新词数（词级去重，读 dayword 账本，与首页/上报同源；见 SPEC §9.3） */
    private fun settledNewToday(ctx: android.content.Context?): Int = ctx?.let { WordReport.settledToday(it).first } ?: 0

    /** 今天已结算的复习词数（词级去重，读 dayword 账本，与首页/上报同源；见 SPEC §9.3） */
    private fun settledRevToday(ctx: android.content.Context?): Int = ctx?.let { WordReport.settledToday(it).second } ?: 0

    /**
     * 复习目标封顶值：`min(设置上限, 复习盘子)`；复习盘子 = 计划册就绪复习 + 今日已复习词。
     * 库存不足时目标随盘子收窄，不挂一个凑不齐的设置值当分母；与首页 / 达标账同一本账。
     */
    private fun com.ichi2.anki.libanki.Collection.reviewGoal(
        ctx: android.content.Context?,
        learnedRev: Int,
    ): Int {
        val cap = vikiReviewCap(ctx)
        if (ctx == null) return if (cap > 0) minOf(cap, learnedRev) else learnedRev
        val due = VikiPlan.countDueReview(this, ctx)
        val pool = due + learnedRev
        return if (cap > 0) minOf(cap, pool) else pool
    }

    /**
     * 结账一张卡（主会话 / 错题本 / 词本共用）。
     *
     * 2026-12-18 口径：
     * - 主会话（scopePractice=false）：一律写 Anki 调度（SQL 选卡 → 清内核队列缓存 → CardAnswer 直交）；
     * - 限定词集（scopePractice=true）：产出题（拼写/听写）写调度；识别选择题不写调度、不计目标；
     *   新词（看卡→检测，isNew=true 且卡仍 type=0）写调度；
     * - 计入今日目标：新词必须是计划册内的词；复习必须是作答前属于今日到期盘（cardDueNow）的词，
     *   计划外 / 未到期的提前复习只写调度、不增加已复习数。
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
    ): SettleOutcome =
        runCatching {
            var cardType = -1
            var dueBefore = false
            withCol {
                cardType = with(VikiPlan) { cardTypeAndBook(word.cardId)?.first ?: -1 }
                dueBefore = with(VikiPlan) { cardDueNow(word.cardId) }
            }
            val allowSchedule = !word.scopePractice || produced || (word.isNew && cardType == 0)
            var scheduled = false
            if (allowSchedule && cardType >= 0) {
                scheduled =
                    runCatching {
                        withCol { commitAnswerCard(word.cardId, ratingOf(correct, produced, afterFail)) }
                        true
                    }.onFailure {
                        Timber.w(it, "VikiStudy: 结账时调度失败 cardId=${word.cardId} word=${word.word}")
                    }.getOrDefault(false)
                Timber.w(
                    "VikiStudy: 结账 word=${word.word} cardId=${word.cardId} type=$cardType " +
                        "scope=${word.scopePractice} produced=$produced scheduled=$scheduled dueBefore=$dueBefore",
                )
            } else {
                Timber.i(
                    "VikiStudy: 本次不写调度 word=${word.word} cardId=${word.cardId} type=$cardType " +
                        "scope=${word.scopePractice} produced=$produced isNew=${word.isNew}",
                )
            }
            if (!correct) {
                if (produced) VikiWeak.markOutputWrong(ctx, word.word) else VikiWeak.markRecognizedWrong(ctx, word.word)
            }
            val inPlanBook = word.bookCode.trim().let { it.isNotEmpty() && it in VikiPlan.books(ctx) }
            SettleOutcome(
                cardType = cardType,
                scheduled = scheduled,
                countAsNew = scheduled && cardType == 0 && word.isNew && inPlanBook,
                countAsReview = scheduled && cardType != 0 && dueBefore,
            )
        }.getOrDefault(SettleOutcome())

    /** 提交一次答案：先作废内核内存队列缓存（否则 answer_card 会校验队首报 not at top of queue），再直交落库 */
    private fun com.ichi2.anki.libanki.Collection.commitAnswerCard(
        cardId: Long,
        rating: Rating,
    ) {
        val origDeck = decks.selected()
        val otherDeck = decks.allNamesAndIds().firstOrNull { it.id != origDeck }?.id
        if (otherDeck != null) {
            decks.setCurrent(otherDeck)
            decks.setCurrent(origDeck)
        }
        val states = backend.getSchedulingStates(cardId)
        val answer = sched.answerCard(Card(this, cardId).apply { startTimer() }, states, rating)
        sched.answerCard(answer)
    }

    /**
     * 评级映射，学习会话与小测共用这一处：
     * 识别类答对 → GOOD；产出类答对 → GOOD；回炉答对 → HARD；答错 → AGAIN。
     */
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
            Rating.HARD
        } else {
            Rating.GOOD
        }

    /**
     * 按单词结账（小测用：小测只有词，没有 cardId）。
     *
     * 2026-12-18：产出题（拼写/听写）才写 Anki 调度；识别选择题不写调度、不计目标。
     * 主卡选择：已学(type≠0)优先、间隔成熟(ivl 大)优先；新卡（type=0）小测里没有看卡环节，
     * 不写调度也不计新词。计入已复习：仅当写调度成功且作答前属于今日到期盘。
     */
    suspend fun settleByWord(
        ctx: android.content.Context,
        word: String,
        correct: Boolean,
        produced: Boolean = false,
    ): SettleOutcome =
        runCatching {
            val nids = VikiWeak.noteIdsOf(word)
            var targetCid = -1L
            var cardType = -1
            var dueBefore = false
            withCol {
                data class SettleCard(
                    val cid: Long,
                    val type: Int,
                    val ivl: Int,
                )
                val cids = mutableListOf<SettleCard>()
                nids.forEach { nid ->
                    db.query("select id, type, ivl from cards where nid = $nid").use { cur ->
                        while (cur.moveToNext()) {
                            cids.add(SettleCard(cur.getLong(0), cur.getInt(1), cur.getInt(2)))
                        }
                    }
                }
                if (cids.isEmpty()) return@withCol
                // 已学优先，已学内部间隔更成熟（ivl 大）优先；新卡垫底
                cids.sortWith(compareBy({ if (it.type != 0) 0 else 1 }, { -it.ivl }))
                val target = cids.first()
                targetCid = target.cid
                cardType = target.type
                dueBefore = with(VikiPlan) { cardDueNow(targetCid) }
            }
            if (targetCid < 0) return@runCatching SettleOutcome()
            var scheduled = false
            if (produced && cardType != 0) {
                scheduled =
                    runCatching {
                        withCol { commitAnswerCard(targetCid, ratingOf(correct, produced)) }
                        true
                    }.onFailure {
                        Timber.w(it, "VikiStudy: 小测结账调度失败 word=$word cardId=$targetCid")
                    }.getOrDefault(false)
                Timber.w(
                    "VikiStudy: 小测结账 word=$word cardId=$targetCid type=$cardType " +
                        "produced=$produced scheduled=$scheduled dueBefore=$dueBefore",
                )
            } else {
                Timber.i("VikiStudy: 小测不写调度 word=$word type=$cardType produced=$produced")
            }
            if (!correct) {
                if (produced) VikiWeak.markOutputWrong(ctx, word) else VikiWeak.markRecognizedWrong(ctx, word)
            }
            SettleOutcome(
                cardType = cardType,
                scheduled = scheduled,
                countAsNew = false,
                countAsReview = scheduled && cardType != 0 && dueBefore,
            )
        }.getOrDefault(SettleOutcome())
}
