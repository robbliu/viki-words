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
     * 分段学习快照（路线丙）：复习段、新词段各一份纯一类 filtered deck。
     *
     * 逐张 pop 的后端模型下，同一快照混卡再按段过滤会把顶部错位成被跳过的卡，
     * 结账会被「not at top of queue」拒掉；纯一类快照才能保证「后端顶部 = 当前展示卡」。
     */

    /** 复习段快照：只装到期复习 / 已到期学习中，不含新卡 */
    internal const val STUDY_DECK_NAME_REVIEW = "Viki Words::今日复习"

    /** 新词段快照：只装计划册新卡，不含复习 / lrn */
    internal const val STUDY_DECK_NAME_NEW = "Viki Words::今日新词"

    /** 限定词集（错题本 / 我的词本）临时快照：只装本批挑中的卡，贴后端队列顶部（#80 甲） */
    internal const val SCOPE_DECK_NAME = "Viki Words::限时词集"

    /** 配方指纹：复习 / 新词各一份（段内配方没变就不重建，只沿用快照） */
    private const val PREF_DECK_SIG_REVIEW = "viki_study_deck_sig_review"
    private const val PREF_DECK_SIG_NEW = "viki_study_deck_sig_new"

    /**
     * 分段快照配方口径版本：检索范围（计划册 deck）、就绪口径、筛牌组 search 模板变化时 bump。
     * 纳入 sig 后，口径变更会让旧快照指纹失配、强制重建，避免沿用旧口径 deck（#110 复习 deck
     * 曾沿用甲方案前的裸 `is:due` 空快照，新范围 search 没生效）。
     */
    private const val DECK_SCHEME = "4"

    /** 命中分段学习快照（复习段或新词段）；指定词集路径判断「卡在今日学习快照里」用 */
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
     * 会话进入时把复习段、新词段两份快照都备齐（沿用不足一组的补刷重建）。
     * 单段备料走 [prepareSegmentDeck]。
     */
    suspend fun prepareStudyDeck(ctx: Context) {
        prepareSegmentDeck(ctx, isNew = false)
        prepareSegmentDeck(ctx, isNew = true)
    }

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

    /**
     * 重建并选中指定段的纯一类筛牌组。
     *
     * @param isNew true = 新词段快照（计划册 `is:new`，硬上限 [HARD_CAP_NEW]）；
     *   false = 复习段快照（计划册 `is:due`，硬上限 [HARD_CAP_REVIEW]）。两段都限计划册 deck。
     * @return 可学习的牌组 id；计划为空或没导入过任何词时返回 null
     */
    suspend fun prepareSegmentDeck(
        ctx: Context,
        isNew: Boolean,
    ): DeckId? =
        withCol {
            val codes = books(ctx)
            if (codes.isEmpty()) return@withCol null
            val names = deckNamesForPlan(ctx, codes)
            if (names.isEmpty()) return@withCol null

            // 计划册 deck 范围（层级分隔符 \u001f 换成搜索语法 "::"）；新/复习两段同范围，对齐 Anki 按牌组分支复习。
            val deckClause =
                names.joinToString(" or ") {
                    "deck:\"" + it.replace("\u001f", "::") + "\""
                }
            val newSearch = "is:new ($deckClause)"
            val reviewSearch = "is:due ($deckClause)"
            val deckName = if (isNew) STUDY_DECK_NAME_NEW else STUDY_DECK_NAME_REVIEW
            val sigKey = if (isNew) PREF_DECK_SIG_NEW else PREF_DECK_SIG_REVIEW
            val searchQuery = if (isNew) newSearch else reviewSearch
            val cap = if (isNew) HARD_CAP_NEW else HARD_CAP_REVIEW
            val ordering = if (isNew) Order.ADDED else Order.OLDEST_REVIEWED_FIRST

            val sig = "$DECK_SCHEME|${VikiDay.learningDayKey()}|${codes.joinToString(",")}|$isNew|$cap"
            val existing = decks.idForName(deckName)
            if (existing != null && prefs(ctx).getString(sigKey, null) == sig) {
                // 配方没变：先看快照里还剩多少**内核就绪队列会吐**的可学卡。够一组就直接沿用，
                // 别重置「今天还剩多少」；不足一组则落到下面重建分支补刷。口径必须与就绪队列一致：
                // 未到期学习中 / 埋没 / 暂停卡都不算剩余，否则会把取不到的卡当成够用（#70）。
                val today = sched.today
                val nowSec = System.currentTimeMillis() / 1000L
                val left = snapshotRemaining(existing, today, nowSec, isNew)
                if (left >= VikiStudy.batchSize(ctx)) {
                    decks.select(existing)
                    return@withCol existing
                }
                android.util.Log.i("VikiPlan", "$deckName 剩余 $left 不足一组，补刷重建")
            }
            // 重建前先把旧分段快照里未答的残留卡还原回原册（还回 odid、due 还原 odue）。
            // 残留卡挂在旧筛牌组上时 did=筛牌组、due 为负，下面按原册 deck 搜索补料搜不到，
            // 会导致 REVIEW 段取不到卡、兜底跳新词（#116）。
            if (existing != null) {
                runCatching { sched.emptyFilteredDeck(existing) }
            }
            val input =
                filteredDeckForUpdate {
                    id = existing ?: 0
                    name = deckName
                    allowEmpty = true
                    config =
                        filtered {
                            // 重新排期：在筛牌组里答的卡按正常记忆曲线走，不会掉回「新卡」
                            reschedule = true
                            searchTerms.add(
                                searchTerm {
                                    search = searchQuery
                                    limit = cap
                                    order = ordering
                                },
                            )
                        }
                }
            val changes = sched.addOrUpdateFilteredDeck(input)
            val did = changes.id
            decks.select(did)
            prefs(ctx).edit().putString(sigKey, sig).apply()
            android.util.Log.i("VikiPlan", "筛牌组已重建 did=$did $deckName")
            did
        }

    /** 计划里「还没学」的词数，用来在首页提示今天还有多少新词 */
    suspend fun remainingNew(ctx: Context): Int? = runCatching { withCol { countPlanNew(this, ctx) } }.getOrNull()

    /*
     * 计划册里还没学的新卡数（type=0）。
     * 首页「只看新词」库存口径：直接数库，不经过 `sched.counts()`——counts 是当前筛牌组
     * 口径，预收的新卡被学走后会掉成 0，出现「显示 0 却还能学」（#42）。
     */

    /** 计划册牌组名的 SQL IN 子句（已转义引号）；计划为空返回 null */
    private fun Collection.planDeckInClause(ctx: Context): String? {
        val names = deckNamesForPlan(ctx, books(ctx))
        if (names.isEmpty()) return null
        return names.joinToString(",") { "\"" + it.replace("\"", "") + "\"" }
    }

    internal fun countPlanNew(
        col: Collection,
        ctx: Context,
    ): Int {
        val inClause = col.planDeckInClause(ctx) ?: return 0
        col.db
            .query(
                "select count(*) from cards c join decks d on c.did = d.id " +
                    "where c.type = 0 and d.name in ($inClause)",
            ).use { cur -> return if (cur.moveToNext()) cur.getInt(0) else 0 }
    }

    /**
     * 分段快照里还剩多少**内核就绪队列会吐**的可学卡：
     * - 新词段（[isNew]）：只数新卡 type=0；
     * - 复习段（非 [isNew]）：到期复习 type=2（due <= today）+ 已到期学习中/当天重学 type=1（q=1/3，due <= nowSec）。
     * 排除埋没/暂停（queue<0：-3/-2/-1）与终止（type=3）、未到期学习中——这些 `getQueuedCards`
     * 不会吐，不能算进剩余，否则补刷判定会误判「够用」而不重建，结果一组取不到满卡（#70）。
     * 注意 queue=3 是当天重学（DayLearnRelearn，就绪），不是埋没；queue=4 是预览。
     * 粗判即可，只用来决定「够不够再开一组」，不参与达标算账。
     */
    private fun Collection.snapshotRemaining(
        did: DeckId,
        today: Int,
        nowSec: Long,
        isNew: Boolean,
    ): Int {
        if (isNew) {
            return db
                .query(
                    "select count(*) from cards where did = $did " +
                        "and type <> 3 and queue >= 0 and type = 0",
                ).use { cur -> if (cur.moveToNext()) cur.getInt(0) else 0 }
        }
        // 就绪口径与 [countDueReview] 对齐：今日已答 rev 卡调度器今日不再排，不计剩余（#115）；
        // lrn 短间隔重考仍会排，不排除。
        val dayStartMs = VikiDay.learningStartMs()
        val answeredToday = "select cid from revlog where id > ? and type <> 4"
        val rev =
            db
                .query(
                    "select count(*) from cards where did = $did " +
                        "and type <> 3 and queue >= 0 and type = 2 and due <= $today " +
                        "and id not in ($answeredToday)",
                    dayStartMs,
                ).use { cur -> if (cur.moveToNext()) cur.getInt(0) else 0 }
        val lrn =
            db
                .query(
                    "select count(*) from cards where did = $did " +
                        "and type <> 3 and queue in (1, 3) and type = 1 and due <= $nowSec",
                ).use { cur -> if (cur.moveToNext()) cur.getInt(0) else 0 }
        return rev + lrn
    }

    /**
     * 计划册内到期复习数（仅限当前选中词书，与取词同范围、同就绪口径；#110 甲方案）。
     * 对齐上游 `Scheduler.revDue` 与内核就绪队列：
     * - rev 卡：type=2、queue=2（Rev），`due` 是日号，`due <= today` 即今日到期或逾期；
     *   `due >= 0` 排除负 due 异常残留（埋没/手动塞的脏数据）；
     *   今日已有作答流水（revlog type≠4、id>学习日起点）的 rev 卡，调度器今日不再重复排，
     *   一并排除，避免与已复习侧重复计入（#115）。
     * - lrn 卡：type=1、queue in (1,3)（Lrn 学习中 / DayLearnRelearn 当天重学），`due` 是秒时间戳，
     *   `due <= nowSec` 即已到期；短间隔后今日重考仍会排，不做今日已答排除。
     * 别册卡、埋没/暂停（queue<0）、终止（type=3）、未到期卡都不计入——这些 `getQueuedCards` 不会吐。
     */
    internal fun countDueReview(
        col: Collection,
        ctx: Context,
        today: Int,
        nowSec: Long,
    ): Int {
        val inClause = col.planDeckInClause(ctx) ?: return 0
        val deckJoin = "join decks d on c.did = d.id and d.name in ($inClause)"
        // 学习日起点（04:00）：今日已有作答流水（type≠4 手动改到期）的 rev 卡，调度器今日队列
        // 不会重复排，不能再算进「剩余就绪」，否则首页/分母数到一张取不到的「幽灵就绪」，
        // 会话 REVIEW 段取空兜底跳新词，且 revAll 与已复习侧重复计入（#115）。
        val dayStartMs = VikiDay.learningStartMs()
        val answeredToday = "select cid from revlog where id > ? and type <> 4"
        var rev = 0
        col.db
            .query(
                "select count() from cards c $deckJoin " +
                    "where c.type = 2 and c.queue = 2 and c.due >= 0 and c.due <= ? " +
                    "and c.id not in ($answeredToday)",
                today,
                dayStartMs,
            ).use {
                if (it.moveToNext()) rev = it.getInt(0)
            }
        // 学习中（q=1）与当天重学（q=3）短间隔后今日重考，调度器今日队列仍会排，不做今日已答排除。
        var lrn = 0
        col.db
            .query(
                "select count() from cards c $deckJoin " +
                    "where c.type = 1 and c.queue in (1, 3) and c.due >= 0 and c.due <= ?",
                nowSec,
            ).use {
                if (it.moveToNext()) lrn = it.getInt(0)
            }
        return rev + lrn
    }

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
        val inClause = col.planDeckInClause(ctx) ?: return 0
        val deckJoin = "join decks d on c.did = d.id and d.name in ($inClause)"
        col.db
            .query(
                "select count() from cards c $deckJoin " +
                    "where c.type = 2 and c.queue = 2 and c.due >= 0 and c.due < ?",
                today,
            ).use {
                return if (it.moveToNext()) it.getInt(0) else 0
            }
    }

    /** 仅供调试：当前计划文本 */
    fun describe(ctx: Context): String = books(ctx).joinToString(",").ifBlank { "(空)" }
}
