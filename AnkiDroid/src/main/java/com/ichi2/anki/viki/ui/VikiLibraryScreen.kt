// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书页（v15-books）——页头 + 搜索 + 学段 chips + 两个本子 + 分组词书卡
package com.ichi2.anki.viki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    stageId: String = "JUN",
    query: String,
    planCodes: Set<String>,
    weakCount: Int = 0,
    onOpenWeak: () -> Unit = {},
    wordbookCount: Int = 0,
    onOpenWordbook: () -> Unit = {},
    wordbooks: List<Wordbook> = emptyList(),
    currentBookId: String? = null,
    onPickWordbook: (String) -> Unit = {},
    onOpenWordbookDetail: (String) -> Unit = {},
    onWordbooksChanged: () -> Unit = {},
    onTab: (VikiTab) -> Unit,
    onStageChange: (String) -> Unit = {},
    onQueryChange: (String) -> Unit,
    onOpenBook: (VikiBook) -> Unit,
    onOpenBookWords: (VikiBook) -> Unit = {},
    onTogglePlan: (VikiBook) -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val d = MaterialTheme.vikiDimens
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var favWords by remember { mutableStateOf(emptySet<String>()) }
    var detail by remember { mutableStateOf<VikiWord?>(null) }
    var pickFor by remember { mutableStateOf<VikiWord?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var goalPlan by remember { mutableStateOf<VikiGoalPlan?>(null) }
    LaunchedEffect(Unit) {
        favWords = withContext(Dispatchers.IO) { VikiWordbook.allWords(ctx) }
        goalPlan = runCatching { vikiGoalPlan(ctx, loadVikiStats(ctx)) }.getOrNull()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) VikiSideRail(selected = VikiTab.DECKS, onSelect = onTab)
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = c.background,
                bottomBar = { if (!wide) VikiBottomBar(selected = VikiTab.DECKS, onSelect = onTab) },
            ) { padding ->
                Row(Modifier.fillMaxSize().padding(padding)) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(d.cardGap),
                    ) {
                        // —— 页头
                        Column(Modifier.padding(horizontal = d.screenEdge, vertical = 6.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("词书", style = MaterialTheme.vikiType.h1, color = c.textPrimary, modifier = Modifier.weight(1f))
                                VikiPill(
                                    text = "在学 ${planCodes.size} 本",
                                    icon = VikiIcons.book,
                                    tone = VikiTone.Orange,
                                )
                            }
                            Text(
                                "新词只从勾选的词书出，复习会带上以前学过的",
                                style = MaterialTheme.vikiType.b2,
                                color = c.textTertiary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }

                        // —— 搜索
                        Box(Modifier.padding(horizontal = d.screenEdge)) {
                            VikiSearchField(
                                value = query,
                                onValueChange = onQueryChange,
                                placeholder = "搜单词或中文释义",
                                onClear = { onQueryChange("") },
                            )
                        }

                        // —— 学段 chips
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = d.screenEdge),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            library?.stages.orEmpty().forEach { stage ->
                                VikiChip(
                                    text = stage.name,
                                    selected = stage.id == stageId,
                                    onClick = { onStageChange(stage.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // —— 两个本子：错题本（珊瑚） + 我的词本 / 词本（淡蓝）；宽屏时搬到右栏
                        if (!wide) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = d.screenEdge),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                VikiCard(
                                    modifier = Modifier.weight(1f),
                                    tone = VikiTone.Coral,
                                    contentPaddingH = 14.dp,
                                    contentPaddingV = 4.dp,
                                    onClick = onOpenWeak,
                                ) {
                                    // 两卡必须同高：左卡内层也钉 min 56，右卡要为 56dp 换本触控留高
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp)) {
                                        VikiStickerIcon(VikiIcons.wrong, VikiTone.Coral, size = 40.dp, iconSize = 26.dp)
                                        Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                            Text("错题本", style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp), color = c.coralDark)
                                            Text(
                                                if (weakCount > 0) "$weakCount 个词等练" else "还没有错题",
                                                style = MaterialTheme.vikiType.b3,
                                                color = c.coral.copy(alpha = 0.8f),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                val currentBook = wordbooks.firstOrNull { it.id == currentBookId }
                                VikiCard(
                                    modifier = Modifier.weight(1f),
                                    tone = VikiTone.Blue,
                                    contentPaddingH = 14.dp,
                                    contentPaddingV = 4.dp,
                                ) {
                                    // 换本箭头：视觉 20dp 就放在卡片右缘的 padding 里，触控 56dp 靠 offset 外溢过去。
                                    // 关键——文字行右侧必须**固定让出 38dp**（= 箭头 20 + 两侧间隙），
                                    // 否则箭头会压进文字可用宽度，把「我的词本」盖住（viki-1205-1738 就是这么翻车的）。
                                    Box {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier =
                                                Modifier
                                                    .heightIn(min = 56.dp)
                                                    .clickable {
                                                        if (currentBook != null) onOpenWordbookDetail(currentBook.id) else pickerOpen = true
                                                    }.padding(end = 38.dp),
                                        ) {
                                            VikiStickerIcon(VikiIcons.fav, VikiTone.Blue, size = 40.dp, iconSize = 26.dp)
                                            Column(
                                                Modifier.weight(1f).padding(start = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(1.5.dp),
                                            ) {
                                                Text(
                                                    "我的词本",
                                                    style = MaterialTheme.vikiType.h5.copy(fontSize = 16.sp),
                                                    color = c.blueDark,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    when {
                                                        currentBook != null -> "${currentBook.words.size} 个词"
                                                        wordbooks.isNotEmpty() -> "${wordbooks.size} 本已建"
                                                        wordbookCount > 0 -> "$wordbookCount 个词"
                                                        else -> "还没收藏过词"
                                                    },
                                                    style = MaterialTheme.vikiType.b3,
                                                    color = c.blue.copy(alpha = 0.85f),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterEnd)
                                                .offset(x = 10.dp)
                                                .requiredSize(56.dp)
                                                .clip(CircleShape)
                                                .clickable { pickerOpen = true },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                VikiIcons.chevron,
                                                contentDescription = "换一本",
                                                tint = c.blue,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // —— 分组词书
                        val stageBooks = library?.booksOfStage(stageId).orEmpty()
                        val seriesNames = remember(library) { library?.series.orEmpty().associate { it.id to it.name } }
                        val groups = remember(stageBooks, seriesNames) { stageBooks.groupBy { it.seriesId } }

                        if (query.isBlank()) {
                            if (stageBooks.isEmpty()) {
                                Text(
                                    if (library == null) "正在读取词库…" else "这个学段还没有词书",
                                    style = MaterialTheme.vikiType.b2,
                                    color = c.textSecondary,
                                    modifier = Modifier.padding(horizontal = d.screenEdge, vertical = 12.dp),
                                )
                            }
                            groups.forEach { (seriesId, booksInSeries) ->
                                Row(
                                    Modifier.fillMaxWidth().padding(start = d.screenEdge, end = d.screenEdge, top = d.sectionGap),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Text(
                                        seriesNames[seriesId] ?: seriesId,
                                        style = MaterialTheme.vikiType.h4,
                                        color = c.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${booksInSeries.size} 册",
                                        style = MaterialTheme.vikiType.b2.copy(fontSize = 13.sp),
                                        color = c.textTertiary,
                                    )
                                }
                                booksInSeries.forEach { book ->
                                    Box(Modifier.padding(horizontal = d.screenEdge)) {
                                        BookCard(
                                            book = book,
                                            inPlan = book.code in planCodes,
                                            onOpenWords = { onOpenBookWords(book) },
                                            onTogglePlan = { onTogglePlan(book) },
                                            onOpen = { onOpenBook(book) },
                                        )
                                    }
                                }
                            }
                        } else {
                            val hits = library?.search(query, stageId).orEmpty()
                            if (hits.isEmpty()) {
                                VikiSearchEmpty(
                                    query = query,
                                    onClear = { onQueryChange("") },
                                    modifier = Modifier.padding(horizontal = d.screenEdge),
                                )
                            } else {
                                Text(
                                    "找到 ${hits.size} 个词",
                                    style = MaterialTheme.vikiType.b2,
                                    color = c.textTertiary,
                                    modifier = Modifier.padding(start = d.screenEdge, end = d.screenEdge, top = 4.dp),
                                )
                                hits.forEach { word ->
                                    Box(Modifier.padding(horizontal = d.screenEdge)) {
                                        WordHitRow(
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
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (wide) {
                        Column(
                            modifier =
                                Modifier
                                    .width(360.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 4.dp, end = d.screenEdge, top = 6.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(d.cardGap),
                        ) {
                            WeakFavSideColumn(
                                weakCount = weakCount,
                                onOpenWeak = onOpenWeak,
                                wordbookCount = wordbookCount,
                                wordbooks = wordbooks,
                                currentBookId = currentBookId,
                                onOpenWordbookDetail = onOpenWordbookDetail,
                                onPickBook = { pickerOpen = true },
                            )
                            PlanSideCard(
                                library = library,
                                planCodes = planCodes,
                                plan = goalPlan,
                            )
                        }
                    }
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

/** 词书卡（§9.2）：左 11dp 书脊 + 书名 20.5 + 状态 tag + 词数 + 进度 11 + 底部提示 + 查词 ›。 */
@Composable
private fun BookCard(
    book: VikiBook,
    inPlan: Boolean,
    onOpenWords: () -> Unit,
    onTogglePlan: () -> Unit,
    onOpen: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val clickable = if (book.imported) onTogglePlan else onOpen
    VikiCard(
        selected = inPlan,
        contentPaddingH = 17.dp,
        contentPaddingV = 15.dp,
        onClick = clickable,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .width(11.dp)
                    .height(66.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        if (inPlan) {
                            Brush.verticalGradient(listOf(c.primaryLight, c.primary))
                        } else {
                            Brush.verticalGradient(listOf(c.neutralMid, c.neutralMid))
                        },
                    ),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        book.title,
                        style = MaterialTheme.vikiType.h3.copy(fontSize = 20.5.sp),
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    when {
                        inPlan -> VikiTag("当前", VikiTone.Orange)
                        book.learned > 0 -> VikiTag("在学", VikiTone.Neutral)
                        else -> VikiTag("未选", VikiTone.Neutral)
                    }
                }
                Text(
                    when {
                        !book.imported && book.total > 0 -> "共 ${book.total} 个词 · 点开导入"
                        !book.imported -> "这个词书还没录词"
                        else -> "${book.total} 个词 · 已学 ${book.learned} 个"
                    },
                    style = MaterialTheme.vikiType.b2.copy(fontSize = 13.sp),
                    color = c.textTertiary,
                )
                BookProgress(
                    progress = if (book.imported) book.progress else 0f,
                    highlight = inPlan,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            !book.imported -> "点一下看怎么导入"
                            inPlan -> "再点一下取消勾选"
                            else -> "点一下加入计划"
                        },
                        style = MaterialTheme.vikiType.b3.copy(fontSize = 12.5.sp),
                        color = if (inPlan) c.primaryDark else c.textQuaternary,
                        modifier = Modifier.weight(1f),
                    )
                    if (book.imported) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .clickable(onClick = onOpenWords)
                                    .padding(horizontal = 8.dp),
                        ) {
                            Text(
                                "查词",
                                style = MaterialTheme.vikiType.pill.copy(fontSize = 14.sp),
                                color = if (inPlan) c.primaryDark else c.textQuaternary,
                            )
                            Icon(
                                VikiIcons.chevron,
                                contentDescription = null,
                                tint = if (inPlan) c.primaryDark else c.textQuaternary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 搜索结果行：词 + 音标/词性 + 释义 + 来源册 + ☆（收进词本）。 */
@Composable
private fun WordHitRow(
    word: VikiWord,
    bookLabel: String,
    saved: Boolean = false,
    onOpen: () -> Unit = {},
    onStar: () -> Unit = {},
) {
    val c = MaterialTheme.vikiColors
    VikiCard(contentPaddingH = 16.dp, contentPaddingV = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(word.word, style = MaterialTheme.vikiType.h3, color = c.textPrimary)
                    if (word.pos.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        VikiTag(word.pos, VikiTone.Yellow)
                    }
                }
                Text(word.cn, style = MaterialTheme.vikiType.b2, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (bookLabel.isNotBlank()) Text(bookLabel, style = MaterialTheme.vikiType.b3, color = c.textQuaternary)
            }
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onStar),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (saved) VikiIcons.starFilled else VikiIcons.star,
                    contentDescription = if (saved) "已收藏" else "收藏",
                    tint = if (saved) c.primary else c.textQuaternary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/** 词书页的进度条（§6.6）：高 11 胶囊，轨道浅棕、填充橙渐变；未选中的书用浅橙。 */
@Composable
private fun BookProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    highlight: Boolean = true,
) {
    val c = MaterialTheme.vikiColors
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(11.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(c.track),
    ) {
        // 学到几个也要看得见：有进度时给一段最小可见长度（设计稿 1/800 也有橙色小段）
        val p = if (progress > 0f) progress.coerceIn(0f, 1f).coerceAtLeast(0.06f) else 0f
        if (p > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(p)
                    .height(11.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        if (highlight) {
                            Brush.horizontalGradient(listOf(c.primaryLight, c.primary))
                        } else {
                            Brush.horizontalGradient(listOf(Color(0xFFF0C09A), Color(0xFFF0C09A)))
                        },
                    ),
            )
        }
    }
}

// ------------------------------------------------------------------ 宽屏右栏（t15 平板稿）

/** 宽屏右栏：错题本 + 我的词本，两张单行卡上下叠。 */
@Composable
private fun WeakFavSideColumn(
    weakCount: Int,
    onOpenWeak: () -> Unit,
    wordbookCount: Int,
    wordbooks: List<Wordbook>,
    currentBookId: String?,
    onOpenWordbookDetail: (String) -> Unit,
    onPickBook: () -> Unit,
) {
    val c = MaterialTheme.vikiColors
    val currentBook = wordbooks.firstOrNull { it.id == currentBookId }
    VikiCard(tone = VikiTone.Coral, contentPaddingH = 16.dp, contentPaddingV = 15.dp, onClick = onOpenWeak) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VikiStickerIcon(VikiIcons.wrong, VikiTone.Coral, size = 44.dp, iconSize = 26.dp)
            Column(
                Modifier.weight(1f).padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("错题本", style = MaterialTheme.vikiType.h5.copy(fontSize = 17.sp), color = c.coralDark)
                Text(
                    if (weakCount > 0) "$weakCount 个词等着练" else "还没有错题",
                    style = MaterialTheme.vikiType.b3,
                    color = c.coral.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
            Icon(VikiIcons.chevron, contentDescription = null, tint = c.coral, modifier = Modifier.size(20.dp))
        }
    }
    VikiCard(
        tone = VikiTone.Blue,
        contentPaddingH = 16.dp,
        contentPaddingV = 15.dp,
        onClick = { if (currentBook != null) onOpenWordbookDetail(currentBook.id) else onPickBook() },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VikiStickerIcon(VikiIcons.fav, VikiTone.Blue, size = 44.dp, iconSize = 26.dp)
            Column(
                Modifier.weight(1f).padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("我的词本", style = MaterialTheme.vikiType.h5.copy(fontSize = 17.sp), color = c.blueDark)
                Text(
                    when {
                        currentBook != null -> "${currentBook.words.size} 个词"
                        wordbooks.isNotEmpty() -> "${wordbooks.size} 本已建"
                        wordbookCount > 0 -> "$wordbookCount 个词"
                        else -> "还没收藏过词"
                    },
                    style = MaterialTheme.vikiType.b3,
                    color = c.blue.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
            Icon(VikiIcons.chevron, contentDescription = null, tint = c.blue, modifier = Modifier.size(20.dp))
        }
    }
}

/** 宽屏右栏：当前计划（在学词书 + 今日三项 + 提示条 + 已学单词）。 */
@Composable
private fun PlanSideCard(
    library: VikiLibrary?,
    planCodes: Set<String>,
    plan: VikiGoalPlan?,
) {
    val c = MaterialTheme.vikiColors
    val planBooks = remember(library, planCodes) { library?.books?.filter { it.code in planCodes }.orEmpty() }
    val learnedTotal = remember(library) { library?.books?.sumOf { it.learned } ?: 0 }
    VikiCard(contentPaddingH = 17.dp, contentPaddingV = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("当前计划", style = MaterialTheme.vikiType.h4, color = c.textPrimary, modifier = Modifier.weight(1f))
            Text("${planCodes.size} 本在学", style = MaterialTheme.vikiType.b3, color = c.textTertiary)
        }
        Text(
            "今天的新词按顺序从这几本里出",
            style = MaterialTheme.vikiType.b3,
            color = c.textTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
        planBooks.forEach { book ->
            Column(Modifier.padding(top = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        book.title,
                        style = MaterialTheme.vikiType.b2.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${book.learned} / ${book.total}",
                        style = MaterialTheme.vikiType.b3,
                        color = c.textTertiary,
                    )
                }
                BookProgress(progress = book.progress, highlight = true)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 13.dp)
                .height(1.2.dp)
                .background(c.outline),
        )
        PlanLine("今天的新词", "${plan?.newTarget ?: 0} 个", c.green, top = 10.dp)
        PlanLine("今天要复习", "${plan?.revTarget ?: 0} 个", c.primaryDark, top = 7.dp)
        PlanLine("今日目标", "${plan?.total ?: 0} 个词", c.textPrimary, top = 7.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.highlight)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                "想先停一本书？取消勾选就行，已经学过的词不会丢，复习照常。",
                style = MaterialTheme.vikiType.b3,
                color = c.textSecondary,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .height(1.2.dp)
                .background(c.outline),
        )
        Row(Modifier.padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("已学单词", style = MaterialTheme.vikiType.b2.copy(fontSize = 14.sp), color = c.textSecondary, modifier = Modifier.weight(1f))
            Text("$learnedTotal", style = MaterialTheme.vikiType.h3.copy(fontSize = 24.sp), color = c.textPrimary)
            Text(" 个", style = MaterialTheme.vikiType.b3, color = c.textTertiary)
        }
    }
}

@Composable
private fun PlanLine(
    label: String,
    value: String,
    valueColor: Color,
    top: Dp = 0.dp,
) {
    val c = MaterialTheme.vikiColors
    Row(Modifier.fillMaxWidth().padding(top = top), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.vikiType.b2.copy(fontSize = 14.sp), color = c.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.vikiType.b2.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold), color = valueColor)
    }
}

