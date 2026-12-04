// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：首页（v14 定稿）——logo + 今日目标环 + 最近 7 天 + 两格 + 随手练一练通栏
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.R
import com.ichi2.anki.viki.StudyMode
import com.ichi2.anki.viki.VikiMastery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 底部导航的四格。图标全部取自自绘 SVG（UI_SPEC §6.5，禁止 emoji）。 */
enum class VikiTab(
    val label: String,
    val icon: ImageVector,
) {
    HOME("首页", VikiIcons.home),
    DECKS("词书", VikiIcons.book),
    REPORT("报告", VikiIcons.chart),
    SETTINGS("设置", VikiIcons.gear),
}

// 今日目标（2026-12-04 口径）：到期复习（最多 R 个）+ 新词 N 个，口径与进度见 VikiGoal.kt

@Composable
fun VikiHomeScreen(
    stats: VikiStats?,
    onStartStudy: (StudyMode) -> Unit,
    onOpenDecks: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuiz: () -> Unit = {},
    newBadges: List<VikiBadge> = emptyList(),
    onDismissNewBadges: () -> Unit = {},
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    val plan = vikiGoalPlan(ctx, stats)
    // 掌握分布（0/I/II/III）：统计我库里真正有的词，随统计刷新一起更新
    var masteryCounts by remember { mutableStateOf(IntArray(4)) }
    LaunchedEffect(stats) {
        masteryCounts = withContext(Dispatchers.IO) { loadMasteryCounts(ctx) }
    }
    VikiAdaptiveScaffold(
        selected = VikiTab.HOME,
        onTab = { tab ->
            when (tab) {
                VikiTab.HOME -> Unit
                VikiTab.DECKS -> onOpenDecks()
                VikiTab.REPORT -> onOpenReport()
                VikiTab.SETTINGS -> onOpenSettings()
            }
        },
    ) { padding, wide ->
        if (wide) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = d.screenEdge),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(d.cardGap),
                ) {
                    HomeLogo(stats = stats, compact = true)
                    GoalCard(plan = plan, onStartStudy = onStartStudy)
                    MasteryCard(counts = masteryCounts, onOpenReport = onOpenReport)
                    Spacer(Modifier.height(10.dp))
                }
                Column(
                    Modifier.width(370.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(d.cardGap),
                ) {
                    WeekCard(stats = stats)
                    EntryTiles(stats = stats, onStartStudy = onStartStudy, onOpenQuiz = onOpenQuiz)
                    Spacer(Modifier.height(10.dp))
                }
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(d.cardGap),
            ) {
                HomeLogo(stats = stats)
                GoalCard(plan = plan, onStartStudy = onStartStudy)
                MasteryCard(counts = masteryCounts, onOpenReport = onOpenReport)
                WeekCard(stats = stats)
                EntryTiles(stats = stats, onStartStudy = onStartStudy, onOpenQuiz = onOpenQuiz)
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (newBadges.isNotEmpty()) {
        VikiDialogCard(onDismissRequest = onDismissNewBadges) {
            Text("新徽章", style = MaterialTheme.vikiType.b3, color = c.textTertiary)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .size(100.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Brush.verticalGradient(listOf(c.primaryLight, c.primary))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VikiIcons.badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(58.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (newBadges.size == 1) newBadges.first().title else "一次点亮 ${newBadges.size} 枚徽章",
                style = MaterialTheme.vikiType.h3.copy(fontSize = 24.sp),
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                newBadges.joinToString("、") { it.desc },
                style = MaterialTheme.vikiType.b2,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            VikiPrimaryButton("收下", onDismissNewBadges, height = 62.dp)
        }
    }
}

/** 7 根柱子：今天橙色加粗带下沿，其余浅橙；0 值用矮灰条。 */
@Composable
private fun WeekBarsHome(minutes: IntArray) {
    val c = MaterialTheme.vikiColors
    val max = (minutes.maxOrNull() ?: 0).coerceAtLeast(20)
    val labels = listOf("一", "二", "三", "四", "五", "六", "今")
    Row(
        Modifier.fillMaxWidth().padding(top = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        minutes.take(7).forEachIndexed { index, m ->
            val today = index == 6
            val h = if (m <= 0) 11.dp else ((m.toFloat() / max) * 52).coerceIn(14f, 52f).dp
            Column(
                Modifier.width(50.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val brush =
                    when {
                        m <= 0 -> Brush.verticalGradient(listOf(c.neutralMid, c.neutralMid))
                        today -> Brush.verticalGradient(listOf(Color(0xFFFF9558), c.primary))
                        else -> Brush.verticalGradient(listOf(c.primarySoft, c.primarySoft))
                    }
                val barBorder =
                    if (today && m > 0) {
                        Modifier.border(1.2.dp, c.primaryDark, RoundedCornerShape(9.dp))
                    } else if (m > 0) {
                        Modifier.border(1.2.dp, Color(0xFFF8CBAE), RoundedCornerShape(9.dp))
                    } else {
                        Modifier
                    }
                Box(Modifier.height(52.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(h)
                            .clip(RoundedCornerShape(9.dp))
                            .background(brush)
                            .then(barBorder),
                    )
                }
                Text(
                    labels[index],
                    style = MaterialTheme.vikiType.b3.copy(fontSize = 12.5.sp),
                    color = if (today) c.primaryDark else c.textTertiary,
                    fontWeight = if (today) FontWeight.ExtraBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** 首页两格：贴纸圆图标 + 标题 + 54/800 大数字 + 约 N 分钟。 */
@Composable
private fun HomeEntryTile(
    icon: ImageVector,
    tone: VikiTone,
    title: String,
    count: Int,
    hint: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    VikiCard(
        modifier = modifier,
        tone = tone,
        contentPaddingH = 14.dp,
        contentPaddingV = 12.dp,
        onClick = onClick,
    ) {
        Column(Modifier.height(104.dp), verticalArrangement = Arrangement.SpaceBetween) {
            // 标题挪到图标右侧、与图标垂直居中，省掉一整行高度
            Row(verticalAlignment = Alignment.CenterVertically) {
                VikiStickerIcon(icon, tone, size = 40.dp, iconSize = 26.dp)
                Text(
                    title,
                    style = MaterialTheme.vikiType.h5.copy(fontSize = 14.5.sp),
                    color = tone.fg(),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 9.dp),
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "$count",
                    style = MaterialTheme.vikiType.h2.copy(fontSize = 44.sp, letterSpacing = (-1.4).sp),
                    color = tone.fgDark(),
                )
                Text(
                    "个",
                    style = MaterialTheme.vikiType.b1.copy(fontSize = 14.sp),
                    color = tone.fg(),
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    hint,
                    style = MaterialTheme.vikiType.b3.copy(fontSize = 12.sp),
                    color = tone.fg().copy(alpha = 0.85f),
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 7.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 首页各区块（窄屏竖排 / 宽屏左右分栏共用）

@Composable
private fun HomeLogo(
    stats: VikiStats?,
    compact: Boolean = false,
) {
    val d = MaterialTheme.vikiDimens
    val logoW = if (compact) 150.dp else 190.dp
    val logoH = if (compact) 63.dp else 80.dp
    Row(
        Modifier.fillMaxWidth().padding(start = d.screenEdge, end = d.screenEdge, top = 4.dp),
    ) {
        Box(Modifier.width(logoW).height(logoH)) {
            Image(
                painterResource(R.drawable.viki_logo_trails),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painterResource(R.drawable.viki_logo_card),
                contentDescription = "Viki Words",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.weight(1f))
        VikiPill(
            text = "达标 ${stats?.streakDays ?: 0} 天",
            icon = VikiIcons.flame,
            tone = VikiTone.Orange,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun GoalCard(
    plan: VikiGoalPlan?,
    onStartStudy: (StudyMode) -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
        VikiCard(
            tone = VikiTone.Orange,
            fillOverride = if (c.isLight) Color(0xFFFFEFE0) else c.highlight,
            borderOverride = if (c.isLight) Color(0xFFF7D3B8) else c.outlineStrong,
        ) {
            if (plan == null) {
                Text("集合还没准备好，稍后再试", style = MaterialTheme.vikiType.b2, color = c.textSecondary)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    VikiRing(progress = plan.percent, size = 118.dp, stroke = 13.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    "${(plan.percent * 100).toInt()}",
                                    style = MaterialTheme.vikiType.h3.copy(fontSize = 36.sp),
                                    color = c.textPrimary,
                                )
                                Text("%", style = MaterialTheme.vikiType.b2, color = c.textPrimary)
                            }
                            Text("今日进度", style = MaterialTheme.vikiType.b3.copy(fontSize = 12.sp), color = c.textQuaternary)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            if (plan.empty) "今天没有待学的词" else "今日目标 · 共 ${plan.total} 个词",
                            style = MaterialTheme.vikiType.b2,
                            color = c.textTertiary,
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "${plan.done}",
                                style = MaterialTheme.vikiType.h1.copy(fontSize = 44.sp, letterSpacing = (-1).sp),
                                color = c.primary,
                            )
                            Text(
                                "/ ${plan.total} 个",
                                style = MaterialTheme.vikiType.h5.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.textSecondary,
                                modifier = Modifier.padding(start = 4.dp, bottom = 5.dp),
                            )
                        }
                        Text(
                            if (plan.empty) {
                                "去小测练 10 道，或者看看错题本"
                            } else {
                                "新词 ${plan.newDone} / ${plan.newTarget} · 复习 ${plan.revDone} / ${plan.revTarget}"
                            },
                            style = MaterialTheme.vikiType.b2,
                            color = c.textSecondary,
                        )
                        Text(
                            when {
                                plan.empty -> "想多学几个，可以在设置里调目标"
                                plan.netLearned > 0 -> "净学会 ${plan.netLearned} 个 · 还差 ${plan.remaining} 个"
                                else -> "还差 ${plan.remaining} 个"
                            },
                            style = MaterialTheme.vikiType.b3.copy(fontSize = 12.sp),
                            color = c.textQuaternary,
                        )
                    }
                }
            }
            VikiPrimaryButton(
                text = "开始学习",
                onClick = { onStartStudy(StudyMode.NORMAL) },
                height = 58.dp,
                modifier = Modifier.padding(top = 11.dp),
            )
            Text(
                "新词先记一遍卡，复习直接检查",
                style = MaterialTheme.vikiType.b3,
                color = c.textQuaternary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            )
        }
    }
}

/**
 * 掌握情况（2026-12-05）：四档分布一条，右侧「会写 N」角标，整卡可点进报告页看口径。
 * 放在今日目标下面：目标讲"今天要做多少"，这块讲"做到哪一步了"。
 */
@Composable
private fun MasteryCard(
    counts: IntArray,
    onOpenReport: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    VikiCard(
        contentPaddingH = 17.dp,
        contentPaddingV = 14.dp,
        onClick = onOpenReport,
        modifier = Modifier.padding(horizontal = d.screenEdge),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "掌握情况",
                style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp),
                color = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            VikiTag("会写 ${counts.getOrElse(VikiMastery.WRITTEN) { 0 }}", VikiTone.Green)
            Icon(VikiIcons.chevron, contentDescription = null, tint = c.textQuaternary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(11.dp))
        VikiMasteryRamp(counts = counts)
    }
}

@Composable
private fun WeekCard(stats: VikiStats?) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
        VikiCard(contentPaddingV = 12.5.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("最近 7 天", style = MaterialTheme.vikiType.h5, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text(
                    "共 ${stats?.weekMinutes?.sum() ?: 0} 分钟",
                    style = MaterialTheme.vikiType.b3.copy(fontSize = 12.5.sp),
                    color = c.textTertiary,
                )
            }
            WeekBarsHome(minutes = stats?.weekMinutes ?: IntArray(7))
        }
    }
}

@Composable
private fun EntryTiles(
    stats: VikiStats?,
    onStartStudy: (StudyMode) -> Unit,
    onOpenQuiz: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = d.screenEdge),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HomeEntryTile(
            icon = VikiIcons.sprout,
            tone = VikiTone.Green,
            title = "只看新词",
            count = stats?.dueNew ?: 0,
            hint = "约 ${((stats?.dueNew ?: 0) * 45 / 60).coerceAtLeast(1)} 分钟",
            modifier = Modifier.weight(1f),
            onClick = { onStartStudy(StudyMode.NEW_FIRST) },
        )
        HomeEntryTile(
            icon = VikiIcons.hourglass,
            tone = VikiTone.Yellow,
            title = "今天到期",
            count = (stats?.dueRev ?: 0) + (stats?.dueLrn ?: 0),
            hint = "约 ${(((stats?.dueRev ?: 0) + (stats?.dueLrn ?: 0)) * 30 / 60).coerceAtLeast(1)} 分钟",
            modifier = Modifier.weight(1f),
            onClick = { onStartStudy(StudyMode.REVIEW_FIRST) },
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
        VikiCard(
            tone = VikiTone.Purple,
            contentPaddingH = 16.dp,
            contentPaddingV = 0.dp,
            onClick = onOpenQuiz,
        ) {
            Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                VikiStickerIcon(VikiIcons.pencil, VikiTone.Purple, size = 46.dp, iconSize = 27.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                    Text("随手练一练", style = MaterialTheme.vikiType.h5.copy(fontSize = 15.5.sp), color = c.purpleDark)
                    Text(
                        "${VikiQuizLevel.quizCount(ctx)} 道 · 不计时长",
                        style = MaterialTheme.vikiType.b3,
                        color = c.purple.copy(alpha = 0.8f),
                    )
                }
                Icon(
                    VikiIcons.chevron,
                    contentDescription = null,
                    tint = c.purple.copy(alpha = 0.55f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
