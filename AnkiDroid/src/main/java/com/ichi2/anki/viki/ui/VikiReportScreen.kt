// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：学习记录（v15-report）——日期胶囊 + 正确率环 + 四列数据带 + 错题本 + 周柱 + 徽章
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.viki.VikiMastery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** 报告页最多往前翻 14 天（含今天） */
private const val REPORT_HISTORY_DAYS = 13

@Composable
fun VikiReportScreen(
    stats: VikiStats?,
    weakCount: Int = 0,
    unlockedBadges: Set<String> = emptySet(),
    onOpenBadges: () -> Unit = {},
    onOpenWeak: () -> Unit = {},
    onOpenHome: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    var dayAgo by remember { mutableIntStateOf(0) }
    var dayStats by remember { mutableStateOf<VikiDayStats?>(null) }
    LaunchedEffect(dayAgo) {
        dayStats = withContext(Dispatchers.IO) { loadVikiDayStats(ctx, dayAgo) }
    }
    // 掌握分布与「看哪一天」无关：全集合口径，进页面读一次
    var masteryCounts by remember { mutableStateOf(IntArray(4)) }
    LaunchedEffect(Unit) {
        masteryCounts = withContext(Dispatchers.IO) { loadMasteryCounts(ctx) }
    }
    val seconds = dayStats?.seconds ?: stats?.todaySeconds ?: 0L
    val minutes = (seconds / 60).toInt()
    val accuracy = dayStats?.accuracy ?: stats?.accuracy ?: 0f
    val answered = dayStats?.answered ?: stats?.todayAnswered ?: 0
    val correct = dayStats?.correct ?: stats?.todayCorrect ?: 0
    val newWords = dayStats?.newWords ?: stats?.todayNew ?: 0
    val revWords = dayStats?.revWords ?: stats?.todayRev ?: 0
    val groups = if (answered > 0) ((answered + 6) / 7) else 0
    val perCard = if (answered > 0) seconds / answered else 0L

    VikiAdaptiveScaffold(
        selected = VikiTab.REPORT,
        onTab = {
            when (it) {
                VikiTab.HOME -> onOpenHome()
                VikiTab.DECKS -> onOpenDecks()
                VikiTab.SETTINGS -> onOpenSettings()
                VikiTab.REPORT -> Unit
            }
        },
    ) { padding, wide ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(d.cardGap),
            ) {
                // —— 页头（日期胶囊已移入成果卡，页头不再挂切换器）
                Column(Modifier.padding(start = d.screenEdge, end = d.screenEdge, top = 6.dp)) {
                    Text(
                        "学习记录",
                        style = MaterialTheme.vikiType.h1.copy(fontSize = if (wide) 34.sp else 40.sp),
                        color = c.textPrimary,
                        maxLines = 1,
                    )
                    Text(
                        "可看最近 14 天（含今天）",
                        style = MaterialTheme.vikiType.b2,
                        color = c.textTertiary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                // —— 成果卡（日期胶囊在卡内右上：2026-12-08 用户要求，避免误解为整页日期切换）
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(contentPaddingH = 18.dp, contentPaddingV = 22.dp) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "学习数据",
                                style = MaterialTheme.vikiType.b3.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                                color = c.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            DayPill(daysAgo = dayAgo, onChange = { dayAgo = it })
                        }
                        VikiHairLine(Modifier.padding(top = 12.dp, bottom = 12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VikiRing(progress = accuracy, size = 146.dp, stroke = 15.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            "${(accuracy * 100).toInt()}",
                                            style = MaterialTheme.vikiType.h3.copy(fontSize = 30.sp),
                                            color = c.primaryDark,
                                        )
                                        Text("%", style = MaterialTheme.vikiType.b2, color = c.primaryDark)
                                    }
                                    Text("正确率", style = MaterialTheme.vikiType.b3.copy(fontSize = 12.sp), color = c.textQuaternary)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 19.dp)) {
                                ReportMetric("学习时长", "$minutes", " 分钟", c.textPrimary)
                                VikiHairLine(Modifier.padding(vertical = 4.dp))
                                ReportMetric("新学单词", "$newWords", " 个", c.green)
                                VikiHairLine(Modifier.padding(vertical = 4.dp))
                                ReportMetric("复习单词", "$revWords", " 个", c.yellow)
                            }
                        }
                        VikiHairLine(Modifier.padding(top = 12.dp, bottom = 10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BandCell("学了 $groups 组", "$answered 张卡", c.textPrimary, Modifier.weight(1f))
                            BandCell("平均每张", "$perCard 秒", c.textPrimary, Modifier.weight(1f))
                            BandCell("答错进本", "${(answered - correct).coerceAtLeast(0)} 个", c.coral, Modifier.weight(1f))
                            // 2026-12-08：原「新点亮 N 枚」是终身累计、与日期无关，改为当日「答对 N 个」
                            BandCell("答对", "$correct 个", c.green, Modifier.weight(1f))
                        }
                    }
                }

                // —— 掌握情况（2026-12-05）：四档分布，口径见 VikiMastery
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(contentPaddingH = 17.dp, contentPaddingV = 15.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "掌握情况",
                                style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp),
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            VikiTag("会写 ${masteryCounts.getOrElse(VikiMastery.WRITTEN) { 0 }}", VikiTone.Green)
                        }
                        Spacer(Modifier.height(11.dp))
                        VikiMasteryRamp(counts = masteryCounts)
                    }
                }

                // —— 错题本
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(tone = VikiTone.Coral, contentPaddingH = 17.dp, contentPaddingV = 14.dp, onClick = onOpenWeak) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VikiStickerIcon(VikiIcons.wrong, VikiTone.Coral, size = 44.dp, iconSize = 30.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                Text("错题本", style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp), color = c.coralDark)
                                Text(
                                    if (weakCount > 0) "$weakCount 个词还在排队" else "还没有错题，继续保持",
                                    style = MaterialTheme.vikiType.b3,
                                    color = c.coral.copy(alpha = 0.8f),
                                )
                            }
                            Text("去看看", style = MaterialTheme.vikiType.pill.copy(fontSize = 13.5.sp), color = c.coral)
                            Icon(VikiIcons.chevron, contentDescription = null, tint = c.coral, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // —— 本周柱状（宽屏时搬到右栏）
                if (!wide) {
                    WeekReportCard(
                        stats = stats,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = d.screenEdge),
                    )
                }

                // —— 徽章入口
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(contentPaddingH = 17.dp, contentPaddingV = 14.dp, onClick = onOpenBadges) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Brush.verticalGradient(listOf(c.primaryLight, c.primary))),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(VikiIcons.badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                Text(
                                    "成就徽章 · 已点亮 ${unlockedBadges.size} / ${VIKI_BADGES.size}",
                                    style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp),
                                    color = c.textPrimary,
                                )
                                Text(
                                    nextBadgeHint(unlockedBadges, stats),
                                    style = MaterialTheme.vikiType.b3,
                                    color = c.textQuaternary,
                                    maxLines = 1,
                                )
                            }
                            Icon(VikiIcons.chevron, contentDescription = null, tint = c.textQuaternary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                // v15 设计稿：徽章卡是整页最后一块，不跟统计口径说明（2026-12-04 按设计稿去掉）
                Spacer(Modifier.height(24.dp))
            }
            if (wide) {
                Column(
                    Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 6.dp, end = d.screenEdge),
                    verticalArrangement = Arrangement.spacedBy(d.cardGap),
                ) {
                    WeekReportCard(stats = stats, modifier = Modifier.fillMaxWidth(), showFoot = true)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

/** 最近 7 天学习时长（含达标说明）——窄屏在页中，宽屏在右栏；柱子与首页共用 VikiWeekBars。 */
@Composable
private fun WeekReportCard(
    stats: VikiStats?,
    modifier: Modifier = Modifier,
    showFoot: Boolean = false,
) {
    val c = MaterialTheme.vikiColors
    val week = stats?.weekMinutes ?: IntArray(7)
    Row(modifier) {
        VikiCard(contentPaddingH = 16.dp, contentPaddingV = 17.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("最近 7 天", style = MaterialTheme.vikiType.h5, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text(
                    "共 ${week.sum()} 分钟",
                    style = MaterialTheme.vikiType.b3.copy(fontSize = 12.5.sp),
                    color = c.textTertiary,
                )
            }
            VikiWeekBars(minutes = week, todayDow = stats?.todayDow ?: 1, barArea = 112.dp, showValues = true)
            if (showFoot) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "每天学满 20 分钟算达标",
                        style = MaterialTheme.vikiType.b3,
                        color = c.textQuaternary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "这 7 天达标 ${week.count { it >= 20 }} 天",
                        style = MaterialTheme.vikiType.b3.copy(fontWeight = FontWeight.ExtraBold),
                        color = c.primaryDark,
                    )
                }
                Spacer(Modifier.height(10.dp))
                VikiHairLine()
                Text(
                    "每天 0 点重新统计；只算真的在学的时长，卡放着不动不计",
                    style = MaterialTheme.vikiType.b3,
                    color = c.textQuaternary,
                    modifier = Modifier.padding(top = 9.dp),
                )
            }
        }
    }
}

/** 日期胶囊：‹ 今天 · 12月4日 › */
@Composable
private fun DayPill(
    daysAgo: Int,
    onChange: (Int) -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val label =
        if (daysAgo == 0) {
            "今天 · ${LocalDate.now().monthValue}月${LocalDate.now().dayOfMonth}日"
        } else {
            val day = LocalDate.now().minusDays(daysAgo.toLong())
            "${day.monthValue}月${day.dayOfMonth}日"
        }
    Row(
        Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(c.surface)
            .border(BorderStroke(1.4.dp, c.outline), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(99.dp)).clickable(enabled = daysAgo < REPORT_HISTORY_DAYS) {
                onChange((daysAgo + 1).coerceAtMost(REPORT_HISTORY_DAYS))
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(VikiIcons.back, contentDescription = "前一天", tint = c.textSecondary, modifier = Modifier.size(20.dp))
        }
        Text(label, style = MaterialTheme.vikiType.pill, color = c.textPrimary, maxLines = 1)
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(99.dp)).clickable(enabled = daysAgo > 0) {
                onChange((daysAgo - 1).coerceAtLeast(0))
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                VikiIcons.chevron,
                contentDescription = "后一天",
                tint =
                    if (daysAgo >
                        0
                    ) {
                        c.textSecondary
                    } else {
                        c.textQuaternary
                    },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 环右侧一行指标：左标签 13.5，右数字 21/800 + 单位 13/700。 */
@Composable
private fun ReportMetric(
    label: String,
    value: String,
    unit: String,
    tint: Color,
) {
    val c = MaterialTheme.vikiColors
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, style = MaterialTheme.vikiType.b2.copy(fontSize = 13.5.sp), color = c.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.vikiType.h3.copy(fontSize = 20.sp), color = tint)
        Text(unit, style = MaterialTheme.vikiType.b3.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold), color = c.textTertiary)
    }
}

/** 四列数据带的一格：上小字、下 14/800。 */
@Composable
private fun BandCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.vikiColors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.vikiType.b3.copy(fontSize = 12.sp), color = c.textQuaternary, maxLines = 1)
        Text(value, style = MaterialTheme.vikiType.pill.copy(fontSize = 13.5.sp), color = valueColor, maxLines = 1)
    }
}

