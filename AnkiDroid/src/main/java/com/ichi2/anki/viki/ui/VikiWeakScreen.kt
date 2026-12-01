// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：错题本页面（§3.4）——列表 + 出本进度 + 顶部工具条（全选/练这 N 个/选择题型再练）。
//
// 2026-12-01 改版：选词与练习按钮全部搬到列表**上方**。原来按钮在列表尾部，错题攒到几十条以后
// 要找「练这 N 个」得滚半天；现在页头 + 工具条固定，只有中间列表自己滚。
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
    val allSelected = list.isNotEmpty() && picked.size == list.size
    val defaultN = if (batchPref <= 0) list.size else batchPref.coerceAtMost(list.size)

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
            subtitle = "${list.size} 个词 · 拼写、听写或乱序拼词答对 $gradLimit 次（每天算一次）就算学会",
        )
        Spacer(Modifier.height(dims.cardGap))

        // 工具条：选词与练习都在列表上方，列表再长也不用往下翻
        if (list.isNotEmpty()) {
            VikiCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "已选 ${picked.size} 个",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (allSelected) "全不选" else "全选",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                        color = colors.primary,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(dims.buttonCorner))
                                // 文字链也要撑到 56dp，孩子手指点得准
                                .heightIn(min = 56.dp)
                                .clickable {
                                    touched = true
                                    selected = if (allSelected) emptySet() else list.map { it.word }.toSet()
                                }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    if (defaultN < list.size) {
                        Text(
                            "选前 $defaultN 个",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                            color = colors.primary,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(dims.buttonCorner))
                                    .heightIn(min = 56.dp)
                                    .clickable {
                                        touched = true
                                        selected = list.take(defaultN).map { it.word }.toSet()
                                    }.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(dims.space8))
                Row(horizontalArrangement = Arrangement.spacedBy(dims.space12)) {
                    VikiPrimaryButton(
                        text = "练这 ${picked.size} 个",
                        enabled = picked.isNotEmpty(),
                        onClick = { onStartStudy(picked) },
                        modifier = Modifier.weight(1.2f),
                    )
                    VikiSecondaryButton(
                        text = "选择题型再练",
                        enabled = picked.isNotEmpty(),
                        onClick = { onStartPractice(picked) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "「练这 ${picked.size} 个」和首页一样：新词先看卡，学过的直接检查；「选择题型再练」去小测，拼写拼对才算学会。",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = dims.space8),
                )
            }
            Spacer(Modifier.height(dims.cardGap))
        }

        when {
            entries == null ->
                Text("正在读取错题本…", style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
            list.isEmpty() ->
                VikiCard {
                    Text(
                        "错题本是空的",
                        style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                        color = colors.textPrimary,
                    )
                    Text(
                        "小测里答错的词会自动到这里。拼写类题拼对 $gradLimit 次（每天算一次）就自动移出错题本。",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            else ->
                // 列表自己滚：工具条与页头钉在上面，长列表也不会把按钮推走
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(dims.space4),
                ) {
                    list.forEach { entry ->
                        WeakRow(
                            entry = entry,
                            gradLimit = gradLimit,
                            checked = entry.word in selected,
                            onToggle = {
                                touched = true
                                selected =
                                    if (entry.word in selected) {
                                        selected - entry.word
                                    } else {
                                        selected + entry.word
                                    }
                            },
                            onLongPress = { pendingRemove = entry },
                        )
                    }
                    Spacer(Modifier.height(dims.space16))
                }
        }
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("从错题本移除？") },
            text = { Text("「${target.word}」会被摘掉错题标，进度和「记住 ✓」一起清空。适合家长手动放行已掌握的词。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val w = target.word
                        pendingRemove = null
                        scope.launch {
                            VikiWeak.remove(ctx, w)
                            reload()
                        }
                    },
                ) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeakRow(
    entry: WeakEntry,
    gradLimit: Int,
    checked: Boolean,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(dims.innerCorner))
                .background(colors.surface)
                .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
                .padding(horizontal = dims.space8, vertical = dims.space12),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(dims.space4))
        Column(modifier = Modifier.weight(1f)) {
            // 长词（整句 note / 短语）整条铺开折行，不省略；词性跟在词后面一行内对齐
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    entry.word,
                    style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.pos.isNotBlank()) {
                    Spacer(Modifier.width(dims.space8))
                    Text(entry.pos, style = MaterialTheme.vikiType.caption, color = colors.textTertiary, maxLines = 1)
                }
                if (entry.recognized) {
                    Spacer(Modifier.width(dims.space8))
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(dims.tagCorner))
                                .background(colors.accentGreen.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text("记住 ✓", style = MaterialTheme.vikiType.caption.copy(fontSize = 12.sp), color = colors.accentGreen)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            // 第二行：中文释义铺满宽度折行；右侧只留进度格子和「1/2」，不再挤占词的位置
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.cn,
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(dims.space8))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(gradLimit) { i ->
                        Box(
                            modifier =
                                Modifier
                                    .width(16.dp)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (i < entry.progress) colors.primary else colors.primarySoft),
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    "${entry.progress}/${gradLimit}",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
        }
    }
}
