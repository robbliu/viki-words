// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：错题本页面（§3.4）。
//
// 2026-12-04 按 v15-wrongbook 设计稿重构：
//   页头副标题一行；珊瑚统计卡（待复习 / 已毕业 / 本周新进）；
//   大白卡词条（词 + 音标 / 释义 / 右侧「还差 N 次」珊瑚胶囊）；
//   底部常驻「练这 N 个」+「选择题型再练」。
// 选中不再用 Checkbox：点整行切换选中，和「我的词本」页保持一致。
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.viki.VikiWeak
import com.ichi2.anki.viki.WeakEntry
import kotlinx.coroutines.launch

/**
 * 错题本。
 *
 * @param onBack 回上一页
 * @param onStartStudy 点「练这 N 个」：带上选中的词进学习会话（和首页「开始学习」同一套逻辑，只是限定范围）
 * @param onStartPractice 「选择题型再练」：这批词进小测选型页，题型由用户挑（拼写拼对才毕业）
 */
@Composable
fun VikiWeakScreen(
    onBack: () -> Unit,
    onStartStudy: (List<String>) -> Unit,
    onStartPractice: (List<String>) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<WeakEntry>?>(null) }
    var stats by remember { mutableStateOf(VikiWeak.WeakStats(0, 0, 0)) }
    var pendingRemove by remember { mutableStateOf<WeakEntry?>(null) }
    // 勾选项：默认按列表顺序选前 10 个（VikiWeak.BATCH_LIMIT），用户手动改过之后就不再自动重置
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var touched by remember { mutableStateOf(false) }
    // 毕业次数与默认勾选数都跟设置走（defaultBatch 为 0 表示全部）
    val gradLimit = VikiWeak.sessionLimit(ctx)
    val batchPref = VikiWeak.defaultBatch(ctx)

    suspend fun reload() {
        val next = VikiWeak.entries(ctx)
        entries = next
        stats = VikiWeak.stats(ctx)
        val words = next.map { it.word }
        selected =
            if (!touched) {
                if (batchPref <= 0) words.toSet() else words.take(batchPref).toSet()
            } else {
                selected.filter { it in words }.toSet()
            }
    }

    LaunchedEffect(Unit) { reload() }

    val list = entries.orEmpty()
    val picked = list.filter { it.word in selected }.map { it.word }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = dims.screenEdge),
    ) {
        Spacer(Modifier.height(dims.space8))
        VikiPageHeader(
            title = "错题本",
            onBack = onBack,
            subtitle = "做错的词会自动进来，连着答对 $gradLimit 次就毕业",
        )
        Spacer(Modifier.height(dims.cardGap))

        when {
            entries == null ->
                Text("正在读取错题本…", style = MaterialTheme.vikiType.t135, color = colors.textSecondary)
            list.isEmpty() ->
                VikiCard {
                    Text(
                        "错题本是空的",
                        style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                        color = colors.textPrimary,
                    )
                    Text(
                        "小测里答错的词会自动到这里。拼写类题拼对 $gradLimit 次（每天算一次）就自动移出错题本。",
                        style = MaterialTheme.vikiType.t16,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            else -> {
                WeakStatCard(
                    due = stats.due,
                    graduated = stats.graduated,
                    newThisWeek = stats.newThisWeek,
                )
                Spacer(Modifier.height(dims.cardGap))

                val listShape = RoundedCornerShape(dims.cardCorner)
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .offset(y = 5.dp)
                                .clip(listShape)
                                .background(colors.shadowHard),
                    )
                    Column(
                        Modifier
                            .fillMaxSize()
                            .shadow(10.dp, listShape, clip = false, ambientColor = colors.shadowSoft, spotColor = colors.shadowSoft)
                            .clip(listShape)
                            .background(colors.surface)
                            .border(androidx.compose.foundation.BorderStroke(dims.border, colors.outline), listShape),
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 8.dp),
                        ) {
                            itemsIndexed(list, key = { _, it -> it.word }) { index, e ->
                                WeakRow(
                                    entry = e,
                                    gradLimit = gradLimit,
                                    selected = e.word in selected,
                                    onToggle = {
                                        touched = true
                                        selected =
                                            if (e.word in selected) {
                                                selected - e.word
                                            } else {
                                                selected + e.word
                                            }
                                    },
                                    onLongPress = { pendingRemove = e },
                                )
                                if (index != list.lastIndex) {
                                    Box(Modifier.fillMaxWidth().height(1.2.dp).background(colors.outline.copy(alpha = 0.75f)))
                                }
                            }
                            // 2026-12-09 批 3（P1-10）：列表底部留白，最后一行不再贴着动作条
                            item { Spacer(Modifier.height(24.dp)) }
                        }
                    }
                }

                // §6.2.1：与「我的词本」同一组练习入口，共用 VikiPracticeActionBar（主次同高并排），
                // 不再用「满宽主按钮 + 右下 t12 文字链」这一套自拼布局
                VikiPracticeActionBar(
                    primaryText = "练这 ${picked.size} 个词",
                    onPrimary = { onStartStudy(picked) },
                    secondaryText = "选择题型再练",
                    onSecondary = { onStartPractice(picked) },
                    enabled = picked.isNotEmpty(),
                )
            }
        }
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("从错题本移除？") },
            text = { Text("「${target.word}」会被摘掉错题标，进度和「记住 ✓」一起清空。适合家长手动放行已掌握的词。") },
            confirmButton = { VikiDialogPrimaryButton(text = "取消", onClick = { pendingRemove = null }) },
            dismissButton = {
                VikiDialogSecondaryButton(
                    text = "移除",
                    danger = true,
                    onClick = {
                        val w = target.word
                        pendingRemove = null
                        scope.launch {
                            VikiWeak.remove(ctx, w)
                            reload()
                        }
                    },
                )
            },
        )
    }
}

/** 页头统计卡：待复习 / 已毕业 / 本周新进（珊瑚色，三格带竖分隔线） */
@Composable
private fun WeakStatCard(
    due: Int,
    graduated: Int,
    newThisWeek: Int,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(dims.cardCorner)
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .offset(y = 5.dp)
                    .clip(shape)
                    .background(colors.coralBorder.copy(alpha = 0.45f)),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.coralBg)
                    // v15-wrongbook：统计卡是纯粉底，没有外描边（底边靠下面那层硬阴影压住）
                    .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeakStatCell(due.toString(), "待复习", Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(56.dp).background(colors.coralBorder.copy(alpha = 0.45f)))
            WeakStatCell(graduated.toString(), "已毕业", Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(56.dp).background(colors.coralBorder.copy(alpha = 0.45f)))
            WeakStatCell(newThisWeek.toString(), "本周新进", Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeakStatCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.vikiColors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.coralDark,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.vikiType.t16,
            color = colors.coral,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeakRow(
    entry: WeakEntry,
    gradLimit: Int,
    selected: Boolean,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val pillShape = RoundedCornerShape(99.dp)
    // 选中态（2026-12-10 用户拍板方案 A）：整行浅橙底 + 左侧 6dp 橙条 + 右端 28dp 实心勾；
    // 未选 = 无底色 + 空心描边圈。之前只切 selected 不画任何东西，点了看不出选没选上。
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) colors.highlight else Color.Transparent)
                .combinedClickable(onClick = onToggle, onLongClick = onLongPress),
    ) {
        if (selected) {
            // 左橙条必须先进一层 matchParentSize 的空 Box：外层 Box 是 wrap-content，
            // 直接把 fillMaxHeight(0.72f) 挂在它上面会拿到无界高度、量出 0 高（真机第一版就是看不见）。
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .width(6.dp)
                        .fillMaxHeight(0.72f)
                        .clip(pillShape)
                        .background(colors.primary),
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val colMaxWidth = constraints.maxWidth
            Column {
                // 第一行：单词 + 音标。单词按自然宽度量（`maxLines=1`），音标吃剩余宽度。
                // 但「experience」+「/ɪkˈspɪriəns/」这类长词组整行放不下——两边都 weight 会把单词
                // 挤成「experien/ce」两行，单词自然宽 + 音标吃剩下又会把音标截成「/ɪkˈspriə…」。
                // 这里先用 TextMeasurer 量一下：放得下就同行，放不下就把音标挪到释义行开头。
                val textMeasurer = rememberTextMeasurer()
                val wordStyle = MaterialTheme.vikiType.t20
                val ipaStyle = MaterialTheme.vikiType.t135
                val gapPx = with(LocalDensity.current) { 8.dp.roundToPx() }
                val ipaInline =
                    entry.ipa.isBlank() ||
                        run {
                            val need =
                                textMeasurer.measure(entry.word, wordStyle, maxLines = 1).size.width +
                                    gapPx +
                                    textMeasurer.measure(entry.ipa, ipaStyle, maxLines = 1).size.width
                            need <= colMaxWidth
                        }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.word,
                        style = wordStyle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.ipa.isNotBlank() && ipaInline) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            entry.ipa,
                            style = ipaStyle,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (entry.ipa.isNotBlank() && !ipaInline) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.ipa,
                        style = ipaStyle,
                        color = colors.textTertiary,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(entry.pos, entry.cn).filter { it.isNotBlank() }.joinToString(" "),
                    style = ipaStyle,
                    color = colors.textSecondary,
                )
            }
            }
            Spacer(Modifier.width(dims.space8))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .clip(pillShape)
                        .background(colors.coralBg)
                        .border(androidx.compose.foundation.BorderStroke(1.2.dp, colors.coralBorder), pillShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    "还差 ${(gradLimit - entry.progress).coerceAtLeast(1)} 次",
                    style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                    color = colors.coral,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .then(
                            if (selected) {
                                Modifier.background(colors.primary)
                            } else {
                                Modifier.border(androidx.compose.foundation.BorderStroke(1.6.dp, colors.outline), CircleShape)
                            },
                        ),
            ) {
                if (selected) {
                    Icon(
                        VikiIcons.check,
                        contentDescription = "已选",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}
