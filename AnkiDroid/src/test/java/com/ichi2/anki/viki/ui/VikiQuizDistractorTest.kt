// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 小测干扰项：同一词书的单复数变体（noodle / noodles）与同中文义的词不能同时出现在选项里。
 */
class VikiQuizDistractorTest {
    private fun word(
        w: String,
        cn: String,
    ): VikiWord = VikiWord(w, cn, "n.", "BJ-1B")

    private val pool =
        listOf(
            word("noodle", "面条（常用复数 noodles）"),
            word("noodles", "面条"),
            word("bread", "面包"),
            word("cake", "蛋糕"),
            word("egg", "蛋，鸡蛋"),
            word("eggs", "鸡蛋"),
            word("apple", "苹果"),
            word("apples", "苹果"),
            word("pear", "梨"),
            word("pears", "梨"),
            word("banana", "香蕉"),
            word("bananas", "香蕉"),
            word("orange", "橙子"),
            word("oranges", "橙子"),
            word("grape", "葡萄"),
            word("grapes", "葡萄"),
        )

    @Test
    fun cnEnNoodlesDoesNotOfferNoodle() {
        val target = pool.first { it.word == "noodles" }
        repeat(60) {
            val q = buildQuestions(listOf(target), QuizMode.CN_EN, count = 1, fallbackPool = pool).single()
            assertEquals(4, q.options.size)
            assertTrue(q.options.contains("noodles"))
            assertFalse("noodle 不能当 noodles 的干扰项", q.options.contains("noodle"))
        }
    }

    @Test
    fun imageNoodleDoesNotOfferNoodles() {
        val target = pool.first { it.word == "noodle" }
        repeat(60) {
            val q =
                buildQuestions(
                    listOf(target),
                    QuizMode.IMAGE,
                    images = mapOf("noodle" to "noodle.jpg"),
                    count = 1,
                    fallbackPool = pool,
                ).single()
            assertEquals(4, q.options.size)
            assertTrue(q.options.contains("noodle"))
            assertFalse("noodles 不能当 noodle 的干扰项", q.options.contains("noodles"))
        }
    }

    @Test
    fun allNumberVariantPairsAreKeptApart() {
        val pairs = listOf("grape" to "grapes", "apple" to "apples", "egg" to "eggs", "orange" to "oranges")
        for ((singular, plural) in pairs) {
            val target = pool.first { it.word == plural }
            repeat(30) {
                val q = buildQuestions(listOf(target), QuizMode.CN_EN, count = 1, fallbackPool = pool).single()
                assertTrue(q.options.contains(plural))
                assertFalse("$singular 不能当 $plural 的干扰项", q.options.contains(singular))
            }
        }
    }
}