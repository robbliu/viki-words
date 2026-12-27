// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：词库页数据层（schema 2）。
// 结构：学段（小学/初中/高中/大学）→ 体系（北京版/北师大版/百词斩词书）→ 词书 → 词条池。
// 词条池全库唯一（同一拼写只有一条），词书只记「本册包含哪些词条 + 书内顺序 + 课次」，
// 因此同一个词出现在多本书里也只有一张卡、一套进度。数据打进 res/raw 离线可用。
package com.ichi2.anki.viki.ui

import android.content.Context
import com.ichi2.anki.CollectionManager.withCol
import org.json.JSONArray
import org.json.JSONObject

/** 学段：顶层的四个 tab */
data class VikiStage(
    val id: String,
    val name: String,
)

/** 体系：挂在学段下面的一排（北京版 / 北师大版 / 百词斩词书） */
data class VikiSeries(
    val id: String,
    val name: String,
    val stageId: String,
)

/**
 * 一本词书。
 *
 * @param total 词条数（0 = 还没有词表，占位）
 * @param kind textbook = 教材分册，wordlist = 词书/考试词表
 * @param units 与 entries 等长的单元号（负数 = 补录未分单元）
 * @param lessons 与 entries 等长的课次号（单元内从 1 编号；0 = 未分课；空表 = 这本书没有课次级）
 */
data class VikiBook(
    val code: String,
    val name: String,
    val stageId: String,
    val seriesId: String,
    val kind: String,
    val total: Int,
    val learned: Int = 0,
    val deckNames: List<String> = emptyList(),
    val entries: List<Int> = emptyList(),
    val units: List<Int> = emptyList(),
    val lessons: List<Int> = emptyList(),
) {
    val imported: Boolean get() = deckNames.isNotEmpty() && total > 0

    val title: String get() = name

    val progress: Float get() = if (total <= 0) 0f else (learned.toFloat() / total).coerceIn(0f, 1f)

    /** lessons 与 entries 等长且至少有一个有效课次，才显示「第 N 课」这一级 */
    val hasLessons: Boolean get() = lessons.size == entries.size && lessons.any { it > 0 }
}

/**
 * 课次筛选：书 → 单元 → 课。unit = null 表示整本；lesson = null 表示整个单元；
 * lesson = 0 表示「未分课」；lesson > 0 表示单元内第几课。只用于词表展示与小测范围求交集，
 * 不写进学习计划或调度。
 */
data class VikiPlacementFilter(
    val bookCode: String,
    val unit: Int? = null,
    val lesson: Int? = null,
)

/** 词条（全库唯一）。搜索和卡片都从这里取正文。 */
data class VikiEntry(
    val word: String,
    val ipa: String,
    val cn: String,
    val pos: String,
    val en: String,
    val sent: String,
    val sentCn: String,
    val syllable: String,
    val image: String,
    /** 句级配图绑定：只有这一句英文与图片匹配；空串表示该词没有可用的句级配图 */
    val imageSentence: String = "",
    /** 词形（英文::标签，多行）——与 note 第 14 字段同口径，仅 note 缺失时兜底 */
    val form: String = "",
    /** 常搭配（英文::中文，多行） */
    val collocation: String = "",
    /** 易混（英文::中文，多行） */
    val confusable: String = "",
)

/** 一条命中：词条 + 它出现在哪些书里 */
data class VikiWord(
    val word: String,
    val cn: String,
    val pos: String,
    /** 主要归属（第一本） */
    val bookCode: String,
    /** 出现的全部词书 */
    val bookCodes: List<String> = listOf(bookCode),
)

data class VikiLibrary(
    val stages: List<VikiStage>,
    val series: List<VikiSeries>,
    val books: List<VikiBook>,
    val entries: List<VikiEntry>,
    /** 兼容旧逻辑的展平词表：一本书一行（同词跨书会重复，用词拼写去重） */
    val words: List<VikiWord>,
) {
    private val booksByCode by lazy { books.associateBy { it.code } }

    /** 拼写（小写）→ 词条正文，只读预览面板用 */
    private val entriesByWord by lazy {
        val map = HashMap<String, VikiEntry>(entries.size)
        entries.forEach { e ->
            val key = e.word.trim().lowercase()
            if (key.isNotEmpty()) map.putIfAbsent(key, e)
        }
        map
    }

    fun entryOf(word: String): VikiEntry? = entriesByWord[word.trim().lowercase()]

    fun bookOf(code: String): VikiBook? = booksByCode[code]

    private fun lessonAt(
        book: VikiBook,
        index: Int,
    ): Int = if (book.lessons.size == book.entries.size) book.lessons.getOrElse(index) { 0 } else 0

    /** 某本册里这个词的原始课次号；书不分课或查不到返回 null */
    fun unitOfWord(
        bookCode: String,
        word: String,
    ): Int? {
        val book = booksByCode[bookCode] ?: return null
        if (book.units.size != book.entries.size) return null
        val key = word.trim().lowercase()
        book.entries.forEachIndexed { i, idx ->
            val e = entries.getOrNull(idx) ?: return@forEachIndexed
            if (e.word.trim().lowercase() == key) return book.units[i]
        }
        return null
    }

    /** 某本册里这个词的落点（单元 + 课次，0 = 未分课）；查不到返回 null */
    fun placementOfWord(
        bookCode: String,
        word: String,
    ): VikiPlacementFilter? {
        val book = booksByCode[bookCode] ?: return null
        val key = word.trim().lowercase()
        book.entries.forEachIndexed { i, idx ->
            val e = entries.getOrNull(idx) ?: return@forEachIndexed
            if (e.word.trim().lowercase() == key) {
                val unit = if (book.units.size == book.entries.size) book.units[i] else null
                return VikiPlacementFilter(bookCode, unit, if (unit == null) null else lessonAt(book, i))
            }
        }
        return null
    }

    /** 当前筛选在界面上怎么读：七年级上 · 第 2 单元 · 第 3 课 */
    fun placementLabel(filter: VikiPlacementFilter): String {
        val title = bookTitle(filter.bookCode)
        val unit = filter.unit ?: return title
        val base = unitBaseOfBook(filter.bookCode)
        return buildString {
            append(title).append(" · ").append(unitLabel(unit, base))
            val lesson = filter.lesson ?: return@buildString
            if (lesson > 0) append(" · ").append(lessonLabel(lesson))
        }
    }

    /**
     * 这个词是否落在筛选范围内。unit = null 取整本；unit 非空且 lesson = null 取整个单元；
     * lesson = 0 取「未分课」；书没有和 entries 对齐的课次表时不匹配课次级，避免误筛。
     */
    fun matchesPlacement(
        filter: VikiPlacementFilter,
        word: VikiWord,
    ): Boolean {
        val book = booksByCode[filter.bookCode] ?: return false
        if (filter.unit != null && book.units.size != book.entries.size) return false
        if (filter.unit != null && filter.lesson != null && book.lessons.size != book.entries.size) return false
        val key = word.word.trim().lowercase()
        if (key.isEmpty()) return false
        for (i in book.entries.indices) {
            val e = entries.getOrNull(book.entries[i]) ?: continue
            if (e.word.trim().lowercase() != key) continue
            if (filter.unit != null) {
                if (book.units.getOrNull(i) != filter.unit) continue
                if (filter.lesson != null && lessonAt(book, i) != filter.lesson) continue
            }
            return true
        }
        return false
    }

    fun filterByPlacement(
        words: List<VikiWord>,
        filter: VikiPlacementFilter?,
    ): List<VikiWord> = if (filter == null) words else words.filter { matchesPlacement(filter, it) }

    fun countInPlacement(
        words: List<VikiWord>,
        filter: VikiPlacementFilter,
    ): Int = words.asSequence().filter { matchesPlacement(filter, it) }.map { it.word.trim() }.distinct().count()

    fun seriesOf(stageId: String): List<VikiSeries> = series.filter { it.stageId == stageId }

    fun booksOfSeries(seriesId: String): List<VikiBook> = books.filter { it.seriesId == seriesId }

    /** 兼容旧调用：按 code 前缀取书 */
    fun booksOf(seriesId: String): List<VikiBook> = books.filter { it.seriesId == seriesId || it.code.startsWith("$seriesId-") }

    fun booksOfStage(stageId: String): List<VikiBook> = books.filter { it.stageId == stageId }

    fun bookTitle(code: String): String = booksByCode[code]?.title ?: code

    fun stageName(code: String): String = booksByCode[code]?.stageId ?: ""

    /**
     * 全库搜索：先按拼写，再按中文释义。
     * [stageId] 只影响排序（同学段的命中排前面），不再是过滤条件——跨书跨学段都能搜到。
     */
    fun search(
        query: String,
        stageId: String? = null,
        limit: Int = 40,
    ): List<VikiWord> {
        val raw = query.trim()
        if (raw.isEmpty()) return emptyList()
        val q = raw.lowercase()
        val owners = entryOwners()
        val hits = mutableListOf<Pair<Int, VikiWord>>()
        entries.forEachIndexed { i, e ->
            val w = e.word.lowercase()
            val rank =
                when {
                    w == q -> 0
                    w.startsWith(q) -> 1
                    w.contains(q) -> 2
                    e.cn.contains(raw) -> 3
                    else -> return@forEachIndexed
                }
            val codes = owners[i] ?: return@forEachIndexed
            val sameStage = stageId != null && codes.any { booksByCode[it]?.stageId == stageId }
            val r = if (sameStage) rank else rank + 4
            hits.add(r to VikiWord(e.word, e.cn, e.pos, codes.first(), codes))
        }
        val sorted = hits.sortedBy { it.first }
        // 词库 entries 里有同词跨册重复条目（如 pear / book），搜索展示按单词去重并合并所属词书，保留大小写
        val merged = LinkedHashMap<String, Pair<Int, VikiWord>>()
        for ((rank, word) in sorted) {
            val key = word.word.trim()
            val old = merged[key]
            if (old == null) {
                merged[key] = rank to word
            } else {
                merged[key] = old.first to old.second.copy(bookCodes = (old.second.bookCodes + word.bookCodes).distinct())
            }
        }
        return merged.values.take(limit).map { it.second }
    }

    /** 本书内搜索：只在这本书的 memberships 里找 */
    fun searchInBook(
        query: String,
        bookCode: String,
        limit: Int = 40,
    ): List<VikiWord> {
        val raw = query.trim()
        if (raw.isEmpty()) return emptyList()
        val book = booksByCode[bookCode] ?: return emptyList()
        val q = raw.lowercase()
        return book.entries
            .mapNotNull { entries.getOrNull(it) }
            .filter { it.word.lowercase().contains(q) || it.cn.contains(raw) }
            .take(limit)
            .map { VikiWord(it.word, it.cn, it.pos, bookCode, listOf(bookCode)) }
    }

    /**
     * 某本册的词（按书内顺序）。
     * [unit] 非空时只取该单元的词（0 = 未标单元；负数 = 补录未分单元）；units 长度不一致时忽略 unit。
     * [lesson] 只在 unit 非空且本书有对齐的课次表时生效：0 = 未分课，>0 = 单元内第 N 课。
     */
    fun wordsOfBook(
        bookCode: String,
        unit: Int? = null,
        lesson: Int? = null,
    ): List<VikiWord> {
        val book = booksByCode[bookCode] ?: return emptyList()
        val hasUnits = book.units.size == book.entries.size
        val hasLessons = book.lessons.size == book.entries.size
        val indexes =
            book.entries.filterIndexed { i, _ ->
                val unitOk = unit == null || !hasUnits || book.units[i] == unit
                val lessonOk = lesson == null || unit == null || !hasLessons || book.lessons[i] == lesson
                unitOk && lessonOk
            }
        return indexes.mapNotNull { idx ->
            entries.getOrNull(idx)?.let { VikiWord(it.word, it.cn, it.pos, bookCode, listOf(bookCode)) }
        }
    }

    /**
     * 某本册的课次编号基准：出现 0 号课次的书是 0 起编号（蝶变小学的离线包目录 0..31，
     * 对应第 1..32 单元）；其余书按 1 起编号。用于把原始课次换算成人看的"第 N 单元"。
     * 负数 = 补录词（原词表里没有它的课次），不参与基准判定，否则会把整本书的单元号
     * 整体平移一位、并把真实的第 1 单元误显示成"未分单元"（2026-12-12 实证）。
     */
    fun unitBaseOfBook(bookCode: String): Int {
        val book = booksByCode[bookCode] ?: return 1
        if (book.units.size != book.entries.size || book.units.isEmpty()) return 1
        val real = book.units.filter { it >= 0 }
        if (real.isEmpty()) return 1
        return if (real.min() == 0) 0 else 1
    }

    /**
     * 某本册的课次分布：返回 (课次, 词数)，课次升序；负数课次（补录词）统一排在末尾。
     * 书不分课或 units 与 entries 不等长时返回空表，调用方据此不显示课次筛选。
     */
    fun unitCountsOfBook(bookCode: String): List<Pair<Int, Int>> {
        val book = booksByCode[bookCode] ?: return emptyList()
        if (book.units.size != book.entries.size || book.units.isEmpty()) return emptyList()
        val counts = LinkedHashMap<Int, Int>()
        book.units.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        return counts.entries
            .sortedWith(compareBy({ if (it.key < 0) 1 else 0 }, { maxOf(it.key, 0) }))
            .map { it.key to it.value }
    }

    /**
     * 某本册指定单元下的课次分布：返回 (课次, 词数)，课次升序，未分课（0）排在末尾。
     * 本书没有对齐的课次表、该单元里一个有效课次都没有、或单元号未对齐时返回空表，调用方不显示课次行。
     */
    fun lessonCountsOfBook(
        bookCode: String,
        unit: Int,
    ): List<Pair<Int, Int>> {
        val book = booksByCode[bookCode] ?: return emptyList()
        if (!book.hasLessons || book.units.size != book.entries.size) return emptyList()
        val counts = LinkedHashMap<Int, Int>()
        book.entries.forEachIndexed { i, _ ->
            if (book.units[i] != unit) return@forEachIndexed
            val lesson = lessonAt(book, i)
            counts[lesson] = (counts[lesson] ?: 0) + 1
        }
        if (counts.keys.none { it > 0 }) return emptyList()
        return counts.entries
            .sortedWith(compareBy({ if (it.key <= 0) 1 else 0 }, { maxOf(it.key, 0) }))
            .map { it.key to it.value }
    }

    /** 词条 → 所属词书（懒建，只在搜索时用） */
    private fun entryOwners(): Map<Int, List<String>> {
        ownersCache?.let { return it }
        val m = HashMap<Int, MutableList<String>>()
        books.forEach { b ->
            b.entries.forEach { idx -> m.getOrPut(idx) { mutableListOf() }.add(b.code) }
        }
        val frozen: Map<Int, List<String>> = m
        ownersCache = frozen
        return frozen
    }

    private var ownersCache: Map<Int, List<String>>? = null

    companion object {
        private var cached: VikiLibrary? = null

        fun read(ctx: Context): VikiLibrary {
            cached?.let { return it }
            val text =
                ctx.resources
                    .openRawResource(com.ichi2.anki.R.raw.viki_library)
                    .bufferedReader()
                    .use { it.readText() }
            val root = JSONObject(text)
            val stages =
                root.getJSONArray("stages").mapObjects { VikiStage(it.getString("id"), it.getString("name")) }
            val series =
                root.getJSONArray("series").mapObjects {
                    VikiSeries(it.getString("id"), it.getString("name"), it.getString("stage"))
                }
            val entries =
                root.getJSONArray("entries").mapObjects {
                    VikiEntry(
                        word = it.getString("w"),
                        ipa = it.optString("ipa"),
                        cn = it.optString("cn"),
                        pos = posOf(it.optString("cn")),
                        en = it.optString("en"),
                        sent = it.optString("st"),
                        sentCn = it.optString("sc"),
                        syllable = it.optString("syl"),
                        image = it.optString("img"),
                        imageSentence = it.optString("is"),
                        form = it.optString("fo"),
                        collocation = it.optString("co"),
                        confusable = it.optString("cf"),
                    )
                }
            val books =
                root.getJSONArray("books").mapObjects {
                    val refs = it.optJSONArray("entries")?.mapInts().orEmpty()
                    VikiBook(
                        code = it.getString("code"),
                        name = it.getString("name"),
                        stageId = it.optString("stage"),
                        seriesId = it.optString("seriesId"),
                        kind = it.optString("kind"),
                        total = it.optInt("total", refs.size),
                        entries = refs,
                        units = it.optJSONArray("units")?.mapInts().orEmpty(),
                        lessons = it.optJSONArray("lessons")?.mapInts().orEmpty(),
                    )
                }
            val flat =
                books.flatMap { b ->
                    b.entries.mapNotNull { idx ->
                        entries.getOrNull(idx)?.let { e -> VikiWord(e.word, e.cn, e.pos, b.code, listOf(b.code)) }
                    }
                }
            return VikiLibrary(stages, series, books, entries, flat).also { cached = it }
        }
    }
}

private fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> = (0 until length()).map { transform(getJSONObject(it)) }

private fun JSONArray.mapInts(): List<Int> = (0 until length()).map { optInt(it, 0) }

/** 从「n.蜜，蜂蜜」这类释义里取词性前缀，没有就空串 */
internal fun posOf(cn: String): String {
    val t = cn.trim()
    val head = t.substringBefore(' ').trim()
    return if (head.length in 2..6 && head.endsWith('.') && head.first().isLetter()) head else ""
}

/**
 * 单元显示。蝶变小学的离线包按目录从 0 编号（0..31 = 第 1..32 单元），
 * 所以按书内基准 +1 换算；北京版等按 1 编号的书，0 才表示"没标单元"。
 * 负数 = 补录词（原词表里没有它的单元），一律显示"未分单元"，不硬塞进某一单元。
 */
internal fun unitLabel(
    unit: Int,
    base: Int,
): String =
    when {
        unit < 0 -> "未分单元"
        unit == 0 && base == 1 -> "未分单元"
        else -> "第 ${unit - base + 1} 单元"
    }

/** 课次显示：数据里课次在单元内从 1 编号；0 / 负数归为「未分课」 */
internal fun lessonLabel(lesson: Int): String = if (lesson > 0) "第 $lesson 课" else "未分课"

/** 一年级 → 七年级；教材的「年级」在界面上直接用中文 */
fun gradeLabel(grade: Int): String =
    when (grade) {
        1 -> "一年级"
        2 -> "二年级"
        3 -> "三年级"
        4 -> "四年级"
        5 -> "五年级"
        6 -> "六年级"
        7 -> "七年级"
        8 -> "八年级"
        else -> "九年级"
    }

/**
 * 把集合里的牌组和词书对上，算「已学 / 总数」。
 * 已学的唯一口径：全库任意一张 type != 0 的卡 = 这个词学过一遍（一张卡共享进度）。
 */
suspend fun loadVikiLibraryWithProgress(ctx: Context): VikiLibrary? =
    runCatching {
        val base = VikiLibrary.read(ctx)
        val decks = mutableListOf<Pair<Long, String>>()
        val cardCounts = mutableMapOf<Long, Pair<Int, Int>>()
        val learnedWords = mutableSetOf<String>()
        withCol {
            db.query("select id, name from decks").use { cur ->
                while (cur.moveToNext()) decks.add(cur.getLong(0) to (cur.getString(1) ?: ""))
            }
            db.query("select did, count(*) from cards group by did").use { cur ->
                while (cur.moveToNext()) cardCounts[cur.getLong(0)] = cur.getInt(1) to 0
            }
            db
                .query("select n.flds from notes n join cards c on c.nid = n.id where c.type != 0")
                .use { cur ->
                    while (cur.moveToNext()) {
                        val word = (cur.getString(0) ?: "").split('\u001f').firstOrNull().orEmpty()
                        if (word.isNotBlank()) learnedWords.add(word.trim())
                    }
                }
        }
        val matched = decks.filter { it.first != 1L }
        val books =
            base.books.map { book ->
                // 牌组名带书码（Viki Words::BS-7A）或带「书名」都认
                val names =
                    matched.filter { (_, name) ->
                        name.contains(book.code) || (book.title.isNotBlank() && name.contains(book.title))
                    }
                var cards = 0
                names.forEach { (id, _) -> cardCounts[id]?.let { cards += it.first } }
                val learnedWordsOfBook =
                    book.entries.count { idx ->
                        base.entries
                            .getOrNull(idx)
                            ?.word
                            ?.trim() in learnedWords
                    }
                val learned = if (book.total > 0) learnedWordsOfBook.coerceAtMost(book.total) else learnedWordsOfBook
                book.copy(
                    learned = learned,
                    deckNames = names.map { it.second },
                    total = if (book.total > 0) book.total else cards,
                )
            }
        base.copy(books = books)
    }.onFailure { android.util.Log.w("VikiLibrary", "词库统计失败", it) }.getOrNull()
