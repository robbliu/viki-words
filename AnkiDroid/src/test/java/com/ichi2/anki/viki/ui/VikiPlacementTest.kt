// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit / Lesson 两级筛选的数据口径：词表页与小测共用同一套落点判断。 */
class VikiPlacementTest {
    private val entries =
        listOf("apple", "banana", "cat", "dog", "egg", "fish").map {
            VikiEntry(it, "", "释义", "", "", "", "", "", "")
        }

    // B0 起编号（像蝶变小学）：unit 0 → 第 1 单元；B1 课次在单元内从 1 重排，0 = 未分课
    private val lessonBook =
        VikiBook(
            code = "B0",
            name = "有课次的书",
            stageId = "JUN",
            seriesId = "S",
            kind = "textbook",
            total = 5,
            entries = listOf(0, 1, 2, 3, 4),
            units = listOf(0, 0, 1, 1, 1),
            lessons = listOf(1, 2, 2, 0, 3),
        )

    // 没有 lessons 表的老书：课次级整体不可用，单元级照旧
    private val unitOnlyBook =
        VikiBook(
            code = "B1",
            name = "只有单元的书",
            stageId = "JUN",
            seriesId = "S",
            kind = "textbook",
            total = 2,
            entries = listOf(0, 5),
            units = listOf(1, 2),
        )

    private val library =
        VikiLibrary(
            stages = emptyList(),
            series = emptyList(),
            books = listOf(lessonBook, unitOnlyBook),
            entries = entries,
            words = emptyList(),
        )

    private fun word(book: String, index: Int) = VikiWord(entries[index].word, entries[index].cn, "", book, listOf(book))

    @Test
    fun lessonCountsFollowUnitAndPutUnassignedLast() {
        assertEquals(listOf(1 to 1, 2 to 1), library.lessonCountsOfBook("B0", 0))
        assertEquals(listOf(2 to 1, 3 to 1, 0 to 1), library.lessonCountsOfBook("B0", 1))
        assertEquals(emptyList<Pair<Int, Int>>(), library.lessonCountsOfBook("B0", 9))
        assertEquals(emptyList<Pair<Int, Int>>(), library.lessonCountsOfBook("B1", 1))
    }

    @Test
    fun wordsOfBookFiltersUnitThenLesson() {
        assertEquals(listOf("apple", "banana"), library.wordsOfBook("B0", 0).map { it.word })
        assertEquals(listOf("banana"), library.wordsOfBook("B0", 0, 2).map { it.word })
        assertEquals(listOf("dog"), library.wordsOfBook("B0", 1, 0).map { it.word })
        assertEquals(emptyList<String>(), library.wordsOfBook("B0", 1, 1).map { it.word })
        // 没有课次表时 lesson 参数被忽略，仍按单元取
        assertEquals(listOf("fish"), library.wordsOfBook("B1", 2, 3).map { it.word })
    }

    @Test
    fun placementFilterMatchesMembershipNotOnlyFirstBook() {
        val all = listOf(0, 1, 2, 3, 4).map { word("B0", it) } + word("B1", 5)
        assertEquals(5, library.filterByPlacement(all, VikiPlacementFilter("B0")).size)
        assertEquals(listOf("cat", "dog", "egg"), library.filterByPlacement(all, VikiPlacementFilter("B0", 1)).map { it.word })
        assertEquals(listOf("dog"), library.filterByPlacement(all, VikiPlacementFilter("B0", 1, 0)).map { it.word })
        assertEquals(listOf("fish"), library.filterByPlacement(all, VikiPlacementFilter("B1", 2)).map { it.word })
        assertTrue(library.filterByPlacement(all, VikiPlacementFilter("B1", 2, 1)).isEmpty())
    }

    @Test
    fun countInPlacementDeduplicatesWords() {
        val pool = listOf(word("B0", 0), word("B0", 0), word("B0", 1), word("B1", 5))
        assertEquals(2, library.countInPlacement(pool, VikiPlacementFilter("B0", 0)))
        assertEquals(1, library.countInPlacement(pool, VikiPlacementFilter("B0", 0, 2)))
        assertEquals(3, library.countInPlacement(pool, VikiPlacementFilter("B0")))
    }

    @Test
    fun placementOfWordAndLabelsUseChineseUnitLesson() {
        val banana = library.placementOfWord("B0", "BANANA")
        assertEquals(VikiPlacementFilter("B0", 0, 2), banana)
        assertEquals("有课次的书 · 第 1 单元 · 第 2 课", library.placementLabel(banana!!))
        assertEquals("有课次的书 · 第 2 单元 · 未分课", library.placementLabel(VikiPlacementFilter("B0", 1, 0)))
        assertEquals("有课次的书 · 第 2 单元", library.placementLabel(VikiPlacementFilter("B0", 1)))
        assertEquals("只有单元的书 · 第 2 单元", library.placementLabel(VikiPlacementFilter("B1", 2)))
        assertNull(library.placementOfWord("B0", "missing"))
    }

    @Test
    fun bookWithoutLessonDataNeverMatchesLessonLevel() {
        assertFalse(library.matchesPlacement(VikiPlacementFilter("B1", 2, 1), word("B1", 5)))
        assertTrue(library.matchesPlacement(VikiPlacementFilter("B1", 2), word("B1", 5)))
        assertFalse(lessonBook.hasLessons.not())
        assertTrue(unitOnlyBook.hasLessons.not())
    }
}