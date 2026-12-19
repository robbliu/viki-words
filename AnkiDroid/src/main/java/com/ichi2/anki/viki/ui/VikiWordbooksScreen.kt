// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「我的词本」两级页面。
//
// 一级 = 词本列表（可以有很多本，每行一本）；二级 = 某一本的词列表，版式和错题本同一套：
// 页头固定、工具条（全选/移出/导入/练习）在列表上方，只有列表自己滚。
//
// 2026-12-01 定：☆ 收藏时永远先弹词本选择（用户要求的 B 方案），所以这里也提供
// [VikiWordbookPickDialog] 给学习卡复用，别在卡片上再写一套。
package com.ichi2.anki.viki.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ichi2.anki.viki.VikiWordbook
import com.ichi2.anki.viki.Wordbook
import com.ichi2.anki.viki.WordbookEntry
import com.ichi2.anki.viki.WordbookImportResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun bookCountLabel(n: Int) = "$n 个词"

// ---- 我的词本：记住上次勾选（2026-12-14 用户要求）-------------------------
// 原来只用一个内存里的 `touched` 标记，退出小测再回到词本页就重置成全选。
// 现在按词本 id 落到 SharedPreferences：有记录就按记录（含「一个都没选」），没有才默认全选。
private const val WB_SEL_PREFS = "viki_wordbook_prefs"

private fun selKey(bookId: String) = "sel_$bookId"

/** 返回 null 表示这本词本从没手动改过选择，调用方应按「默认全选」处理 */
private fun loadSelection(
    ctx: Context,
    bookId: String,
    words: List<String>,
): Set<String>? {
    val p = ctx.getSharedPreferences(WB_SEL_PREFS, Context.MODE_PRIVATE)
    if (!p.contains(selKey(bookId))) return null
    val saved = p.getStringSet(selKey(bookId), emptySet()).orEmpty()
    // 词本内容可能变过：只保留现在还在的词
    return words.filter { it in saved }.toSet()
}

private fun saveSelection(
    ctx: Context,
    bookId: String,
    words: List<String>,
    selected: Set<String>,
) {
    ctx
        .getSharedPreferences(WB_SEL_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putStringSet(selKey(bookId), words.filter { it in selected }.toSet())
        .apply()
}

private fun dayLabel(ts: Long): String {
    if (ts <= 0L) return ""
    val fmt = SimpleDateFormat("M月d日", Locale.CHINA)
    return "更新于 " + fmt.format(Date(ts))
}

/**
 * 一级页：我的词本列表。
 *
 * @param onOpenBook 点某一本：进它的词列表
 */
@Composable
fun VikiWordbooksScreen(
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current

    var books by remember { mutableStateOf<List<Wordbook>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var pendingMenu by remember { mutableStateOf<Wordbook?>(null) }
    var renaming by remember { mutableStateOf<Wordbook?>(null) }
    var pendingDelete by remember { mutableStateOf<Wordbook?>(null) }

    LaunchedEffect(tick) { books = VikiWordbook.books(ctx) }

    val total = books.sumOf { it.words.size }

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
            title = "我的词本",
            onBack = onBack,
            subtitle = "${books.size} 本 · 共 $total 个词 · 收藏和整批导入的词都在这里",
            trailing = {
                WbActionPill(
                    text = "＋ 新建词本",
                    tone = VikiTone.Blue,
                    onClick = {
                        nameInput = ""
                        creating = true
                    },
                )
            },
        )
        Spacer(Modifier.height(dims.cardGap))

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dims.space8),
        ) {
            if (books.isEmpty()) {
                VikiCard {
                    Text(
                        "还没有词本",
                        style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                        color = colors.textPrimary,
                    )
                    Text(
                        "点右上角「＋ 新建词本」建一本（比如「易错形容词」）；以后学习卡上点 ☆ 就能选一本收进去，也能整批粘贴导入。",
                        style = MaterialTheme.vikiType.t16,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            } else {
                books.forEach { b ->
                    BookRow(
                        book = b,
                        onClick = { onOpenBook(b.id) },
                        onLongPress = { pendingMenu = b },
                    )
                }
            }
            if (books.isNotEmpty()) {
                Text(
                    "长按任意词本可改名或删除",
                    style = MaterialTheme.vikiType.t12,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
            Spacer(Modifier.height(dims.space16))
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("新建词本") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    placeholder = { Text("比如：我的词本") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            },
            confirmButton = {
                VikiDialogPrimaryButton(
                    text = "确定",
                    onClick = {
                        VikiWordbook.create(ctx, nameInput)
                        creating = false
                        tick++
                    },
                )
            },
            dismissButton = { VikiDialogSecondaryButton(text = "取消", onClick = { creating = false }) },
        )
    }

    renaming?.let { b ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("改个名字") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                VikiDialogPrimaryButton(
                    text = "改",
                    onClick = {
                        VikiWordbook.rename(ctx, b.id, nameInput)
                        renaming = null
                        tick++
                    },
                )
            },
            dismissButton = { VikiDialogSecondaryButton(text = "取消", onClick = { renaming = null }) },
        )
    }

    pendingMenu?.let { b ->
        AlertDialog(
            onDismissRequest = { pendingMenu = null },
            title = { Text(b.name) },
            text = { Text("${b.words.size} 个词 · 长按可以改名或删掉整本。删掉只影响词本，不影响学习进度。") },
            confirmButton = {
                VikiDialogPrimaryButton(
                    text = "改名",
                    onClick = {
                        nameInput = b.name
                        renaming = b
                        pendingMenu = null
                    },
                )
            },
            dismissButton = {
                VikiDialogSecondaryButton(
                    text = "删除",
                    danger = true,
                    onClick = {
                        pendingDelete = b
                        pendingMenu = null
                    },
                )
            },
        )
    }

    pendingDelete?.let { b ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${b.name}」？") },
            text = { Text("这 ${b.words.size} 个词会从词本里消失；其它词本和学习进度不受影响。") },
            confirmButton = { VikiDialogPrimaryButton(text = "取消", onClick = { pendingDelete = null }) },
            dismissButton = {
                VikiDialogSecondaryButton(
                    text = "删除",
                    danger = true,
                    onClick = {
                        VikiWordbook.delete(ctx, b.id)
                        pendingDelete = null
                        tick++
                    },
                )
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(
    book: Wordbook,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val shape = RoundedCornerShape(dims.cardCorner)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .shadow(5.dp, shape, clip = false, ambientColor = colors.shadowSoft, spotColor = colors.shadowSoft),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .border(BorderStroke(dims.border, colors.outline), shape)
                    .combinedClickable(onClick = onClick, onLongClick = onLongPress)
                    .padding(horizontal = dims.cardPaddingH, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VikiGlyphIcon(VikiEntryIcons.library, VikiTone.Blue, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.name,
                    style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOf(bookCountLabel(book.words.size), dayLabel(book.updatedAt)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.neutralSoft),
            ) {
                Icon(
                    VikiIcons.chevron,
                    contentDescription = "打开",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * 二级页：某一本词本里的词。
 *
 * @param onStartStudy 点「练这 N 个」：带上选中的词进学习会话（和首页同一套，只是限定范围）
 * @param onStartPractice 「选择题型再练」：去小测选型页
 */
@Composable
fun VikiWordbookDetailScreen(
    bookId: String,
    library: VikiLibrary?,
    onBack: () -> Unit,
    onStartStudy: (List<String>) -> Unit,
    onStartPractice: (List<String>) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val ctx = LocalContext.current

    var book by remember { mutableStateOf<Wordbook?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var selected by remember(bookId) { mutableStateOf<Set<String>>(emptySet()) }
    var importOpen by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<WordbookImportResult?>(null) }

    LaunchedEffect(tick, bookId) {
        val b = VikiWordbook.book(ctx, bookId)
        book = b
        val words = b?.words?.map { it.word }.orEmpty()
        // 默认全选（词本一般不大）；用户手动改过之后记住上次的选择（2026-12-14 用户要求：
        // 以前用 touched 只在内存里记，退出小测再回来就重置成全选）
        selected = loadSelection(ctx, bookId, words) ?: words.toSet()
        saveSelection(ctx, bookId, words, selected)
    }

    val list = book?.words.orEmpty()
    val picked = list.filter { it.word in selected }.map { it.word }

    fun commit(newSel: Set<String>) {
        selected = newSel
        saveSelection(ctx, bookId, list.map { it.word }, newSel)
    }

    val allSelected = list.isNotEmpty() && picked.size == list.size
    val importedCodes =
        remember(library) {
            library
                ?.books
                ?.filter { it.imported }
                ?.map { it.code }
                ?.toSet()
                .orEmpty()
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
            title = book?.name ?: "词本",
            onBack = onBack,
            subtitle = "共 ${list.size} 个词 · 已选 ${picked.size} 个 · 和错题本分开管",
        )
        Spacer(Modifier.height(dims.cardGap))

        // P0-5：工具条收敛为 3 枚轻量胶囊；已选数量移到副标题，不再放一枚像按钮的「已选」状态胶囊
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            WbActionPill(
                text = if (allSelected) "全不选" else "全选",
                onClick = { commit(if (allSelected) emptySet() else list.map { it.word }.toSet()) },
            )
            WbActionPill(
                text = "粘贴导入",
                onClick = {
                    input = ""
                    importOpen = true
                },
            )
            WbActionPill(
                text = "移出选中",
                enabled = picked.isNotEmpty(),
                onClick = {
                    picked.forEach { w -> VikiWordbook.removeWord(ctx, bookId, w) }
                    commit(emptySet())
                    tick++
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        // 粘贴说明不再常驻页面（移到「粘贴导入」弹层内），页面只留工具条与列表

        if (list.isEmpty()) {
            VikiCard {
                Text(
                    "这本还是空的",
                    style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.Normal),
                    color = colors.textPrimary,
                )
                Text(
                    "学习卡右上角点 ☆ 选这一本收词；或者点上面的「粘贴导入」，一行一个单词。",
                    style = MaterialTheme.vikiType.t16,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(dims.space16))
        } else {
            // v15：一张大白卡 + 词条细分隔线，底部常驻两个按钮
            val listShape = RoundedCornerShape(dims.cardCorner)
            // v3.0：去掉厚纸片硬层，改柔和环境阴影 + 1dp 淡描边
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(5.dp, listShape, clip = false, ambientColor = colors.shadowSoft, spotColor = colors.shadowSoft)
                    .clip(listShape)
                    .background(colors.surface)
                    .border(BorderStroke(1.dp, colors.outline), listShape),
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 14.dp)) {
                    itemsIndexed(list, key = { _, it -> it.word }) { index, e ->
                        WordRow(
                            entry = e,
                            bookTitle = library?.bookTitle(e.bookCode).orEmpty(),
                            imported = e.bookCode in importedCodes || library == null,
                            selected = e.word in selected,
                            ipa = library?.entryOf(e.word)?.ipa.orEmpty(),
                            onToggle = {
                                commit(if (e.word in selected) selected - e.word else selected + e.word)
                            },
                            onRemove = {
                                VikiWordbook.removeWord(ctx, bookId, e.word)
                                commit(selected - e.word)
                                tick++
                            },
                        )
                        if (index != list.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                        }
                    }
                    // 2026-12-09 批 3（P1-10）：列表底部留白，最后一行不再贴着动作条
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }

            // §6.2.1：与「错题本」同一组练习入口，共用 VikiPracticeActionBar（主次同高 76dp 并排）
            VikiPracticeActionBar(
                primaryText = "练这 ${picked.size} 个词",
                onPrimary = { onStartStudy(picked) },
                secondaryText = "选择题型再练",
                onSecondary = { onStartPractice(picked) },
                enabled = picked.isNotEmpty(),
            )
        }
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = { importOpen = false },
            title = { Text("粘贴一批单词到「${book?.name ?: "词本"}」") },
            text = {
                Column {
                    Text(
                        "一行一个，支持「单词 空格 中文」；导入后自动查音标与释义。只收基础词库里的词，其它的会让你看到是哪几个没导进来。",
                        style = MaterialTheme.vikiType.t135,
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
                VikiDialogPrimaryButton(
                    text = "导入",
                    onClick = {
                        result = VikiWordbook.importLines(ctx, bookId, input, library)
                        importOpen = false
                        tick++
                    },
                )
            },
            dismissButton = { VikiDialogSecondaryButton(text = "取消", onClick = { importOpen = false }) },
        )
    }

    result?.let { r ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text("导入完成") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "成功 ${r.added} 个词" + if (r.already > 0) "，已经有 ${r.already} 个词在这本里" else "",
                        style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Normal),
                        color = colors.textPrimary,
                    )
                    if (r.failed.isEmpty()) {
                        Text(
                            "没有一个失败，全都在基础词库里。",
                            style = MaterialTheme.vikiType.t16,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                    } else {
                        Text(
                            "失败 ${r.failed.size} 个，这些词不在基础词库里，没有导入：",
                            style = MaterialTheme.vikiType.t16,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                        Text(
                            r.failed.joinToString("\n"),
                            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                            color = colors.textPrimary,
                            modifier = Modifier.padding(top = dims.space8),
                        )
                    }
                }
            },
            confirmButton = { VikiDialogPrimaryButton(text = "知道了", onClick = { result = null }) },
        )
    }
}

@Composable
private fun WordRow(
    entry: WordbookEntry,
    bookTitle: String,
    imported: Boolean,
    selected: Boolean,
    ipa: String = "",
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val chipShape = RoundedCornerShape(8.dp)
    // 选中态与「错题本」完全同一套（2026-12-14 用户反馈：这一页点了行选了词，但看不出选没选）：
    // 左侧 6dp 橙条 + 整行浅橙底，右侧不放勾（勾会被读成「已掌握」）。
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) colors.highlight else Color.Transparent)
                .clickable(onClick = onToggle),
    ) {
        if (selected) {
            // 同 WeakRow 的坑：外层是 wrap-content，橙条必须先进一层 matchParentSize 的 Box 才有高度
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .width(4.dp)
                        .fillMaxHeight(0.64f)
                        .clip(RoundedCornerShape(99.dp))
                        .background(colors.primary),
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                // 第一行：单词 + 音标（v15）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.word,
                        style = MaterialTheme.vikiType.t20,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    )
                    if (ipa.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            ipa,
                            style = MaterialTheme.vikiType.t135,
                            color = colors.textTertiary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(entry.pos, entry.cn).filter { it.isNotBlank() }.joinToString(" "),
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textSecondary,
                )
                if (bookTitle.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier =
                            Modifier
                                .clip(chipShape)
                                // v3.0：来源词书 chip 改暖中性底，不再用蓝色脱离暖橙体系
                                .background(colors.neutralSoft)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            if (imported) bookTitle else "$bookTitle · 未导入",
                            style = MaterialTheme.vikiType.t12,
                            color = if (imported) colors.textSecondary else colors.yellowDark,
                            maxLines = 1,
                        )
                    }
                }
            }
            // 右侧：圆 ✕ 移除（触控 56dp，视觉圆 34dp）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(56.dp).clickable(onClick = onRemove),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.outlineStrong.copy(alpha = 0.5f)), CircleShape),
                ) {
                    Icon(VikiIcons.close, contentDescription = "移出", tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** v15 词本页顶部的胶囊按钮 */
@Composable
private fun WbActionPill(
    text: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
    enabled: Boolean = true,
    tone: VikiTone = VikiTone.Neutral,
) {
    val colors = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    // 触控区按规范 56dp，视觉胶囊仍 38dp（版式自检 L1）
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(56.dp).clickable(enabled = enabled, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .height(38.dp)
                    .clip(shape)
                    .background(
                        when {
                            highlight -> colors.highlight
                            tone != VikiTone.Neutral -> tone.bg()
                            else -> colors.surface
                        },
                    ).border(
                        BorderStroke(
                            1.dp,
                            when {
                                highlight -> colors.outlineStrong
                                tone != VikiTone.Neutral -> tone.line()
                                else -> colors.outline
                            },
                        ),
                        shape,
                    ).padding(horizontal = 14.dp),
        ) {
            Text(
                text,
                style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                color =
                    when {
                        !enabled -> colors.textQuaternary
                        highlight -> Color(0xFF3F6FA8)
                        tone != VikiTone.Neutral -> tone.fgDark()
                        else -> colors.textPrimary
                    },
                maxLines = 1,
            )
        }
    }
}

/**
 * 收藏时选词本的弹窗（B 方案：每次点 ☆ 都先选一本）。
 *
 * @param selectedBookId 现在这个词在哪几本里：在里面就显示「已收」，点它表示取消
 */
@Composable
fun VikiWordbookPickDialog(
    word: String,
    books: List<Wordbook>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("收进哪一本？") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "「$word」",
                    style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Normal),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(dims.space8))
                if (books.isEmpty()) {
                    Text(
                        "还没有词本。先去「词书 → 我的词本」建一本。",
                        style = MaterialTheme.vikiType.t16,
                        color = colors.textSecondary,
                    )
                } else {
                    books.forEach { b ->
                        val inBook = b.words.any { it.word.equals(word, ignoreCase = true) }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(dims.innerCorner))
                                    .clickable { onPick(b.id) }
                                    // 2026-12-09 批 2：行高原来靠 padding 撑到 51dp，明确给 56dp 下限
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = dims.space8, vertical = dims.space12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                b.name,
                                style = MaterialTheme.vikiType.t20.copy(fontWeight = FontWeight.Normal),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).alignByBaseline(),
                            )
                            Text(
                                if (inBook) "已收 · 点一下取消" else "${b.words.size} 词",
                                style = MaterialTheme.vikiType.t135,
                                color = if (inBook) colors.primary else colors.textTertiary,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { VikiDialogSecondaryButton(text = "取消", onClick = onDismiss) },
    )
}

/**
 * 「选一本词本」浮层（设计稿 v15-sheet-book）：贴底 sheet，不是居中弹窗。
 *
 * 结构：标题 + 右上圆形 ×、搜索框、词本列表（图标块 / 名字 / 词数 · 当前在用 / 当前项打勾）、
 * 底部两个等宽药丸按钮「管理我的词本」「关闭」。词本多了靠搜索而不是靠翻。
 */
@Composable
fun VikiWordbookPickerSheet(
    books: List<Wordbook>,
    selectedId: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreateNew: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.vikiColors
    var query by remember { mutableStateOf("") }
    val shown =
        remember(books, query) {
            if (query.isBlank()) books else books.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
    VikiBottomSheet(onDismissRequest = onDismiss, showHandle = false, showOutline = false) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "选一本词本",
                style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .border(BorderStroke(1.dp, colors.outline), CircleShape)
                        .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VikiIcons.close, contentDescription = "关闭", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜词本名") },
            leadingIcon = {
                Icon(VikiIcons.search, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
            },
            shape = RoundedCornerShape(20.dp),
            singleLine = true,
            // 设计稿 v15-sheet-book：搜索框描边是暖橙 #F9E0C8，不是 M3 默认那条灰线
            colors =
                OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = colors.exampleBorder,
                    focusedBorderColor = colors.outlineStrong,
                    unfocusedContainerColor = colors.surface,
                    focusedContainerColor = colors.surface,
                    cursorColor = colors.primary,
                ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Spacer(Modifier.height(6.dp))
        when {
            books.isEmpty() -> {
                Text(
                    "还没有词本。先去「词书 → 我的词本」建一本。",
                    style = MaterialTheme.vikiType.t16,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            shown.isEmpty() -> {
                Text(
                    "没找到「${query.trim()}」这个词本",
                    style = MaterialTheme.vikiType.t16,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            else -> {
                Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    shown.forEachIndexed { index, b ->
                        val isCurrent = b.id == selectedId
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(b.id) }
                                    .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (isCurrent) colors.primarySoft else colors.neutralSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    VikiIcons.book,
                                    contentDescription = null,
                                    tint = if (isCurrent) colors.primary else colors.textSecondary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    b.name,
                                    style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (isCurrent) "${bookCountLabel(b.words.size)} · 当前在用" else bookCountLabel(b.words.size),
                                    style = MaterialTheme.vikiType.t135,
                                    color = if (isCurrent) colors.primary else colors.textTertiary,
                                )
                            }
                            if (isCurrent) {
                                Spacer(Modifier.width(8.dp))
                                Icon(VikiIcons.check, contentDescription = "当前在用", tint = colors.primary, modifier = Modifier.size(22.dp))
                            }
                        }
                        if (index != shown.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (onCreateNew != null) {
                SheetPillButton("管理我的词本", colors.textPrimary, modifier = Modifier.weight(1f), onClick = onCreateNew)
            }
            SheetPillButton("关闭", colors.primary, modifier = Modifier.weight(1f), onClick = onDismiss)
        }
    }
}

/** sheet 底部那颗药丸按钮：等宽、56 高、1dp 淡描边，扁平无硬阴影（v3.0） */
@Composable
private fun SheetPillButton(
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(shape)
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.outlineStrong), shape)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.vikiType.t18, color = textColor)
    }
}
