// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词书详情页（某一册的词表 + 按课次筛选 + 本册内搜索）。
// 入口在词书页每一行的「查词」：主区域点击仍然是加入/移出学习计划，查词单独走这个角标，不抢主操作。
package com.ichi2.anki.viki.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.viki.VikiWordbook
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
    LaunchedEffect(Unit) {
        favWords = withContext(Dispatchers.IO) { VikiWordbook.allWords(ctx) }
    }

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
                        // 左半区：点开只读预览（不动学习状态）
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .clickable { detail = word.word }
                                    .padding(vertical = 4.dp),
                        ) {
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
                        // 右半区：收进「我的词本」。整块 56dp 独立点击区，和左区互不抢
                        val saved = favWords.contains(word.word.trim().lowercase())
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        scope.launch {
                                            val next =
                                                withContext(Dispatchers.IO) {
                                                    toggleFavorite(ctx, word)
                                                    VikiWordbook.allWords(ctx)
                                                }
                                            favWords = next
                                        }
                                    },
                        ) {
                            Text(
                                if (saved) "★" else "☆",
                                style = MaterialTheme.vikiType.caption.copy(fontSize = 24.sp),
                                color = if (saved) colors.primary else colors.textTertiary,
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(dims.space24)) }
        }

        detail?.let { shown ->
            WordDetailSheet(
                word = shown,
                book = book,
                library = library,
                unitBase = unitBase,
                onDismiss = { detail = null },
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordDetailSheet(
    word: String,
    book: VikiBook,
    library: VikiLibrary?,
    unitBase: Int,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.vikiColors
    val dims = MaterialTheme.vikiDimens
    val entry = remember(word, library) { library?.entryOf(word) }
    val unit = remember(word, book.code, library) { library?.unitOfWord(book.code, word) }
    val speaker = rememberVikiSpeaker()
    val syllableText = entry?.syllable.orEmpty()
    val chunks =
        remember(word, syllableText) {
            if (syllableText.isBlank()) emptyList() else splitSyllableChunks(word, syllableText)
        }
    var bitmap by remember(word) { mutableStateOf<ImageBitmap?>(null) }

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

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.background) {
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
                    style = MaterialTheme.vikiType.wordMedium.copy(fontSize = 40.sp, fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.primarySoft)
                            .clickable { speaker.speakWordThenSyllables(word, syllableText, force = true) },
                ) {
                    Text("🔊", style = MaterialTheme.vikiType.caption.copy(fontSize = 22.sp))
                }
            }

            val ipa = entry?.ipa.orEmpty()
            if (ipa.isNotBlank()) {
                Text(ipa, style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp), color = colors.textSecondary)
            }
            if (chunks.size >= 2) {
                Text(
                    "音节 " + chunks.joinToString(" · "),
                    style = MaterialTheme.vikiType.caption.copy(fontSize = 18.sp),
                    color = colors.primaryDark,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { speaker.speakWordThenSyllables(word, syllableText, force = true) }
                            .padding(vertical = 4.dp),
                )
            }

            val headLine =
                listOfNotNull(entry?.pos?.takeIf { it.isNotBlank() }, entry?.cn?.takeIf { it.isNotBlank() })
                    .joinToString("  ")
            if (headLine.isNotBlank()) {
                Text(headLine, style = MaterialTheme.vikiType.exampleCn.copy(fontSize = 24.sp), color = colors.textPrimary)
            }

            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .clip(RoundedCornerShape(20.dp)),
                )
            }

            val sent = entry?.sent.orEmpty()
            if (sent.isNotBlank()) {
                Text(sent, style = MaterialTheme.vikiType.exampleEn.copy(fontSize = 20.sp), color = colors.textPrimary)
                val sentCn = entry?.sentCn.orEmpty()
                if (sentCn.isNotBlank()) {
                    Text(sentCn, style = MaterialTheme.vikiType.exampleCn.copy(fontSize = 18.sp), color = colors.textSecondary)
                }
            }

            val en = entry?.en.orEmpty()
            if (en.isNotBlank()) {
                Text(en, style = MaterialTheme.vikiType.caption.copy(fontSize = 16.sp), color = colors.textTertiary)
            }

            Spacer(Modifier.height(dims.space4))
            Text(
                buildString {
                    append("收录于《${book.title}》")
                    unit?.let { append(" · ${unitLabel(it, unitBase)}") }
                },
                style = MaterialTheme.vikiType.caption.copy(fontSize = 14.sp),
                color = colors.textTertiary,
            )
            Text(
                "只读预览，不改变学习进度",
                style = MaterialTheme.vikiType.caption.copy(fontSize = 13.sp),
                color = colors.textTertiary,
            )
        }
    }
}

/**
 * 收藏 / 取消收藏单个词：已经在任一词本里就减掉，否则收进上次用过的那本；
 * 一本都没有时建一本「我的收藏」。只写词本，不改学习计划与调度。
 */
private fun toggleFavorite(
    ctx: Context,
    word: VikiWord,
) {
    val key = word.word.trim().lowercase()
    val existing = VikiWordbook.books(ctx).firstOrNull { b -> b.words.any { it.word.trim().lowercase() == key } }
    if (existing != null) {
        VikiWordbook.removeWord(ctx, existing.id, word.word)
        return
    }
    val books = VikiWordbook.books(ctx)
    val remembered = VikiWordbook.lastBookId(ctx)
    val target =
        books.firstOrNull { it.id == remembered }?.id
            ?: books.firstOrNull()?.id
            ?: VikiWordbook.create(ctx, "我的收藏").id
    VikiWordbook.toggle(ctx, target, word.word, word.cn, word.pos, word.bookCode)
}
