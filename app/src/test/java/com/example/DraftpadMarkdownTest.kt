package com.example

import com.example.markdown.ExportFontStyle
import com.example.markdown.ExportOptions
import com.example.markdown.ExportTheme
import com.example.markdown.HtmlExporter
import com.example.markdown.MarkdownParser
import com.example.markdown.MdBlock
import com.example.markdown.SyntaxHighlighter
import com.example.markdown.TokenKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftpadMarkdownTest {

    @Test
    fun parsesGfmBlocksWikiLinksAndIgnoresTagsInCode() {
        val md = """
            # Title Here

            Link to [[Alpha Note]] and [[Beta Note|Beta]]. Tag #knowledge/wiki here.

            - [x] Done item
            - [ ] Open item

            | Col A | Col B |
            | :--- | ---: |
            | One | Two |

            ```kotlin
            val s = "#notATag [[notALink]]"
            ```
        """.trimIndent()

        val parsed = MarkdownParser.parse(md)
        assertEquals(1, parsed.headings.size)
        assertEquals("Title Here", parsed.headings[0].text)
        assertEquals(listOf("Alpha Note", "Beta Note"), parsed.wikiLinks.map { it.targetTitle })
        assertEquals(listOf("knowledge/wiki"), parsed.tags)
        assertTrue(parsed.blocks.any { it is MdBlock.Table })
        assertTrue(parsed.blocks.any { it is MdBlock.CodeBlock })
    }

    @Test
    fun togglesTaskLineCorrectly() {
        val md = "- [ ] First\n- [x] Second"
        assertEquals("- [x] First\n- [x] Second", MarkdownParser.toggleTaskAtLine(md, 0))
        assertEquals("- [ ] First\n- [ ] Second", MarkdownParser.toggleTaskAtLine(md, 1))
    }

    @Test
    fun detectsActiveWikiTrigger() {
        val text = "See [[Arch"
        val trigger = MarkdownParser.detectActiveWikiTrigger(text, text.length)
        assertNotNull(trigger)
        assertEquals(4, trigger!!.first)
        assertEquals("Arch", trigger.second)
    }

    @Test
    fun rewritesWikiLinksWithoutTouchingCodeBlocks() {
        val md = "Link [[Old Name]] and [[Old Name|alias]].\n```\n[[Old Name]]\n```"
        val (out, changed) = MarkdownParser.rewriteWikiLinks(md, "Old Name", "New Name")
        assertTrue(changed)
        assertTrue(out.contains("[[New Name]]"))
        assertTrue(out.contains("[[New Name|alias]]"))
        assertTrue(out.contains("```\n[[Old Name]]\n```"))
    }

    @Test
    fun highlightsKotlinAndExportsSafeHtml() {
        val tokens = SyntaxHighlighter.tokenize("val x = \"hi\" // cmt", "kotlin")
        assertTrue(tokens.any { it.kind == TokenKind.KEYWORD })
        assertTrue(tokens.any { it.kind == TokenKind.STRING })
        assertTrue(tokens.any { it.kind == TokenKind.COMMENT })

        val md = "# Doc\n\nCheck [[Target]] and <script>alert(1)</script>"
        val parsed = MarkdownParser.parse(md)
        val html = HtmlExporter.renderDocument(
            title = "Test Doc",
            parsed = parsed,
            options = ExportOptions(
                theme = ExportTheme.WARM_SEPIA,
                fontStyle = ExportFontStyle.SERIF,
                includeToc = true,
            ),
            appIsDark = false,
            knownTitlesLower = setOf("target"),
        )
        assertTrue(html.contains("<!DOCTYPE html>"))
        assertFalse(html.contains("<script>alert(1)</script>"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("wikilink"))
    }

    @Test
    fun detectsSlashTriggerOutsideUrls() {
        val startTrigger = MarkdownParser.detectActiveSlashTrigger("/co", 3)
        assertNotNull(startTrigger)
        assertEquals(0, startTrigger!!.first)
        assertEquals("co", startTrigger.second)

        val midTrigger = MarkdownParser.detectActiveSlashTrigger("Hello /ta", 9)
        assertNotNull(midTrigger)
        assertEquals(6, midTrigger!!.first)
        assertEquals("ta", midTrigger.second)

        // Should NOT trigger inside URLs
        val urlCheck = MarkdownParser.detectActiveSlashTrigger("https://example.com/path", 24)
        assertEquals(null, urlCheck)
    }

    @Test
    fun continuesAndExitsListsSmartly() {
        val bullet = MarkdownParser.handleSmartListContinuation("- First", "- First\n", 8)
        assertNotNull(bullet)
        assertEquals("- First\n- ", bullet!!.first)

        val ordered = MarkdownParser.handleSmartListContinuation("2. Second", "2. Second\n", 10)
        assertNotNull(ordered)
        assertEquals("2. Second\n3. ", ordered!!.first)

        val task = MarkdownParser.handleSmartListContinuation("- [x] Done", "- [x] Done\n", 11)
        assertNotNull(task)
        assertEquals("- [x] Done\n- [ ] ", task!!.first)

        val exitBullet = MarkdownParser.handleSmartListContinuation("- ", "- \n", 3)
        assertNotNull(exitBullet)
        assertEquals("\n", exitBullet!!.first)
    }

    @Test
    fun parsesStandaloneImagesAndExtractsTasksOutsideCodeFences() {
        val md = """
            # Turbine Site #42

            ![Nacelle inspection](attachment://photo_20261225_001.jpg)

            - [x] Check bolt torque
            - [ ] Inspect blade leading edge
              - [ ] Document epoxy patch

            ```md
            - [ ] Not a real task
            ```

            ![Second view](attachment://photo_20261225_002.jpg)
        """.trimIndent()

        val parsed = MarkdownParser.parse(md)
        val images = parsed.blocks.filterIsInstance<MdBlock.Image>()
        assertEquals(2, images.size)
        assertEquals("Nacelle inspection", images[0].alt)
        assertEquals("attachment://photo_20261225_001.jpg", images[0].url)

        assertEquals(3, parsed.stats.taskTotal)
        assertEquals(1, parsed.stats.taskDone)
        assertEquals(3, parsed.tasks.size)
        assertEquals("Check bolt torque", parsed.tasks[0].text)
        assertTrue(parsed.tasks[0].isDone)
        assertEquals(1, parsed.tasks[2].indentLevel)

        val refs = MarkdownParser.extractAttachmentFileNames(md)
        assertEquals(listOf("photo_20261225_001.jpg", "photo_20261225_002.jpg"), refs)

        val cleaned = MarkdownParser.removeAttachmentReferences(md, "photo_20261225_001.jpg")
        assertFalse(cleaned.contains("photo_20261225_001.jpg"))
        assertTrue(cleaned.contains("photo_20261225_002.jpg"))
    }
}
