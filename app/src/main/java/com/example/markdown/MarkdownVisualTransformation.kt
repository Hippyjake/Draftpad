package com.example.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import com.example.ui.theme.SyntaxColors

class MarkdownVisualTransformation(
    private val primaryColor: Color,
    private val secondaryColor: Color,
    private val onSurfaceVariant: Color,
    private val syntax: SyntaxColors,
    private val knownTitlesLower: Set<String> = emptySet(),
    private val searchQuery: String = "",
    private val searchHighlightBg: Color = Color.Transparent,
) : VisualTransformation {

    private val fenceOpenRegex = Regex("""^\s*(`{3,}|~{3,})\s*([\w+#.-]*)\s*$""")
    private val headingRegex = Regex("""^(#{1,6})(\s+)(.*)$""")
    private val taskRegex = Regex("""^(\s*[-*+]\s+)(\[[ xX]])(\s*.*)$""")
    private val listRegex = Regex("""^(\s*(?:[-*+]|\d+[.)]))(\s+)""")
    private val hrRegex = Regex("""^\s*([-*_])\s*(\1\s*){2,}$""")
    private val boldItalicRegex = Regex("""(\*\*\*|___)(.+?)(\1)""")
    private val boldRegex = Regex("""(\*\*|__)(.+?)(\1)""")
    private val strikeRegex = Regex("""(~~)(.+?)(~~)""")
    private val inlineCodeRegex = Regex("""(`)([^`\n]+)(`)""")
    private val wikiLinkRegex = Regex("""(\[\[)([^\]|\n]+)(?:\|([^\]\n]+))?(]])""")
    private val linkRegex = Regex("""(\[)([^\]\n]+)(]\()([^)\n]+)(\))""")
    private val tagRegex = Regex("""(?:^|(?<=\s))(#[A-Za-z][A-Za-z0-9_/-]{0,40})""")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val annotated = buildAnnotatedString {
            append(raw)

            val dimStyle = SpanStyle(color = syntax.punctuationDim)
            var inFence = false
            var fenceChar = '`'
            var fenceLen = 0
            var fenceLang = ""
            val codeBlockBuf = StringBuilder()
            var codeBlockStart = 0

            var lineOffset = 0
            val lines = raw.split('\n')
            for ((index, line) in lines.withIndex()) {
                val lineEnd = lineOffset + line.length
                val trim = line.trim()

                if (!inFence) {
                    val fm = fenceOpenRegex.matchEntire(line)
                    if (fm != null) {
                        inFence = true
                        fenceChar = fm.groupValues[1][0]
                        fenceLen = fm.groupValues[1].length
                        fenceLang = fm.groupValues[2]
                        addStyle(SpanStyle(color = syntax.comment, fontWeight = FontWeight.Medium), lineOffset, lineEnd)
                        codeBlockStart = lineEnd + 1
                        codeBlockBuf.clear()
                        lineOffset = lineEnd + 1
                        continue
                    }
                } else {
                    val isClose = trim.length >= fenceLen && trim.all { it == fenceChar }
                    if (isClose) {
                        val codeStr = codeBlockBuf.toString()
                        if (codeStr.isNotEmpty()) {
                            val tokens = SyntaxHighlighter.tokenize(codeStr, fenceLang)
                            for (tok in tokens) {
                                val c = SyntaxHighlighter.colorForKind(tok.kind, syntax)
                                val s = codeBlockStart + tok.start
                                val e = codeBlockStart + tok.end
                                if (c != Color.Unspecified && s >= 0 && e <= raw.length && s < e) {
                                    addStyle(
                                        SpanStyle(
                                            color = c,
                                            fontStyle = if (tok.kind == TokenKind.COMMENT) FontStyle.Italic else FontStyle.Normal,
                                        ),
                                        s,
                                        e,
                                    )
                                }
                            }
                        }
                        addStyle(SpanStyle(color = syntax.comment, fontWeight = FontWeight.Medium), lineOffset, lineEnd)
                        inFence = false
                        codeBlockBuf.clear()
                    } else {
                        if (codeBlockBuf.isNotEmpty()) codeBlockBuf.append('\n')
                        codeBlockBuf.append(line)
                        if (lineEnd > lineOffset) {
                            addStyle(SpanStyle(background = syntax.codeBackground), lineOffset, lineEnd)
                        }
                        // If last line and unclosed fence, still highlight buffered code
                        if (index == lines.lastIndex) {
                            val codeStr = codeBlockBuf.toString()
                            val tokens = SyntaxHighlighter.tokenize(codeStr, fenceLang)
                            for (tok in tokens) {
                                val c = SyntaxHighlighter.colorForKind(tok.kind, syntax)
                                val s = codeBlockStart + tok.start
                                val e = codeBlockStart + tok.end
                                if (c != Color.Unspecified && s >= 0 && e <= raw.length && s < e) {
                                    addStyle(SpanStyle(color = c), s, e)
                                }
                            }
                        }
                    }
                    lineOffset = lineEnd + 1
                    continue
                }

                // Horizontal rule
                if (hrRegex.matches(line)) {
                    addStyle(dimStyle, lineOffset, lineEnd)
                    lineOffset = lineEnd + 1
                    continue
                }

                // Heading
                val hm = headingRegex.matchEntire(line)
                if (hm != null) {
                    val level = hm.groupValues[1].length
                    val markerLen = hm.groupValues[1].length + hm.groupValues[2].length
                    val sizeScale = when (level) {
                        1 -> 1.24.em
                        2 -> 1.16.em
                        3 -> 1.09.em
                        else -> 1.03.em
                    }
                    addStyle(SpanStyle(color = syntax.punctuationDim, fontSize = sizeScale), lineOffset, lineOffset + markerLen)
                    addStyle(
                        SpanStyle(
                            color = primaryColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = sizeScale,
                        ),
                        lineOffset + markerLen,
                        lineEnd,
                    )
                } else {
                    // Blockquote bar
                    if (trim.startsWith(">")) {
                        val gt = line.indexOf('>')
                        addStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold), lineOffset + gt, lineOffset + gt + 1)
                        addStyle(SpanStyle(color = onSurfaceVariant, fontStyle = FontStyle.Italic), lineOffset + gt + 1, lineEnd)
                    }

                    // Task list checkbox
                    val tm = taskRegex.matchEntire(line)
                    if (tm != null) {
                        val markerStart = lineOffset + tm.groupValues[1].length
                        val boxEnd = markerStart + tm.groupValues[2].length
                        val checked = tm.groupValues[2].contains('x', ignoreCase = true)
                        addStyle(SpanStyle(color = syntax.keyword, fontWeight = FontWeight.Bold), lineOffset, markerStart)
                        addStyle(
                            SpanStyle(
                                color = if (checked) syntax.string else primaryColor,
                                fontWeight = FontWeight.Bold,
                            ),
                            markerStart,
                            boxEnd,
                        )
                        if (checked) {
                            addStyle(
                                SpanStyle(
                                    color = onSurfaceVariant,
                                    textDecoration = TextDecoration.LineThrough,
                                ),
                                boxEnd,
                                lineEnd,
                            )
                        }
                    } else {
                        val lm = listRegex.find(line)
                        if (lm != null) {
                            addStyle(
                                SpanStyle(color = syntax.keyword, fontWeight = FontWeight.SemiBold),
                                lineOffset + lm.range.first,
                                lineOffset + lm.range.last + 1,
                            )
                        }
                    }

                    // Tags (only on non-heading lines)
                    for (m in tagRegex.findAll(line)) {
                        val g = m.groups[1] ?: continue
                        addStyle(
                            SpanStyle(color = syntax.tagText, background = syntax.tagBg, fontWeight = FontWeight.Medium),
                            lineOffset + g.range.first,
                            lineOffset + g.range.last + 1,
                        )
                    }
                }

                // Inline formatting
                for (m in boldItalicRegex.findAll(line)) {
                    val s = lineOffset + m.range.first
                    val e = lineOffset + m.range.last + 1
                    addStyle(dimStyle, s, s + 3)
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), s + 3, e - 3)
                    addStyle(dimStyle, e - 3, e)
                }
                for (m in boldRegex.findAll(line)) {
                    val s = lineOffset + m.range.first
                    val e = lineOffset + m.range.last + 1
                    addStyle(dimStyle, s, s + 2)
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), s + 2, e - 2)
                    addStyle(dimStyle, e - 2, e)
                }
                for (m in strikeRegex.findAll(line)) {
                    val s = lineOffset + m.range.first
                    val e = lineOffset + m.range.last + 1
                    addStyle(dimStyle, s, s + 2)
                    addStyle(SpanStyle(color = onSurfaceVariant, textDecoration = TextDecoration.LineThrough), s + 2, e - 2)
                    addStyle(dimStyle, e - 2, e)
                }
                for (m in inlineCodeRegex.findAll(line)) {
                    val s = lineOffset + m.range.first
                    val e = lineOffset + m.range.last + 1
                    addStyle(dimStyle, s, s + 1)
                    addStyle(SpanStyle(color = syntax.number, background = syntax.codeBackground), s + 1, e - 1)
                    addStyle(dimStyle, e - 1, e)
                }
                for (m in wikiLinkRegex.findAll(line)) {
                    val target = m.groupValues[2].trim().lowercase()
                    val resolved = knownTitlesLower.isEmpty() || target in knownTitlesLower
                    val fg = if (resolved) syntax.wikiLinkResolved else syntax.wikiLinkUnresolved
                    val bg = if (resolved) syntax.wikiLinkResolvedBg else syntax.wikiLinkUnresolvedBg
                    val s = lineOffset + m.range.first
                    val e = lineOffset + m.range.last + 1
                    addStyle(dimStyle, s, s + 2)
                    addStyle(SpanStyle(color = fg, background = bg, fontWeight = FontWeight.Medium), s + 2, e - 2)
                    addStyle(dimStyle, e - 2, e)
                }
                for (m in linkRegex.findAll(line)) {
                    val g1 = m.groups[1] ?: continue
                    val g2 = m.groups[2] ?: continue
                    val g3 = m.groups[3] ?: continue
                    val g4 = m.groups[4] ?: continue
                    val g5 = m.groups[5] ?: continue
                    addStyle(dimStyle, lineOffset + g1.range.first, lineOffset + g1.range.last + 1)
                    addStyle(
                        SpanStyle(color = secondaryColor, textDecoration = TextDecoration.Underline),
                        lineOffset + g2.range.first,
                        lineOffset + g2.range.last + 1,
                    )
                    addStyle(dimStyle, lineOffset + g3.range.first, lineOffset + g3.range.last + 1)
                    addStyle(SpanStyle(color = syntax.comment), lineOffset + g4.range.first, lineOffset + g4.range.last + 1)
                    addStyle(dimStyle, lineOffset + g5.range.first, lineOffset + g5.range.last + 1)
                }

                lineOffset = lineEnd + 1
            }

            // Search query highlight overlay
            if (searchQuery.isNotEmpty() && searchHighlightBg != Color.Transparent) {
                var idx = raw.indexOf(searchQuery, 0, ignoreCase = true)
                while (idx >= 0) {
                    addStyle(
                        SpanStyle(background = searchHighlightBg, fontWeight = FontWeight.SemiBold),
                        idx,
                        idx + searchQuery.length,
                    )
                    idx = raw.indexOf(searchQuery, idx + searchQuery.length, ignoreCase = true)
                }
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }
}
