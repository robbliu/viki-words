// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「结算页」——学习组 / 复习组 / 小测 / 拼写 共用一条骨架。
//
// 设计口径（2026-12-09 定稿，见 docs/viki/docs/结算页设计_v1.md）：
// 顶部进度胶囊 → 插画 + 主标题 → 三指标（用时 / 对了多少 / 有什么变化）→
// 本组词表（词 / 音标 / 档位角标 / 释义 + 右列 对错 + 第二行统一「M 天后 · 还差 K 次」）→
// 去向卡（今日进度或「下次什么时候见」分布）→ 主按钮 + 次按钮。
//
// 词表全展示、卡内滚动；用时到分钟，<1 分钟写「不到 1 分钟」，不出 0 分钟。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.viki.PronAttempt
import com.ichi2.anki.viki.PronDayStats
import com.ichi2.anki.viki.PronLevel
import com.ichi2.anki.viki.PronStatus
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiWeak

/** 结算页里的一行词。数据由 [VikiSummary.enrich] 补齐档位 / 到期 / 错题本余次。 */
data class SummaryWord(
    val word: String,
    val ipa: String = "",
    val meaning: String = "",
    /** 本次结算后的掌握档：0 未学 / 1 看过 / 2 认出 / 3 会写 */
    val level: Int = 0,
    /** 本次刚毕业（移出错题本） */
    val graduated: Boolean = false,
    val ok: Boolean = true,
    /** 右列第一行的失败说明：拼错 1 次 / 答错 / 选错释义 */
    val fail: String? = null,
    /** 这个词累计答错几次（≥2 才在右列补「第 N 次错」，体现「又错」） */
    val wrongTimes: Int = 0,
    /** 你写的（拼写类） */
    val typed: String? = null,
    /** 你选的（选择类） */
    val chosen: String? = null,
    /** 距今天数：0 = 今天，1 = 明天 */
    val dueDays: Int = 0,
    /** 错题本还差几次答对才算毕业（不在错题本里为 -1） */
    val weakLeft: Int = -1,
    /** 内部用：查 due 的卡 id */
    val cardId: Long = 0,
    /** 这道词没有记忆题对错结果（纯跟读小测 / 混合小测里只有跟读的词） */
    val noMemoryResult: Boolean = false,
)

/** 今日进度卡的数据，直接用 vikiGoalPlan 的口径，不另算。 */
data class SummaryToday(
    val done: Int,
    val total: Int,
    val newDone: Int,
    val newTarget: Int,
    val revDone: Int,
    val revTarget: Int,
    val left: Int,
    val met: Boolean,
)

/** 小测的去向分布：5 天后 / 1 天后 / 明天重考。 */
data class SummaryDist(
    val in5: Int,
    val in1: Int,
    val tomorrow: Int,
)

data class SummaryData(
    /** 顶部胶囊：完成 1/1 组 / 复习 · 完成 1/1 组 / 随手练一练 · 10 题 */
    val pill: String,
    val title: String,
    val usedSec: Int,
    val correct: Int,
    val asked: Int,
    /** 第三个指标 */
    val thirdValue: String,
    val thirdLabel: String,
    val words: List<SummaryWord>,
    val headerRight: String? = null,
    val showTyped: Boolean = false,
    val showChosen: Boolean = false,
    val today: SummaryToday? = null,
    val dist: SummaryDist? = null,
    val note: String? = null,
    val primary: String,
    val secondary: String? = null,
    /** 本组 / 本小测的跟读汇总（null 表示没有跟读题） */
    val pron: PronDayStats? = null,
    /** 第二格指标标签：普通「答对」，纯跟读小测「跟读完成」 */
    val correctLabel: String = "答对",
    /** 第二格分母后缀：普通空，纯跟读小测「 个」 */
    val askedSuffix: String = "",
    /** 词表标题，默认「这一组的 N 个词」 */
    val wordsTitle: String? = null,
    /** 去向卡标题，默认「这 N 个词下次什么时候见」 */
    val distTitle: String? = null,
)

object VikiSummary {
    /** 批量补档位 / 到期天数 / 错题本余次。一次 prefs + 一次 SQL，别在行里逐个查。 */
    suspend fun enrich(
        ctx: Context,
        words: List<SummaryWord>,
    ): List<SummaryWord> {
        if (words.isEmpty()) return words
        val levels = VikiMastery.levels(ctx, words.map { it.word })
        val ids = words.map { it.cardId }.filter { it > 0 }
        val due = dues(ids)
        val byWord = dueByWord(words.filter { it.cardId <= 0 }.map { it.word })
        val today = runCatching { withCol { sched.today } }.getOrDefault(0)
        val nowSec = System.currentTimeMillis() / 1000L
        return words.map { w ->
            val lv = levels[w.word] ?: levels[w.word.lowercase()] ?: w.level
            val pair = due[w.cardId] ?: byWord[w.word.lowercase()]
            val days = if (pair == null) w.dueDays else dueDaysOf(pair.first, pair.second, today, nowSec)
            val weak =
                if (!w.graduated && w.weakLeft < 0) {
                    val inBook = runCatching { VikiWeak.contains(ctx, w.word) }.getOrDefault(false)
                    if (inBook) (2 - VikiWeak.progressOf(ctx, w.word)).coerceIn(0, 2) else -1
                } else {
                    w.weakLeft
                }
            w.copy(level = lv, dueDays = days, weakLeft = weak)
        }
    }

    /**
     * 到期天数：两种 due 口径分开算（口径见 VikiPlan.countDueReview）。
     * - type=1 学习中(lrn)：due 是秒时间戳，与当前秒差折算成天；
     * - type=0 新卡 / type=2 复习卡：due 是日号，与 sched.today 相减。
     */
    private fun dueDaysOf(
        type: Int,
        due: Int,
        today: Int,
        nowSec: Long,
    ): Int =
        if (type == 1) {
            ((due.toLong() - nowSec) / 86400L).coerceAtLeast(0).toInt()
        } else {
            (due - today).coerceAtLeast(0)
        }

    /** 词面 → 最早到期日期（小测的题没有卡 id，只能按词回查） */
    private suspend fun dueByWord(words: List<String>): Map<String, Pair<Int, Int>> =
        runCatching {
            if (words.isEmpty()) return@runCatching emptyMap()
            withCol {
                val out = HashMap<String, Pair<Int, Int>>()
                val crt =
                    db.query("select crt from col").use { cur ->
                        if (cur.moveToFirst()) cur.getLong(0) else 0L
                    }
                for (w in words) {
                    // 逐卡比较：lrn 的 due 是秒时间戳、复习/新卡是自 crt 起的天号，必须归一到同一时间轴再取最早，
                    // 不能把两套 due 直接 min（否则返回的 type 与最小值可能不是同一张卡）。
                    db
                        .query(
                            "select c.type, c.due from notes n join cards c on c.nid = n.id where n.flds like ?",
                            arrayOf("$w\u001f%"),
                        ).use { cur ->
                            var bestType = -1
                            var bestDue = 0
                            var bestAt = Long.MAX_VALUE
                            while (cur.moveToNext()) {
                                if (cur.isNull(0) || cur.isNull(1)) continue
                                val type = cur.getInt(0)
                                val due = cur.getInt(1)
                                val at = if (type == 1) due.toLong() else crt + due.toLong() * 86400L
                                if (at < bestAt) {
                                    bestAt = at
                                    bestType = type
                                    bestDue = due
                                }
                            }
                            if (bestType >= 0) out[w.lowercase()] = bestType to bestDue
                        }
                }
                out
            }
        }.getOrDefault(emptyMap())

    private suspend fun dues(cardIds: List<Long>): Map<Long, Pair<Int, Int>> =
        runCatching {
            if (cardIds.isEmpty()) return@runCatching emptyMap()
            withCol {
                val out = HashMap<Long, Pair<Int, Int>>(cardIds.size * 2)
                db
                    .query("select id, type, due from cards where id in (${cardIds.joinToString(",")})")
                    .use { cur ->
                        while (cur.moveToNext()) out[cur.getLong(0)] = cur.getInt(1) to cur.getInt(2)
                    }
                out
            }
        }.getOrDefault(emptyMap())

    /** 用时文案：到分钟；<1 分钟写「不到 1」，不出 0 分钟。 */
    fun usedText(sec: Int): Pair<String, String> = if (sec < 60) "不到 1" to "分钟" else "${(sec / 60)}" to "分钟"

    /** 右列第二行：统一句式「M 天后 · 还差 K 次」，毕业单独一句。 */
    fun nextText(w: SummaryWord): String {
        if (w.graduated) return "已移出错题本 · 照常复习"
        val whenText =
            when {
                w.dueDays <= 0 -> "今天"
                w.dueDays == 1 -> "明天"
                else -> "${w.dueDays} 天后"
            }
        return if (w.weakLeft > 0) "$whenText · 还差 ${w.weakLeft} 次" else whenText
    }

    fun distOf(words: List<SummaryWord>): SummaryDist {
        var a = 0
        var b = 0
        var c = 0
        for (w in words) {
            if (w.graduated) continue
            when {
                w.weakLeft > 0 && w.dueDays <= 1 -> c++
                w.dueDays <= 1 -> b++
                w.dueDays <= 5 -> a++
            }
        }
        return SummaryDist(a, b, c)
    }
}

@Composable
fun VikiSummaryScreen(
    data: SummaryData,
    onPrimary: () -> Unit,
    onClose: () -> Unit,
    onSecondary: (() -> Unit)? = null,
) {
    val c = MaterialTheme.vikiColors
    val t = MaterialTheme.vikiType
    val (usedMain, usedUnit) = VikiSummary.usedText(data.usedSec)
    val pronByWord =
        remember(data.pron) {
            data.pron?.latest
                ?.groupBy { it.word.lowercase() }
                ?.mapValues { (_, list) ->
                    list.lastOrNull { it.status == PronStatus.DONE } ?: list.last()
                }.orEmpty()
        }
    // 2026-12-09 批 3 补：结算页也有动作条，按 §6.11-1 也要贴底——外层 fillMaxSize 只负责排版，
    // 内容区 weight(1f) 自己滚，动作条留在最下面贴手势条，内容短的时候不再浮在半屏。
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // 2026-12-12 用户要求：中间「这一组的 N 个词」框再收一收，把底部「今天 X/Y 个词」进度条留在第一屏。
            // 不写死数值，按内容区实际高度取 42%（手机竖屏 758dp → 318dp；平板竖屏 1138dp → 封顶 430dp）。
            val listMax = (maxHeight * 0.42f).coerceIn(200.dp, 430.dp)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(c.surface)
                                .border(1.dp, c.outline, CircleShape)
                                .clickable(onClick = onClose),
                    ) { Text("✕", style = t.t16, color = c.primaryDark) }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(c.surface)
                            .border(1.dp, c.outline, RoundedCornerShape(11.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) { Text(data.pill, style = t.t12, color = c.textSecondary) }
                }

                // 2026-12-22 用户要求：去掉标题上方的大星星插画，给首屏腾出高度露出今日进度卡
                Text(
                    data.title,
                    style = t.t30,
                    color = c.textPrimary,
                    modifier = Modifier.padding(top = 18.dp).fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )

                Row(
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Metric(usedMain, usedUnit, "用时", Modifier.weight(1f))
                    MetricDivider()
                    Metric("${data.correct}", "/${data.asked}${data.askedSuffix}", data.correctLabel, Modifier.weight(1f))
                    MetricDivider()
                    Metric(data.thirdValue, "", data.thirdLabel, Modifier.weight(1f))
                }

                VikiCard(contentPaddingH = 14.dp, contentPaddingV = 12.dp) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(data.wordsTitle ?: "这一组的 ${data.words.size} 个词", style = t.t135, color = c.textSecondary, modifier = Modifier.alignByBaseline())
                        data.headerRight?.let { Text(it, style = t.t12, color = c.textQuaternary, modifier = Modifier.alignByBaseline()) }
                    }
                    Column(
                        Modifier
                            .heightIn(max = listMax)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        data.words.forEachIndexed { i, w ->
                            WordRow(w, data.showTyped, data.showChosen, pronByWord[w.word.lowercase()])
                            if (i != data.words.lastIndex) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 0.dp)
                                        .height(1.dp)
                                        .background(Color(0xFFFBEDE0)),
                                )
                            }
                        }
                    }
                }

                data.note?.let {
                    Text(
                        it,
                        style = t.t12,
                        color = c.textQuaternary,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }

                // v3：跟读汇总条紧挨底部进度 / 去向卡上方
                data.pron?.let { PronSummaryStrip(it) }

                Spacer(Modifier.height(9.dp))

                data.today?.let { g ->
                    VikiCard(contentPaddingH = 14.dp, contentPaddingV = 10.dp) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "今天 ${g.done} / ${g.total} 个词",
                                style = t.t135,
                                color = c.textSecondary,
                                modifier = Modifier.alignByBaseline(),
                            )
                            Text(
                                "新词 ${g.newDone}/${g.newTarget} · 复习 ${g.revDone}/${g.revTarget}" +
                                    if (g.left > 0) " · 还差 ${g.left} 个词" else " · 目标已达成",
                                style = t.t12,
                                color = c.textQuaternary,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                        Box(
                            Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(c.track),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(
                                        if (g.total > 0) (g.done.toFloat() / g.total).coerceIn(0f, 1f) else 0f,
                                    ).height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Brush.horizontalGradient(listOf(c.primaryLight, c.primary))),
                            )
                        }
                    }
                }

                data.dist?.let { d ->
                    VikiCard(contentPaddingH = 14.dp, contentPaddingV = 12.dp) {
                        Text(data.distTitle ?: "这 ${data.words.size} 个词下次什么时候见", style = t.t135, color = c.textSecondary)
                        Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DistBox("${d.in5} 个词", "2~5 天内再见", c.greenBg, c.greenBorder, c.green, Modifier.weight(1f))
                            DistBox("${d.in1} 个词", "今天或明天", c.yellowBg, c.yellowBorder, c.yellow, Modifier.weight(1f))
                            DistBox("${d.tomorrow} 个词", "明天重考", c.coralBg, c.coralBorder, c.coral, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 2026-12-09 批 3 补：结算页不再「主按钮全宽 + 次按钮全宽（或两枚次按钮并排）」地堆叠，
        // 统一换成错题本 / 我的词本同款 VikiPracticeActionBar：两枚同高 76、间距 12、主位 1.15。
        // 语义＝再练优先（用户拍板方案 B）：primary 是「再练 / 再测 / 再来一组」，secondary 是出口。
        // 出口本来就另有顶栏 ✕，所以三按钮那种「主 + 再测 + 回首页」的第三枚已删除。
        Spacer(Modifier.height(2.dp))
        if (data.secondary != null) {
            VikiPracticeActionBar(
                primaryText = data.primary,
                onPrimary = onPrimary,
                secondaryText = data.secondary,
                onSecondary = { onSecondary?.invoke() },
            )
        } else {
            Spacer(Modifier.height(12.dp))
            VikiPrimaryButton(text = data.primary, onClick = onPrimary)
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun Metric(
    main: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val t = MaterialTheme.vikiType
    val c = MaterialTheme.vikiColors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            Text(main, style = t.t24, color = c.primary, modifier = Modifier.alignByBaseline())
            if (unit.isNotEmpty()) {
                Text(
                    unit,
                    style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.primary,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Text(label, style = t.t12, color = c.textSecondary)
    }
}

@Composable
private fun MetricDivider() {
    Box(
        Modifier
            .height(30.dp)
            .width(1.dp)
            .background(MaterialTheme.vikiColors.outline),
    )
}

@Composable
private fun DistBox(
    value: String,
    label: String,
    bg: Color,
    border: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    val t = MaterialTheme.vikiType
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Text(value, style = t.t18, color = fg)
        Text(label, style = t.t12, color = fg)
    }
}

@Composable
private fun WordRow(
    w: SummaryWord,
    showTyped: Boolean,
    showChosen: Boolean,
    pron: PronAttempt? = null,
) {
    val t = MaterialTheme.vikiType
    val c = MaterialTheme.vikiColors
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    w.word,
                    style = t.t20.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                if (w.ipa.isNotBlank()) {
                    Text(
                        " ${w.ipa}",
                        style = t.t12,
                        color = c.textQuaternary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 96.dp).padding(start = 5.dp).alignByBaseline(),
                    )
                }
                if (!w.noMemoryResult) LevelBadge(w)
            }
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier.width(92.dp),
                horizontalAlignment = Alignment.End,
            ) {
                if (w.noMemoryResult) {
                    val done = pron?.status == PronStatus.DONE
                    Text(
                        if (done) "✓ 已读" else "未读",
                        style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (done) c.green else Color(0xFF968577),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        when {
                            w.ok -> "✓ 答对"
                            // 第 2 次及以上答错才带「又」语义：这词以前就错过
                            w.wrongTimes >= 2 -> "✕ 又错 · 第${w.wrongTimes}次"
                            else -> "✕ ${w.fail ?: "答错"}"
                        },
                        style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (w.ok) c.green else c.coral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!w.noMemoryResult) {
                    Text(
                        VikiSummary.nextText(w),
                        style = t.t12,
                        color = c.textQuaternary,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (w.meaning.isNotBlank()) {
            Text(
                w.meaning,
                style = t.t135,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
        if (pron != null && !w.noMemoryResult) {
            PronBadge(pron, Modifier.padding(top = 6.dp))
        }
        if (showTyped && w.typed != null) {
            Text(
                "你写的：${w.typed}　→　${w.word}",
                style = t.t12,
                color = c.textQuaternary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        if (showChosen && w.chosen != null) {
            Text(
                "你选：${w.chosen}　正确：${w.meaning}",
                style = t.t12,
                color = c.textQuaternary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun LevelBadge(w: SummaryWord) {
    val t = MaterialTheme.vikiType
    val c = MaterialTheme.vikiColors
    val (label, fg, bg, border) =
        when {
            w.graduated -> Quad("已移出", c.yellow, c.yellowBg, c.yellowBorder)
            w.level >= 3 -> Quad("会写", c.purple, c.purpleBg, c.purpleBorder)
            w.level == 2 -> Quad("认得", c.green, c.greenBg, c.greenBorder)
            else -> return
        }
    Box(
        Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(9.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) { Text(label, style = t.t12, color = fg, maxLines = 1, softWrap = false) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PronSummaryStrip(stats: PronDayStats) {
    val c = MaterialTheme.vikiColors
    val t = MaterialTheme.vikiType
    VikiCard(
        modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
        contentPaddingH = 14.dp,
        contentPaddingV = 11.dp,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(26.dp).clip(CircleShape).background(c.greenBg),
            ) { Icon(VikiIcons.speaker, null, tint = c.green, modifier = Modifier.size(15.dp)) }
            Spacer(Modifier.width(7.dp))
            Text("跟读", style = t.t135.copy(fontWeight = FontWeight.ExtraBold), color = c.textPrimary)
            Spacer(Modifier.width(7.dp))
            Text(
                "${stats.done} / ${stats.total} 个" + if (stats.skipped > 0) " · 跳过 ${stats.skipped}" else "",
                style = t.t135.copy(fontWeight = FontWeight.Bold),
                color = c.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                stats.avgScore?.let { "平均 $it 分" } ?: "已跳过",
                style = t.t135.copy(fontWeight = FontWeight.ExtraBold),
                color = if (stats.avgScore != null) c.primaryDark else Color(0xFF968577),
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PronLevel.entries.forEach { lv ->
                val n = stats.count(lv)
                if (n > 0) {
                    val (fg, bg, bd) = pronLevelColors(lv, c)
                    PronMiniChip("${lv.label} $n", fg, bg, bd)
                }
            }
            if (stats.skipped > 0) PronMiniChip("跳过 ${stats.skipped}", Color(0xFF968577), Color(0xFFF5F0EA), Color(0xFFE8DDD2))
        }
        Text(
            "只记录发音，不影响复习间隔",
            style = t.t12,
            color = c.textQuaternary,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}

@Composable
private fun PronMiniChip(
    text: String,
    fg: Color,
    bg: Color,
    border: Color,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(9.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
        )
    }
}

@Composable
private fun PronBadge(
    attempt: PronAttempt,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    val score = attempt.score
    val level = attempt.level
    Box(modifier) {
        if (attempt.status != PronStatus.DONE || score == null || level == null) {
            PronMiniChip("未读", Color(0xFF968577), Color(0xFFF5F0EA), Color(0xFFE8DDD2))
        } else {
            val (fg, bg, bd) = pronLevelColors(level, c)
            PronMiniChip("${level.label} $score", fg, bg, bd)
        }
    }
}

private fun pronLevelColors(
    level: PronLevel,
    c: VikiColors,
): Triple<Color, Color, Color> =
    when (level) {
        PronLevel.PERFECT -> Triple(c.green, c.greenBg, c.greenBorder)
        PronLevel.GREAT -> Triple(c.blue, c.blueBg, c.blueBorder)
        PronLevel.GOOD -> Triple(c.yellow, c.yellowBg, c.yellowBorder)
        PronLevel.KEEP_GOING -> Triple(c.primaryDark, Color(0xFFFFF0E2), Color(0xFFF7CDAA))
        PronLevel.TRY_AGAIN -> Triple(c.coral, c.coralBg, c.coralBorder)
    }

private data class Quad(
    val a: String,
    val b: Color,
    val c: Color,
    val d: Color,
)
