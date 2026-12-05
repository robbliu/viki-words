// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「我的词本」数据层——用户可以建多本、各收各的词。
//
// 和错题本不同，这里全是用户主动整理的：学习卡上点 ☆ 选一本词本收进去，
// 或者在某个词本里一次性粘贴一批单词。校验只用内置的基础词库（res/raw/viki_library）：
// 词不在库里的，一律算导入失败，原样回给用户。
// 存储走 SharedPreferences 里的一个 JSON 数组，纯本地，不联网、不进集合、不打 tag。
package com.ichi2.anki.viki

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ichi2.anki.viki.ui.VikiLibrary
import org.json.JSONArray
import org.json.JSONObject

/** 词本里的一行：单词 + 释义 + 词性 + 来源册（册 code 用来判断「那册导没导入」） */
data class WordbookEntry(
    val word: String,
    val cn: String,
    val pos: String,
    val bookCode: String,
)

/** 一本词本：用户自己命名的集合，一个用户可以有多本 */
data class Wordbook(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val words: List<WordbookEntry>,
)

/** 批量导入的结果：新增几个、本来就在词本里几个、失败哪几个（失败按用户输入的原文回） */
data class WordbookImportResult(
    val added: Int,
    val already: Int,
    val failed: List<String>,
)

object VikiWordbook {
    /** 默认词本名（设计稿口径：我的词本） */
    private const val DEFAULT_NAME = "我的词本"

    /** 多本词本（新格式） */
    private const val KEY_BOOKS = "viki_wordbooks"

    /** 老格式：一个扁平词单。升级时整体搬成一本「我的词本」，老 key 保留不删 */
    private const val KEY_LEGACY = "viki_wordbook"

    /** 上次收藏用的词本 id：☆ 弹窗默认落在这里 */
    private const val KEY_LAST = "viki_wordbook_last"

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    // ---------------- 读 ----------------

    private fun parseWords(arr: JSONArray?): List<WordbookEntry> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val w = o.optString("w")
            if (w.isBlank()) return@mapNotNull null
            WordbookEntry(
                word = w,
                cn = o.optString("cn"),
                pos = o.optString("pos"),
                bookCode = o.optString("book"),
            )
        }
    }

    private fun wordsToJson(list: List<WordbookEntry>): JSONArray {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("w", e.word)
                    put("cn", e.cn)
                    put("pos", e.pos)
                    put("book", e.bookCode)
                },
            )
        }
        return arr
    }

    fun books(ctx: Context): List<Wordbook> {
        val raw = prefs(ctx).getString(KEY_BOOKS, null)
        if (raw == null) {
            // 首次升级：把老的扁平词单搬成一本「我的词本」
            val legacy = prefs(ctx).getString(KEY_LEGACY, null)
            val migrated = parseWords(legacy?.let { runCatching { JSONArray(it) }.getOrNull() })
            if (migrated.isEmpty()) return emptyList()
            val now = System.currentTimeMillis()
            val book =
                Wordbook(
                    id = "wb_default",
                    name = DEFAULT_NAME,
                    createdAt = now,
                    updatedAt = now,
                    words = migrated,
                )
            save(ctx, listOf(book))
            return listOf(book)
        }
        val parsed =
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id")
                    if (id.isBlank()) return@mapNotNull null
                    Wordbook(
                        id = id,
                        name = o.optString("name").ifBlank { "词本" },
                        createdAt = o.optLong("createdAt"),
                        updatedAt = o.optLong("updatedAt"),
                        words = parseWords(o.optJSONArray("words")),
                    )
                }
            }.getOrDefault(emptyList())
        // 老默认名「我的收藏」统一改成「我的词本」（只改等同默认名的那本，改动后回写一次）
        val renamed = parsed.map { if (it.name == "我的收藏") it.copy(name = DEFAULT_NAME) else it }
        if (renamed != parsed) save(ctx, renamed)
        return renamed
    }

    private fun save(
        ctx: Context,
        list: List<Wordbook>,
    ) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("createdAt", b.createdAt)
                    put("updatedAt", b.updatedAt)
                    put("words", wordsToJson(b.words))
                },
            )
        }
        prefs(ctx).edit { putString(KEY_BOOKS, arr.toString()) }
    }

    fun book(
        ctx: Context,
        id: String,
    ): Wordbook? = books(ctx).firstOrNull { it.id == id }

    /** 所有词本里出现过的词（小写）：学习卡上决定 ☆ 还是 ★ */
    fun allWords(ctx: Context): Set<String> = books(ctx).flatMap { b -> b.words.map { it.word.lowercase() } }.toSet()

    fun totalWords(ctx: Context): Int = books(ctx).sumOf { it.words.size }

    fun lastBookId(ctx: Context): String? = prefs(ctx).getString(KEY_LAST, null)

    private fun rememberLast(
        ctx: Context,
        id: String,
    ) {
        prefs(ctx).edit { putString(KEY_LAST, id) }
    }

    /** 词书页「我的词本」卡片：用户点 ▾ 换本后记住这一本，下次进来还停在这本 */
    fun setLastBookId(
        ctx: Context,
        id: String,
    ) = rememberLast(ctx, id)

    // ---------------- 写 ----------------

    /** 新建一本空词本；重名不拦，用户自己认 */
    fun create(
        ctx: Context,
        name: String,
    ): Wordbook {
        val now = System.currentTimeMillis()
        val clean = name.trim().ifBlank { "新词本" }
        val book =
            Wordbook(
                id = "wb_" + now.toString(36) + "_" + (0..999).random(),
                name = clean,
                createdAt = now,
                updatedAt = now,
                words = emptyList(),
            )
        save(ctx, books(ctx) + book)
        rememberLast(ctx, book.id)
        return book
    }

    fun rename(
        ctx: Context,
        id: String,
        name: String,
    ) {
        val clean = name.trim().ifBlank { return }
        save(ctx, books(ctx).map { if (it.id == id) it.copy(name = clean, updatedAt = System.currentTimeMillis()) else it })
    }

    fun delete(
        ctx: Context,
        id: String,
    ) {
        save(ctx, books(ctx).filterNot { it.id == id })
    }

    /** 收藏 / 取消收藏：在某本词本里加或减掉这个词。@return 操作完之后是否在这本里 */
    fun toggle(
        ctx: Context,
        bookId: String,
        word: String,
        cn: String,
        pos: String,
        bookCode: String,
    ): Boolean {
        val key = word.trim().lowercase()
        if (key.isBlank()) return false
        val target = book(ctx, bookId) ?: return false
        val hit = target.words.firstOrNull { it.word.lowercase() == key }
        val next =
            if (hit != null) {
                target.words.filterNot { it.word.lowercase() == key }
            } else {
                target.words + WordbookEntry(word.trim(), cn, pos, bookCode)
            }
        save(ctx, books(ctx).map { if (it.id == bookId) it.copy(words = next, updatedAt = System.currentTimeMillis()) else it })
        rememberLast(ctx, bookId)
        return hit == null
    }

    fun removeWord(
        ctx: Context,
        bookId: String,
        word: String,
    ) {
        val key = word.trim().lowercase()
        save(
            ctx,
            books(ctx).map {
                if (it.id == bookId) {
                    it.copy(words = it.words.filterNot { e -> e.word.lowercase() == key }, updatedAt = System.currentTimeMillis())
                } else {
                    it
                }
            },
        )
    }

    /**
     * 批量导入到某一本：文本框一行一个单词。
     *
     * 规则：
     * 1. 空行忽略；同一批里重复的单词只算一次
     * 2. 这本里已经有的 → 计入 already，不重复加
     * 3. 不在基础词库里的 → 计入 failed，按用户输入的原文返回
     * 4. 命中的一律存词库里那条的规范写法（大小写、释义、册）
     */
    fun importLines(
        ctx: Context,
        bookId: String,
        text: String,
        library: VikiLibrary?,
    ): WordbookImportResult {
        val target = book(ctx, bookId) ?: return WordbookImportResult(0, 0, text.lines().filter { it.isNotBlank() })
        val index =
            library
                ?.words
                .orEmpty()
                .groupBy { it.word.lowercase() }
        val list = target.words.toMutableList()
        val existing = list.map { it.word.lowercase() }.toMutableSet()
        var added = 0
        var already = 0
        val failed = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        text
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                val key = line.lowercase()
                if (!seen.add(key)) return@forEach
                when {
                    existing.contains(key) -> already++
                    else -> {
                        val hit = index[key]?.firstOrNull()
                        if (hit == null) {
                            failed += line
                        } else {
                            list.add(WordbookEntry(hit.word, hit.cn, hit.pos, hit.bookCode))
                            existing += key
                            added++
                        }
                    }
                }
            }
        save(
            ctx,
            books(ctx).map {
                if (it.id == bookId) it.copy(words = list, updatedAt = System.currentTimeMillis()) else it
            },
        )
        rememberLast(ctx, bookId)
        return WordbookImportResult(added, already, failed)
    }
}
