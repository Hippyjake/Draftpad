package com.example.markdown

enum class TableAlignment {
    LEFT,
    CENTER,
    RIGHT,
}

enum class CalloutType(val title: String) {
    NOTE("Note"),
    TIP("Tip"),
    IMPORTANT("Important"),
    WARNING("Warning"),
    CAUTION("Caution"),
}

sealed class MdInline {
    data class Text(val text: String) : MdInline()
    data class Bold(val children: List<MdInline>) : MdInline()
    data class Italic(val children: List<MdInline>) : MdInline()
    data class BoldItalic(val children: List<MdInline>) : MdInline()
    data class Strikethrough(val children: List<MdInline>) : MdInline()
    data class InlineCode(val code: String) : MdInline()
    data class Link(val text: List<MdInline>, val url: String) : MdInline()
    data class Image(val alt: String, val url: String) : MdInline()
    data class WikiLink(val target: String, val display: String) : MdInline()
    data class Tag(val path: String) : MdInline()
}

data class MdListItem(
    val sourceLine: Int,
    val content: List<MdInline>,
    val isTask: Boolean = false,
    val isChecked: Boolean = false,
    val orderedNumber: Int? = null,
    val indentLevel: Int = 0,
)

sealed class MdBlock(open val startLine: Int) {
    data class Heading(
        override val startLine: Int,
        val level: Int,
        val rawText: String,
        val inlines: List<MdInline>,
        val anchorId: String,
    ) : MdBlock(startLine)

    data class Paragraph(
        override val startLine: Int,
        val inlines: List<MdInline>,
    ) : MdBlock(startLine)

    data class CodeBlock(
        override val startLine: Int,
        val language: String,
        val code: String,
    ) : MdBlock(startLine)

    data class Blockquote(
        override val startLine: Int,
        val calloutType: CalloutType?,
        val blocks: List<MdBlock>,
    ) : MdBlock(startLine)

    data class BulletOrTaskList(
        override val startLine: Int,
        val items: List<MdListItem>,
    ) : MdBlock(startLine)

    data class OrderedList(
        override val startLine: Int,
        val items: List<MdListItem>,
    ) : MdBlock(startLine)

    data class Table(
        override val startLine: Int,
        val headers: List<List<MdInline>>,
        val alignments: List<TableAlignment>,
        val rows: List<List<List<MdInline>>>,
    ) : MdBlock(startLine)

    data class HorizontalRule(
        override val startLine: Int,
    ) : MdBlock(startLine)

    data class Image(
        override val startLine: Int,
        val alt: String,
        val url: String,
    ) : MdBlock(startLine)
}

data class ExtractedWikiLink(
    val targetTitle: String,
    val displayAlias: String?,
    val lineIndex: Int,
    val snippet: String,
)

data class ExtractedHeading(
    val level: Int,
    val text: String,
    val anchorId: String,
    val lineIndex: Int,
)

data class ExtractedTask(
    val lineIndex: Int,
    val text: String,
    val isDone: Boolean,
    val indentLevel: Int = 0,
)

data class DocumentStats(
    val words: Int,
    val characters: Int,
    val lines: Int,
    val readingTimeMinutes: Int,
    val wikiLinkCount: Int,
    val tagCount: Int,
    val taskTotal: Int = 0,
    val taskDone: Int = 0,
)

data class ParsedDocument(
    val blocks: List<MdBlock>,
    val headings: List<ExtractedHeading>,
    val wikiLinks: List<ExtractedWikiLink>,
    val tags: List<String>,
    val stats: DocumentStats,
    val tasks: List<ExtractedTask> = emptyList(),
)
