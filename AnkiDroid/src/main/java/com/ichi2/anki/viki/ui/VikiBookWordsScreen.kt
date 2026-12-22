// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书详情页（某一册的词表 + 按课次筛选 + 本册内搜索）。
// 入口在词书页每一行的「查词」：主区域点击仍然是加入/移出学习计划，查词单独走这个角标，不抢主操作。
package com.ichi2.anki.viki.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.viki.StudyDetail
import com.ichi2.anki.viki.VikiMastery
import com.ichi2.anki.viki.VikiStudy
import com.ichi2.anki.viki.VikiWordbook
import com.ichi2.anki.viki.Wordbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 词书详情：一册的所有词（可只看某个单元 / 某一课）+ 本册内搜索。
 *
 * @param onStartStudy 带上本册（或当前单元 / 课次 / 搜索命中的）词进学习会话
 * @param onStartQuiz 带上当前词表和课次筛选进小测设置页；不改学习计划与调度
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VikiBookWordsScreen(
    book: VikiBook,
    library: VikiLibrary?,
    onBack: () -> Unit,
    onStartStudy: (List<String>) -> Unit,
    onStartQuiz: (List<String>, VikiPlacementFilter?) -> Unit = { _, _ -> },
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    // 词书页进入练习/小测时本页会暂时离开组合；用 rememberSaveable 配合外层 SaveableStateProvider，
    // 返回时保留已选的搜索词 / 单元 / 课次筛选，不用重新选一遍。
    var query by rememberSaveable(book.code) { mutableStateOf("") }
    var unit by rememberSaveable(book.code) { mutableStateOf<Int?>(null) }
    var lesson by rememberSaveable(book.code) { mutableStateOf<Int?>(null) }
    // 点词条打开的只读预览（不动任何学习状态）
    var detail by remember(book.code) { mutableStateOf<String?>(null) }
    // 已收藏的词（任意词本），列表右侧 ☆ 的状态
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var favWords by remember { mutableStateOf(emptySet<String>()) }
    var wordbooks by remember { mutableStateOf(emptyList<Wordbook>()) }
    // 非空时打开「这个词收在哪几本」面板
    var pickFor by remember { mutableStateOf<VikiWord?>(null) }

    suspend fun reloadWordbooks() {
        val (words, books) =
            withContext(Dispatchers.IO) {
                VikiWordbook.allWords(ctx) to VikiWordbook.books(ctx)
            }
        favWords = words
        wordbooks = books
    }

    LaunchedEffect(Unit) { reloadWordbooks() }

    val all = remember(book.code, library) { library?.wordsOfBook(book.code).orEmpty() }
    val unitCounts = remember(book.code, library) { library?.unitCountsOfBook(book.code).orEmpty() }
    val unitBase = remember(book.code, library) { library?.unitBaseOfBook(book.code) ?: 1 }
    val lessonCounts =
        remember(book.code, unit, library) {
            unit?.let { library?.lessonCountsOfBook(book.code, it).orEmpty() }.orEmpty()
        }

    val hits =
        remember(query, unit, lesson, book.code, library) {
            when {
                query.isNotBlank() -> library?.searchInBook(query, book.code).orEmpty()
                else -> library?.wordsOfBook(book.code, unit, lesson).orEmpty()
            }
        }
    val quizPlacement =
        when {
            query.isNotBlank() -> VikiPlacementFilter(book.code)
            unit != null -> VikiPlacementFilter(book.code, unit, lesson)
            else -> VikiPlacementFilter(book.code)
        }

    // 每行的掌握档：一次 prefs 读全表（VikiMastery.levels 内部只读一次 all），别在 item 里逐个取
    var levels by remember(book.code) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(hits) {
        val words = hits.map { it.word }
        levels = withContext(Dispatchers.IO) { VikiMastery.levels(ctx, words) }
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
        Spacer(Modifier.height(8.dp))
        VikiPageHeader(
            title = book.title,
            onBack = onBack,
            // 2026-12-07 统一：副标统一走页头的 B2 13.5 + text-2（原来单独一行 15sp，档位表里没有 15）
            subtitle = "${all.size} 个词 · 已学 ${book.learned} 个词",
        )
        Spacer(Modifier.height(dims.cardGap))
        VikiSearchField(
            value = query,
            onValueChange = { input ->
                query = input
                // 一旦开始搜，课次筛选让位：搜索始终覆盖整本
                if (input.isNotEmpty()) {
                    unit = null
                    lesson = null
                }
            },
            placeholder = "只在这本里搜",
        )

        // 只有真正分了单元的书才显示单元筛选
        if (unitCounts.size > 1 && query.isBlank()) {
            Spacer(Modifier.height(dims.space8))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    UnitChip(
                        label = "全部 ${all.size}",
                        selected = unit == null,
                        onClick = {
                            unit = null
                            lesson = null
                        },
                    )
                }
                items(unitCounts) { (u, n) ->
                    UnitChip(
                        label = "${unitLabel(u, unitBase)} · $n",
                        selected = unit == u,
                        onClick = {
                            unit = u
                            lesson = null
                        },
                    )
                }
            }
        }

        // 选中单元后、且该单元确实有课次级数据，才出现第二排课次胶囊
        if (unit != null && query.isBlank() && lessonCounts.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            val unitTotal = unitCounts.firstOrNull { it.first == unit }?.second ?: hits.size
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    UnitChip(
                        label = "整个单元 · $unitTotal",
                        selected = lesson == null,
                        onClick = { lesson = null },
                    )
                }
                items(lessonCounts) { (l, n) ->
                    UnitChip(
                        label = "${lessonLabel(l)} · $n",
                        selected = lesson == l,
                        onClick = { lesson = l },
                    )
                }
            }
        }

        Spacer(Modifier.height(11.dp))
        // 规模卡通栏：当前筛选（全书 / 单元 / 课 / 搜索）自报规模；练与小测两条路统一收在底部动作条（UI_SPEC §6.2.1）
        VikiCard(modifier = Modifier.fillMaxWidth(), contentPaddingH = 15.dp, contentPaddingV = 11.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        query.isNotBlank() -> "找到 ${hits.size} 个词"
                        unit != null && lesson != null ->
                            "${unitLabel(unit!!, unitBase)} · ${lessonLabel(lesson!!)} · ${hits.size} 个词"
                        unit != null -> "${unitLabel(unit!!, unitBase)} · ${hits.size} 个词"
                        else -> "全书 ${all.size} 个词"
                    },
                    style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text("点词看释义", style = MaterialTheme.vikiType.t12, color = colors.textTertiary, maxLines = 1)
            }
        }
        Spacer(Modifier.height(11.dp))

        if (hits.isEmpty()) {
            VikiEmptyState(
                icon = VikiIcons.search,
                title =
                    when {
                        query.isNotBlank() -> "这本里没有「$query」"
                        all.isEmpty() -> "这一册还没有词"
                        unit != null && lesson != null -> "这一课还没有词"
                        else -> "这个单元还没有词"
                    },
                desc =
                    when {
                        query.isNotBlank() -> "换个拼写或中文释义再搜，也可以去词书页搜全部词书"
                        unit != null && lesson != null -> "选「整个单元」或换个单元看看"
                        else -> "换个单元看看"
                    },
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        }
        // v15 词表：一张大白卡 + 词条细分隔线（不再一词一卡）
        val listShape = RoundedCornerShape(dims.cardCorner)
        // v3.0：去掉实色厚纸片近层，只留柔和环境阴影 + 1dp 淡描边
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(5.dp, listShape, clip = false, ambientColor = colors.shadowSoft, spotColor = colors.shadowSoft)
                .clip(listShape)
                .background(colors.surface)
                .border(BorderStroke(dims.border, colors.outline), listShape)
                .padding(horizontal = 18.dp),
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(hits, key = { _, it -> "${it.bookCode}-${it.word}" }) { index, word ->
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            // 左半区：点开只读预览（不动学习状态）
                            Column(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .clickable { detail = word.word }
                                        .padding(vertical = 15.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        word.word,
                                        style = MaterialTheme.vikiType.t20,
                                        color = colors.textPrimary,
                                        modifier = Modifier.alignByBaseline(),
                                    )
                                    val rowIpa = remember(word.word, library) { library?.entryOf(word.word)?.ipa.orEmpty() }
                                    if (rowIpa.isNotBlank()) {
                                        Text(
                                            rowIpa,
                                            style = MaterialTheme.vikiType.t135,
                                            color = colors.textTertiary,
                                            maxLines = 1,
                                            modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false).alignByBaseline(),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    listOf(word.pos, word.cn).filter { it.isNotBlank() }.joinToString(" "),
                                    style = MaterialTheme.vikiType.t135,
                                    color = colors.textSecondary,
                                    // 词库里有超长释义（through / decide），单行会硬切，按规范整词折行
                                    maxLines = 2,
                                )
                            }
                            // 设计稿这一页不放掌握档角标（会把释义行挤到截断），掌握程度统一去报告页看
                            // 右侧：快速收词，独立 56dp 点击区（2026-12-09 批 2：52 → 56，回复 §附录 D）
                            val saved = favWords.contains(word.word.trim().lowercase())
                            Box(
                                contentAlignment = Alignment.CenterEnd,
                                modifier =
                                    Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        // 轻点 / 长按都打开选词本抽屉（2026-12-19 用户反馈：不再直接收进默认词本）
                                        .combinedClickable(
                                            onClick = { pickFor = word },
                                            onLongClick = { pickFor = word },
                                        ),
                            ) {
                                Icon(
                                    if (saved) VikiIcons.starFilled else VikiIcons.star,
                                    contentDescription = if (saved) "已收藏" else "收藏",
                                    tint = if (saved) colors.primary else colors.textTertiary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        if (index != hits.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline.copy(alpha = 0.7f)))
                        }
                    }
                }
                item { Spacer(Modifier.height(dims.space24)) }
            }
        }

        // 同一批词的两条练法：主按钮学习，次按钮小测（UI_SPEC §6.2.1，统一贴底动作条）
        val wholeBook = query.isBlank() && unit == null
        VikiPracticeActionBar(
            primaryText = if (wholeBook) "练这本 ${all.size} 个词" else "练这 ${hits.size} 个词",
            onPrimary = { onStartStudy(hits.map { it.word }) },
            secondaryText = if (wholeBook) "小测这 ${all.size} 个词" else "小测这 ${hits.size} 个词",
            // 始终把当前命中的整批词带进小测：小测页用它做「本页 N 词」范围（不按是否学过筛），
            // 19 词按每组 ≤10 题分组；课次筛选继续带上，作为可在小测页调整的初始过滤。
            onSecondary = { onStartQuiz(hits.map { it.word }, quizPlacement) },
            enabled = hits.isNotEmpty(),
        )
        Spacer(Modifier.height(dims.space8))

        detail?.let { shown ->
            WordDetailSheet(
                word = shown,
                bookCode = book.code,
                library = library,
                onDismiss = { detail = null },
            )
        }

        pickFor?.let { w ->
            WordbookPickerSheet(
                word = w.word,
                pos = w.pos,
                cn = w.cn,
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
                        reloadWordbooks()
                    }
                },
                onCreateAndAdd = { name ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val book = VikiWordbook.create(ctx, name)
                            VikiWordbook.toggle(ctx, book.id, w.word, w.cn, w.pos, w.bookCode)
                        }
                        reloadWordbooks()
                    }
                },
                onDismiss = { pickFor = null },
            )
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
            style = MaterialTheme.vikiType.t16,
            color = if (selected) Color.White else colors.textPrimary,
        )
    }
}

/**
 * 词条只读预览（底部面板）：配图、音标、释义、例句、发音（整词 → 音节 → 整词）、所属课次。
 * 刻意不放「认识 / 不认识」这类按钮：这里只看不判，学习与调度仍然只发生在学习卡里。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun WordDetailSheet(
    word: String,
    bookCode: String?,
    library: VikiLibrary?,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val entry = remember(word, library) { library?.entryOf(word) }
    val unitBase = remember(bookCode, library) { bookCode?.let { library?.unitBaseOfBook(it) } ?: 1 }
    val bookTitle = remember(bookCode, library) { bookCode?.let { library?.bookTitle(it) } }
    val placement = remember(word, bookCode, library) { bookCode?.let { library?.placementOfWord(it, word) } }
    val unit = placement?.unit
    val lesson = placement?.lesson
    val speaker = rememberVikiSpeaker()
    val syllableText = entry?.syllable.orEmpty()
    val chunks =
        remember(word, syllableText) {
            if (syllableText.isBlank()) emptyList() else splitSyllableChunks(word, syllableText)
        }
    var bitmap by remember(word) { mutableStateOf<ImageBitmap?>(null) }
    // 词性/释义、例句、三字段：词库资产只有「单个 pos+cn、1 条例句」，所以按词回 note 取整条，
    // 用和学习卡背面同一套字段；note 缺内容才回落到资产。
    var detail by remember(word, bookCode) { mutableStateOf(StudyDetail()) }
    LaunchedEffect(word, bookTitle) { detail = VikiStudy.detailOf(word, bookTitle) }

    // 词图优先用当前学习 note 的第 7 字段（与学习卡背面同源），note 没有图才回落资产；
    // 否则 search 全库首条同名词条会把 2292.webp 这类旧图顶上来，和词卡/跟读对不上。
    LaunchedEffect(word, entry, detail.image) {
        val names = listOf(detail.image, entry?.image.orEmpty()).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        bitmap = null
        for (name in names) {
            val loaded =
                runCatching {
                    val dir = CollectionManager.withCol { media.dir }
                    val file = File(dir, name)
                    withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
                }.getOrNull()
            if (loaded != null) {
                bitmap = loaded
                break
            }
        }
    }

    // 只读卡一开就是全展开：默认允许半展开时，按一次返回只会缩到半屏，得按两次才关，
    // 跟「按返回 = 关掉这个浮层」的直觉不符。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.background,
        shape = VikiSheetShape,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dims.screenEdge)
                    .padding(bottom = dims.space24)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dims.space12),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    word,
                    style = MaterialTheme.vikiType.t30.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.primarySoft)
                            .clickable { speaker.speakWordThenSyllables(word, syllableText, force = true) },
                ) {
                    Icon(VikiIcons.speaker, contentDescription = "朗读", tint = colors.primaryDark, modifier = Modifier.size(22.dp))
                }
            }

            val ipa = entry?.ipa.orEmpty()
            if (ipa.isNotBlank()) {
                Text(ipa, style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Normal), color = colors.textSecondary)
            }
            // 词图独立挂在单词头下，明确是「这个词的图」，不再塞进第一条例句卡冒充句图
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "单词配图",
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.exampleBg)
                            .border(1.dp, colors.outline, RoundedCornerShape(18.dp)),
                )
            }
            // 只有包里真的有该词的分片音频、且分片数与库里的拼写段数一致时才显示胶囊；
            // 短语/缩写/单音节词只做整词，这里保持隐形，避免点了没声音。
            val syllableAudio = remember(word) { speaker.syllableCount(word) }
            if (chunks.size >= 2 && syllableAudio == chunks.size) {
                // 点单个音节只读这一个片段，点上方喇叭才走「整词 → 音节 → 整词」
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(dims.space8),
                    verticalArrangement = Arrangement.spacedBy(dims.space4),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "音节",
                        style = MaterialTheme.vikiType.t16,
                        color = colors.textSecondary,
                    )
                    chunks.forEachIndexed { idx, chunk ->
                        Text(
                            chunk,
                            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.ExtraBold),
                            color = colors.yellowDark,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.yellowBg)
                                    .clickable { speaker.speakSyllable(chunk, word, idx) }
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // 释义：note 里有词性 + 中文就按词性分行（和学习卡背面同一个组件），没有才回落到资产的一行
            // 存量 note 可能只录了词库完整义项里的一个子项（如 fine 只有「罚款」），
            // 与学习卡/回炉卡共用 richerLibraryMeaning，按词库完整义项补全后再显示。
            // 弹层比整页窄，用 compact 档（20sp / 26dp 药丸）避免长释义把最后一个词劈成两行（见 UI_SPEC 附录 P.6）
            val (sensePos, senseCn) =
                remember(detail, entry, word, library) {
                    val rawPos = detail.pos.ifBlank { entry?.pos.orEmpty() }
                    val rawCn = detail.cn.ifBlank { entry?.cn.orEmpty() }
                    VikiStudy.richerLibraryMeaning(library, word, cn = rawCn, pos = rawPos)
                }
            if (sensePos.isNotBlank() || senseCn.isNotBlank()) {
                VikiSenseBlock(pos = sensePos, cn = senseCn, compact = true)
            }

            // 词形 / 常搭配 / 易混：与学习卡背面同一套口径（标签 56dp + 奶黄小卡），没有就整块不显示
            // note 缺字段时回落到资产（viki_library 的 fo/co/cf，2026-12-07 起与词库同步）
            val phraseRows =
                listOf(
                    "词形" to parseSheetPhrases(detail.form.ifBlank { entry?.form.orEmpty() }),
                    "常搭配" to parseSheetPhrases(detail.collocation.ifBlank { entry?.collocation.orEmpty() }),
                    "易混" to parseSheetPhrases(detail.confusable.ifBlank { entry?.confusable.orEmpty() }),
                ).filter { it.second.isNotEmpty() }
            if (phraseRows.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    phraseRows.forEach { (label, items) ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                label,
                                style = MaterialTheme.vikiType.t135,
                                color = colors.textTertiary,
                                modifier = Modifier.width(56.dp).padding(top = 9.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items.forEach { item ->
                                    val chipShape = RoundedCornerShape(12.dp)
                                    Column(
                                        modifier =
                                            Modifier
                                                .clip(chipShape)
                                                .background(colors.yellowBg)
                                                .padding(horizontal = 11.dp, vertical = 7.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                item.en,
                                                style =
                                                    MaterialTheme.vikiType.t16.copy(lineHeight = 21.sp, fontWeight = FontWeight.Bold),
                                                color = colors.textPrimary,
                                            )
                                            // 和学习卡背面一致：每条英文后面带小喇叭，点哪条读哪条
                                            Box(
                                                Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .clickable { speaker.speakSentence(item.en) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    VikiIcons.speaker,
                                                    contentDescription = "朗读 ${item.en}",
                                                    tint = colors.primaryDark,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        if (item.cn.isNotBlank()) {
                                            Text(
                                                item.cn,
                                                style =
                                                    MaterialTheme.vikiType.t12.copy(lineHeight = 17.sp),
                                                color = colors.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 例句：note 的 ExampleEn/ExampleCn 换行分隔，最多 3 条；词图已上移到单词头下，例句卡不再挂图
            val sheetExamples =
                parseSheetExamples(
                    detail.exampleEn.ifBlank { entry?.sent.orEmpty() },
                    detail.exampleCn.ifBlank { entry?.sentCn.orEmpty() },
                )
            sheetExamples.forEach { example ->
                VikiExampleCard(
                    en = example.first,
                    cn = example.second,
                    word = word,
                    onSpeak = { speaker.speakSentence(example.first) },
                    image = null,
                )
            }

            // 英文释义不显示：学习卡背面没有这块，只读卡与卡背严格对齐（2026-12-07）
            Spacer(Modifier.height(dims.space4))
            if (bookTitle != null) {
                Text(
                    buildString {
                        append("收录于《$bookTitle》")
                        unit?.let { append(" · ${unitLabel(it, unitBase)}") }
                        if (unit != null && lesson != null && lesson > 0) append(" · ${lessonLabel(lesson)}")
                    },
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textTertiary,
                )
            }
            Text(
                "只读预览，不改变学习进度",
                style = MaterialTheme.vikiType.t135,
                color = colors.textTertiary,
            )
        }
    }
}

/**
 * 「这个词收在哪几本」浮层：沿用 v15-sheet-book 的暖米白贴底 sheet 风格。
 * 一本一张圆角卡，点整行切换；顶部可原位展开「新建词本」，创建后自动收藏当前词并留在本浮层。
 * 只写词本，不改学习计划与调度。
 */
@Composable
internal fun WordbookPickerSheet(
    word: String,
    pos: String,
    cn: String,
    books: List<Wordbook>,
    onToggle: (String) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    fun defaultNewName(): String {
        val used = books.map { it.name.trim() }.toSet()
        if (used.isEmpty()) return "我的词本"
        var n = books.size + 1
        while ("词本 $n" in used) n++
        return "词本 $n"
    }

    fun submitCreate() {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        onCreateAndAdd(clean)
        creating = false
        newName = ""
    }
    VikiBottomSheet(onDismissRequest = onDismiss, showHandle = false, showOutline = false) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "收进词本",
                        style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "可同时收进多本 · 不影响学习进度",
                        style = MaterialTheme.vikiType.t135,
                        color = colors.textTertiary,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(BorderStroke(1.dp, colors.outline), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(VikiIcons.close, contentDescription = "关闭", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.highlight)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    word,
                    style = MaterialTheme.vikiType.t24.copy(fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOf(posCn(pos), cn).filter { it.isNotBlank() }.joinToString(" "),
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (creating) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.outlineStrong), RoundedCornerShape(18.dp))
                            .padding(14.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "新建词本",
                            style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "将自动收藏「$word」",
                            style = MaterialTheme.vikiType.t12,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(20) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("比如：易错形容词", style = MaterialTheme.vikiType.t16, color = colors.textTertiary) },
                        textStyle = MaterialTheme.vikiType.t18,
                        shape = RoundedCornerShape(16.dp),
                        singleLine = true,
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = colors.blueBorder,
                                focusedBorderColor = colors.outlineStrong,
                                unfocusedContainerColor = colors.surface,
                                focusedContainerColor = colors.surface,
                                cursorColor = colors.primary,
                            ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitCreate() }),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PickerSheetButton(
                            text = "取消",
                            onClick = {
                                creating = false
                                newName = ""
                            },
                            primary = false,
                            modifier = Modifier.weight(1f),
                        )
                        PickerSheetButton(
                            text = "创建并收藏",
                            onClick = { submitCreate() },
                            enabled = newName.isNotBlank(),
                            modifier = Modifier.weight(1.4f),
                        )
                    }
                }
            } else {
                val createShape = RoundedCornerShape(16.dp)
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(createShape)
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.blueBorder), createShape)
                            .clickable {
                                newName = defaultNewName()
                                creating = true
                            }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.blueBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(VikiIcons.plus, contentDescription = null, tint = colors.blueDark, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "新建词本",
                        style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "创建并收藏",
                        style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                        color = colors.blueDark,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (books.isEmpty()) {
                Text(
                    "还没有词本，点上方「新建词本」创建一本。",
                    style = MaterialTheme.vikiType.t135,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            }
            books.forEachIndexed { index, b ->
                val inBook = b.words.any { it.word.trim().equals(word.trim(), ignoreCase = true) }
                val rowShape = RoundedCornerShape(16.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(if (inBook) colors.highlight else colors.surface)
                            .border(BorderStroke(1.dp, if (inBook) colors.outlineStrong else colors.outline), rowShape)
                            .clickable { onToggle(b.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (inBook) colors.primarySoft else colors.blueBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            VikiIcons.book,
                            contentDescription = null,
                            tint = if (inBook) colors.primary else colors.blue,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            b.name,
                            style = MaterialTheme.vikiType.t18.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${b.words.size} 个词",
                            style = MaterialTheme.vikiType.t12,
                            color = colors.textTertiary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier =
                            Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (inBook) colors.primarySoft else colors.neutralSoft.copy(alpha = 0.55f))
                                .border(BorderStroke(1.dp, if (inBook) colors.outlineStrong else colors.outline), RoundedCornerShape(99.dp))
                                .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (inBook) "✓ 已收藏" else "＋ 收藏",
                            style = MaterialTheme.vikiType.t135.copy(fontWeight = FontWeight.Bold),
                            color = if (inBook) colors.primaryDark else colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
                if (index != books.lastIndex) {
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            PickerSheetButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 本浮层底部/表单用的 56dp 药丸按钮：主操作实心暖橙渐变，次操作浅底细边。 */
@Composable
private fun PickerSheetButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.vikiColors
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier =
            modifier
                .height(56.dp)
                .clip(shape)
                .background(
                    when {
                        !enabled -> Brush.verticalGradient(listOf(c.neutralSoft, c.neutralSoft))
                        primary -> Brush.verticalGradient(listOf(c.primaryLight, c.primary))
                        else ->
                            Brush.verticalGradient(
                                listOf(c.neutralSoft.copy(alpha = 0.55f), c.neutralSoft.copy(alpha = 0.55f)),
                            )
                    },
                ).border(BorderStroke(1.dp, if (primary && enabled) Color.Transparent else c.outline), shape)
                .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.vikiType.t16.copy(fontWeight = FontWeight.Bold),
            color =
                when {
                    !enabled -> c.textQuaternary
                    primary -> Color.White
                    else -> c.textSecondary
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 只读卡里三字段的一条：英文（或形态）+ 中文 */
private data class SheetPhrase(
    val en: String,
    val cn: String,
)

/** 与学习卡背面同一套解析：`watches::第三人称单数` 按行一条，没写 `::` 就整行当英文 */
private fun parseSheetPhrases(raw: String): List<SheetPhrase> =
    raw.split('\n').mapNotNull { line ->
        val text = line.trim()
        if (text.isEmpty()) return@mapNotNull null
        val idx = text.indexOf("::")
        if (idx <= 0) SheetPhrase(text, "") else SheetPhrase(text.substring(0, idx).trim(), text.substring(idx + 2).trim())
    }

/** 只读卡的例句：英文/中文按行一一对应，最多 3 条（与学习卡同一口径，老的单行数据天然兼容） */
private fun parseSheetExamples(
    en: String,
    cn: String,
): List<Pair<String, String>> {
    val ens = en.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    val cns = cn.split('\n').map { it.trim() }
    return ens.mapIndexed { i, e -> e to (cns.getOrNull(i) ?: "") }.take(3)
}
