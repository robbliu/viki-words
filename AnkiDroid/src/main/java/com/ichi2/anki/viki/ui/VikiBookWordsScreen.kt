// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书详情页（某一册的词表 + 按课次筛选 + 本册内搜索）。
// 入口在词书页每一行的「查词」：主区域点击仍然是加入/移出学习计划，查词单独走这个角标，不抢主操作。
package com.ichi2.anki.viki.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

    val hits =
        remember(query, unit, book.code, library) {
            when {
                query.isNotBlank() -> library?.searchInBook(query, book.code).orEmpty()
                else -> library?.wordsOfBook(book.code, unit).orEmpty()
            }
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
        Spacer(Modifier.height(4.dp))
        VikiPageHeader(
            title = book.title,
            onBack = onBack,
        )
        // v15：副标题单独一行、页面左边距对齐、15sp（不再塞在标题旁）
        Text(
            "${all.size} 个词 · 已学 ${book.learned} 个",
            style = MaterialTheme.vikiType.b1.copy(fontSize = 15.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
        )
        VikiSearchField(
            value = query,
            onValueChange = { input ->
                query = input
                // 一旦开始搜，课次筛选让位：搜索始终覆盖整本
                if (input.isNotEmpty()) unit = null
            },
            placeholder = "只在这本里搜",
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

        Spacer(Modifier.height(11.dp))
        // 两格：左白卡自报规模，右主按钮一键练这本（§9.3）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dims.cardGap)) {
            VikiCard(modifier = Modifier.weight(1f), contentPaddingH = 15.dp, contentPaddingV = 12.dp) {
                Text(
                    when {
                        query.isNotBlank() -> "找到 ${hits.size} 个词"
                        unit != null -> "${unitLabel(unit!!, unitBase)} · ${hits.size} 个词"
                        else -> "全书 ${all.size} 个词"
                    },
                    style = MaterialTheme.vikiType.b1.copy(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold),
                    color = colors.textPrimary,
                )
                Text("点词看释义", style = MaterialTheme.vikiType.b3, color = colors.textTertiary, maxLines = 1)
            }
            Box(Modifier.weight(1f).height(58.dp)) {
                VikiCompactButton(
                    text = if (query.isBlank() && unit == null) "练这本 ${all.size} 个" else "练这 ${hits.size} 个",
                    onClick = { onStartStudy(hits.map { it.word }) },
                    enabled = hits.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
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
                        else -> "这个单元还没有词"
                    },
                desc = if (query.isNotBlank()) "换个拼写或中文释义再搜，也可以去词书页搜全部词书" else "换个单元看看",
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        }
        // v15 词表：一张大白卡 + 词条细分隔线（不再一词一卡）
        val listShape = RoundedCornerShape(dims.cardCorner)
        Box(Modifier.fillMaxSize().padding(bottom = dims.shadowOffset)) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(y = dims.shadowOffset)
                    .clip(listShape)
                    .background(colors.shadowHard),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .shadow(10.dp, listShape, clip = false, ambientColor = colors.shadowSoft, spotColor = colors.shadowSoft)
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
                                            style = MaterialTheme.vikiType.h4.copy(fontSize = 20.sp),
                                            color = colors.textPrimary,
                                        )
                                        val rowIpa = remember(word.word, library) { library?.entryOf(word.word)?.ipa.orEmpty() }
                                        if (rowIpa.isNotBlank()) {
                                            Text(
                                                rowIpa,
                                                style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
                                                color = colors.textTertiary,
                                                maxLines = 1,
                                                modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        listOf(word.pos, word.cn).filter { it.isNotBlank() }.joinToString(" "),
                                        style = MaterialTheme.vikiType.b2.copy(fontSize = 13.5.sp),
                                        color = colors.textSecondary,
                                        // 词库里有超长释义（through / decide），单行会硬切，按规范整词折行
                                        maxLines = 2,
                                    )
                                }
                                // 设计稿这一页不放掌握档角标（会把释义行挤到截断），掌握程度统一去报告页看
                                // 右侧：快速收词，独立 52dp 点击区
                                val saved = favWords.contains(word.word.trim().lowercase())
                                Box(
                                    contentAlignment = Alignment.CenterEnd,
                                    modifier =
                                        Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (saved) {
                                                    pickFor = word
                                                } else {
                                                    scope.launch {
                                                        withContext(Dispatchers.IO) { quickCollect(ctx, word) }
                                                        reloadWordbooks()
                                                    }
                                                }
                                            },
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
                                Box(Modifier.fillMaxWidth().height(1.2.dp).background(colors.outline.copy(alpha = 0.75f)))
                            }
                        }
                    }
                    item { Spacer(Modifier.height(dims.space24)) }
                }
            }
        }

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
            style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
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
    val unit = remember(word, bookCode, library) { bookCode?.let { library?.unitOfWord(it, word) } }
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

    LaunchedEffect(word, entry) {
        val name = entry?.image.orEmpty()
        if (name.isBlank()) return@LaunchedEffect
        bitmap =
            runCatching {
                val dir = CollectionManager.withCol { media.dir }
                val file = File(dir, name)
                withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
            }.getOrNull()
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
                    style = MaterialTheme.vikiType.wordMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold),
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
                Text(ipa, style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp), color = colors.textSecondary)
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
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                        color = colors.textSecondary,
                    )
                    chunks.forEachIndexed { idx, chunk ->
                        Text(
                            chunk,
                            style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold),
                            color = colors.yellowDark,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.yellowBg)
                                    .border(BorderStroke(1.2.dp, colors.yellowBorder), RoundedCornerShape(10.dp))
                                    .clickable { speaker.speakSyllable(chunk, word, idx) }
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // 释义：note 里有词性 + 中文就按词性分行（和学习卡背面同一个组件），没有才回落到资产的一行
            // 弹层比整页窄，用 compact 档（20sp / 26dp 药丸）避免长释义把最后一个词劈成两行（见 UI_SPEC 附录 P.6）
            val sensePos = detail.pos.ifBlank { entry?.pos.orEmpty() }
            val senseCn = detail.cn.ifBlank { entry?.cn.orEmpty() }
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
                                style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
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
                                                .border(BorderStroke(1.2.dp, colors.yellowBorder), chipShape)
                                                .padding(horizontal = 11.dp, vertical = 7.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                item.en,
                                                style =
                                                    MaterialTheme.vikiType.caption.copy(
                                                        fontSize = 16.sp,
                                                        lineHeight = 21.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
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
                                                    MaterialTheme.vikiType.caption.copy(
                                                        fontSize = 12.5.sp,
                                                        lineHeight = 17.sp,
                                                    ),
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

            // 例句：note 的 ExampleEn/ExampleCn 换行分隔，最多 3 条，第一条带配图；note 没有才用资产那一条
            val sheetExamples =
                parseSheetExamples(
                    detail.exampleEn.ifBlank { entry?.sent.orEmpty() },
                    detail.exampleCn.ifBlank { entry?.sentCn.orEmpty() },
                )
            sheetExamples.forEachIndexed { idx, example ->
                VikiExampleCard(
                    en = example.first,
                    cn = example.second,
                    word = word,
                    onSpeak = { speaker.speakSentence(example.first) },
                    image = if (idx == 0) bitmap else null,
                )
            }

            // 英文释义不显示：学习卡背面没有这块，只读卡与卡背严格对齐（2026-12-07）
            Spacer(Modifier.height(dims.space4))
            if (bookTitle != null) {
                Text(
                    buildString {
                        append("收录于《$bookTitle》")
                        unit?.let { append(" · ${unitLabel(it, unitBase)}") }
                    },
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
                    color = colors.textTertiary,
                )
            }
            Text(
                "只读预览，不改变学习进度",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
                color = colors.textTertiary,
            )
        }
    }
}

/**
 * 一键收词：收进「当前词本」（词书页 ▾ 记住的那本），没有就建一本「我的词本」。
 * 已经在任一词本里就不动；只写词本，不改学习计划与调度。
 */
internal fun quickCollect(
    ctx: Context,
    word: VikiWord,
) {
    val key = word.word.trim().lowercase()
    if (VikiWordbook.books(ctx).any { b -> b.words.any { it.word.trim().lowercase() == key } }) return
    val books = VikiWordbook.books(ctx)
    val remembered = VikiWordbook.lastBookId(ctx)
    val target =
        books.firstOrNull { it.id == remembered }?.id
            ?: books.firstOrNull()?.id
            ?: VikiWordbook.create(ctx, "我的词本").id
    VikiWordbook.toggle(ctx, target, word.word, word.cn, word.pos, word.bookCode)
}

/**
 * 「这个词收在哪几本」面板：一本一行，点一下切换，可同时收进多本。
 * 只写词本，不改学习计划与调度。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WordbookPickerSheet(
    word: VikiWord,
    books: List<Wordbook>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        shape = VikiSheetShape,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dims.cardPadding)
                    .padding(bottom = dims.space24),
        ) {
            Text(
                word.word,
                style = MaterialTheme.vikiType.caption.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(dims.space4))
            Text(
                "可同时收进多本词本，点一下切换；只影响收藏，不影响学习进度",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 13.5.sp),
                color = colors.textTertiary,
            )
            Spacer(Modifier.height(dims.space12))
            if (books.isEmpty()) {
                Text("还没有词本", style = MaterialTheme.vikiType.caption, color = colors.textSecondary)
            }
            books.forEach { b ->
                val inBook = b.words.any { it.word.trim().equals(word.word.trim(), ignoreCase = true) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(dims.buttonCorner))
                            .clickable { onToggle(b.id) }
                            .padding(horizontal = dims.space8, vertical = 14.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(b.name, style = MaterialTheme.vikiType.caption.copy(fontSize = 17.sp), color = colors.textPrimary)
                        Text("${b.words.size} 个词", style = MaterialTheme.vikiType.ratingHint, color = colors.textTertiary)
                    }
                    Text(
                        if (inBook) "✓ 已收" else "＋ 收进这",
                        style = MaterialTheme.vikiType.caption.copy(fontSize = 15.sp),
                        color = if (inBook) colors.primary else colors.textTertiary,
                    )
                }
            }
            Spacer(Modifier.height(dims.space8))
            Text(
                "完成",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp),
                color = colors.primary,
                modifier =
                    Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(dims.buttonCorner))
                        .clickable { onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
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
