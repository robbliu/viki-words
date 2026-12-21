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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.ichi2.anki.viki.PronDayStats
import com.ichi2.anki.viki.PronLevel
import com.ichi2.anki.viki.VikiDay
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiPron
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 报告页最多往前翻 14 天（含今天） */
private const val REPORT_HISTORY_DAYS = 13

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VikiReportScreen(
    stats: VikiStats?,
    unlockedBadges: Set<String> = emptySet(),
    onOpenBadges: () -> Unit = {},
    onOpenHome: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    var dayAgo by remember { mutableIntStateOf(0) }
    var dayStats by remember { mutableStateOf<VikiDayStats?>(null) }
    var pronStats by remember { mutableStateOf<PronDayStats?>(null) }
    LaunchedEffect(dayAgo) {
        dayStats = withContext(Dispatchers.IO) { loadVikiDayStats(ctx, dayAgo) }
        val key = VikiDay.learningDayKey(System.currentTimeMillis() - dayAgo * 86_400_000L)
        pronStats = withContext(Dispatchers.IO) { VikiPron.dayStats(ctx, key) }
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
                // —— 页头（日期胶囊已移入成果卡，页头不再挂切换器；「可看最近 14 天」随日期胶囊进卡内）
                Column(Modifier.padding(start = d.screenEdge, end = d.screenEdge, top = 6.dp)) {
                    Text(
                        "学习记录",
                        style = MaterialTheme.vikiType.t40,
                        color = c.textPrimary,
                        maxLines = 1,
                    )
                }

                // —— 成果卡（日期胶囊在卡内右上：2026-12-08 用户要求，避免误解为整页日期切换）
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(contentPaddingH = 18.dp, contentPaddingV = 22.dp) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "学习数据",
                                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                                    color = c.textPrimary,
                                )
                                // 说明的是日期胶囊的作用范围，所以贴在这张卡里，不再挂在页头
                                Text(
                                    // v3.0：学习日切换说明直接写在卡头，避免凌晨「今天·昨天日期」被误读为 Bug
                                    "可看最近 14 天 · 每天 04:00 切换学习日",
                                    style = MaterialTheme.vikiType.t12,
                                    color = c.textQuaternary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            DayPill(daysAgo = dayAgo, onChange = { dayAgo = it })
                        }
                        VikiHairLine(Modifier.padding(top = 12.dp, bottom = 12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VikiRing(progress = accuracy, size = 140.dp, stroke = 10.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    // 2026-12-10 用户指出「%」与数字底部没对齐：改成按基线对齐
                                    // （alignByBaseline 只对基线，不再受两侧字号行高上下留白影响）
                                    Row {
                                        Text(
                                            "${(accuracy * 100).toInt()}",
                                            style = MaterialTheme.vikiType.t30,
                                            color = c.primaryDark,
                                            modifier = Modifier.alignByBaseline(),
                                        )
                                        Text(
                                            "%",
                                            style = MaterialTheme.vikiType.t135,
                                            color = c.primaryDark,
                                            modifier = Modifier.alignByBaseline(),
                                        )
                                    }
                                    Text("当日作答正确率", style = MaterialTheme.vikiType.t12, color = c.textQuaternary)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 19.dp)) {
                                ReportMetric("学习时长", "$minutes", " 分钟", c.textPrimary)
                                VikiHairLine(Modifier.padding(vertical = 4.dp))
                                // v3.0：指标数字统一用主墨色，颜色只留给图标/进度等真正表达语义的位置
                                ReportMetric("新学单词", "$newWords", " 个词", c.textPrimary)
                                VikiHairLine(Modifier.padding(vertical = 4.dp))
                                ReportMetric("复习单词", "$revWords", " 个词", c.textPrimary)
                            }
                        }
                        // 新词「认出 / 会写」：掌握档口径，只对「今天」有意义（往前翻的日子没有当日档位快照）
                        if (dayAgo == 0 && newWords > 0) {
                            val known = stats?.todayNewKnown ?: 0
                            val written = stats?.todayNewWritten ?: 0
                            Text(
                                "今日新词里：认得 $known 个词 · 会写 $written 个词",
                                style = MaterialTheme.vikiType.t12,
                                color = c.textQuaternary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        VikiHairLine(Modifier.padding(top = 12.dp, bottom = 10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BandCell("学了 $groups 组", "答了 $answered 题", c.textPrimary, Modifier.weight(1f))
                            BandCell("平均每题", "$perCard 秒", c.textPrimary, Modifier.weight(1f))
                            BandCell("答错入错题本", "${(answered - correct).coerceAtLeast(0)} 个词", c.textSecondary, Modifier.weight(1f))
                            // 2026-12-08：原「新点亮 N 枚」是终身累计、与日期无关，改为当日「答对 N 个词」
                            BandCell("答对", "$correct 个词", c.textPrimary, Modifier.weight(1f))
                        }
                        // 跟读属于这一天的学习活动，随上方日期胶囊一起切换；不计入正确率和复习间隔
                        VikiHairLine(Modifier.padding(top = 12.dp, bottom = 10.dp))
                        val ps = pronStats
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "发音练习",
                                style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (ps == null || ps.total == 0) {
                                    "—"
                                } else {
                                    "${ps.done} 个 · 平均 ${ps.avgScore ?: "—"} 分"
                                },
                                style = MaterialTheme.vikiType.t12,
                                color = c.textTertiary,
                            )
                        }
                        if (ps == null || ps.total == 0) {
                            Text(
                                "这一天没有跟读记录",
                                style = MaterialTheme.vikiType.t12,
                                color = c.textQuaternary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (ps.perfect > 0) PronReportChip("Perfect ${ps.perfect}", c.green, c.greenBg, c.greenBorder)
                                if (ps.great > 0) PronReportChip("Great ${ps.great}", c.blue, c.blueBg, c.blueBorder)
                                if (ps.good > 0) PronReportChip("Good ${ps.good}", c.yellowDark, c.yellowBg, c.yellowBorder)
                                if (ps.keepGoing > 0) {
                                    PronReportChip("Keep going ${ps.keepGoing}", c.primaryDark, c.primaryLight, c.primary)
                                }
                                if (ps.tryAgain > 0) PronReportChip("Try again ${ps.tryAgain}", c.coralDark, c.coralBg, c.coralBorder)
                                if (ps.skipped > 0) PronReportChip("跳过 ${ps.skipped}", c.textTertiary, c.neutralSoft, c.outline)
                            }
                            Text(
                                "不计入正确率和复习间隔 · 只统计当天",
                                style = MaterialTheme.vikiType.t12,
                                color = c.textQuaternary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }

                // —— 掌握情况（2026-12-05）：四档分布，口径见 VikiMastery
                Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
                    VikiCard(contentPaddingH = 17.dp, contentPaddingV = 15.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "掌握情况",
                                style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            VikiTag("会写 ${masteryCounts.getOrElse(VikiMastery.WRITTEN) { 0 }}", VikiTone.Green)
                        }
                        Spacer(Modifier.height(11.dp))
                        VikiMasteryRamp(counts = masteryCounts)
                    }
                }

                // —— 错题本 2026-12-08 已搬到首页（挂在随手练一练下面），报告页不再出这张卡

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
                                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                                    color = c.textPrimary,
                                )
                                Text(
                                    nextBadgeHint(unlockedBadges, stats),
                                    style = MaterialTheme.vikiType.t12,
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
                Text(
                    "最近 7 天",
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                Text(
                    "共 ${week.sum()} 分钟",
                    style = MaterialTheme.vikiType.t12,
                    color = c.textTertiary,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            VikiWeekBars(minutes = week, todayDow = stats?.todayDow ?: 1, barArea = 112.dp, showValues = true)
            if (showFoot) {
                val metDays = goalMetDaysRecent(LocalContext.current, days = 7)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "达标 = 把当天该过完的词过完，学多久只记录、不考核",
                        style = MaterialTheme.vikiType.t12,
                        color = c.textQuaternary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "这 7 天里有 $metDays 天达标",
                        style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
                        color = c.primaryDark,
                    )
                }
                Spacer(Modifier.height(10.dp))
                VikiHairLine()
                Text(
                    "每天按自然日 0 点重新统计；学习日 04:00 切换；时长只做记录，卡放着不动不计",
                    style = MaterialTheme.vikiType.t12,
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
    // 学习日口径：日界 04:00，标签对齐下游 loadVikiDayStats 的学习日区间
    val base =
        LocalDate.ofInstant(
            Instant.ofEpochMilli(VikiDay.learningStartMs()),
            ZoneId.systemDefault(),
        )
    val label =
        if (daysAgo == 0) {
            "今天 · ${base.monthValue}月${base.dayOfMonth}日"
        } else {
            val day = base.minusDays(daysAgo.toLong())
            "${day.monthValue}月${day.dayOfMonth}日"
        }
    Row(
        Modifier
            // 2026-12-09 批 2：日期胶囊 44 → 56dp，两个箭头各自的点击区也放到 56dp
            // （原来 32dp 靠 Compose 的 48dp 最小触控兜底，仍是规范外的 48）
            .height(56.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(c.surface)
            .border(BorderStroke(1.dp, c.outline), RoundedCornerShape(99.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(99.dp)).clickable(enabled = daysAgo < REPORT_HISTORY_DAYS) {
                onChange((daysAgo + 1).coerceAtMost(REPORT_HISTORY_DAYS))
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(VikiIcons.back, contentDescription = "前一天", tint = c.textSecondary, modifier = Modifier.size(20.dp))
        }
        Text(label, style = MaterialTheme.vikiType.pill, color = c.textPrimary, maxLines = 1)
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(99.dp)).clickable(enabled = daysAgo > 0) {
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
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.vikiType.t135, color = c.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.vikiType.t20, color = tint, modifier = Modifier.alignByBaseline())
        Text(
            unit,
            style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
            color = c.textTertiary,
            modifier = Modifier.alignByBaseline(),
        )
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
        Text(label, style = MaterialTheme.vikiType.t12, color = c.textQuaternary, maxLines = 1)
        Text(value, style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold), color = valueColor, maxLines = 1)
    }
}

@Composable
private fun PronReportChip(
    label: String,
    fg: Color,
    bg: Color,
    border: Color,
) {
    Text(
        label,
        style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.Bold),
        color = fg,
        maxLines = 1,
        modifier =
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(bg)
                .border(1.dp, border, RoundedCornerShape(99.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp),
    )
}
