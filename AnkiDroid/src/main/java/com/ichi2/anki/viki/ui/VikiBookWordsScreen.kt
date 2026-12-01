// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书详情页（某一册的词表 + 按课次筛选 + 本册内搜索）。
// 入口在词书页每一行的「查词」：主区域点击仍然是加入/移出学习计划，查词单独走这个角标，不抢主操作。
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 课次显示。蝶变小学的离线包按目录从 0 编号（0..31 = 第 1..32 单元），
 * 所以按书内基准 +1 换算；北京版等按 1 编号的书，0 才表示"没标单元"。
 */
private fun unitLabel(
    unit: Int,
    base: Int,
): String = if (unit == 0 && base == 1) "未分单元" else "第 ${unit - base + 1} 单元"

/**
 * 词书详情：一册的所有词（可只看某个单元）+ 本册内搜索。
 *
 * @param onStartStudy 带上本册（或当前单元 / 搜索命中的）词进学习会话
 */
@Composable
fun VikiBookWordsScreen(
    book: VikiBook,
    library: VikiLibrary?,
    onBack: () -> Unit,
    onStartStudy: (List<String>) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    var query by remember(book.code) { mutableStateOf("") }
    var unit by remember(book.code) { mutableStateOf<Int?>(null) }

    val all = remember(book.code, library) { library?.wordsOfBook(book.code).orEmpty() }
    val unitCounts = remember(book.code, library) { library?.unitCountsOfBook(book.code).orEmpty() }
    val unitBase = remember(book.code, library) { library?.unitBaseOfBook(book.code) ?: 1 }

    val hits =
        remember(query, unit, book.code, library) {
            when {
                query.isNotBlank() -> library?.searchInBook(query, book.code).orEmpty()
                else -> library?.wordsOfBook(book.code, unit).orEmpty()
            }
        }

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
            title = book.title,
            onBack = onBack,
            subtitle = "${all.size} 个词 · 已学 ${book.learned} / ${book.total}",
        )
        Spacer(Modifier.height(dims.space12))

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                // 一旦开始搜，课次筛选让位：搜索始终覆盖整本
                if (it.isNotEmpty()) unit = null
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            placeholder = { Text("只在这本里搜单词或释义", color = colors.textTertiary) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        // 只有真正分了课的书才显示课次筛选（北京版教材按学期、北师大按册，都不分课）
        if (unitCounts.size > 1 && query.isBlank()) {
            Spacer(Modifier.height(dims.space8))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    UnitChip(
                        label = "全部 ${all.size}",
                        selected = unit == null,
                        onClick = { unit = null },
                    )
                }
                items(unitCounts) { (u, n) ->
                    UnitChip(
                        label = "${unitLabel(u, unitBase)} · $n",
                        selected = unit == u,
                        onClick = { unit = u },
                    )
                }
            }
        }

        Spacer(Modifier.height(dims.space8))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    query.isNotBlank() -> "找到 ${hits.size} 个词"
                    unit != null -> "${unitLabel(unit!!, unitBase)} ${hits.size} 个词"
                    else -> "全书 ${all.size} 个词"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                color = colors.textTertiary,
            )
            Text(
                if (query.isBlank() && unit == null) "练这本 ${all.size} 个" else "练这 ${hits.size} 个",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                color = colors.primary,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(dims.buttonCorner))
                        .clickable(enabled = hits.isNotEmpty()) { onStartStudy(hits.map { it.word }) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(dims.space8))

        if (hits.isEmpty()) {
            Text(
                when {
                    query.isNotBlank() -> "这本里没有「$query」"
                    all.isEmpty() -> "这一册还没有词"
                    else -> "这个单元还没有词"
                },
                style = MaterialTheme.vikiType.caption,
                color = colors.textSecondary,
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
        ) {
            items(hits, key = { "${it.bookCode}-${it.word}" }) { word ->
                VikiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    word.word,
                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 20.sp),
                                    color = colors.textPrimary,
                                )
                                if (word.pos.isNotEmpty()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(word.pos, style = MaterialTheme.vikiType.ratingHint, color = colors.accentBlue)
                                }
                            }
                            Text(word.cn, style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(dims.space24)) }
        }
    }
}

/** 课次筛选小胶囊：高 40dp，独立点击区，选中填主色 */
@Composable
private fun UnitChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (selected) colors.primary else colors.surface)
                .border(1.dp, colors.outline, RoundedCornerShape(20.dp))
                .clickable { onClick() }
                .padding(horizontal = 14.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
            color = if (selected) Color.White else colors.textPrimary,
        )
    }
}
