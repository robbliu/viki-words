// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：今日报告（正确率环 + 三项指标 + 本周柱图 + 徽章）
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** 报告页最多往前翻 14 天（含今天）：够看清最近两周，又不至于翻太久远的历史 */
private const val REPORT_HISTORY_DAYS = 13

@Composable
fun VikiReportScreen(
    stats: VikiStats?,
    weakCount: Int = 0,
    /** 已点亮的徽章 id 集合（徽章墙上的 ★ 与汇总用） */
    unlockedBadges: Set<String> = emptySet(),
    onOpenBadges: () -> Unit = {},
    onOpenWeak: () -> Unit = {},
    onOpenHome: () -> Unit,
    onOpenDecks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    // 默认今天；‹ 往前一天、› 往后一天，最远到 13 天前
    var dayAgo by remember { mutableIntStateOf(0) }
    var dayStats by remember { mutableStateOf<VikiDayStats?>(null) }
    LaunchedEffect(dayAgo) {
        dayStats = withContext(Dispatchers.IO) { loadVikiDayStats(ctx, dayAgo) }
    }
    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            VikiBottomBar(
                selected = VikiTab.REPORT,
                onSelect = {
                    when (it) {
                        VikiTab.HOME -> onOpenHome()
                        VikiTab.DECKS -> onOpenDecks()
                        else -> onOpenSettings()
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = dims.screenEdge),
            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
        ) {
            Spacer(Modifier.height(dims.space8))
            Text(
                text = "学习记录",
                style = MaterialTheme.vikiType.pageTitle.copy(fontSize = 32.sp),
                color = colors.primary,
            )
            DaySwitcher(
                daysAgo = dayAgo,
                onChange = { dayAgo = it },
                range = REPORT_HISTORY_DAYS,
            )

            VikiCard {
                Text("学习成果", style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp), color = colors.textPrimary)
                Spacer(Modifier.height(dims.space12))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AccuracyRing(dayStats?.accuracy ?: stats?.accuracy ?: 0f)
                    Spacer(Modifier.size(dims.space16))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MetricRow("学习时长", "${((dayStats?.seconds ?: stats?.todaySeconds ?: 0L) / 60).toInt()}", "分钟", colors.accentYellow)
                        MetricRow("新学单词", "${dayStats?.newWords ?: stats?.todayNew ?: 0}", "个", colors.accentGreen)
                        MetricRow("复习单词", "${dayStats?.revWords ?: stats?.todayRev ?: 0}", "个", colors.accentBlue)
                    }
                }
            }

            VikiCard(modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onOpenWeak)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("错题本", style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp), color = colors.textPrimary)
                        Text(
                            if (weakCount > 0) "$weakCount 个词等着练" else "还没有错题，继续保持",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                            color = colors.textSecondary,
                        )
                    }
                    Text(
                        if (weakCount > 0) "$weakCount 个词 →" else "去看看 →",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                        color = colors.primary,
                    )
                }
            }

            VikiCard {
                Text("本周学习时长", style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp), color = colors.textPrimary)
                Spacer(Modifier.height(dims.space12))
                WeekBars(stats?.weekMinutes ?: IntArray(7), stats?.weekMax ?: 1)
            }

            VikiCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "成就徽章",
                        style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "已点亮 ${VIKI_BADGES.count { it.id in unlockedBadges }} / ${VIKI_BADGES.size}",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(dims.space8))
                Text(
                    nextBadgeHint(unlockedBadges, stats),
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(dims.space8))
                Text(
                    "查看全部 7 个维度 →",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                    color = colors.primary,
                    modifier = Modifier.clickable(onClick = onOpenBadges).padding(vertical = dims.space8),
                )
            }
            Spacer(Modifier.height(dims.space24))
        }
    }
}

/**
 * 日期切换条（2026-12-03 新增）：‹ 往前一天、› 往后一天，默认停在今天，最远翻到 13 天前。
 * 中间的日期跟着变：今天 / 昨天 / 前天 用口语，再往前只显示日期，避免「第 N 天」这种要数数的说法。
 */
@Composable
private fun DaySwitcher(
    daysAgo: Int,
    onChange: (Int) -> Unit,
    range: Int,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val date = LocalDate.now().minusDays(daysAgo.toLong())
    val prefix =
        when (daysAgo) {
            0 -> "今天 · "
            1 -> "昨天 · "
            2 -> "前天 · "
            else -> ""
        }
    val text = "$prefix${date.monthValue}月${date.dayOfMonth}日 ${weekdayShort(date)}"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DayArrow("‹", enabled = daysAgo < range) { onChange(daysAgo + 1) }
        Text(
            text = text,
            modifier =
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.textPrimary.copy(alpha = 0.06f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
            color = colors.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        DayArrow("›", enabled = daysAgo > 0) { onChange(daysAgo - 1) }
    }
    Text(
        "可看最近 ${range + 1} 天（含今天）",
        style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
        color = colors.textTertiary,
    )
    Spacer(Modifier.height(dims.space4))
}

/** 左右箭头：56dp 独立点击区，到头了变灰不可点 */
@Composable
private fun DayArrow(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            symbol,
            style = MaterialTheme.vikiType.definition.copy(fontSize = 26.sp),
            color = if (enabled) colors.primary else colors.textTertiary.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun AccuracyRing(accuracy: Float) {
    val colors = MaterialTheme.vikiColors
    Box(contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = colors.primarySoft,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke),
            )
            val sweep = 360f * accuracy.coerceIn(0f, 1f)
            if (sweep > 0f) {
                drawArc(
                    color = colors.primary,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(accuracy * 100).toInt()}%",
                style = MaterialTheme.vikiType.pageTitle.copy(fontSize = 30.sp),
                color = colors.textPrimary,
            )
            Text("正确率", style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    unit: String,
    tint: Color,
) {
    val colors = MaterialTheme.vikiColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier =
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(tint),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            label,
            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp), color = colors.primary)
        Spacer(Modifier.size(2.dp))
        Text(unit, style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
    }
}

/** 中文单字星期标签：周一到周日 */
private fun weekdayShort(date: LocalDate): String {
    val full = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.SIMPLIFIED_CHINESE)
    return full.removePrefix("星期")
}

/** 七根柱子 + 顶部数值，纯 Canvas 绘制，最大值为今天的相对高度 */
@Composable
private fun WeekBars(
    minutes: IntArray,
    max: Int,
) {
    val colors = MaterialTheme.vikiColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        // 标签按真实日期算，最后一个是今天（不能写死「一..日」，否则今天落到「日」）
        val today = LocalDate.now()
        val labels = (6 downTo 0).map { daysAgo -> weekdayShort(today.minusDays(daysAgo.toLong())) }
        minutes.forEachIndexed { index, value ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = value.toString(),
                    style = MaterialTheme.vikiType.ratingHint,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height((14 + 64 * (value.toFloat() / max)).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (index == 6) colors.primary else colors.primary.copy(alpha = 0.55f)),
                )
                Spacer(Modifier.height(6.dp))
                Text(labels[index], style = MaterialTheme.vikiType.ratingHint, color = colors.textTertiary)
            }
        }
    }
}
