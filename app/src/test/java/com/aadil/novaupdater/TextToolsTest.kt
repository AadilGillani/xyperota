package com.aadil.novaupdater

import com.aadil.novaupdater.core.TextTools
import com.aadil.novaupdater.core.TextTools.Action.*
import com.aadil.novaupdater.core.TextTools.Editor
import org.junit.Assert.*
import org.junit.Test

class TextToolsTest {
    @Test fun emptyAndPunctuationAreNotWords() {
        for (text in listOf("", "\n\t", " !?— ' ’ 😃", "\u0301")) assertEquals(0, TextTools.wordCount(text))
    }

    @Test fun wordsAcrossScriptsAndMarks() {
        assertEquals(6, TextTools.wordCount("اُردو عربِي हिंदी कक्षा cafe\u0301 ۱۲۳"))
    }

    @Test fun contractionsAndSeparators() {
        assertEquals(5, TextTools.wordCount("Don’t\tstop\r\nit's 3-day!"))
    }

    @Test fun manyShortTokens() {
        assertEquals(10_000, TextTools.wordCount("a ".repeat(10_000)))
        assertEquals(1, TextTools.wordCount("x’".repeat(10_000)))
    }

    @Test fun caseConversionsUseRootRules() {
        val upper = Editor().edit("i Straße اردو").transform(UPPER)
        assertEquals("I STRASSE اردو", upper.text)
        assertEquals("i strasse اردو", upper.transform(LOWER).text)
    }

    @Test fun duplicateLinesAreExact() {
        val original = "One\none\nOne \nOne\none\nTwo"
        assertEquals("One\none\nOne \nTwo", TextTools.uniqueLines(original))
    }

    @Test fun keepBlankParagraphsAndWhitespace() {
        assertEquals("\nabc\n\n \n ", TextTools.uniqueLines("\nabc\n\nabc\n \n "))
    }

    @Test fun retainTerminatorStyleAndFinalNewline() {
        assertEquals("a\r\nb\r", TextTools.uniqueLines("a\r\na\nb\rb\r\n"))
        assertEquals("a\r\nb", TextTools.uniqueLines("a\r\nb\ra"))
        assertEquals("a", TextTools.uniqueLines("a\na"))
    }

    @Test fun repeatedRemovalIsStable() {
        for (value in listOf("", "\r\n", "a\nb\na\n", "أ\nأ\n\nب", "a\r\na\r\r\nb")) {
            val once = TextTools.uniqueLines(value)
            assertEquals(once, TextTools.uniqueLines(once))
        }
    }

    @Test fun undoIncludesRemovedLinesAndDoesNotToggle() {
        val original = "a\nb\na"
        val edited = Editor().edit(original).transform(UNIQUE_LINES)
        assertEquals("a\nb", edited.text)
        assertTrue(edited.canUndo)
        assertEquals(original, edited.undo().undo().text)
        assertFalse(edited.undo().canUndo)
    }

    @Test fun unchangedOperationRetainsUndo() {
        assertEquals("hi", Editor().edit("hi").transform(UPPER).transform(UPPER).undo().text)
    }

    @Test fun editingOrClearingDropsUndo() {
        val edited = Editor().edit("hello").transform(UPPER).edit("hello again")
        assertFalse(edited.canUndo)
        assertEquals("", edited.transform(UPPER).edit("").undo().text)
    }

    @Test fun oversizedPasteNeverTruncatesAnEmoji() {
        val original = "x".repeat(TextTools.MAX_UNITS - 1)
        val edited = Editor().edit(original).edit(original + "😃")
        assertTrue(edited.tooLong)
        assertEquals(original, edited.text)
        assertFalse(edited.edit("ok").tooLong)
    }

    @Test fun expansionCannotBypassTheSizeLimit() {
        val original = "ß".repeat(TextTools.MAX_UNITS)
        val upper = Editor().edit(original).transform(UPPER)
        assertTrue(upper.tooLong)
        assertEquals(original, upper.text)
        assertFalse(upper.canUndo)
    }

    @Test fun failedEditPreservesUndoAndNeverPrintsTheDraft() {
        val result = Editor().edit("example draft").transform(UPPER).edit("x".repeat(TextTools.MAX_UNITS + 1))
        assertTrue(result.tooLong)
        assertFalse(result.toString().contains("draft", ignoreCase = true))
        assertEquals("example draft", result.undo().text)
        assertFalse(result.undo().tooLong)
    }
}
