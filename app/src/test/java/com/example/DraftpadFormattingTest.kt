package com.example

import androidx.compose.ui.text.TextRange
import com.example.viewmodel.FormatAction
import com.example.viewmodel.applyMarkdownFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class DraftpadFormattingTest {

    @Test
    fun quoteBulletNumberedAndChecklistToggleCleanly() {
        val (quoted, qSel) = applyMarkdownFormat("Hello", TextRange(5), FormatAction.QUOTE)
        assertEquals("> Hello", quoted)
        assertEquals(TextRange(7), qSel)

        val (unquoted, uSel) = applyMarkdownFormat(quoted, qSel, FormatAction.QUOTE)
        assertEquals("Hello", unquoted)
        assertEquals(TextRange(5), uSel)

        val (bulleted, bSel) = applyMarkdownFormat("Item", TextRange(4), FormatAction.BULLET)
        assertEquals("- Item", bulleted)
        val (unbulleted, _) = applyMarkdownFormat(bulleted, bSel, FormatAction.BULLET)
        assertEquals("Item", unbulleted)

        val (unnumbered, _) = applyMarkdownFormat("3. Third", TextRange(8), FormatAction.NUMBERED)
        assertEquals("Third", unnumbered)

        val (uncheckedDone, _) = applyMarkdownFormat("- [x] Done", TextRange(10), FormatAction.CHECKLIST)
        assertEquals("Done", uncheckedDone)
    }

    @Test
    fun headingCyclesOneTwoThreeThenPlain() {
        var state = applyMarkdownFormat("Section", TextRange(7), FormatAction.HEADING)
        assertEquals("# Section", state.first)
        assertEquals(TextRange(9), state.second)

        state = applyMarkdownFormat(state.first, state.second, FormatAction.HEADING)
        assertEquals("## Section", state.first)
        assertEquals(TextRange(10), state.second)

        state = applyMarkdownFormat(state.first, state.second, FormatAction.HEADING)
        assertEquals("### Section", state.first)
        assertEquals(TextRange(11), state.second)

        state = applyMarkdownFormat(state.first, state.second, FormatAction.HEADING)
        assertEquals("Section", state.first)
        assertEquals(TextRange(7), state.second)
    }

    @Test
    fun boldAndItalicWrapAndUnwrapWithoutConfusingBoldForItalic() {
        val (bolded, bSel) = applyMarkdownFormat("hello", TextRange(0, 5), FormatAction.BOLD)
        assertEquals("**hello**", bolded)
        assertEquals(TextRange(2, 7), bSel)

        val (unbolded, uSel) = applyMarkdownFormat(bolded, bSel, FormatAction.BOLD)
        assertEquals("hello", unbolded)
        assertEquals(TextRange(0, 5), uSel)

        val (boldItalic, biSel) = applyMarkdownFormat(bolded, bSel, FormatAction.ITALIC)
        assertEquals("***hello***", boldItalic)
        assertEquals(TextRange(3, 8), biSel)

        val (backToBold, bbSel) = applyMarkdownFormat(boldItalic, biSel, FormatAction.ITALIC)
        assertEquals("**hello**", backToBold)
        assertEquals(TextRange(2, 7), bbSel)
    }

    @Test
    fun codeBlockIsGenericAndDividerGetsBlankLine() {
        val (block, bSel) = applyMarkdownFormat("Intro", TextRange(5), FormatAction.CODE_BLOCK)
        assertEquals("Intro\n```\ncode\n```\n", block)
        assertEquals(TextRange(10, 14), bSel)

        val (div, _) = applyMarkdownFormat("Intro", TextRange(5), FormatAction.DIVIDER)
        assertEquals("Intro\n\n---\n", div)
    }
}
