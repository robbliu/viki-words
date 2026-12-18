// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.viki.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 英文朗读归一化：#88 省略号句型框架按停顿读，不把 `...` 原样交给语音引擎。
 */
class VikiSpeechTextTest {
    @Test
    fun ellipsisPatternFramesBecomePauseCommas() {
        assertEquals("as, as", speechText("as ... as"))
        assertEquals("try, on", speechText("try ... on"))
        assertEquals("be interested in", speechText("be interested in ..."))
        assertEquals("go well with", speechText("go well with ..."))
        assertEquals("in the front of", speechText("in the front of..."))
        assertEquals("keep, away", speechText("keep ... away"))
        assertEquals("not only, but also", speechText("not only...but also..."))
        assertEquals("save, from", speechText("save ... from"))
        assertEquals("take, away", speechText("take ... away"))
        assertEquals("take, lesson", speechText("take ... lesson"))
        assertEquals("what's more", speechText("what's more"))
    }

    @Test
    fun quizBlankAndSentenceKeepNaturalPunctuation() {
        assertEquals(
            "She is as tall, as her sister.",
            speechText("She is as tall ____ as her sister.".replace("____", "...")),
        )
        assertEquals(
            "I am interested in.",
            speechText("I am interested in ... ."),
        )
        assertEquals(
            "\"As, as\" is used for comparisons.",
            sentenceSpeechText("\"As...as\" is used for comparisons."),
        )
    }

    @Test
    fun unicodeEllipsisAndRepeatedDotsAreHandled() {
        assertEquals("as, as", speechText("as … as"))
        assertEquals("not only, but also", speechText("not only……but also……"))
        assertEquals("wait, what", speechText("wait..... what"))
    }

    @Test
    fun slashAndEllipsisNormalizationCompose() {
        assertEquals("a, an", speechText("a/an"))
        assertEquals("a, an, and as, as", speechText("a/an... and as ... as"))
        assertEquals("agree on, upon, sth", sentenceSpeechText("agree on/upon... sth"))
        assertEquals("sb./sth.", sentenceSpeechText("sb./sth."))
        assertEquals("sb./sth., and as, as", sentenceSpeechText("sb./sth.... and as ... as"))
    }

    @Test
    fun normalizationIsIdempotentAndLeavesPlainTextAlone() {
        val once = speechText("not only...but also...")
        assertEquals(once, speechText(once))
        assertEquals("plain sentence, with commas.", sentenceSpeechText("plain sentence, with commas."))
        assertEquals("a, an", speechText(speechText("a/an")))
    }
}