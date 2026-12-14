// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「学习计划」——决定新词来自哪几册，复习永远跨全书。
//
// 为什么用「筛牌组」而不是改每册的每日新卡上限：
// Anki 学习父牌组时只用父牌组自己的上限，子牌组上限会被忽略，
// 所以「新词只来自计划里的册、复习来自所有已学册」只能靠筛牌组（filtered deck）表达。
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
import java.time.LocalDate

object VikiPlan {
    const val PREF_PLAN_BOOKS = "viki_plan_books"

    /** 筛牌组固定名：不叫「今日学习」而挂在 Viki Words 下，牌组树里不至于和教材混在一起 */
    /** 「今日学习」筛牌组的名字；学习会话取词时用它判断「这张卡正在学」 */
    internal const val STUDY_DECK_NAME = "Viki Words::今日学习"
    private const val DECK_NAME = STUDY_DECK_NAME

    /**
     * 上次重建筛牌组时的「配方指纹」：日期 + 计划册 + 两个上限。
     *
     * 筛牌组是按 limit 重新收卡的：每重建一次，已学掉的新卡就不再缺席，
     * 「今天还剩 N 张」会从 13 回弹到 20，还跟上一组结果页对不上。
     * 配方没变就不重建，只把牌组选中，让数字一天之内单调递减。
     */
    private const val PREF_DECK_SIG = "viki_study_deck_sig"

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

    private fun revPerDay(ctx: Context): Int {
        val prefs = prefs(ctx)
        val preset = prefs.getString(VikiDeckPreset.PREF_PRESET, VikiDeckPreset.PRESET_STANDARD) ?: VikiDeckPreset.PRESET_STANDARD
        return VikiDeckPreset.spec(preset)?.revPerDay ?: 200
    }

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
     * 重建并选中「今日学习」筛牌组：到期卡取自所有已学册，新卡只取自计划各册。
     *
     * @return 可学习的牌组 id；计划为空或没导入过任何词时返回 null
     */
    suspend fun prepareStudyDeck(ctx: Context): DeckId? =
        withCol {
            val codes = books(ctx)
            if (codes.isEmpty()) return@withCol null
            val names = deckNamesForPlan(ctx, codes)
            if (names.isEmpty()) return@withCol null

            val newSearch =
                "is:new (" +
                    names.joinToString(" or ") {
                        // decks 表里的层级分隔符是 \u001f，搜索语法要用 "::"
                        "deck:\"" + it.replace("\u001f", "::") + "\""
                    } + ")"
            // 申领量归两层口径：目标段走设置（newPerDay 已同步 goalNew），当天硬上限封 20 / 100
            val newCountLimit = minOf(newPerDay(ctx), HARD_CAP_NEW)
            val revLimit = minOf(revPerDay(ctx), HARD_CAP_REVIEW)
            val sig = "${LocalDate.now()}|${codes.joinToString(",")}|$newCountLimit|$revLimit"
            val existing = decks.idForName(DECK_NAME)
            if (existing != null && prefs(ctx).getString(PREF_DECK_SIG, null) == sig) {
                // 配方没变：直接用上次收好的卡，别重置「今天还剩多少」
                decks.select(existing)
                return@withCol existing
            }
            // 错题本里有多少词：仅用于日志与「先补错题」的说明，不再单独加搜索项
            // （实测把 tag 搜索项放在最前面时，后面的 is:due / is:new 项一张卡都不取，整组只出错题）
            val weakCount =
                db.query("select count(*) from notes where tags like '%${VikiWeak.TAG}%'").use {
                    if (it.moveToNext()) it.getInt(0) else 0
                }
            val input =
                filteredDeckForUpdate {
                    id = existing ?: 0
                    name = DECK_NAME
                    allowEmpty = true
                    config =
                        filtered {
                            // 重新排期：在筛牌组里答的卡按正常记忆曲线走，不会掉回「新卡」
                            reschedule = true
                            // 错题已在 markWrong 时改成「今天到期」，所以排进 is:due 里，按到期日排在最前
                            searchTerms.add(
                                searchTerm {
                                    search = "is:due"
                                    limit = revLimit
                                    order = Order.OLDEST_REVIEWED_FIRST
                                },
                            )
                            searchTerms.add(
                                searchTerm {
                                    search = newSearch
                                    limit = newCountLimit
                                    order = Order.ADDED
                                },
                            )
                        }
                }
            val changes = sched.addOrUpdateFilteredDeck(input)
            val did = changes.id
            decks.select(did)
            prefs(ctx).edit().putString(PREF_DECK_SIG, sig).apply()
            android.util.Log.i("VikiPlan", "筛牌组已重建 did=$did new=$newSearch weak=$weakCount")
            did
        }

    /** 计划里「还没学」的词数，用来在首页提示今天还有多少新词 */
    suspend fun remainingNew(ctx: Context): Int? =
        runCatching { withCol { countPlanNew(this, ctx) } }.getOrNull()

    /**
     * 计划册里还没学的新卡数（type=0）。
     * 首页「只看新词」库存口径：直接数库，不经过 `sched.counts()`——counts 是当前筛牌组
     * 口径，预收的新卡被学走后会掉成 0，出现「显示 0 却还能学」（#42）。
     */
    internal fun countPlanNew(col: Collection, ctx: Context): Int {
        val names = col.deckNamesForPlan(ctx, books(ctx))
        if (names.isEmpty()) return 0
        val sql =
            "select count(*) from cards c join decks d on c.did = d.id " +
                "where c.type = 0 and d.name in (" +
                names.joinToString(",") { "\"" + it.replace("\"", "") + "\"" } + ")"
        col.db.query(sql).use { cur -> return if (cur.moveToNext()) cur.getInt(0) else 0 }
    }

    /**
     * 全库到期复习数（跨所有已学册，不限当前选中词书）。
     * - rev 卡：`due` 是日号，`due <= today` 即今日到期或逾期；
     * - lrn 卡：`due` 是秒时间戳，`due <= nowSec` 即学习中已到期。
     */
    internal fun countDueReview(col: Collection, today: Int, nowSec: Long): Int {
        var rev = 0
        col.db.query("select count() from cards where type = 2 and due <= ?", today).use {
            if (it.moveToNext()) rev = it.getInt(0)
        }
        var lrn = 0
        col.db.query("select count() from cards where type = 1 and due <= ?", nowSec).use {
            if (it.moveToNext()) lrn = it.getInt(0)
        }
        return rev + lrn
    }

    /**
     * 历史逾期复习数：`type=2` 且 `due < today`（昨天及更早到期还没刷的）。
     * - 学习中卡（type=1）按秒时间戳到期，不计逾期；今日到期（`due == today`）也不计。
     * - 仅用于首页「逾期 N」胶囊提示，不参与当日达标分母：达标算账仍按 [countDueReview]
     *   合并口径（刷到的逾期同样记进复习 r、帮助达标），#49 只做展示层拆分。
     */
    internal fun countOverdue(col: Collection, today: Int): Int {
        col.db.query("select count() from cards where type = 2 and due < ?", today).use {
            return if (it.moveToNext()) it.getInt(0) else 0
        }
    }

    /** 仅供调试：当前计划文本 */
    fun describe(ctx: Context): String = books(ctx).joinToString(",").ifBlank { "(空)" }
}
