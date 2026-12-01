// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「我的词本」两级页面。
//
// 一级 = 词本列表（可以有很多本，每行一本）；二级 = 某一本的词列表，版式和错题本同一套：
// 页头固定、工具条（全选/移出/导入/练习）在列表上方，只有列表自己滚。
//
// 2026-12-01 定：☆ 收藏时永远先弹词本选择（用户要求的 B 方案），所以这里也提供
// [VikiWordbookPickDialog] 给学习卡复用，别在卡片上再写一套。
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ichi2.anki.viki.VikiWordbook
import com.ichi2.anki.viki.Wordbook
import com.ichi2.anki.viki.WordbookEntry
import com.ichi2.anki.viki.WordbookImportResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun bookCountLabel(n: Int) = "$n 个词"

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
            subtitle = "${books.size} 本 · 共 $total 个词 · 自己收藏或整批导入的都在这里",
        )
        Spacer(Modifier.height(dims.cardGap))

        VikiPrimaryButton(
            text = "＋ 新建词本",
            onClick = {
                nameInput = ""
                creating = true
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
                        style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                        color = colors.textPrimary,
                    )
                    Text(
                        "先建一本（比如「我的收藏」「易错形容词」）；以后学习卡上点 ☆ 就能选一本收进去，也能整批粘贴导入。",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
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
                    placeholder = { Text("比如：我的收藏") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            },
            confirmButton = {
                VikiDialogPrimaryButton(
                    text = "建",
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
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(dims.innerCorner))
                .background(colors.surface)
                .combinedClickable(onClick = onClick, onLongClick = onLongPress)
                .padding(horizontal = dims.space12, vertical = dims.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                book.name,
                style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                listOf(bookCountLabel(book.words.size), dayLabel(book.updatedAt)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                color = colors.textTertiary,
            )
        }
        Text("›", style = MaterialTheme.vikiType.caption.copy(fontSize = 22.sp), color = colors.primary)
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
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var touched by remember { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<WordbookImportResult?>(null) }

    LaunchedEffect(tick) {
        val b = VikiWordbook.book(ctx, bookId)
        book = b
        val words = b?.words?.map { it.word }.orEmpty()
        // 默认全选（词本一般不大），用户手动改过之后尊重用户
        selected = if (touched) selected.filter { it in words }.toSet() else words.toSet()
    }

    val list = book?.words.orEmpty()
    val picked = list.filter { it.word in selected }.map { it.word }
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
            subtitle = "${list.size} 个词 · 自己收的词，和错题本分开管",
        )
        Spacer(Modifier.height(dims.cardGap))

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
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.primary,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable {
                                touched = true
                                selected = if (allSelected) emptySet() else list.map { it.word }.toSet()
                            }.padding(horizontal = 6.dp, vertical = 6.dp),
                )
                Text(
                    "粘贴导入",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.primary,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable {
                                input = ""
                                importOpen = true
                            }.padding(horizontal = 6.dp, vertical = 6.dp),
                )
                Text(
                    "移出选中",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.primary,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable(enabled = picked.isNotEmpty()) {
                                picked.forEach { w -> VikiWordbook.removeWord(ctx, bookId, w) }
                                touched = true
                                selected = emptySet()
                                tick++
                            }.padding(horizontal = 6.dp, vertical = 6.dp),
                )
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
                "照首页那套练：新词看卡，学过的直接检查。",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                color = colors.textTertiary,
                modifier = Modifier.padding(top = dims.space8),
            )
        }
        Spacer(Modifier.height(dims.cardGap))

        if (list.isEmpty()) {
            VikiCard {
                Text(
                    "这本还是空的",
                    style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                    color = colors.textPrimary,
                )
                Text(
                    "学习卡右上角点 ☆ 选这一本收词；或者点上面的「粘贴导入」，一行一个单词。",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(dims.space16))
        } else {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(dims.space4),
            ) {
                list.forEach { e ->
                    WordRow(
                        entry = e,
                        checked = e.word in selected,
                        bookTitle = library?.bookTitle(e.bookCode).orEmpty(),
                        imported = e.bookCode in importedCodes || library == null,
                        onToggle = {
                            touched = true
                            selected = if (e.word in selected) selected - e.word else selected + e.word
                        },
                        onRemove = {
                            VikiWordbook.removeWord(ctx, bookId, e.word)
                            touched = true
                            selected = selected - e.word
                            tick++
                        },
                    )
                }
                Spacer(Modifier.height(dims.space16))
            }
        }
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = { importOpen = false },
            title = { Text("粘贴一批单词到「${book?.name ?: "词本"}」") },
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
                        "成功 ${r.added} 个词" + if (r.already > 0) "，已经有 ${r.already} 个在这本里" else "",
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
                            "失败 ${r.failed.size} 个，这些词不在基础词库里，没有导入：",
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
            confirmButton = { VikiDialogPrimaryButton(text = "知道了", onClick = { result = null }) },
        )
    }
}

@Composable
private fun WordRow(
    entry: WordbookEntry,
    checked: Boolean,
    bookTitle: String,
    imported: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(dims.innerCorner))
                .background(colors.surface)
                .clickable(onClick = onToggle)
                .padding(horizontal = dims.space8, vertical = dims.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(dims.space4))
        Column(modifier = Modifier.weight(1f)) {
            // 长词整条折行、不省略；词性跟在后面同一行顶部对齐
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
            }
            Spacer(Modifier.height(2.dp))
            // 第二行：中文释义铺满折行；来源册钉在右侧，不再抢词的位置
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.cn,
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (bookTitle.isNotBlank()) {
                    Spacer(Modifier.width(dims.space8))
                    Text(
                        if (imported) bookTitle else "$bookTitle · 未导入",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
                        color = if (imported) colors.textTertiary else colors.accentYellow,
                        maxLines = 1,
                    )
                }
            }
        }
        Text(
            "✕",
            style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
            color = colors.textTertiary,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(dims.buttonCorner))
                    .clickable(onClick = onRemove)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
        )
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
                    style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(dims.space8))
                if (books.isEmpty()) {
                    Text(
                        "还没有词本。先去「词书 → 我的词本」建一本。",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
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
                                    .padding(horizontal = dims.space8, vertical = dims.space12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                b.name,
                                style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (inBook) "已收 · 点一下取消" else "${b.words.size} 词",
                                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                                color = if (inBook) colors.primary else colors.textTertiary,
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
 * 「我的词本」换本浮层（小测页范围选择器点 ▾ 时用它）。
 *
 * 顶部一个搜索框可以按名字找词本，下面是词本列表；点一行就是选中它。
 * 词本多了以后靠搜索而不是靠翻，这是 2026-12-01 用户点名要的。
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
    val dims = MaterialTheme.vikiDimens
    var query by remember { mutableStateOf("") }
    val shown =
        remember(books, query) {
            if (query.isBlank()) books else books.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .padding(dims.space16),
            verticalArrangement = Arrangement.spacedBy(dims.space8),
        ) {
            Text(
                "选一本词本",
                style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                color = colors.textPrimary,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索词本名称") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            if (books.isEmpty()) {
                Text(
                    "还没有词本。先去「词书 → 我的词本」建一本。",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                    color = colors.textSecondary,
                )
            } else if (shown.isEmpty()) {
                Text(
                    "没找到「${query.trim()}」这个词本",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                    color = colors.textTertiary,
                )
            } else {
                Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    shown.forEach { b ->
                        val isCurrent = b.id == selectedId
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(dims.innerCorner))
                                    .background(if (isCurrent) colors.primarySoft else Color.Transparent)
                                    .clickable { onPick(b.id) }
                                    .padding(horizontal = dims.space8, vertical = dims.space12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                b.name,
                                style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                                color = colors.textPrimary,
                                maxLines = 2,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (isCurrent) "当前 · ${bookCountLabel(b.words.size)}" else bookCountLabel(b.words.size),
                                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                                color = if (isCurrent) colors.primary else colors.textTertiary,
                            )
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onCreateNew != null) {
                    TextButton(onClick = onCreateNew) { Text("管理我的词本", color = colors.primary) }
                }
                TextButton(onClick = onDismiss) { Text("关闭", color = colors.textSecondary) }
            }
        }
    }
}
