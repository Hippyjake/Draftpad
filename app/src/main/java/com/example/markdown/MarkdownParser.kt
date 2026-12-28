package com.example.markdown

object MarkdownParser {

    private val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
    private val hrRegex = Regex("""^\s*([-*_])\s*(\1\s*){2,}$""")
    private val taskRegex = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s*(.*)$""")
    private val bulletRegex = Regex("""^(\s*)[-*+]\s+(.*)$""")
    private val orderedRegex = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
    private val fenceRegex = Regex("""^\s*(`{3,}|~{3,})\s*([\w+#.-]*)\s*$""")
    private val calloutRegex = Regex("""^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val wikiLinkRegex = Regex("""\[\[([^\]|\n]+)(?:\|([^\]\n]+))?]]""")
    // Matches #tag or #parent/child preceded by start-of-string or whitespace (never inside words, URLs, or hex colors)
    private val inlineTagRegex = Regex("""(?:^|(?<=\s))#([A-Za-z][A-Za-z0-9_/-]{0,40})""")
    private val urlRegex = Regex("""^https?://\S+""")
    private val standaloneImageRegex = Regex("""^!\[([^\]\n]*)\]\(([^)\n]+)\)$""")
    private val attachmentRefRegex = Regex("""!\[[^\]]*\]\(attachment://([A-Za-z0-9._-]+)\)""")

    fun parse(markdown: String): ParsedDocument {
        val lines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val blocks = parseBlocks(lines, baseLine = 0)
        val headings = mutableListOf<ExtractedHeading>()
        val wikiLinks = mutableListOf<ExtractedWikiLink>()
        val tagsSet = linkedSetOf<String>()
        val tasks = mutableListOf<ExtractedTask>()

        collectHeadings(blocks, headings)
        extractLinksAndTagsOutsideCode(lines, wikiLinks, tagsSet)
        collectTasksOutsideCode(lines, tasks)

        val words = countWords(markdown)
        val chars = markdown.length
        val readMinutes = if (words == 0) 0 else maxOf(1, (words + 199) / 200)
        val doneCount = tasks.count { it.isDone }

        return ParsedDocument(
            blocks = blocks,
            headings = headings,
            wikiLinks = wikiLinks,
            tags = tagsSet.toList(),
            stats = DocumentStats(
                words = words,
                characters = chars,
                lines = lines.size,
                readingTimeMinutes = readMinutes,
                wikiLinkCount = wikiLinks.size,
                tagCount = tagsSet.size,
                taskTotal = tasks.size,
                taskDone = doneCount,
            ),
            tasks = tasks,
        )
    }

    private fun parseBlocks(lines: List<String>, baseLine: Int): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        var i = 0
        val n = lines.size
        while (i < n) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block
            val fenceMatch = fenceRegex.matchEntire(line)
            if (fenceMatch != null) {
                val fenceMarker = fenceMatch.groupValues[1]
                val fenceChar = fenceMarker[0]
                val lang = fenceMatch.groupValues[2]
                val startLine = baseLine + i
                i++
                val codeLines = mutableListOf<String>()
                while (i < n) {
                    val closeTrim = lines[i].trim()
                    if (closeTrim.length >= fenceMarker.length && closeTrim.all { it == fenceChar }) {
                        i++
                        break
                    }
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(MdBlock.CodeBlock(startLine, lang, codeLines.joinToString("\n")))
                continue
            }

            // Heading
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val raw = headingMatch.groupValues[2].trim().trimEnd('#').trim()
                val inlines = parseInlines(raw)
                val anchor = slugify(plainText(inlines))
                blocks.add(MdBlock.Heading(baseLine + i, level, raw, inlines, anchor))
                i++
                continue
            }

            // Horizontal Rule
            if (hrRegex.matches(trimmed)) {
                blocks.add(MdBlock.HorizontalRule(baseLine + i))
                i++
                continue
            }

            // Standalone Image
            val imgMatch = standaloneImageRegex.matchEntire(trimmed)
            if (imgMatch != null) {
                blocks.add(
                    MdBlock.Image(
                        startLine = baseLine + i,
                        alt = imgMatch.groupValues[1].trim(),
                        url = imgMatch.groupValues[2].trim(),
                    )
                )
                i++
                continue
            }

            // Blockquote / Callout
            if (trimmed.startsWith(">")) {
                val startLine = baseLine + i
                val quoteLines = mutableListOf<String>()
                while (i < n && lines[i].trim().startsWith(">")) {
                    val after = lines[i].trim().removePrefix(">").removePrefix(" ")
                    quoteLines.add(after)
                    i++
                }
                var calloutType: CalloutType? = null
                if (quoteLines.isNotEmpty()) {
                    val calloutMatch = calloutRegex.matchEntire(quoteLines.first().trim())
                    if (calloutMatch != null) {
                        calloutType = runCatching {
                            CalloutType.valueOf(calloutMatch.groupValues[1].uppercase())
                        }.getOrNull()
                        val remainder = calloutMatch.groupValues[2].trim()
                        if (remainder.isNotEmpty()) {
                            quoteLines[0] = remainder
                        } else {
                            quoteLines.removeAt(0)
                        }
                    }
                }
                blocks.add(
                    MdBlock.Blockquote(
                        startLine = startLine,
                        calloutType = calloutType,
                        blocks = parseBlocks(quoteLines, startLine),
                    )
                )
                continue
            }

            // GFM Table
            if (i + 1 < n && isTableHeaderRow(line) && isTableDelimiterRow(lines[i + 1])) {
                val startLine = baseLine + i
                val headerCells = splitTableRow(line).map { parseInlines(it) }
                val alignments = parseTableAlignments(lines[i + 1], headerCells.size)
                i += 2
                val rows = mutableListOf<List<List<MdInline>>>()
                while (i < n && lines[i].trim().isNotEmpty() && lines[i].contains('|')) {
                    val rawCells = splitTableRow(lines[i])
                    val padded = (0 until headerCells.size).map { col ->
                        parseInlines(rawCells.getOrElse(col) { "" })
                    }
                    rows.add(padded)
                    i++
                }
                blocks.add(MdBlock.Table(startLine, headerCells, alignments, rows))
                continue
            }

            // Task list or Bullet list
            if (taskRegex.matches(line) || bulletRegex.matches(line)) {
                val startLine = baseLine + i
                val items = mutableListOf<MdListItem>()
                while (i < n) {
                    val tm = taskRegex.matchEntire(lines[i])
                    if (tm != null) {
                        val indent = (tm.groupValues[1].replace("\t", "  ").length) / 2
                        val checked = tm.groupValues[2].equals("x", ignoreCase = true)
                        items.add(
                            MdListItem(
                                sourceLine = baseLine + i,
                                content = parseInlines(tm.groupValues[3]),
                                isTask = true,
                                isChecked = checked,
                                indentLevel = indent.coerceAtMost(4),
                            )
                        )
                        i++
                        continue
                    }
                    val bm = bulletRegex.matchEntire(lines[i])
                    if (bm != null) {
                        val indent = (bm.groupValues[1].replace("\t", "  ").length) / 2
                        items.add(
                            MdListItem(
                                sourceLine = baseLine + i,
                                content = parseInlines(bm.groupValues[2]),
                                isTask = false,
                                indentLevel = indent.coerceAtMost(4),
                            )
                        )
                        i++
                        continue
                    }
                    break
                }
                blocks.add(MdBlock.BulletOrTaskList(startLine, items))
                continue
            }

            // Ordered list
            if (orderedRegex.matches(line)) {
                val startLine = baseLine + i
                val items = mutableListOf<MdListItem>()
                while (i < n) {
                    val om = orderedRegex.matchEntire(lines[i]) ?: break
                    val indent = (om.groupValues[1].replace("\t", "  ").length) / 2
                    val num = om.groupValues[2].toIntOrNull() ?: (items.size + 1)
                    items.add(
                        MdListItem(
                            sourceLine = baseLine + i,
                            content = parseInlines(om.groupValues[3]),
                            orderedNumber = num,
                            indentLevel = indent.coerceAtMost(4),
                        )
                    )
                    i++
                }
                blocks.add(MdBlock.OrderedList(startLine, items))
                continue
            }

            // Paragraph
            val startLine = baseLine + i
            val paraLines = mutableListOf<String>()
            while (i < n) {
                val cur = lines[i]
                val curTrim = cur.trim()
                if (curTrim.isEmpty() ||
                    fenceRegex.matches(cur) ||
                    headingRegex.matches(curTrim) ||
                    hrRegex.matches(curTrim) ||
                    standaloneImageRegex.matches(curTrim) ||
                    curTrim.startsWith(">") ||
                    taskRegex.matches(cur) ||
                    bulletRegex.matches(cur) ||
                    orderedRegex.matches(cur) ||
                    (i + 1 < n && isTableHeaderRow(cur) && isTableDelimiterRow(lines[i + 1]))
                ) {
                    break
                }
                paraLines.add(curTrim)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MdBlock.Paragraph(startLine, parseInlines(paraLines.joinToString(" "))))
            } else {
                i++
            }
        }
        return blocks
    }

    private fun isTableHeaderRow(line: String): Boolean = line.contains('|') && line.trim().isNotEmpty()

    private fun isTableDelimiterRow(line: String): Boolean {
        val cells = splitTableRow(line)
        if (cells.isEmpty()) return false
        return cells.all { cell ->
            val t = cell.trim()
            t.matches(Regex("""^:?-{2,}:?$"""))
        }
    }

    private fun splitTableRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) {
            trimmed = trimmed.substring(0, trimmed.length - 1)
        }
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < trimmed.length) {
            if (trimmed[i] == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
                sb.append('|')
                i += 2
            } else if (trimmed[i] == '|') {
                result.add(sb.toString().trim())
                sb.clear()
                i++
            } else {
                sb.append(trimmed[i])
                i++
            }
        }
        result.add(sb.toString().trim())
        return result
    }

    private fun parseTableAlignments(line: String, count: Int): List<TableAlignment> {
        val cells = splitTableRow(line)
        return (0 until count).map { idx ->
            val c = cells.getOrElse(idx) { "" }.trim()
            val left = c.startsWith(":")
            val right = c.endsWith(":")
            when {
                left && right -> TableAlignment.CENTER
                right -> TableAlignment.RIGHT
                else -> TableAlignment.LEFT
            }
        }
    }

    fun parseInlines(input: String): List<MdInline> {
        val out = mutableListOf<MdInline>()
        val sb = StringBuilder()
        var i = 0
        val n = input.length

        fun flushText() {
            if (sb.isNotEmpty()) {
                out.add(MdInline.Text(sb.toString()))
                sb.clear()
            }
        }

        while (i < n) {
            val ch = input[i]

            // Escape char
            if (ch == '\\' && i + 1 < n && input[i + 1] in "\\`*_{}[]()#+-.!~|") {
                sb.append(input[i + 1])
                i += 2
                continue
            }

            // Inline code
            if (ch == '`') {
                val close = input.indexOf('`', i + 1)
                if (close > i) {
                    flushText()
                    out.add(MdInline.InlineCode(input.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }

            // Wiki link [[target|alias]] or [[target]]
            if (ch == '[' && i + 1 < n && input[i + 1] == '[') {
                val close = input.indexOf("]]", i + 2)
                if (close > i + 1) {
                    val inner = input.substring(i + 2, close)
                    if (!inner.contains('\n') && inner.isNotBlank()) {
                        flushText()
                        val pipe = inner.indexOf('|')
                        val target = (if (pipe >= 0) inner.substring(0, pipe) else inner).trim()
                        val display = (if (pipe >= 0) inner.substring(pipe + 1) else target).trim()
                        out.add(MdInline.WikiLink(target, display.ifEmpty { target }))
                        i = close + 2
                        continue
                    }
                }
            }

            // Image ![alt](url)
            if (ch == '!' && i + 1 < n && input[i + 1] == '[') {
                val closeBracket = input.indexOf(']', i + 2)
                if (closeBracket > i && closeBracket + 1 < n && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 1) {
                        flushText()
                        out.add(
                            MdInline.Image(
                                alt = input.substring(i + 2, closeBracket),
                                url = input.substring(closeBracket + 2, closeParen).trim(),
                            )
                        )
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Markdown link [text](url)
            if (ch == '[') {
                val closeBracket = input.indexOf(']', i + 1)
                if (closeBracket > i && closeBracket + 1 < n && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 1) {
                        flushText()
                        val label = input.substring(i + 1, closeBracket)
                        val url = input.substring(closeBracket + 2, closeParen).trim()
                        out.add(MdInline.Link(parseInlines(label), url))
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // BoldItalic *** or ___
            if ((ch == '*' || ch == '_') && i + 2 < n && input[i + 1] == ch && input[i + 2] == ch) {
                val marker = input.substring(i, i + 3)
                val close = input.indexOf(marker, i + 3)
                if (close > i + 3) {
                    flushText()
                    out.add(MdInline.BoldItalic(parseInlines(input.substring(i + 3, close))))
                    i = close + 3
                    continue
                }
            }

            // Bold ** or __
            if ((ch == '*' || ch == '_') && i + 1 < n && input[i + 1] == ch) {
                val marker = input.substring(i, i + 2)
                val close = input.indexOf(marker, i + 2)
                if (close > i + 2) {
                    flushText()
                    out.add(MdInline.Bold(parseInlines(input.substring(i + 2, close))))
                    i = close + 2
                    continue
                }
            }

            // Strikethrough ~~
            if (ch == '~' && i + 1 < n && input[i + 1] == '~') {
                val close = input.indexOf("~~", i + 2)
                if (close > i + 2) {
                    flushText()
                    out.add(MdInline.Strikethrough(parseInlines(input.substring(i + 2, close))))
                    i = close + 2
                    continue
                }
            }

            // Italic * or _
            if ((ch == '*' || ch == '_') && i + 1 < n && !input[i + 1].isWhitespace()) {
                val prevOk = ch == '*' || i == 0 || !input[i - 1].isLetterOrDigit()
                if (prevOk) {
                    val close = input.indexOf(ch, i + 1)
                    if (close > i + 1 && !input[close - 1].isWhitespace()) {
                        flushText()
                        out.add(MdInline.Italic(parseInlines(input.substring(i + 1, close))))
                        i = close + 1
                        continue
                    }
                }
            }

            // Inline #tag (must be start of input or preceded by whitespace)
            if (ch == '#' && (i == 0 || input[i - 1].isWhitespace()) && i + 1 < n && input[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (input[j].isLetterOrDigit() || input[j] in "_/-")) j++
                val tag = input.substring(i + 1, j).trimEnd('-', '/', '_')
                if (tag.isNotEmpty() && tag.first().isLetter()) {
                    flushText()
                    out.add(MdInline.Tag(tag.lowercase()))
                    i = i + 1 + tag.length
                    continue
                }
            }

            // Auto-link bare URL
            if (ch == 'h' && (i == 0 || input[i - 1].isWhitespace())) {
                val urlMatch = urlRegex.find(input.substring(i))
                if (urlMatch != null) {
                    val rawUrl = urlMatch.value.trimEnd('.', ',', ';', ')', '!')
                    flushText()
                    out.add(MdInline.Link(listOf(MdInline.Text(rawUrl)), rawUrl))
                    i += rawUrl.length
                    continue
                }
            }

            sb.append(ch)
            i++
        }
        flushText()
        return out
    }

    private fun collectHeadings(blocks: List<MdBlock>, out: MutableList<ExtractedHeading>) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> out.add(
                    ExtractedHeading(
                        level = block.level,
                        text = plainText(block.inlines),
                        anchorId = block.anchorId,
                        lineIndex = block.startLine,
                    )
                )
                is MdBlock.Blockquote -> collectHeadings(block.blocks, out)
                else -> Unit
            }
        }
    }

    private fun extractLinksAndTagsOutsideCode(
        lines: List<String>,
        wikiLinks: MutableList<ExtractedWikiLink>,
        tags: MutableSet<String>,
    ) {
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        lines.forEachIndexed { idx, line ->
            val trim = line.trim()
            if (!inFence) {
                val fm = fenceRegex.matchEntire(line)
                if (fm != null) {
                    inFence = true
                    fenceChar = fm.groupValues[1][0]
                    fenceLen = fm.groupValues[1].length
                    return@forEachIndexed
                }
            } else {
                if (trim.length >= fenceLen && trim.all { it == fenceChar }) {
                    inFence = false
                }
                return@forEachIndexed
            }

            // Strip inline code spans so `#tag` and `[[link]]` inside code aren't indexed
            val scrubbed = stripInlineCode(line)
            val snippet = line.trim().take(120)
            for (m in wikiLinkRegex.findAll(scrubbed)) {
                val target = m.groupValues[1].trim()
                val alias = m.groupValues[2].trim().ifEmpty { null }
                if (target.isNotEmpty()) {
                    wikiLinks.add(ExtractedWikiLink(target, alias, idx, snippet))
                }
            }

            // Skip heading lines when extracting #tags so `# Title` never matches
            if (!headingRegex.matches(trim)) {
                for (m in inlineTagRegex.findAll(scrubbed)) {
                    val tag = m.groupValues[1].trimEnd('-', '/', '_').lowercase()
                    if (tag.isNotEmpty()) {
                        tags.add(tag)
                    }
                }
            }
        }
    }

    private fun stripInlineCode(line: String): String {
        val sb = StringBuilder(line.length)
        var i = 0
        while (i < line.length) {
            if (line[i] == '`') {
                val close = line.indexOf('`', i + 1)
                if (close > i) {
                    repeat(close - i + 1) { sb.append(' ') }
                    i = close + 1
                    continue
                }
            }
            sb.append(line[i])
            i++
        }
        return sb.toString()
    }

    fun plainText(inlines: List<MdInline>): String = buildString {
        for (item in inlines) {
            when (item) {
                is MdInline.Text -> append(item.text)
                is MdInline.Bold -> append(plainText(item.children))
                is MdInline.Italic -> append(plainText(item.children))
                is MdInline.BoldItalic -> append(plainText(item.children))
                is MdInline.Strikethrough -> append(plainText(item.children))
                is MdInline.InlineCode -> append(item.code)
                is MdInline.Link -> append(plainText(item.text))
                is MdInline.Image -> append(item.alt)
                is MdInline.WikiLink -> append(item.display)
                is MdInline.Tag -> append("#").append(item.path)
            }
        }
    }

    fun extractSnippet(markdown: String, maxChars: Int = 110): String {
        var inFence = false
        for (rawLine in markdown.lines()) {
            val t = rawLine.trim()
            if (t.startsWith("```") || t.startsWith("~~~")) {
                inFence = !inFence
                continue
            }
            if (inFence || t.isEmpty() || headingRegex.matches(t) || hrRegex.matches(t)) continue
            val cleaned = t
                .removePrefix(">").trim()
                .replace(Regex("""^[-*+]\s+\[[ xX]]\s*"""), "")
                .replace(Regex("""^[-*+]\s+"""), "")
                .replace(Regex("""^\d+[.)]\s+"""), "")
                .replace(wikiLinkRegex) { m -> m.groupValues[2].ifBlank { m.groupValues[1] } }
                .replace(Regex("""[*_`~]"""), "")
                .replace(Regex("""\[([^]]+)]\([^)]+\)"""), "$1")
                .trim()
            if (cleaned.isNotEmpty()) {
                return if (cleaned.length > maxChars) cleaned.take(maxChars - 1).trimEnd() + "…" else cleaned
            }
        }
        return ""
    }

    fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        var count = 0
        var inWord = false
        for (ch in text) {
            if (ch.isLetterOrDigit()) {
                if (!inWord) {
                    count++
                    inWord = true
                }
            } else if (ch != '\'' && ch != '-') {
                inWord = false
            }
        }
        return count
    }

    fun slugify(text: String): String =
        text.lowercase()
            .replace(Regex("""[^a-z0-9\s-]"""), "")
            .trim()
            .replace(Regex("""[\s-]+"""), "-")
            .ifEmpty { "section" }

    fun toggleTaskAtLine(markdown: String, lineIndex: Int): String {
        val lines = markdown.replace("\r\n", "\n").split("\n").toMutableList()
        if (lineIndex !in lines.indices) return markdown
        val line = lines[lineIndex]
        val updated = when {
            line.contains("[ ]") -> line.replaceFirst("[ ]", "[x]")
            line.contains("[x]") -> line.replaceFirst("[x]", "[ ]")
            line.contains("[X]") -> line.replaceFirst("[X]", "[ ]")
            else -> line
        }
        lines[lineIndex] = updated
        return lines.joinToString("\n")
    }

    /**
     * If the cursor is currently inside an unclosed `[[query` wiki link, returns the query text
     * and the index of `[[`. Returns null otherwise.
     */
    fun detectActiveWikiTrigger(text: String, cursor: Int): Pair<Int, String>? {
        val safeCursor = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0))
            .let { if (it == -1 || safeCursor == 0) 0 else it + 1 }
        val before = text.substring(lineStart, safeCursor)
        val openIdx = before.lastIndexOf("[[")
        if (openIdx == -1) return null
        val afterOpen = before.substring(openIdx + 2)
        if (afterOpen.contains("]]") || afterOpen.contains('|')) return null
        return (lineStart + openIdx) to afterOpen
    }

    /**
     * Rewrites all `[[oldTitle]]` / `[[oldTitle|alias]]` occurrences outside code blocks to `newTitle`.
     */
    fun rewriteWikiLinks(markdown: String, oldTitle: String, newTitle: String): Pair<String, Boolean> {
        var changed = false
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        val outLines = markdown.replace("\r\n", "\n").split("\n").map { line ->
            val trim = line.trim()
            if (!inFence) {
                val fm = fenceRegex.matchEntire(line)
                if (fm != null) {
                    inFence = true
                    fenceChar = fm.groupValues[1][0]
                    fenceLen = fm.groupValues[1].length
                    return@map line
                }
            } else {
                if (trim.length >= fenceLen && trim.all { it == fenceChar }) {
                    inFence = false
                }
                return@map line
            }
            wikiLinkRegex.replace(line) { m ->
                val target = m.groupValues[1].trim()
                val alias = m.groupValues[2]
                if (target.equals(oldTitle.trim(), ignoreCase = true)) {
                    changed = true
                    if (alias.isNotEmpty()) "[[$newTitle|$alias]]" else "[[$newTitle]]"
                } else {
                    m.value
                }
            }
        }
        return outLines.joinToString("\n") to changed
    }

    /**
     * Wraps the first plain-text mention of [targetTitle] outside code blocks and existing wiki links.
     */
    fun convertFirstUnlinkedMention(markdown: String, targetTitle: String): String {
        val pattern = Regex("""(?<!\[)(?<![A-Za-z0-9])${Regex.escape(targetTitle)}(?![A-Za-z0-9])(?!])""", RegexOption.IGNORE_CASE)
        var replaced = false
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        val lines = markdown.replace("\r\n", "\n").split("\n").map { line ->
            val trim = line.trim()
            if (!inFence) {
                val fm = fenceRegex.matchEntire(line)
                if (fm != null) {
                    inFence = true
                    fenceChar = fm.groupValues[1][0]
                    fenceLen = fm.groupValues[1].length
                    return@map line
                }
            } else {
                if (trim.length >= fenceLen && trim.all { it == fenceChar }) inFence = false
                return@map line
            }
            if (replaced || headingRegex.matches(trim)) return@map line
            val match = pattern.find(line) ?: return@map line
            // Make sure match is not inside [[...]] or `...`
            val before = line.substring(0, match.range.first)
            val openWiki = before.lastIndexOf("[[")
            val closeWiki = before.lastIndexOf("]]")
            val tickCount = before.count { it == '`' }
            if (openWiki > closeWiki || tickCount % 2 == 1) return@map line
            replaced = true
            val matchedText = match.value
            val replacement = if (matchedText == targetTitle) {
                "[[$targetTitle]]"
            } else {
                "[[$targetTitle|$matchedText]]"
            }
            line.replaceRange(match.range, replacement)
        }
        return lines.joinToString("\n")
    }

    fun hasUnlinkedMention(markdown: String, targetTitle: String): String? {
        if (targetTitle.trim().length < 3) return null
        val pattern = Regex("""(?<![A-Za-z0-9])${Regex.escape(targetTitle.trim())}(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        for (line in markdown.replace("\r\n", "\n").split("\n")) {
            val trim = line.trim()
            if (!inFence) {
                val fm = fenceRegex.matchEntire(line)
                if (fm != null) {
                    inFence = true
                    fenceChar = fm.groupValues[1][0]
                    fenceLen = fm.groupValues[1].length
                    continue
                }
            } else {
                if (trim.length >= fenceLen && trim.all { it == fenceChar }) inFence = false
                continue
            }
            if (headingRegex.matches(trim)) continue
            val scrubbed = stripInlineCode(line).replace(wikiLinkRegex, " ")
            if (pattern.containsMatchIn(scrubbed)) {
                return trim.take(120)
            }
        }
        return null
    }

    /**
     * Detects an active `/query` slash command trigger at line start or immediately after whitespace.
     * Returns (slashIndex, queryWithoutSlash) or null.
     */
    fun detectActiveSlashTrigger(text: String, cursor: Int): Pair<Int, String>? {
        val safeCursor = cursor.coerceIn(0, text.length)
        if (safeCursor == 0) return null
        val lineStart = text.lastIndexOf('\n', safeCursor - 1).let { if (it == -1) 0 else it + 1 }
        val before = text.substring(lineStart, safeCursor)
        val slashIdxInLine = before.lastIndexOf('/')
        if (slashIdxInLine == -1) return null
        // Must be at start of line or preceded by whitespace (avoids URLs like https://)
        if (slashIdxInLine > 0 && !before[slashIdxInLine - 1].isWhitespace()) return null
        val query = before.substring(slashIdxInLine + 1)
        if (query.any { it.isWhitespace() || it == '/' } || query.length > 18) return null
        return (lineStart + slashIdxInLine) to query
    }

    private val taskLinePrefixRegex = Regex("""^(\s*)([-*+])\s+\[[ xX]]\s(.*)$""")
    private val bulletLinePrefixRegex = Regex("""^(\s*)([-*+])\s(.*)$""")
    private val orderedLinePrefixRegex = Regex("""^(\s*)(\d+)([.)])\s(.*)$""")

    /**
     * Handles smart Enter continuation for bullets, numbered lists (auto-incrementing), and checklists.
     * Pressing Enter on an empty list item clears the marker to exit the list cleanly.
     */
    fun handleSmartListContinuation(oldText: String, newText: String, newCursor: Int): Pair<String, Int>? {
        if (newText.length != oldText.length + 1) return null
        val insertPos = newCursor - 1
        if (insertPos < 0 || insertPos >= newText.length || newText[insertPos] != '\n') return null

        val prevLineStart = newText.lastIndexOf('\n', (insertPos - 1).coerceAtLeast(0))
            .let { if (it == -1 || insertPos == 0) 0 else it + 1 }
        val prevLine = newText.substring(prevLineStart, insertPos)

        // Task list
        taskLinePrefixRegex.matchEntire(prevLine)?.let { m ->
            val indent = m.groupValues[1]
            val bullet = m.groupValues[2]
            val body = m.groupValues[3]
            return if (body.isBlank()) {
                val updated = newText.removeRange(prevLineStart, insertPos)
                updated to prevLineStart
            } else {
                val prefix = "$indent$bullet [ ] "
                val updated = newText.substring(0, newCursor) + prefix + newText.substring(newCursor)
                updated to (newCursor + prefix.length)
            }
        }

        // Bullet list
        bulletLinePrefixRegex.matchEntire(prevLine)?.let { m ->
            val indent = m.groupValues[1]
            val bullet = m.groupValues[2]
            val body = m.groupValues[3]
            return if (body.isBlank()) {
                val updated = newText.removeRange(prevLineStart, insertPos)
                updated to prevLineStart
            } else {
                val prefix = "$indent$bullet "
                val updated = newText.substring(0, newCursor) + prefix + newText.substring(newCursor)
                updated to (newCursor + prefix.length)
            }
        }

        // Ordered list
        orderedLinePrefixRegex.matchEntire(prevLine)?.let { m ->
            val indent = m.groupValues[1]
            val number = m.groupValues[2].toIntOrNull() ?: 1
            val delim = m.groupValues[3]
            val body = m.groupValues[4]
            return if (body.isBlank()) {
                val updated = newText.removeRange(prevLineStart, insertPos)
                updated to prevLineStart
            } else {
                val prefix = "$indent${number + 1}$delim "
                val updated = newText.substring(0, newCursor) + prefix + newText.substring(newCursor)
                updated to (newCursor + prefix.length)
            }
        }

        return null
    }

    private fun collectTasksOutsideCode(lines: List<String>, out: MutableList<ExtractedTask>) {
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        for ((idx, rawLine) in lines.withIndex()) {
            val fenceMatch = fenceRegex.matchEntire(rawLine)
            if (!inFence && fenceMatch != null) {
                inFence = true
                fenceChar = fenceMatch.groupValues[1][0]
                fenceLen = fenceMatch.groupValues[1].length
                continue
            }
            if (inFence) {
                val closeTrim = rawLine.trim()
                if (closeTrim.length >= fenceLen && closeTrim.all { it == fenceChar }) {
                    inFence = false
                }
                continue
            }
            val tm = taskRegex.matchEntire(rawLine) ?: continue
            val indent = (tm.groupValues[1].replace("\t", "  ").length) / 2
            val isDone = tm.groupValues[2].equals("x", ignoreCase = true)
            val text = tm.groupValues[3].trim()
            if (text.isNotEmpty()) {
                out.add(
                    ExtractedTask(
                        lineIndex = idx,
                        text = text,
                        isDone = isDone,
                        indentLevel = indent.coerceAtMost(4),
                    )
                )
            }
        }
    }

    fun extractAttachmentFileNames(markdown: String): List<String> {
        if (!markdown.contains("attachment://")) return emptyList()
        return attachmentRefRegex.findAll(markdown)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
    }

    fun removeAttachmentReferences(markdown: String, fileName: String): String {
        val escaped = Regex.escape(fileName)
        val linePattern = Regex("""^!\[[^\]]*\]\(attachment://$escaped\)\s*$""")
        val inlinePattern = Regex("""!\[[^\]]*\]\(attachment://$escaped\)""")
        val lines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val updated = lines.mapNotNull { line ->
            when {
                linePattern.matches(line.trim()) -> null
                line.contains("attachment://$fileName") -> line.replace(inlinePattern, "").trimEnd()
                else -> line
            }
        }
        return updated.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n")
    }
}
