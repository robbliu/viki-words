// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「学习计划」——新词与复习都只来自计划里选中的册（对齐 Anki 按牌组分支复习的原始模型）。
//
// 为什么用「筛牌组」而不是改每册的每日新卡上限：
// Anki 学习父牌组时只用父牌组自己的上限，子牌组上限会被忽略，
// 所以「新词、复习都只在计划册内」只能靠筛牌组（filtered deck）表达。
// 2026-12-17（#110 甲方案）：复习计数 / 复习取词由旧「全库已学册」收窄到计划册，
// 与新词同范围、同就绪口径，避免别册 / 未到期 / 埋没 / 脏 lrn 卡把首页「该复习」和
// remaining.revLeft 抬高，导致 coreCleared 误判、挡住继续池新词兜底。
package com.ichi2.anki.viki

import android.content.Context
import androidx.preference.PreferenceManager
import anki.decks.Deck.Filtered.SearchTerm.Order
import anki.decks.DeckKt.FilteredKt.searchTerm
import anki.decks.DeckKt.filtered
import anki.decks.filteredDeckForUpdate
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.viki.ui.VikiLibrary

object VikiPlan {
    const val PREF_PLAN_BOOKS = "viki_plan_books"

    /*
     * 【已作废 · #130 根治 2026-12-18】主学习会话的「今日复习 / 今日新词」筛牌组。
     *
     * 以前复习段、新词段各建一份纯一类 filtered deck，卡会被搬进筛牌组（did=筛牌组、odid=原册、
     * due=负序号、odue=原到期）。「按 did 算库存 / 按 odid 算库存」两套口径从此分裂：计数漏掉
     * 筛牌组里的卡（#130 该复习=0、#118 残留卡），新词计数也少 20。现在主会话直接在计划册原册上
     * 取词 / 计数 / 结账（见文件末尾），这两个名字只留给 [migrateOffStudyDecks] 清理旧数据。
     */

    /** 旧复习段快照名（只用于迁移清理） */
    internal const val STUDY_DECK_NAME_REVIEW = "Viki Words::今日复习"

    /** 旧新词段快照名（只用于迁移清理） */
    internal const val STUDY_DECK_NAME_NEW = "Viki Words::今日新词"

    /** 更早的旧学习快照名（已作废，迁移时一并清掉） */
    private const val LEGACY_STUDY_DECK_NAME = "Viki Words::今日学习"

    /** 限定词集（错题本 / 我的词本）临时快照：只装本批挑中的卡，贴后端队列顶部（#80 甲） */
    internal const val SCOPE_DECK_NAME = "Viki Words::限时词集"

    /** 命中旧分段学习快照名；指定词集路径判断「卡在今日学习快照里」用 */
    internal fun isStudyDeck(name: String): Boolean = name == STUDY_DECK_NAME_REVIEW || name == STUDY_DECK_NAME_NEW

    /** 新词当天硬上限：目标 N 之外的超额最多学到这么多（2026-12-14 拍板） */
    const val HARD_CAP_NEW = 20

    /** 复习当天硬上限：目标段之外的继续段累计封顶，「不限」也受此约束（2026-12-14 拍板） */
    const val HARD_CAP_REVIEW = 100

    fun books(ctx: Context): List<String> =
        prefs(ctx)
            .getString(PREF_PLAN_BOOKS, null)
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }

    fun setBooks(
        ctx: Context,
        codes: List<String>,
    ) {
        prefs(ctx).edit().putString(PREF_PLAN_BOOKS, codes.joinToString(",")).apply()
    }

    fun hasPlan(ctx: Context): Boolean = books(ctx).isNotEmpty()

    fun isInPlan(
        ctx: Context,
        code: String,
    ): Boolean = code in books(ctx)

    fun toggle(
        ctx: Context,
        code: String,
    ) {
        val current = books(ctx).toMutableList()
        if (!current.remove(code)) current.add(code)
        setBooks(ctx, current)
    }

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    /** 每天新卡上限（首页/学习会话算「今天还剩多少新词」要用，见 VikiStudy.remaining） */
    fun newPerDay(ctx: Context): Int = VikiDeckPreset.newPerDay(ctx)

    /**
     * 计划里各册对应的牌组名。
     *
     * 注意不能用 `VikiLibrary.read(ctx).books.deckNames`：那是**静态**词库（deckNames 恒为空），
     * 牌组名只有 `loadVikiLibraryWithProgress` 才回填。这里直接按「版本名/册名」去匹配 decks 表。
     */
    internal fun Collection.deckNamesForPlan(
        ctx: Context,
        codes: List<String>,
    ): List<String> {
        if (codes.isEmpty()) return emptyList()
        val books = VikiLibrary.read(ctx).books.filter { it.code in codes }
        if (books.isEmpty()) return emptyList()
        val deckNames = mutableListOf<String>()
        db.query("select name from decks where id != 1").use { cur ->
            while (cur.moveToNext()) deckNames.add(cur.getString(0) ?: "")
        }
        return books
            .flatMap { book ->
                deckNames.filter { name ->
                    name.contains(book.code) || (book.title.isNotBlank() && name.contains(book.title))
                }
            }.distinct()
    }

    /**
     * 一次性迁移（#130 根治，2026-12-18）：主学习会话不再用「今日复习 / 今日新词」筛牌组。
     *
     * 旧筛牌组里残留的卡按内核口径 `emptyFilteredDeck` 归还原册（did=odid、due=odue、
     * queue 按 type 恢复；reschedule 筛牌组里已答过的卡 odue 就是答完算出的新 due，
     * 所以归位不丢答案），随后删掉这几个空筛牌组。历史上遗留在根 deck「Viki Words」、
     * 但 odid 仍指向书册的孤儿新卡（type=0/q=0/due=0/odue=0）按 odid 归位。
     * 幂等：没有旧筛牌组 / 没有孤儿卡时是空操作；启动 / 切书时调用。
     */
    suspend fun migrateOffStudyDecks() {
        runCatching {
            withCol {
                for (name in listOf(STUDY_DECK_NAME_REVIEW, STUDY_DECK_NAME_NEW, LEGACY_STUDY_DECK_NAME)) {
                    val did = decks.idForName(name) ?: continue
                    runCatching { sched.emptyFilteredDeck(did) }
                        .onFailure { android.util.Log.w("VikiPlan", "迁移：清空旧筛牌组失败 did=$did", it) }
                    runCatching { decks.remove(listOf(did)) }
                        .onFailure { android.util.Log.w("VikiPlan", "迁移：删除旧筛牌组失败 did=$did", it) }
                    android.util.Log.i("VikiPlan", "迁移：旧学习筛牌组已归档 did=$did name=$name")
                }
                val orphan = db.queryLongScalar("select count(*) from cards where odid <> 0 and did <> odid")
                if (orphan > 0) {
                    db.execute(
                        "update cards set did = odid, " +
                            "due = case when odue <> 0 then odue else due end, odue = 0, odid = 0 " +
                            "where odid <> 0 and did <> odid",
                    )
                    android.util.Log.i("VikiPlan", "迁移：孤儿卡归位 $orphan 张")
                }
            }
        }.onFailure { android.util.Log.w("VikiPlan", "迁移：去筛牌组失败", it) }
    }

    /** 计划非空、且计划里的册至少导入了一册（首页「开始学习」前置闸） */
    suspend fun hasPlanBooks(ctx: Context): Boolean =
        withCol { books(ctx).isNotEmpty() && deckNamesForPlan(ctx, books(ctx)).isNotEmpty() }

    /**
     * 限定词集路径（错题本 / 词本）备料：把本批挑中的 cid 装进临时筛牌组并选中，
     * 让后端就绪队列顶部就是这批卡，结账才能走标准顶部校验、调度落库（#80 甲方案）。
     *
     * 与主会话快照同一套 filtered deck 机制（`reschedule = true`，答完按正常曲线走），
     * 区别只在搜索口径：主会话按 `is:due` / `is:new`，这里按 `cid:` 精确限定本批卡。
     *
     * @param cids 本批卡 id（已按展示偏好排好序）；空列表返回 null
     * @return 临时快照牌组 id；空列表返回 null
     */
    suspend fun prepareScopeDeck(cids: List<Long>): DeckId? =
        withCol {
            if (cids.isEmpty()) return@withCol null
            val existing = decks.idForName(SCOPE_DECK_NAME)
            val input =
                filteredDeckForUpdate {
                    id = existing ?: 0
                    name = SCOPE_DECK_NAME
                    allowEmpty = true
                    config =
                        filtered {
                            reschedule = true
                            searchTerms.add(
                                searchTerm {
                                    search = "cid:" + cids.joinToString(",")
                                    limit = cids.size
                                    order = Order.OLDEST_REVIEWED_FIRST
                                },
                            )
                        }
                }
            val did = sched.addOrUpdateFilteredDeck(input).id
            decks.select(did)
            android.util.Log.i("VikiPlan", "限时词集快照已备 did=$did cids=${cids.size}")
            did
        }

    /**
     * 退出限定词集会话后清空临时快照：重建为空搜索（只清筛牌组内容，**不 removeDecks、不删源卡**），
     * 避免上一批 cid 残留在快照里污染下一次进组。主会话快照不受影响。
     */
    suspend fun clearScopeDeck() {
        runCatching {
            withCol {
                val existing = decks.idForName(SCOPE_DECK_NAME) ?: return@withCol
                val input =
                    filteredDeckForUpdate {
                        id = existing
                        name = SCOPE_DECK_NAME
                        allowEmpty = true
                        config =
                            filtered {
                                reschedule = true
                                searchTerms.add(
                                    searchTerm {
                                        search = "cid:0"
                                        limit = 0
                                        order = Order.OLDEST_REVIEWED_FIRST
                                    },
                                )
                            }
                    }
                sched.addOrUpdateFilteredDeck(input)
                decks.select(1L)
                android.util.Log.i("VikiPlan", "限时词集快照已清空 did=$existing")
            }
        }
    }

/** 计划里「还没学」的词数，用来在首页提示今天还有多少新词 */
    suspend fun remainingNew(ctx: Context): Int? = runCatching { withCol { countPlanNew(this, ctx) } }.getOrNull()

    /*
     * ===== 计划册库存 / 就绪 / 取词（#130 根治后唯一真源）=====
     *
     * 主学习会话不再把卡搬进筛牌组，一切口径直接在「计划册原册」的卡上算：
     *   inPlan(c)  := coalesce(nullif(c.odid, 0), c.did) in 计划册的 deck id 集合
     *   due(c)     := case when c.odid <> 0 then c.odue else c.due end
     * 归位口径是为了兜住错题本「限时词集」临时筛牌组里暂存的卡：它们 odid/odue 就是原册与原到期，
     * 与空掉筛牌组后的状态一致；对没进过筛牌组的卡就是 c.did / c.due。
     */

    /** 计划册牌组名的 SQL IN 子句（已转义引号）；计划为空返回 null */
    private fun Collection.planDeckInClause(ctx: Context): String? {
        val names = deckNamesForPlan(ctx, books(ctx))
        if (names.isEmpty()) return null
        return names.joinToString(",") { "\"" + it.replace("\"", "") + "\"" }
    }

    /** 计划册在册 deck id 列表（计划为空 / 一册都没导入 → 空） */
    internal fun Collection.planDidList(ctx: Context): List<Long> {
        val inClause = planDeckInClause(ctx) ?: return emptyList()
        return db.queryLongList("select id from decks where name in ($inClause)")
    }

    /**
     * 计划册内「就绪复习」卡的 WHERE 子句（countDueReview / readyReviewCards 共用这一处）。
     *
     * 判定式逐字对齐官方 `is:due`（anki 26.09.4 rslib/src/search/sqlwriter.rs, StateKind::Due）：
     *   (queue in (2,3) and due <= today) or (queue in (1,5) and due <= now + learn_ahead)
     * 再排除今日已有作答记录的卡（revlog.id > 今日 04:00 且 type <> 4，type=4 是「手动改到期」流水）：
     * 今日已答卡调度器今日不再排，不再计入库存也不再次出词（#115）。
     */
    private fun Collection.readyReviewWhereClause(ctx: Context): String? {
        val dids = planDidList(ctx)
        if (dids.isEmpty()) return null
        val today = sched.today
        val cutoffSec = System.currentTimeMillis() / 1000L + sched.learnAheadSeconds()
        val dayStartMs = VikiDay.learningStartMs()
        val due = "(case when c.odid <> 0 then c.odue else c.due end)"
        return "coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")})" +
            " and ((c.queue in (2,3) and $due <= $today) or (c.queue in (1,5) and $due <= $cutoffSec))" +
            " and c.id not in (select cid from revlog where id > $dayStartMs and type <> 4)"
    }

    /**
     * 计划册内还没学的新卡数（type=0）。
     * 首页「只看新词」库存口径：直接数库，不经过 `sched.counts()`（#42）。
     */
    internal fun countPlanNew(
        col: Collection,
        ctx: Context,
    ): Int {
        val dids = col.planDidList(ctx)
        if (dids.isEmpty()) return 0
        col.db
            .query(
                "select count(*) from cards c where c.type = 0 " +
                    "and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")})",
            ).use { cur -> return if (cur.moveToNext()) cur.getInt(0) else 0 }
    }

    /**
     * 计划册内**就绪复习**数（复习目标 / 首页「该复习」/ remaining.revLeft 的唯一输入）。
     * 与 [readyReviewCards] 同一 WHERE：数出来多少，就一定能取到多少（#130 根治）。
     */
    internal fun countDueReview(col: Collection, ctx: Context): Int =
        runCatching {
            with(col) {
                val where = readyReviewWhereClause(ctx) ?: return@with 0
                db.query("select count(*) from cards c where $where").use { cur ->
                    if (cur.moveToNext()) cur.getInt(0) else 0
                }
            }
        }.getOrDefault(0)

    /**
     * 计划册内**就绪复习**卡（cid, nid），按到期先后：逾期 / 更早到期在前，到期学习卡垫后。
     * 与 [countDueReview] 同一 WHERE，口径不会再分叉。
     */
    internal fun readyReviewCards(
        col: Collection,
        ctx: Context,
        limit: Int,
    ): List<Pair<Long, Long>> =
        runCatching {
            with(col) {
                val where = readyReviewWhereClause(ctx) ?: return@with emptyList<Pair<Long, Long>>()
                val due = "(case when c.odid <> 0 then c.odue else c.due end)"
                val out = ArrayList<Pair<Long, Long>>()
                db.query(
                    "select c.id, c.nid from cards c where $where " +
                        "order by (c.queue in (1,5)) asc, $due asc, c.id asc limit $limit",
                ).use { cur -> while (cur.moveToNext()) out.add(cur.getLong(0) to cur.getLong(1)) }
                out
            }
        }.getOrDefault(emptyList())

    /**
     * 计划册内**新卡**（type=0），按入库顺序（card id 升序 = 词书顺序）。
     * 库里新卡的 due 多为 0（多数册如此），不能像老筛牌组那样按 due 排。
     */
    internal fun readyNewCards(
        col: Collection,
        ctx: Context,
        limit: Int,
    ): List<Pair<Long, Long>> =
        runCatching {
            with(col) {
                val dids = planDidList(ctx)
                if (dids.isEmpty()) return@with emptyList<Pair<Long, Long>>()
                val out = ArrayList<Pair<Long, Long>>()
                db.query(
                    "select c.id, c.nid from cards c where c.type = 0 " +
                        "and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")}) " +
                        "order by c.id asc limit $limit",
                ).use { cur -> while (cur.moveToNext()) out.add(cur.getLong(0) to cur.getLong(1)) }
                out
            }
        }.getOrDefault(emptyList())

    /**
     * 历史逾期复习数：计划册内 `type=2、queue=2、due >= 0` 且 `due < today`（昨天及更早到期还没刷的）。
     * - 学习中卡（type=1）按秒时间戳到期，不计逾期；今日到期（`due == today`）也不计。
     * - 仅用于首页「逾期 N」胶囊提示，不参与当日达标分母：达标算账仍按 [countDueReview]
     *   合并口径（刷到的逾期同样记进复习 r、帮助达标），#49 只做展示层拆分。
     */
    internal fun countOverdue(
        col: Collection,
        ctx: Context,
        today: Int,
    ): Int {
        val dids = col.planDidList(ctx)
        if (dids.isEmpty()) return 0
        val due = "(case when c.odid <> 0 then c.odue else c.due end)"
        col.db
            .query(
                "select count() from cards c where c.type = 2 and c.queue = 2 " +
                    "and $due >= 0 and $due < ? " +
                    "and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")})",
                today,
            ).use {
                return if (it.moveToNext()) it.getInt(0) else 0
            }
    }

    /** 仅供调试：当前计划文本 */
    fun describe(ctx: Context): String = books(ctx).joinToString(",").ifBlank { "(空)" }
}
