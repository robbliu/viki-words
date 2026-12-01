// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：「我的词本」数据层——用户自己收藏/导入的单词清单。
//
// 和错题本不同，这里全是用户主动加的：学习卡上点 ☆ 收藏，或者在词本页里一次性粘贴一批单词。
// 校验只用内置的基础词库（res/raw/viki_library）：词不在库里的，一律算导入失败，原样回给用户。
// 存储走 SharedPreferences 里的一个 JSON 数组，和攒星、徽章一样是纯本地数据，不联网、不进集合。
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

/** 批量导入的结果：新增几个、本来就在词本里几个、失败哪几个（失败按用户输入的原文回） */
data class WordbookImportResult(
    val added: Int,
    val already: Int,
    val failed: List<String>,
)

object VikiWordbook {
    private const val KEY = "viki_wordbook"

    private fun prefs(ctx: Context) = PreferenceManager.getDefaultSharedPreferences(ctx)

    fun entries(ctx: Context): List<WordbookEntry> {
        val raw = prefs(ctx).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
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
        }.getOrDefault(emptyList())
    }

    private fun save(
        ctx: Context,
        list: List<WordbookEntry>,
    ) {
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
        prefs(ctx).edit { putString(KEY, arr.toString()) }
    }

    /** 词本里的词（小写，判收藏态用） */
    fun words(ctx: Context): Set<String> = entries(ctx).map { it.word.lowercase() }.toSet()

    fun contains(
        ctx: Context,
        word: String,
    ): Boolean = words(ctx).contains(word.trim().lowercase())

    /**
     * 收藏/取消收藏一张学习卡上的词。
     *
     * @return 操作完之后是否在词本里
     */
    fun toggle(
        ctx: Context,
        word: String,
        cn: String,
        pos: String,
        bookCode: String,
    ): Boolean {
        val key = word.trim().lowercase()
        if (key.isBlank()) return false
        val list = entries(ctx).toMutableList()
        val hit = list.firstOrNull { it.word.lowercase() == key }
        return if (hit != null) {
            list.remove(hit)
            save(ctx, list)
            false
        } else {
            list.add(WordbookEntry(word.trim(), cn, pos, bookCode))
            save(ctx, list)
            true
        }
    }

    /** 词本页里移除一行（家长用） */
    fun remove(
        ctx: Context,
        word: String,
    ) {
        val key = word.trim().lowercase()
        save(ctx, entries(ctx).filterNot { it.word.lowercase() == key })
    }

    /**
     * 批量导入：文本框一行一个单词。
     *
     * 规则：
     * 1. 空行忽略；同一批里重复的单词只算一次（按第一次出现的大小写）
     * 2. 已经在词本里的 → 计入 already，不重复加
     * 3. 不在基础词库里的 → 计入 failed，按用户输入的原文返回
     * 4. 命中的一律存词库里那条的规范写法（大小写、释义、册），不用用户手输的
     */
    fun importLines(
        ctx: Context,
        text: String,
        library: VikiLibrary?,
    ): WordbookImportResult {
        val index =
            library?.words
                .orEmpty()
                .groupBy { it.word.lowercase() }
        val list = entries(ctx).toMutableList()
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
        save(ctx, list)
        return WordbookImportResult(added, already, failed)
    }
}
