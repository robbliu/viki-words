// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「学习计划」——新词只来自计划里选中的册；复习来自**所有学过词的书册**（含未选中的册）。
//
// 2026-12-18 口径恢复：复习范围由「计划册」放开回「全部词书」（回到本周之前的设计），
// 新词范围仍是计划册。两者都直接在原册卡上按 SQL 取词 / 计数，不建筛牌组（#130 根治）。
package com.ichi2.anki.viki

import android.content.Context
import androidx.preference.PreferenceManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Collection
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

    /** 限定词集（错题本 / 词本）旧临时快照名：只用于迁移清理（2026-12-18 起不再建） */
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
                for (
                name in listOf(
                    STUDY_DECK_NAME_REVIEW,
                    STUDY_DECK_NAME_NEW,
                    LEGACY_STUDY_DECK_NAME,
                    SCOPE_DECK_NAME,
                )
                ) {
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
    suspend fun hasPlanBooks(ctx: Context): Boolean = withCol { books(ctx).isNotEmpty() && deckNamesForPlan(ctx, books(ctx)).isNotEmpty() }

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
     * 全部词书（题库里所有书的册名，不限当前选中）的 deck id 列表。
     * 复习范围用这个（2026-12-18 恢复原设计：复习从所有学过的词出，含未选中的词书）；
     * 新词范围仍用 [planDidList]（只当前选中词书）。
     */
    internal fun Collection.allBookDidList(ctx: Context): List<Long> {
        val codes = VikiLibrary.read(ctx).books.map { it.code }
        if (codes.isEmpty()) return emptyList()
        val names = deckNamesForPlan(ctx, codes)
        if (names.isEmpty()) return emptyList()
        val inClause = names.joinToString(",") { "\"" + it.replace("\"", "") + "\"" }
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
        val dids = allBookDidList(ctx)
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
     * 计划册内**去重后的可学新词数**。
     * 一个词可能跨册/同册有多张未学副本，按 note 首字段（保持大小写，may/May 是两个词）只算一个；
     * 任意一册已经学过（type≠0）的词，未学副本不再算可学新词，与学习会话的跳过口径一致。
     */
    internal fun countPlanNew(
        col: Collection,
        ctx: Context,
    ): Int {
        val dids = col.planDidList(ctx)
        if (dids.isEmpty()) return 0
        val learned =
            HashSet<String>()
        col.db
            .query("select distinct n.flds from notes n join cards c on c.nid = n.id where c.type != 0")
            .use { cur ->
                while (cur.moveToNext()) {
                    val head = wordHead(cur.getString(0))
                    if (head.isNotEmpty()) learned.add(head)
                }
            }
        val heads = HashSet<String>()
        col.db
            .query(
                "select n.flds from cards c join notes n on n.id = c.nid where c.type = 0 " +
                    "and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")})",
            ).use { cur ->
                while (cur.moveToNext()) {
                    val head = usableWordHead(cur.getString(0)) ?: continue
                    if (head !in learned) heads.add(head)
                }
            }
        return heads.size
    }

    /** note 首字段作为词头去重键：trim 空格但保留大小写（may / May 是两个独立词条） */
    private fun wordHead(flds: String?): String = flds.orEmpty().split('\u001f').firstOrNull().orEmpty().trim()

    /**
     * 真正能出卡的词头：词头和释义都不能为空（与 VikiStudy.studyWordOf 的过滤一致）。
     * 计数和取词必须共用这套可用性判断，否则空释义卡会被算进库存却在组批时丢掉，出现「有数但取不到」。
     */
    private fun usableWordHead(flds: String?): String? {
        val f = flds.orEmpty().split('\u001f')
        val head = f.getOrNull(0).orEmpty().trim()
        val cn = f.getOrNull(3).orEmpty().trim()
        return if (head.isNotEmpty() && cn.isNotEmpty()) head else null
    }

    /**
     * 计划册内**就绪复习**数（复习目标 / 首页「该复习」/ remaining.revLeft 的唯一输入）。
     * 与 [readyReviewCards] 同一候选口径：按单词去重，同一词多张到期卡只算一个，
     * 且该词今天任一卡已作答就不再计入（数出来多少就能取到多少，#130 根治）。
     */
    internal fun countDueReview(
        col: Collection,
        ctx: Context,
    ): Int =
        runCatching {
            with(col) { dueReviewCandidates(ctx).size }
        }.getOrDefault(0)

    /**
     * 计划册内**就绪复习**卡（cid, nid），按到期先后：逾期 / 更早到期在前，到期学习卡垫后。
     * 按单词去重、每词只取排在最前的那张卡，与 [countDueReview] 同一口径。
     */
    internal fun readyReviewCards(
        col: Collection,
        ctx: Context,
        limit: Int,
    ): List<Pair<Long, Long>> =
        runCatching {
            with(col) { dueReviewCandidates(ctx).take(limit) }
        }.getOrDefault(emptyList())

    /** 就绪复习候选：同一词头只保留到期最早的一张卡；词头当天已答过（任一副本）整体跳过 */
    private fun Collection.dueReviewCandidates(ctx: Context): List<Pair<Long, Long>> {
        val where = readyReviewWhereClause(ctx) ?: return emptyList()
        val answered = answeredWordHeadsToday()
        val seen = HashSet<String>()
        val out = ArrayList<Pair<Long, Long>>()
        val due = "(case when c.odid <> 0 then c.odue else c.due end)"
        db
            .query(
                "select c.id, c.nid, n.flds from cards c join notes n on n.id = c.nid where $where " +
                    "order by (c.queue in (1,5)) asc, $due asc, c.id asc",
            ).use { cur ->
                while (cur.moveToNext()) {
                    val head = usableWordHead(cur.getString(2)) ?: continue
                    if (head in answered || !seen.add(head)) continue
                    out.add(cur.getLong(0) to cur.getLong(1))
                }
            }
        return out
    }

    /** 今天（学习日 04:00 起）已有作答记录的词头，保留大小写 */
    private fun Collection.answeredWordHeadsToday(): Set<String> {
        val dayStartMs = VikiDay.learningStartMs()
        val heads = HashSet<String>()
        db
            .query(
                "select distinct n.flds from revlog r join cards c on c.id = r.cid join notes n on n.id = c.nid " +
                    "where r.id > $dayStartMs and r.type <> 4",
            ).use { cur ->
                while (cur.moveToNext()) {
                    val head = wordHead(cur.getString(0))
                    if (head.isNotEmpty()) heads.add(head)
                }
            }
        return heads
    }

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
                val learned =
                    HashSet<String>()
                db
                    .query("select distinct n.flds from notes n join cards c on c.nid = n.id where c.type != 0")
                    .use { cur ->
                        while (cur.moveToNext()) {
                            val head = wordHead(cur.getString(0))
                            if (head.isNotEmpty()) learned.add(head)
                        }
                    }
                val seen = HashSet<String>()
                val out = ArrayList<Pair<Long, Long>>()
                db
                    .query(
                        "select c.id, c.nid, n.flds from cards c join notes n on n.id = c.nid " +
                            "where c.type = 0 and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")}) " +
                            "order by c.id asc",
                    ).use { cur ->
                        while (cur.moveToNext() && out.size < limit) {
                            val head = usableWordHead(cur.getString(2)) ?: continue
                            if (head in learned || !seen.add(head)) continue
                            out.add(cur.getLong(0) to cur.getLong(1))
                        }
                    }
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
        val dids = col.allBookDidList(ctx)
        if (dids.isEmpty()) return 0
        val due = "(case when c.odid <> 0 then c.odue else c.due end)"
        val heads = HashSet<String>()
        col.db
            .query(
                "select n.flds from cards c join notes n on n.id = c.nid where c.type = 2 and c.queue = 2 " +
                    "and $due >= 0 and $due < ? " +
                    "and coalesce(nullif(c.odid, 0), c.did) in (${dids.joinToString(",")})",
                today,
            ).use { cur ->
                while (cur.moveToNext()) {
                    val head = wordHead(cur.getString(0))
                    if (head.isNotEmpty()) heads.add(head)
                }
            }
        return heads.size
    }

    /**
     * 这张卡此刻是否属于「今日到期复习盘」：学过(type≠0)、按 is:due 口径到期、且今天还没答过。
     * 用于结账前判断「这次作答能不能计入今日已复习」（未到期提前复习不计入）。
     */
    internal fun Collection.cardDueNow(cid: Long): Boolean =
        runCatching {
            val today = sched.today
            val cutoffSec = System.currentTimeMillis() / 1000L + sched.learnAheadSeconds()
            val dayStartMs = VikiDay.learningStartMs()
            db
                .query(
                    "select c.type, c.queue, case when c.odid <> 0 then c.odue else c.due end, " +
                        "(select count(*) from revlog r where r.cid = c.id and r.id > $dayStartMs and r.type <> 4) " +
                        "from cards c where c.id = $cid",
                ).use { cur ->
                    if (!cur.moveToNext()) return@runCatching false
                    val type = cur.getInt(0)
                    val queue = cur.getInt(1)
                    val due = cur.getLong(2)
                    val answeredToday = cur.getInt(3) > 0
                    type != 0 && !answeredToday &&
                        (
                            ((queue == 2 || queue == 3) && due <= today) ||
                                ((queue == 1 || queue == 5) && due <= cutoffSec)
                        )
                }
        }.getOrDefault(false)

    /** 读一张卡的 type（0=新卡，其它=已学）与词头所在册的 book 码；读不到返回 null */
    internal fun Collection.cardTypeAndBook(cid: Long): Pair<Int, String>? =
        runCatching {
            db
                .query(
                    "select c.type, n.flds from cards c join notes n on n.id = c.nid where c.id = $cid",
                ).use { cur ->
                    if (!cur.moveToNext()) return@runCatching null
                    val f = (cur.getString(1) ?: "").split('\u001f')
                    cur.getInt(0) to f.getOrNull(10).orEmpty().trim()
                }
        }.getOrNull()

    /** 仅供调试：当前计划文本 */
    fun describe(ctx: Context): String = books(ctx).joinToString(",").ifBlank { "(空)" }
}
