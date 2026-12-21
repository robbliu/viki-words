// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：成就徽章墙（v15-badges）——7 维度 × 3 档，每组三张横卡
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 各档配色：Ⅰ 暖黄 / Ⅱ 薄荷绿 / Ⅲ 天蓝 */
@Composable
internal fun tierTint(tier: Int): Color {
    val colors = MaterialTheme.vikiColors
    return when (tier) {
        1 -> colors.yellow
        2 -> colors.green
        else -> colors.blue
    }
}

/** 档位只用加粗拉丁字母（UI_SPEC：不用 Unicode 罗马数字 Ⅰ/Ⅱ/Ⅲ，避免字体不齐） */
private val TIER_LABEL = listOf("I", "II", "III")

@Composable
fun VikiBadgesScreen(
    unlocked: Set<String>,
    stats: VikiStats?,
    onBack: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val total = VIKI_BADGES.size
    val lightCount = VIKI_BADGES.count { it.id in unlocked }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(c.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = d.screenEdge),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(d.cardGap),
        ) {
            Spacer(Modifier.height(8.dp))
            VikiPageHeader(
                title = "成就徽章",
                onBack = onBack,
                // 副标题形态定稿为 B（2026-12-06）：进度前置，先看到「点亮几枚」，再说结构
                subtitle = "已点亮 $lightCount / $total 枚 · 共 ${VIKI_BADGE_GROUPS.size} 个维度",
            )

            VIKI_BADGE_GROUPS.forEach { group ->
                val badges = VIKI_BADGES.filter { it.group == group }
                val got = badges.count { it.id in unlocked }
                Row(
                    Modifier.fillMaxWidth().padding(top = d.sectionGap),
                ) {
                    Text(
                        group,
                        style = MaterialTheme.vikiType.t20,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f).alignByBaseline(),
                    )
                    Text(
                        "$got / ${badges.size}",
                        style = MaterialTheme.vikiType.t12,
                        color = c.textTertiary,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                badges.forEach { badge ->
                    BadgeRow(badge = badge, unlocked = badge.id in unlocked, stats = stats)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 一张徽章横卡（§9.9）：左 56 圆章 + 名称 17/800 + 档位字母 + 条件 12 + 进度 9 + 右状态。 */
@Composable
private fun BadgeRow(
    badge: VikiBadge,
    unlocked: Boolean,
    stats: VikiStats?,
) {
    val c = MaterialTheme.vikiColors
    val current = stats?.let { badge.current(it) } ?: 0
    // 已点亮的一律画满：连续达标类徽章点亮后当前天数可能已经掉回 0，进度不能跟着空掉
    // 速度类「越小越好」，进度要反过来算（target / current）
    val progress =
        when {
            unlocked || badge.target <= 0 -> 1f
            badge.lowerIsBetter -> if (current <= 0) 0f else (badge.target.toFloat() / current).coerceIn(0f, 1f)
            else -> (current.toFloat() / badge.target).coerceIn(0f, 1f)
        }
    VikiCard(
        selected = unlocked,
        contentPaddingH = 15.dp,
        contentPaddingV = 13.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        if (unlocked) {
                            Brush.verticalGradient(listOf(c.primaryLight, c.primary))
                        } else {
                            Brush.verticalGradient(listOf(c.neutralSoft, c.neutralSoft))
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    VikiIcons.badge,
                    contentDescription = null,
                    tint = if (unlocked) Color.White else Color(0xFFC0AC9B),
                    modifier = Modifier.size(30.dp),
                )
            }
            Column(Modifier.weight(1f).padding(start = 13.dp), verticalArrangement = Arrangement.spacedBy(3.5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        badge.title,
                        style = MaterialTheme.vikiType.t18,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    )
                    Text(
                        TIER_LABEL[(badge.tier - 1).coerceIn(0, 2)],
                        style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp),
                        color = Color(0xFFC9B4A2),
                        modifier = Modifier.padding(start = 6.dp).alignByBaseline(),
                    )
                }
                Text(
                    if (unlocked) {
                        badge.desc
                    } else if (badge.group == "坚持") {
                        // 「现在第 0」读着别扭；连续天数直接说「现在 N 天」
                        "${badge.desc}，现在 ${current.coerceAtMost(badge.target)} 天"
                    } else if (badge.lowerIsBetter || badge.id == "pronPerfect") {
                        // 速度类：条件本身就是「平均每题 N 秒内」，当前值放在右边数字栏（单行放不下两句）
                        badge.desc
                    } else if (badge.group == "跟读") {
                        val unit = if (badge.id == "pronStreak") " 天" else " 次"
                        "${badge.desc}，现在 ${current.coerceAtMost(badge.target)}$unit"
                    } else {
                        "${badge.desc}，现在第 ${current.coerceAtMost(badge.target)}"
                    },
                    style = MaterialTheme.vikiType.t12,
                    color = c.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(c.track),
                ) {
                    if (progress > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress)
                                .height(9.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    if (unlocked) {
                                        Brush.horizontalGradient(
                                            listOf(c.primaryLight, c.primary),
                                        )
                                    } else {
                                        Brush.horizontalGradient(listOf(Color(0xFFF0C09A), Color(0xFFF0C09A)))
                                    },
                                ),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            if (unlocked) {
                Box(
                    Modifier
                        .height(29.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(c.highlight)
                        .border(1.dp, c.outlineStrong, RoundedCornerShape(99.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("已点亮", style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold), color = c.primaryDark)
                }
            } else {
                Text(
                    if (badge.lowerIsBetter) {
                        // 每题秒数单位统一写成「秒」，两边都带单位才好比（避免「1 分 / 36 秒」这种混着来）
                        if (current <= 0) "— / ${badge.target} 秒" else "$current 秒 / ${badge.target} 秒"
                    } else {
                        "${current.coerceAtMost(badge.target)} / ${badge.target}"
                    },
                    style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.Bold),
                    color = c.textQuaternary,
                )
            }
        }
    }
}

/** 报告页卡片用的一行摘要：下一枚目标 */
internal fun nextBadgeHint(
    unlocked: Set<String>,
    stats: VikiStats?,
): String {
    val next = VIKI_BADGES.firstOrNull { it.id !in unlocked } ?: return "全部 ${VIKI_BADGES.size} 枚已点亮，厉害了！"
    val current = stats?.let { next.current(it) } ?: 0
    // 速度类的目标值是「每题秒数」，带上单位，别跟天数/题数混着读
    if (next.lowerIsBetter) {
        return "下一枚：${next.desc}（现在 $current 秒 / ${next.target} 秒）"
    }
    return "下一枚：${next.desc}（${current.coerceAtMost(next.target)} / ${next.target}）"
}
