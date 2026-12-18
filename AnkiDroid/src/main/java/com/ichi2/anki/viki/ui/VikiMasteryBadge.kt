// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：掌握程度的展示件（0 未学 / I 看过 / II 认出 / III 会写）。
//
// 视觉口径全部复用既有构件，不新造观感：
// - 单档角标 = VikiTag（UI_SPEC §6.4，高 30、语义底+同色边、字 12/800）
// - 四段进度 = §6.6 线性进度（高 11 胶囊、轨道 #F6E3D4、圆角 99）
// 语义色沿用 §3 既有令牌：未学取中性米底、看过=奶黄、认出=淡蓝、会写=新词绿。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.viki.VikiMastery

/** 档位文案：只在 UI 层出现，数据层不带中文 */
internal fun masteryLabel(level: Int): String =
    when (level) {
        VikiMastery.SEEN -> "看过"
        VikiMastery.KNOWN -> "认得"
        VikiMastery.WRITTEN -> "会写"
        else -> "未学"
    }

/** 档位语义色：越往后越"实"，和首页两个入口的绿/黄同一套令牌 */
internal fun masteryTone(level: Int): VikiTone =
    when (level) {
        VikiMastery.SEEN -> VikiTone.Yellow
        VikiMastery.KNOWN -> VikiTone.Orange
        VikiMastery.WRITTEN -> VikiTone.Green
        else -> VikiTone.Neutral
    }

/** 单档角标（§6.4 tag）：词表行、词卡弹层这些"一个词一个结论"的地方用 */
@Composable
fun VikiMasteryBadge(
    level: Int,
    modifier: Modifier = Modifier,
) {
    VikiTag(text = masteryLabel(level), tone = masteryTone(level), modifier = modifier)
}

/**
 * 四段掌握分布（§6.6 线性进度 + 一行图例）：
 * 一条胶囊按四档占比分段填色，下面一行「● 看过 12 / ● 认出 8 / ● 会写 3」。
 * 未学不画色块，留成轨道底色，视觉上"还空着"。
 */
@Composable
fun VikiMasteryRamp(
    counts: IntArray,
    modifier: Modifier = Modifier,
    showZero: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    val total = counts.sum()
    val barHeight = 11.dp
    val shape = RoundedCornerShape(99.dp)
    val segments =
        listOf(
            VikiMastery.NONE to counts.getOrElse(VikiMastery.NONE) { 0 },
            VikiMastery.SEEN to counts.getOrElse(VikiMastery.SEEN) { 0 },
            VikiMastery.KNOWN to counts.getOrElse(VikiMastery.KNOWN) { 0 },
            VikiMastery.WRITTEN to counts.getOrElse(VikiMastery.WRITTEN) { 0 },
        )
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(shape)
                .background(c.track),
        ) {
            // 未学 = 轨道本身，不填色
            // 2026-12-19 v3.0：最小可见宽度 = 全库 1%，避免 4/3626 这种极小已学段在条上完全看不见
            val minWeight = total * 0.01f
            val activeWeight = segments.drop(1).sumOf { (_, n) -> if (n > 0) maxOf(n.toFloat(), minWeight).toDouble() else 0.0 }.toFloat()
            segments.drop(1).forEach { (level, n) ->
                if (n <= 0 || total <= 0) return@forEach
                Box(
                    Modifier
                        .weight(maxOf(n.toFloat(), minWeight))
                        .height(barHeight)
                        .background(masteryTone(level).fg()),
                )
            }
            // 2026-12-14 真机 P1：条子原来只按「已学」归一化，看过 8 个 / 全库 3626 也会把整条填满，
            // 和下面「全库共 3626 个词」自相矛盾。这里把未学也当成一段未填色的权重，
            // 条子长度就与全库同口径，8/3626 只会是一小截。
            if (total > 0) {
                val noneWeight = (total - activeWeight).coerceAtLeast(0f)
                if (noneWeight > 0f) {
                    Spacer(Modifier.weight(noneWeight).height(barHeight))
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        // 2026-12-09 巡检 P0-3：条形只按「已学」归一化，但图例原来把「未学 3613」也列在同一行，
        // 造成"看过 6 + 认出 8 就填满整条"和"未学三千多"同时出现的自相矛盾。
        // 现在：条形口径 = 已学内部三档；未学不进图例，单独一行说明全库数，
        // 图例数字与条形段一一对应，谁都能对上账。
        val learned = (total - segments[0].second).coerceAtLeast(0)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            segments.drop(1).forEach { (level, n) ->
                if (!showZero && n <= 0) return@forEach
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(masteryTone(level).fg()),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        masteryLabel(level),
                        style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.Bold),
                        color = c.textTertiary,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "$n",
                        style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
                        color = c.textPrimary,
                    )
                }
            }
        }
        if (total > 0) {
            Spacer(Modifier.height(6.dp))
            // 2026-12-10 黑盒测试：「条形只算学过的 N 个词；全库 3627 个词，未学 3612」概念堆太多，
            // 拆成三句短的：先讲正面（认识多少、会写多少），口径与全库数各占一行小字。
            Text(
                "已经认识 $learned 个词 · 会写 ${segments[3].second} 个",
                style = MaterialTheme.vikiType.t12,
                color = c.textQuaternary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "会写 = 能默写出来（拼写或听写，隔天还答对）",
                style = MaterialTheme.vikiType.t12,
                color = c.textQuaternary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "全库共 $total 个词",
                style = MaterialTheme.vikiType.t12,
                color = c.textQuaternary,
            )
        }
    }
}

/**
 * 全集合的掌握分布（首页 / 报告页用）。
 * 统计对象是"我库里真正有的词"（notes 首字段去重），不是整本词书 —— 高中/大学的词没学不算 0。
 */
suspend fun loadMasteryCounts(ctx: Context): IntArray =
    runCatching {
        val words =
            CollectionManager.withCol {
                val set = HashSet<String>(4096)
                db.query("select flds from notes").use { cur ->
                    while (cur.moveToNext()) {
                        val head = (cur.getString(0) ?: "").substringBefore('\u001f').trim()
                        if (head.isNotEmpty()) set.add(head.lowercase())
                    }
                }
                set
            }
        if (words.isEmpty()) IntArray(4) else VikiMastery.counts(ctx, words)
    }.getOrDefault(IntArray(4))
