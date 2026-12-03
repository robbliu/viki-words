// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书页（版本切换 + 分册进度 + 搜索）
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.viki.VikiWordbook
import com.ichi2.anki.viki.Wordbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VikiLibraryScreen(
    library: VikiLibrary?,
    /** 当前学段（PRI/JUN/SEN/UNI），决定下面列出哪些体系与词书 */
    stageId: String = "JUN",
    query: String,
    planCodes: Set<String>,
    weakCount: Int = 0,
    onOpenWeak: () -> Unit = {},
    wordbookCount: Int = 0,
    onOpenWordbook: () -> Unit = {},
    /** 我的词本：当前选中的那一本（null = 还没选过）与可选项，用于卡片上的 ▾ 切换 */
    wordbooks: List<Wordbook> = emptyList(),
    currentBookId: String? = null,
    onPickWordbook: (String) -> Unit = {},
    onOpenWordbookDetail: (String) -> Unit = {},
    /** 搜索结果里收藏/取消收藏后通知外面上层刷新「我的收藏」字数 */
    onWordbooksChanged: () -> Unit = {},
    onTab: (VikiTab) -> Unit,
    onStageChange: (String) -> Unit = {},
    onQueryChange: (String) -> Unit,
    onOpenBook: (VikiBook) -> Unit,
    /** 每行的「查词」入口：进词书详情页（词表 + 本册内搜索） */
    onOpenBookWords: (VikiBook) -> Unit = {},
    onTogglePlan: (VikiBook) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    // 搜索结果行：点开词卡（只读预览）+ ☆ 收藏（收进「我的词本」，和学习进度无关）
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var favWords by remember { mutableStateOf(emptySet<String>()) }
    var detail by remember { mutableStateOf<VikiWord?>(null) }
    var pickFor by remember { mutableStateOf<VikiWord?>(null) }
    LaunchedEffect(Unit) {
        favWords = withContext(Dispatchers.IO) { VikiWordbook.allWords(ctx) }
    }
    Scaffold(
        containerColor = colors.background,
        bottomBar = { VikiBottomBar(selected = VikiTab.DECKS, onSelect = onTab) },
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
            Text("词书", style = MaterialTheme.vikiType.pageTitle.copy(fontSize = 32.sp), color = colors.primary)
            Text(
                "勾选要背的词书：新词只从勾选的出，复习会带上以前学过的",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                color = colors.textSecondary,
            )

            // 两个本子并排：错题本（系统自动收的）在左，我的词本（用户自己收的）在右。
            // 都是次要入口，占一行就够，别各占一整行。
            // 2026-12-01 改：我的词本卡片右侧加 ▾，点 ▾ 弹浮层换本；点卡片文字 = 进当前这一本。
            var pickerOpen by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(dims.space12)) {
                Surface(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable(onClick = onOpenWeak),
                    shape = RoundedCornerShape(dims.buttonCorner),
                    color = if (weakCount > 0) colors.primarySoft else Color.Transparent,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().heightIn(min = dims.touchMin).padding(dims.space12)) {
                        Text(
                            "错题本",
                            style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                            color = colors.textPrimary,
                        )
                        Text(
                            if (weakCount > 0) "$weakCount 个词 · 去练 →" else "还没有错题",
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                            color = if (weakCount > 0) colors.primary else colors.textTertiary,
                        )
                    }
                }
                val currentBook = wordbooks.firstOrNull { it.id == currentBookId }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(dims.buttonCorner),
                    color = if (wordbooks.isNotEmpty()) colors.primarySoft else Color.Transparent,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = dims.touchMin)
                                .padding(start = dims.space12, top = dims.space8, bottom = dims.space8, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 2026-12-03 改：点击区一分为二，左半区（文字）进本子，右半区（▾）换本；
                        // 不再让整张卡片 clickable + ▾ 叠在上面（两个可点控件重叠 87%，点哪儿都可能点错）。
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = dims.touchMin)
                                    .clip(RoundedCornerShape(dims.buttonCorner))
                                    .clickable {
                                        // 选过本 → 点文字直接进这一本；还没选过 → 先让用户挑一本
                                        if (currentBook != null) {
                                            onOpenWordbookDetail(currentBook.id)
                                        } else {
                                            pickerOpen = true
                                        }
                                    },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Column {
                                Text(
                                    currentBook?.name ?: "我的词本",
                                    style = MaterialTheme.vikiType.definition.copy(fontSize = 20.sp),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                Text(
                                    when {
                                        currentBook != null -> "${currentBook.words.size} 词 · 点 ▾ 换本"
                                        wordbooks.isNotEmpty() -> "${wordbooks.size} 本 · 点 ▾ 选一本"
                                        wordbookCount > 0 -> "$wordbookCount 个词 · 收藏或导入"
                                        else -> "还没收藏过词"
                                    },
                                    style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                                    color = if (wordbooks.isNotEmpty()) colors.primary else colors.textTertiary,
                                    maxLines = 1,
                                )
                            }
                        }
                        // ▾ 只有这一个入口会弹浮层；点卡片其它位置不会
                        // 2026-12-03 改：用固定 56dp 方块，保证触控区达规范（原先 heightIn 被行高挤成 48dp）
                        Box(
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(dims.buttonCorner))
                                    .clickable { pickerOpen = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "▾",
                                style = MaterialTheme.vikiType.definition.copy(fontSize = 22.sp),
                                color = colors.primary,
                            )
                        }
                    }
                }
            }

            if (pickerOpen) {
                VikiWordbookPickerSheet(
                    books = wordbooks,
                    selectedId = currentBookId,
                    onPick = { id ->
                        pickerOpen = false
                        onPickWordbook(id)
                    },
                    onDismiss = { pickerOpen = false },
                    onCreateNew = {
                        pickerOpen = false
                        onOpenWordbook()
                    },
                )
            }

            StageTabs(
                stages = library?.stages.orEmpty(),
                selected = stageId,
                onSelect = onStageChange,
            )

            val stageBooks = library?.booksOfStage(stageId).orEmpty()
            // 2026-12-03 改：体系（北京版/北师大版/百词斩词书）不再是可点切换块——
            // 它从来就没参与筛选（点了一点反应都没有），而且系列的 stage 字段是写死的，
            // 百词斩词书跨小学/初中，按 series.stage 分会把「蝶变初中词汇」错挂到北师大名下。
            // 现在按「书自己的学段 + 系列」现算分组，用不可点的小标题分组展示。
            val seriesNames = remember(library) { library?.series.orEmpty().associate { it.id to it.name } }
            val groups = remember(stageBooks, seriesNames) { stageBooks.groupBy { it.seriesId } }

            SearchField(query = query, onQueryChange = onQueryChange)

            if (query.isBlank()) {
                if (stageBooks.isEmpty()) {
                    Text(
                        if (library == null) "正在读取词库…" else "这个学段还没有词书",
                        style = MaterialTheme.vikiType.caption,
                        color = colors.textSecondary,
                    )
                }
                groups.forEach { (seriesId, booksInSeries) ->
                    Text(
                        "${seriesNames[seriesId] ?: seriesId} · ${booksInSeries.size} 册",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = dims.space8),
                    )
                    booksInSeries.forEach { book ->
                        BookRow(
                            book = book,
                            inPlan = book.code in planCodes,
                            onOpen = { onOpenBook(book) },
                            onOpenWords = { onOpenBookWords(book) },
                            onTogglePlan = { onTogglePlan(book) },
                        )
                    }
                }
            } else {
                // 搜索是全库的：学段只影响排序，别的学段的词也照样能搜到
                val hits = library?.search(query, stageId).orEmpty()
                if (hits.isEmpty()) {
                    Text("没找到「$query」，换个词试试", style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
                } else {
                    Text("找到 ${hits.size} 个词", style = MaterialTheme.vikiType.caption, color = colors.textTertiary)
                    hits.forEach { word ->
                        WordRow(
                            word = word,
                            bookLabel =
                                if (word.bookCodes.size > 1) {
                                    "${word.bookCodes.size} 本书"
                                } else {
                                    library?.bookTitle(word.bookCodes.firstOrNull() ?: word.bookCode).orEmpty()
                                },
                            saved = favWords.contains(word.word.trim().lowercase()),
                            onOpen = { detail = word },
                            onStar = {
                                if (favWords.contains(word.word.trim().lowercase())) {
                                    pickFor = word
                                } else {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { quickCollect(ctx, word) }
                                        favWords = withContext(Dispatchers.IO) { VikiWordbook.allWords(ctx) }
                                        onWordbooksChanged()
                                    }
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(dims.space24))
        }
    }

    detail?.let { hit ->
        WordDetailSheet(
            word = hit.word,
            bookCode = hit.bookCode,
            library = library,
            onDismiss = { detail = null },
        )
    }

    pickFor?.let { w ->
        WordbookPickerSheet(
            word = w,
            books = wordbooks,
            onToggle = { id ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val inBook =
                            VikiWordbook
                                .books(ctx)
                                .firstOrNull { it.id == id }
                                ?.words
                                ?.any { it.word.trim().equals(w.word.trim(), ignoreCase = true) } == true
                        if (inBook) {
                            VikiWordbook.removeWord(ctx, id, w.word)
                        } else {
                            VikiWordbook.toggle(ctx, id, w.word, w.cn, w.pos, w.bookCode)
                        }
                    }
                    favWords = withContext(Dispatchers.IO) { VikiWordbook.allWords(ctx) }
                    onWordbooksChanged()
                }
            },
            onDismiss = { pickFor = null },
        )
    }
}

/** 四个学段一排：小学 / 初中 / 高中 / 大学（和百词斩分层一致） */
@Composable
private fun StageTabs(
    stages: List<VikiStage>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stages.forEach { stage ->
            val isSelected = stage.id == selected
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) colors.primary else colors.surface)
                        .border(
                            width = if (isSelected) 0.dp else 1.dp,
                            color = if (isSelected) Color.Transparent else colors.outline,
                            shape = RoundedCornerShape(16.dp),
                        ).clickable { onSelect(stage.id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stage.name,
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) Color.White else colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(24.dp),
        placeholder = { Text("搜单词或中文释义", color = colors.textTertiary) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

@Composable
private fun BookRow(
    book: VikiBook,
    inPlan: Boolean,
    onOpen: () -> Unit,
    onOpenWords: () -> Unit,
    onTogglePlan: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    // 已导入的册：点一下 = 加入/移出学习计划；未导入：点一下给「怎么导入」的提示（Anki 界面已收进暗门）
    val clickable = if (book.imported) onTogglePlan else onOpen
    VikiCard(
        modifier =
            Modifier
                .clickable(onClick = clickable)
                .border(
                    width = if (inPlan) 2.dp else 0.dp,
                    color = if (inPlan) colors.primary else Color.Transparent,
                    shape = RoundedCornerShape(dims.cardCorner),
                ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    book.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                )
                if (inPlan) {
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("✓ 在学", style = MaterialTheme.vikiType.ratingHint, color = Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (!inPlan) StatusChip(book)
                if (book.imported) {
                    Spacer(Modifier.width(4.dp))
                    // 查词：进本册详情页（词表 + 本册内搜索）。单独一块触控区，不抢主区域「加入计划」
                    Text(
                        "查词 ›",
                        style = MaterialTheme.vikiType.ratingHint.copy(fontSize = 14.sp),
                        color = colors.primary,
                        modifier =
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenWords)
                                .padding(horizontal = 8.dp)
                                .wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        when {
                            !book.imported && book.total > 0 -> "共 ${book.total} 个词 · 点开导入"
                            !book.imported -> "这个词书还没录词"
                            else -> "已学 ${book.learned} / ${book.total} 个"
                        },
                    modifier = if (book.imported) Modifier else Modifier.weight(1f),
                    style = MaterialTheme.vikiType.caption,
                    color = colors.textSecondary,
                )
                if (book.imported) {
                    Spacer(Modifier.width(12.dp))
                    BookProgress(
                        progress = book.progress,
                        modifier = Modifier.weight(1f),
                        barHeight = 8.dp,
                    )
                }
            }
            if (book.imported) {
                Text(
                    if (inPlan) "再点一下取消勾选" else "点一下加入计划",
                    style = MaterialTheme.vikiType.ratingHint,
                    color = if (inPlan) colors.primary else colors.textTertiary,
                )
            }
            Spacer(Modifier.height(dims.space4))
        }
    }
}

@Composable
private fun StatusChip(book: VikiBook) {
    val colors = MaterialTheme.vikiColors
    val (label, tint) =
        when {
            !book.imported && book.total > 0 -> "未导入" to colors.primarySoft
            !book.imported -> "不在词库" to colors.outline
            book.learned >= book.total && book.total > 0 -> "已学完" to colors.accentGreen
            book.learned > 0 -> "在学" to colors.accentYellow
            else -> "未开始" to colors.primarySoft
        }
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.9f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.vikiType.ratingHint, color = colors.textPrimary)
    }
}

@Composable
private fun WordRow(
    word: VikiWord,
    bookLabel: String,
    saved: Boolean = false,
    onOpen: () -> Unit = {},
    onStar: () -> Unit = {},
) {
    val colors = MaterialTheme.vikiColors
    VikiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 左半区：点开只读词卡（不动学习状态）
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .clickable(onClick = onOpen)
                        .padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        word.word,
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                    )
                    if (word.pos.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(word.pos, style = MaterialTheme.vikiType.ratingHint, color = colors.accentBlue)
                    }
                }
                Text(word.cn, style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
            }
            Text(bookLabel, style = MaterialTheme.vikiType.ratingHint, color = colors.textTertiary)
            // 右半区：☆ 一键收进「我的词本」，已收变成 ★ 并打开「在哪几本」面板。56dp 独立点击区
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onStar),
            ) {
                Text(
                    if (saved) "★" else "☆",
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 22.sp),
                    color = if (saved) colors.primary else colors.textTertiary,
                )
            }
        }
    }
}

/** 词库页的进度胶囊（轨道 + 填充），带右侧数字由调用方排版 */
@Composable
private fun BookProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    barHeight: Dp = 8.dp,
) {
    val colors = MaterialTheme.vikiColors
    Box(
        modifier =
            modifier
                .height(barHeight)
                .clip(RoundedCornerShape(barHeight / 2))
                .background(colors.primarySoft),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(barHeight)
                    .clip(RoundedCornerShape(barHeight / 2))
                    .background(colors.primary),
        )
    }
}
