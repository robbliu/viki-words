// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「我的词本」页面——学习卡收藏的词 + 批量粘贴导入的词，都在这里统一管理。
//
// 这一版只做「收藏 / 导入 / 移除」三件事，练习入口留给后续版本：
// 词本里的词要能练，最终得落在已导入牌组的卡上，那是另一套取词逻辑。
package com.ichi2.anki.viki.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.viki.VikiWordbook
import com.ichi2.anki.viki.WordbookEntry
import com.ichi2.anki.viki.WordbookImportResult

/**
 * 我的词本。
 *
 * @param library 基础词库（批量导入时用来校验；null 表示词库还没读出来，此时导入一律算失败）
 * @param onBack 回上一页
 */
@Composable
fun VikiWordbookScreen(
    library: VikiLibrary?,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current

    var entries by remember { mutableStateOf<List<WordbookEntry>?>(null) }
    var importOpen by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<WordbookImportResult?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick) { entries = VikiWordbook.entries(ctx) }

    // 已导入的册：词本里属于这些册的词才「有卡可练」，其余标成未导入，提醒去词书页导 apkg
    val importedCodes = remember(library) { library?.books?.filter { it.imported }?.map { it.code }?.toSet().orEmpty() }
    val list = entries.orEmpty()

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = dims.screenEdge),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dims.cardGap),
        ) {
            Spacer(Modifier.height(dims.space8))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "我的词本",
                        style = MaterialTheme.vikiType.pageTitle.copy(fontSize = 32.sp),
                        color = colors.primary,
                    )
                    Text(
                        "${list.size} 词 · 学习卡上点 ☆ 收藏，也可以整批粘进来",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                        color = colors.textSecondary,
                    )
                }
                Text(
                    "‹ 返回",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
                    color = colors.primary,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable(onClick = onBack)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            VikiCard {
                Text(
                    "批量导入",
                    style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                    color = colors.textPrimary,
                )
                Text(
                    "一行一个单词，只能是我们基础词库里的词；不在词库里的会原样列出来，不会导进来",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                VikiPrimaryButton(
                    text = "粘贴一批单词",
                    onClick = {
                        input = ""
                        importOpen = true
                    },
                    modifier = Modifier.padding(top = dims.space12),
                )
            }

            when {
                entries == null ->
                    Text("正在读取词本…", style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
                list.isEmpty() ->
                    VikiCard {
                        Text(
                            "词本还是空的",
                            style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                            color = colors.textPrimary,
                        )
                        Text(
                            "学习卡右上角的 ☆ 点一下就把这个词收进来；想一次加一批，就用上面的「粘贴一批单词」。",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                else ->
                    VikiCard {
                        list.forEachIndexed { i, e ->
                            if (i > 0) {
                                Spacer(Modifier.height(dims.space12))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        e.word,
                                        style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary,
                                    )
                                    Text(
                                        listOf(e.pos, e.cn).filter { it.isNotBlank() }.joinToString("  "),
                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                    val bookText = library?.bookTitle(e.bookCode).orEmpty()
                                    val imported = e.bookCode in importedCodes
                                    Text(
                                        if (bookText.isBlank()) "来源未知" else if (imported) bookText else "$bookText · 未导入",
                                        style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
                                        color = if (imported) colors.textTertiary else colors.accentYellow,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Text(
                                    "移出",
                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                                    color = colors.primary,
                                    textAlign = TextAlign.End,
                                    modifier =
                                        Modifier
                                            .clip(RoundedCornerShape(dims.buttonCorner))
                                            .clickable {
                                                VikiWordbook.remove(ctx, e.word)
                                                tick++
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
            }

            Spacer(Modifier.height(dims.space16))
        }
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = { importOpen = false },
            title = { Text("粘贴一批单词") },
            text = {
                Column {
                    Text(
                        "一行一个。只收基础词库里的词，其它的会让你看到是哪几个没导进来。",
                        style = MaterialTheme.vikiType.caption,
                        color = colors.textSecondary,
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp)
                                .padding(top = dims.space12),
                        placeholder = { Text("apple\nbanana\ngrandpa") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        minLines = 6,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        result = VikiWordbook.importLines(ctx, input, library)
                        importOpen = false
                        tick++
                    },
                ) { Text("导入") }
            },
            dismissButton = {
                TextButton(onClick = { importOpen = false }) { Text("取消") }
            },
        )
    }

    result?.let { r ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text("导入完成") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "成功 ${r.added} 个" + if (r.already > 0) "，已经有 ${r.already} 个在词本里" else "",
                        style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                        color = colors.textPrimary,
                    )
                    if (r.failed.isEmpty()) {
                        Text(
                            "没有一个失败，全都在基础词库里。",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                    } else {
                        Text(
                            "失败 ${r.failed.size} 个，这些不在基础词库里，没有导入：",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                        Text(
                            r.failed.joinToString("\n"),
                            style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 18.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { result = null }) { Text("知道了") }
            },
        )
    }
}
