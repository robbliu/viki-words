// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：首页（v14 定稿）——logo + 今日目标环 + 最近 7 天 + 两格 + 随手练一练通栏
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.R
import com.ichi2.anki.viki.StudyMode

/** 底部导航的四格。图标全部取自自绘 SVG（UI_SPEC §6.5，禁止 emoji）。 */
enum class VikiTab(
    val label: String,
    val glyph: VikiTabGlyph,
) {
    HOME("首页", VikiTabIcons.home),
    DECKS("词书", VikiTabIcons.book),

    // 2026-12-09 批 3（P1-4）：导航标签与页标题统一叫「记录」（页标题仍是「学习记录」），不再叫「报告」
    REPORT("记录", VikiTabIcons.chart),
    SETTINGS("设置", VikiTabIcons.gear),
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
    // 错题本 2026-12-08 从学习记录页搬到首页（挂在随手练一练下面）
    weakCount: Int = 0,
    onOpenWeak: () -> Unit = {},
    newBadges: List<VikiBadge> = emptyList(),
    onDismissNewBadges: () -> Unit = {},
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    val plan = vikiGoalPlan(ctx, stats)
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
            // 2026-12-20：两栏一律顶对齐（与学习页/小测页一致）；纵向居中会让统计文案变长时整块上下跳。
            // 屏够高时不滚；屏不够高时从顶部开始、可滚动。
            val sa = rememberScrollState()
            val sb = rememberScrollState()
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = d.screenEdge),
            ) {
                val roomy = maxHeight >= 520.dp
                val arr = Arrangement.spacedBy(d.cardGap)
                val scrollA = if (roomy) Modifier else Modifier.verticalScroll(sa)
                val scrollB = if (roomy) Modifier else Modifier.verticalScroll(sb)
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        Modifier.weight(1.3f).fillMaxHeight().then(scrollA),
                        verticalArrangement = arr,
                    ) {
                        HomeLogo(stats = stats, compact = true)
                        GoalCard(plan = plan, stats = stats, onStartStudy = onStartStudy)
                        Spacer(Modifier.height(10.dp))
                    }
                    Column(
                        Modifier.width(370.dp).fillMaxHeight().then(scrollB),
                        verticalArrangement = arr,
                    ) {
                        WeekCard(stats = stats)
                        EntryTiles(
                            stats = stats,
                            onStartStudy = onStartStudy,
                            onOpenQuiz = onOpenQuiz,
                            weakCount = weakCount,
                            onOpenWeak = onOpenWeak,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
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
                GoalCard(plan = plan, stats = stats, onStartStudy = onStartStudy)
                WeekCard(stats = stats)
                EntryTiles(
                    stats = stats,
                    onStartStudy = onStartStudy,
                    onOpenQuiz = onOpenQuiz,
                    weakCount = weakCount,
                    onOpenWeak = onOpenWeak,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (newBadges.isNotEmpty()) {
        VikiDialogCard(onDismissRequest = onDismissNewBadges) {
            Text(
                "新徽章",
                style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.ExtraBold),
                color = c.primary,
            )
            Spacer(Modifier.height(12.dp))
            // v3.0：去掉 4dp 下沿实色硬阴影，橙色圆章扁平化
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Brush.verticalGradient(listOf(c.primaryLight, c.primary))),
            ) {
                Icon(VikiIcons.badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                if (newBadges.size == 1) newBadges.first().title else "一次点亮 ${newBadges.size} 枚徽章",
                style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                newBadges.joinToString("、") { it.desc },
                style = MaterialTheme.vikiType.t16,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            VikiPrimaryButton("收下", onDismissNewBadges)
        }
    }
}

/** 首页三入口卡的浅底色（ref-01 取样：浅绿 / 浅橙 / 浅紫）。深色主题按 16% 混回卡片底，避免刺眼。 */
// v3.0：四格统一淡语义底托（低饱和），不再用高饱和闪卡色块抢注意力
private val ENTRY_NEW_BG = Color(0xFFEEF5EC)
private val ENTRY_REVIEW_BG = Color(0xFFFFF3E7)
private val ENTRY_QUIZ_BG = Color(0xFFF3F0FA)

private fun entryFill(
    c: VikiColors,
    light: Color,
): Color = if (c.background.luminance() < 0.5f) lerp(c.surface, light, 0.16f) else light

/** 首页入口格：双色图标 + 标题 + 40/800 大数字 + 右下小字（2×2 四格共用一套规格）。 */
@Composable
private fun HomeEntryTile(
    glyph: VikiTabGlyph,
    tone: VikiTone,
    fill: Color? = null,
    title: String,
    count: Int,
    unit: String = "个词",
    hint: String,
    /** 历史逾期数：>0 时在标题行右侧挂珊瑚胶囊「逾期 N」（#49） */
    overdue: Int = 0,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    VikiCard(
        modifier = modifier,
        tone = tone,
        fillOverride = fill ?: entryFill(c, tone.bg()),
        contentPaddingH = 14.dp,
        contentPaddingV = 12.dp,
        onClick = onClick,
    ) {
        Column(Modifier.height(104.dp), verticalArrangement = Arrangement.SpaceBetween) {
            // 标题挪到图标右侧、与图标垂直居中，省掉一整行高度
            Row(verticalAlignment = Alignment.CenterVertically) {
                VikiGlyphIcon(glyph, tone, size = 40.dp)
                Text(
                    title,
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 9.dp),
                )
            }
            Row {
                Text(
                    "$count",
                    style =
                        // 只有「大数字 + 右侧说明」并排时才给 >=1000 降档腾位置；
                        // 没有说明（如「只看新词」）时与「该复习啦」保持同一档 t40
                        (if (count >= 1000 && hint.isNotBlank()) MaterialTheme.vikiType.t30 else MaterialTheme.vikiType.t40)
                            .copy(letterSpacing = (-1.2).sp),
                    color = c.textPrimary,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    unit,
                    style = MaterialTheme.vikiType.t135,
                    color = c.textSecondary,
                    modifier = Modifier.alignByBaseline().padding(start = 2.dp),
                )
                Spacer(Modifier.weight(1f))
                if (overdue > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .alignByBaseline()
                                .clip(RoundedCornerShape(99.dp))
                                .background(c.coralBg)
                                .border(BorderStroke(1.dp, c.coralBorder.copy(alpha = 0.55f)), RoundedCornerShape(99.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            "逾期 $overdue",
                            style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.Bold),
                            color = c.coral,
                            maxLines = 1,
                        )
                    }
                } else if (hint.isNotBlank()) {
                    Text(
                        hint,
                        style = MaterialTheme.vikiType.t12,
                        color = c.textTertiary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 4.dp, bottom = 7.dp),
                    )
                }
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
    // 透明底画布 760×320 中，字标最上沿 y=105、波浪线最下沿 y=250（可见高 145）。
    // 胶囊按「字母最上沿 → 曲线最下沿」顶底对齐，不再按旧奶油卡 0.8 倍高度。
    val logoArtTop = logoH * 105f / 320f
    val logoArtH = logoH * 145f / 320f
    // 2026-12-20：胶囊右侧留白 = 左侧 logo 可见文字距屏幕左边的边距。
    // 图片画布 760 宽，文字（含描边）最左 x=61，所以图片本身左侧空出 61/760 个 logoW；
    // 把这段空出来往右补到胶囊右侧，胶囊右缘就和文字左缘对称。
    val logoTextLeftInset = logoW * 61f / 760f
    Row(
        Modifier.fillMaxWidth().padding(start = d.screenEdge, end = d.screenEdge, top = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // v3.0 扁平 B7：透明底 + 对称波浪线 + 小星闪光，无卡底无边框无硬阴影。
        // 矢量源见 docs/viki/design/logo/viki-logo.svg
        Image(
            painterResource(R.drawable.viki_logo_card),
            contentDescription = "Viki Words",
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(logoW).height(logoH),
        )
        Spacer(Modifier.weight(1f))
        // 页头胶囊：米白卡面 + 卡框棕描边；高度对齐左侧 logo 可见字标顶底。
        val streak = stats?.streakDays ?: 0
        val vikiColors = MaterialTheme.vikiColors
        VikiPill(
            text = if (streak > 99) "达标 99+ 天" else "达标 $streak 天",
            icon = VikiIcons.flame,
            tone = VikiTone.Orange,
            bgOverride = vikiColors.logoCream,
            lineOverride = vikiColors.logoFrame,
            fgOverride = vikiColors.logoFrame,
            heightOverride = logoArtH,
            modifier = Modifier.padding(top = logoArtTop, end = logoTextLeftInset),
        )
    }
}

@Composable
private fun GoalCard(
    plan: VikiGoalPlan?,
    stats: VikiStats?,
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
                Text("今天的词还没准备好，稍后再试", style = MaterialTheme.vikiType.t135, color = c.textSecondary)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // ref-01：环里写的是「7/20 已完成」，不是百分比
                    VikiRing(progress = plan.percent, size = 118.dp, stroke = 10.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row {
                                Text(
                                    "${plan.done}",
                                    style = MaterialTheme.vikiType.t30,
                                    color = c.primary,
                                    modifier = Modifier.alignByBaseline(),
                                )
                                Text(
                                    "/${plan.total}",
                                    style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold),
                                    color = c.textSecondary,
                                    modifier = Modifier.alignByBaseline(),
                                )
                            }
                            Text("已完成", style = MaterialTheme.vikiType.t12, color = c.textQuaternary)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val hasPlanBooks = stats?.hasPlanBooks == true
                        Text(
                            when {
                                plan.empty ->
                                    if (hasPlanBooks) "今天计划里的词都学完了" else "还没有在学的词书"
                                plan.met -> "今日目标已完成"
                                else -> "今日目标"
                            },
                            style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.ExtraBold),
                            color = c.textPrimary,
                        )
                        Text(
                            if (plan.empty) {
                                if (hasPlanBooks) "去小测练几题，或者看看错题本" else "去「词书」选一本开始学"
                            } else {
                                "新词 ${plan.newDone} / ${plan.newTarget} · 复习 ${plan.revDone} / ${plan.revTarget}"
                            },
                            style = MaterialTheme.vikiType.t135,
                            color = c.textSecondary,
                        )
                        // ref-01 的小字行：已学时长（图标 16dp，附录 I 极小档）
                        val minutes = ((stats?.todaySeconds ?: 0L) / 60L).toInt()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(VikiIcons.clock, contentDescription = null, tint = c.primary, modifier = Modifier.size(16.dp))
                            Text(
                                "已学 $minutes 分钟",
                                style = MaterialTheme.vikiType.t12,
                                color = c.textSecondary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            // 首页「首答正确率」：学习会话里每个词当天第一次作答，和记录页 revlog 口径的「当日作答正确率」不是同一个数
                            Text(
                                "· 首答正确率",
                                style = MaterialTheme.vikiType.t12,
                                color = c.textSecondary,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                            val firstAcc = stats?.firstAccuracy
                            Text(
                                if (firstAcc == null) "—" else "${(firstAcc * 100).toInt()}%",
                                style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
                                color = c.greenDark,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            // 连续天数不在这里重复：右上角那颗「达标 N 天」胶囊已经常驻
                        }
                        // 今日发音练习：只统计读完（DONE）的跟读任务；一次都没读完时整行隐藏
                        val pronDone = stats?.todayPronDone ?: 0
                        if (pronDone > 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(VikiIcons.speaker, contentDescription = null, tint = c.green, modifier = Modifier.size(16.dp))
                                Text(
                                    "发音练习 $pronDone 次",
                                    style = MaterialTheme.vikiType.t12,
                                    color = c.textSecondary,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                                Text(
                                    "·",
                                    style = MaterialTheme.vikiType.t12,
                                    color = c.textSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                                Text(
                                    "平均 ${stats?.todayPronAvg ?: 0} 分",
                                    style = MaterialTheme.vikiType.t12.copy(fontWeight = FontWeight.ExtraBold),
                                    color = c.greenDark,
                                )
                            }
                        }
                        when {
                            plan.empty -> {
                                if (hasPlanBooks) {
                                    Text(
                                        "想学新词，去「词书」再选一本",
                                        style = MaterialTheme.vikiType.t12,
                                        color = c.textQuaternary,
                                    )
                                }
                            }
                            plan.met -> {
                                val knownText =
                                    if (plan.newKnown > 0) "今天新词里认得 ${plan.newKnown} 个词" else null
                                val extraText =
                                    if (plan.extraReview > 0) "另有 ${plan.extraReview} 个复习词可继续练" else null
                                when {
                                    knownText != null && extraText != null ->
                                        // 空间够时两行都放：上掌握、下可继续练的额外复习
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                knownText,
                                                style = MaterialTheme.vikiType.t12,
                                                color = c.textQuaternary,
                                            )
                                            Text(
                                                extraText,
                                                style = MaterialTheme.vikiType.t12,
                                                color = c.textQuaternary,
                                            )
                                        }
                                    extraText != null ->
                                        Text(
                                            extraText,
                                            style = MaterialTheme.vikiType.t12,
                                            color = c.textQuaternary,
                                        )
                                    knownText != null ->
                                        Text(
                                            knownText,
                                            style = MaterialTheme.vikiType.t12,
                                            color = c.textQuaternary,
                                        )
                                }
                            }
                            else ->
                                Text(
                                    "今日目标还差 ${plan.remaining} 个词",
                                    style = MaterialTheme.vikiType.t12,
                                    color = c.textQuaternary,
                                )
                        }
                    }
                }
            }
            VikiPrimaryButton(
                // P0-4：目标完成后不再写「开始学习」——明确告诉用户这是额外加量，避免和已完成状态冲突
                text =
                    when {
                        plan?.met == true -> "继续加量 · 再学一组"
                        else -> "开始学习"
                    },
                onClick = { onStartStudy(StudyMode.NORMAL) },
                modifier = Modifier.padding(top = 11.dp),
                // 2026-12-09 用户反馈：76dp 放在目标卡里太压秤，收到 64dp（与选项卡/次按钮同档，见 UI_SPEC §6.2）
                height = 64.dp,
            )
            Text(
                "新词先过一遍词卡，复习直接检查",
                style = MaterialTheme.vikiType.t12,
                color = c.textQuaternary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            )
        }
    }
}

@Composable
private fun WeekCard(stats: VikiStats?) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    Row(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
        VikiCard(contentPaddingV = 12.5.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "最近 7 天",
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                Text(
                    "共 ${stats?.weekMinutes?.sum() ?: 0} 分钟",
                    style = MaterialTheme.vikiType.t12,
                    color = c.textTertiary,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            VikiWeekBars(minutes = stats?.weekMinutes ?: IntArray(7), todayDow = stats?.todayDow ?: 1, barArea = 52.dp)
        }
    }
}

@Composable
private fun EntryTiles(
    stats: VikiStats?,
    onStartStudy: (StudyMode) -> Unit,
    onOpenQuiz: () -> Unit,
    weakCount: Int,
    onOpenWeak: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    val gap = 10.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = d.screenEdge)) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            HomeEntryTile(
                glyph = VikiEntryIcons.newWord,
                tone = VikiTone.Green,
                fill = entryFill(c, ENTRY_NEW_BG),
                title = "先学新词",
                count = stats?.dueNew ?: 0,
                hint = "",
                modifier = Modifier.weight(1f),
                onClick = { onStartStudy(StudyMode.NEW_FIRST) },
            )
            HomeEntryTile(
                glyph = VikiEntryIcons.due,
                tone = VikiTone.Orange,
                fill = entryFill(c, ENTRY_REVIEW_BG),
                // 2026-12-10 黑盒测试：孩子把「今天到期」读成「牛奶过期」，改成直白的「该复习啦」
                title = "该复习啦",
                count = (stats?.dueRev ?: 0) + (stats?.dueLrn ?: 0),
                overdue = stats?.dueOverdue ?: 0,
                hint = "约 ${etaMinutesFor(0, (stats?.dueRev ?: 0) + (stats?.dueLrn ?: 0)).coerceAtLeast(1)} 分钟",
                modifier = Modifier.weight(1f),
                onClick = { onStartStudy(StudyMode.REVIEW_FIRST) },
            )
        }
        Spacer(Modifier.height(gap))
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            HomeEntryTile(
                glyph = VikiEntryIcons.quiz,
                tone = VikiTone.Purple,
                fill = entryFill(c, ENTRY_QUIZ_BG),
                title = "随手练一练",
                count = VikiQuizLevel.quizCount(ctx),
                unit = "题",
                hint = "约 ${etaMinutesForQuiz(VikiQuizLevel.quizCount(ctx)).coerceAtLeast(1)} 分钟",
                modifier = Modifier.weight(1f),
                onClick = onOpenQuiz,
            )
            HomeEntryTile(
                glyph = VikiEntryIcons.wrong,
                tone = VikiTone.Coral,
                title = "错题本",
                count = weakCount,
                // 2026-12-09 批 2（P1-3）：尾部只放灰字说明，不再用「去看看 ›」这类文字链
                // （另外三格都是「约 x 分钟 / 待复习」这种说明口径）
                hint = if (weakCount > 0) "待复习" else "继续保持",
                modifier = Modifier.weight(1f),
                onClick = onOpenWeak,
            )
        }
    }
}
