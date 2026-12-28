package com.example.markdown

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    HTML("HTML", "html", "text/html"),
    PDF("PDF", "pdf", "application/pdf"),
    MARKDOWN("Markdown", "md", "text/markdown"),
}

enum class ExportTheme(val label: String) {
    LIGHT_PAPER("Light Paper"),
    MATCH_APP("Match App"),
    DARK_STUDIO("Dark Studio"),
    WARM_SEPIA("Warm Sepia"),
}

enum class ExportFontStyle(val label: String) {
    SERIF("Editorial Serif"),
    SANS("Modern Sans"),
}

data class ExportOptions(
    val format: ExportFormat = ExportFormat.HTML,
    val theme: ExportTheme = ExportTheme.LIGHT_PAPER,
    val fontStyle: ExportFontStyle = ExportFontStyle.SERIF,
    val includeToc: Boolean = false,
    val includeBacklinks: Boolean = true,
)

data class ExportBacklinkEntry(
    val title: String,
    val snippet: String,
)

object HtmlExporter {

    private data class Palette(
        val bg: String,
        val surface: String,
        val text: String,
        val muted: String,
        val primary: String,
        val accent: String,
        val border: String,
        val codeBg: String,
        val kw: String,
        val str: String,
        val cmt: String,
        val num: String,
        val type: String,
        val fn: String,
        val ann: String,
    )

    fun renderDocument(
        title: String,
        parsed: ParsedDocument,
        options: ExportOptions,
        appIsDark: Boolean,
        backlinks: List<ExportBacklinkEntry> = emptyList(),
        knownTitlesLower: Set<String> = emptySet(),
    ): String {
        val useDark = when (options.theme) {
            ExportTheme.DARK_STUDIO -> true
            ExportTheme.MATCH_APP -> appIsDark
            else -> false
        }
        val palette = when {
            options.theme == ExportTheme.WARM_SEPIA -> Palette(
                bg = "#F5EFE2", surface = "#FBF7EE", text = "#2D251E", muted = "#6B5E51",
                primary = "#6E4226", accent = "#A0522D", border = "#DDD2BE", codeBg = "#ECE3D0",
                kw = "#7C3565", str = "#32643E", cmt = "#7C6E60", num = "#9D4B16",
                type = "#245B6B", fn = "#3B548B", ann = "#855A09",
            )
            useDark -> Palette(
                bg = "#121417", surface = "#1B1E23", text = "#E6E8EB", muted = "#ABB2BA",
                primary = "#80CBC8", accent = "#E8A183", border = "#313845", codeBg = "#191D24",
                kw = "#D19EE3", str = "#8BD1A3", cmt = "#8A94A2", num = "#F0A775",
                type = "#7AC7D8", fn = "#87B4FA", ann = "#E6C875",
            )
            else -> Palette(
                bg = "#F7F5F0", surface = "#FFFFFF", text = "#1C1F22", muted = "#51585F",
                primary = "#1E5255", accent = "#B55D3B", border = "#D5CFC3", codeBg = "#F0EDE6",
                kw = "#7B3F8C", str = "#286C4A", cmt = "#6C757D", num = "#B5561E",
                type = "#175B72", fn = "#2A589C", ann = "#9A6700",
            )
        }

        val bodyFont = if (options.fontStyle == ExportFontStyle.SERIF) {
            "Georgia, 'Iowan Old Style', 'Times New Roman', serif"
        } else {
            "-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif"
        }

        val escTitle = SyntaxHighlighter.escapeHtml(title)
        val tocHtml = if (options.includeToc && parsed.headings.size >= 2) {
            buildString {
                append("<nav class=\"toc\"><div class=\"toc-title\">Contents</div><ul>")
                for (h in parsed.headings) {
                    val indent = (h.level - 1) * 14
                    append("<li style=\"margin-left:${indent}px\"><a href=\"#${SyntaxHighlighter.escapeHtml(h.anchorId)}\">${SyntaxHighlighter.escapeHtml(h.text)}</a></li>")
                }
                append("</ul></nav>")
            }
        } else ""

        val bodyHtml = renderBlocks(parsed.blocks, knownTitlesLower)

        val backlinksHtml = if (options.includeBacklinks && backlinks.isNotEmpty()) {
            buildString {
                append("<section class=\"backlinks\"><h2>Connected Backlinks</h2>")
                for (b in backlinks) {
                    append("<div class=\"backlink-card\"><div class=\"bl-title\">")
                    append(SyntaxHighlighter.escapeHtml(b.title))
                    append("</div>")
                    if (b.snippet.isNotBlank()) {
                        append("<div class=\"bl-snippet\">")
                        append(SyntaxHighlighter.escapeHtml(b.snippet))
                        append("</div>")
                    }
                    append("</div>")
                }
                append("</section>")
            }
        } else ""

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
<title>$escTitle</title>
<style>
  :root {
    color-scheme: ${if (useDark) "dark" else "light"};
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    padding: 36px 24px 64px;
    background: ${palette.bg};
    color: ${palette.text};
    font-family: $bodyFont;
    font-size: 16px;
    line-height: 1.68;
    -webkit-font-smoothing: antialiased;
  }
  article {
    max-width: 740px;
    margin: 0 auto;
    background: ${palette.surface};
    padding: 40px 44px;
    border-radius: 16px;
    border: 1px solid ${palette.border};
  }
  .doc-header {
    border-bottom: 1px solid ${palette.border};
    padding-bottom: 18px;
    margin-bottom: 28px;
  }
  .doc-title {
    margin: 0 0 8px;
    font-family: Georgia, 'Times New Roman', serif;
    font-size: 2.1em;
    line-height: 1.2;
    color: ${palette.primary};
  }
  .doc-meta {
    font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
    font-size: 0.82em;
    color: ${palette.muted};
  }
  h1, h2, h3, h4, h5, h6 {
    font-family: Georgia, 'Times New Roman', serif;
    color: ${palette.primary};
    line-height: 1.28;
    margin-top: 1.6em;
    margin-bottom: 0.55em;
    page-break-after: avoid;
  }
  h1 { font-size: 1.75em; }
  h2 { font-size: 1.4em; border-bottom: 1px solid ${palette.border}; padding-bottom: 0.25em; }
  h3 { font-size: 1.18em; }
  p { margin: 0 0 1em; }
  a { color: ${palette.primary}; text-decoration: underline; text-underline-offset: 2px; }
  code {
    font-family: ui-monospace, 'SFMono-Regular', Menlo, Consolas, monospace;
    font-size: 0.88em;
    background: ${palette.codeBg};
    padding: 2px 6px;
    border-radius: 5px;
    color: ${palette.accent};
  }
  .code-wrap {
    margin: 1.2em 0;
    border: 1px solid ${palette.border};
    border-radius: 10px;
    overflow: hidden;
    page-break-inside: avoid;
  }
  .code-lang {
    font-family: ui-monospace, Menlo, monospace;
    font-size: 0.72em;
    text-transform: uppercase;
    letter-spacing: 0.06em;
    color: ${palette.muted};
    background: ${palette.codeBg};
    padding: 6px 14px;
    border-bottom: 1px solid ${palette.border};
  }
  pre {
    margin: 0;
    padding: 14px 16px;
    background: ${palette.codeBg};
    overflow-x: auto;
    line-height: 1.5;
  }
  pre code {
    padding: 0;
    background: transparent;
    color: ${palette.text};
    font-size: 0.85em;
  }
  .tok-kw { color: ${palette.kw}; font-weight: 600; }
  .tok-str { color: ${palette.str}; }
  .tok-cmt { color: ${palette.cmt}; font-style: italic; }
  .tok-num { color: ${palette.num}; }
  .tok-type { color: ${palette.type}; }
  .tok-ann { color: ${palette.ann}; }
  .tok-fn { color: ${palette.fn}; }
  blockquote {
    margin: 1.2em 0;
    padding: 12px 18px;
    border-left: 4px solid ${palette.primary};
    background: ${palette.codeBg};
    border-radius: 0 8px 8px 0;
    color: ${palette.muted};
    page-break-inside: avoid;
  }
  blockquote.callout { border-left-color: ${palette.accent}; }
  .callout-label {
    font-family: -apple-system, sans-serif;
    font-size: 0.78em;
    font-weight: 700;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    color: ${palette.accent};
    margin-bottom: 4px;
  }
  ul, ol { padding-left: 1.5em; margin: 0 0 1em; }
  li { margin: 0.35em 0; }
  li.task { list-style: none; margin-left: -1.1em; }
  .task-box {
    display: inline-block;
    width: 1em;
    text-align: center;
    font-weight: 700;
    color: ${palette.primary};
    margin-right: 6px;
  }
  table {
    width: 100%;
    border-collapse: collapse;
    margin: 1.2em 0;
    font-size: 0.92em;
    page-break-inside: avoid;
  }
  th, td {
    padding: 9px 12px;
    border: 1px solid ${palette.border};
  }
  th {
    background: ${palette.codeBg};
    font-weight: 600;
    color: ${palette.primary};
  }
  hr {
    border: 0;
    border-top: 1px solid ${palette.border};
    margin: 2em 0;
  }
  .wikilink {
    display: inline-block;
    padding: 1px 6px;
    border-radius: 6px;
    background: ${palette.codeBg};
    color: ${palette.primary};
    font-weight: 500;
    border: 1px solid ${palette.border};
  }
  .wikilink.unresolved {
    color: ${palette.accent};
    border-style: dashed;
  }
  .tag {
    display: inline-block;
    padding: 1px 7px;
    border-radius: 999px;
    background: ${palette.codeBg};
    color: ${palette.muted};
    font-family: -apple-system, sans-serif;
    font-size: 0.85em;
  }
  .toc {
    background: ${palette.bg};
    border: 1px solid ${palette.border};
    border-radius: 10px;
    padding: 14px 18px;
    margin-bottom: 24px;
    font-family: -apple-system, sans-serif;
    font-size: 0.9em;
  }
  .toc-title { font-weight: 700; color: ${palette.primary}; margin-bottom: 6px; }
  .toc ul { list-style: none; padding-left: 0; margin: 0; }
  .backlinks {
    margin-top: 36px;
    padding-top: 20px;
    border-top: 1px solid ${palette.border};
  }
  .backlink-card {
    padding: 10px 14px;
    margin: 8px 0;
    border: 1px solid ${palette.border};
    border-radius: 10px;
    background: ${palette.bg};
    page-break-inside: avoid;
  }
  .bl-title { font-weight: 600; color: ${palette.primary}; font-size: 0.95em; }
  .bl-snippet { color: ${palette.muted}; font-size: 0.86em; margin-top: 2px; }
  @media (max-width: 600px) {
    body { padding: 12px; }
    article { padding: 22px 18px; }
  }
  @media print {
    body { padding: 0; background: ${palette.surface}; }
    article { border: 0; border-radius: 0; padding: 12px 0; max-width: 100%; }
  }
</style>
</head>
<body>
<article>
  <header class="doc-header">
    <h1 class="doc-title">$escTitle</h1>
    <div class="doc-meta">${parsed.stats.words} words &middot; ${parsed.stats.readingTimeMinutes} min read &middot; Exported from Draftpad</div>
  </header>
  $tocHtml
  $bodyHtml
  $backlinksHtml
</article>
</body>
</html>
""".trimIndent()
    }

    private fun renderBlocks(blocks: List<MdBlock>, knownTitlesLower: Set<String>): String = buildString {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    val lvl = block.level.coerceIn(1, 6)
                    val id = SyntaxHighlighter.escapeHtml(block.anchorId)
                    append("<h$lvl id=\"$id\">").append(renderInlines(block.inlines, knownTitlesLower)).append("</h$lvl>\n")
                }
                is MdBlock.Paragraph -> {
                    append("<p>").append(renderInlines(block.inlines, knownTitlesLower)).append("</p>\n")
                }
                is MdBlock.CodeBlock -> {
                    val lang = SyntaxHighlighter.escapeHtml(block.language.ifBlank { "code" })
                    val highlighted = SyntaxHighlighter.highlightToHtml(block.code, block.language)
                    append("<div class=\"code-wrap\"><div class=\"code-lang\">$lang</div><pre><code>$highlighted</code></pre></div>\n")
                }
                is MdBlock.Blockquote -> {
                    val cls = if (block.calloutType != null) " class=\"callout\"" else ""
                    append("<blockquote$cls>")
                    if (block.calloutType != null) {
                        append("<div class=\"callout-label\">${block.calloutType.title}</div>")
                    }
                    append(renderBlocks(block.blocks, knownTitlesLower))
                    append("</blockquote>\n")
                }
                is MdBlock.BulletOrTaskList -> {
                    append("<ul>\n")
                    for (item in block.items) {
                        val ml = if (item.indentLevel > 0) " style=\"margin-left:${item.indentLevel * 18}px\"" else ""
                        if (item.isTask) {
                            val box = if (item.isChecked) "&#9745;" else "&#9744;"
                            val inner = renderInlines(item.content, knownTitlesLower)
                            val body = if (item.isChecked) "<del>$inner</del>" else inner
                            append("<li class=\"task\"$ml><span class=\"task-box\">$box</span>$body</li>\n")
                        } else {
                            append("<li$ml>").append(renderInlines(item.content, knownTitlesLower)).append("</li>\n")
                        }
                    }
                    append("</ul>\n")
                }
                is MdBlock.OrderedList -> {
                    append("<ol>\n")
                    for (item in block.items) {
                        val ml = if (item.indentLevel > 0) " style=\"margin-left:${item.indentLevel * 18}px\"" else ""
                        append("<li$ml>").append(renderInlines(item.content, knownTitlesLower)).append("</li>\n")
                    }
                    append("</ol>\n")
                }
                is MdBlock.Table -> {
                    append("<table><thead><tr>")
                    block.headers.forEachIndexed { idx, cell ->
                        val align = alignCss(block.alignments.getOrElse(idx) { TableAlignment.LEFT })
                        append("<th style=\"text-align:$align\">").append(renderInlines(cell, knownTitlesLower)).append("</th>")
                    }
                    append("</tr></thead><tbody>")
                    for (row in block.rows) {
                        append("<tr>")
                        row.forEachIndexed { idx, cell ->
                            val align = alignCss(block.alignments.getOrElse(idx) { TableAlignment.LEFT })
                            append("<td style=\"text-align:$align\">").append(renderInlines(cell, knownTitlesLower)).append("</td>")
                        }
                        append("</tr>")
                    }
                    append("</tbody></table>\n")
                }
                is MdBlock.Image -> {
                    val alt = SyntaxHighlighter.escapeHtml(block.alt.ifBlank { "Photo" })
                    val trimmedUrl = block.url.trim()
                    if (trimmedUrl.startsWith("attachment://", ignoreCase = true)) {
                        append("<figure class=\"photo-attachment\"><figcaption>[Photo attachment: $alt]</figcaption></figure>\n")
                    } else {
                        val safeUrl = SyntaxHighlighter.escapeHtml(sanitizeUrl(trimmedUrl))
                        append("<figure><img src=\"$safeUrl\" alt=\"$alt\" style=\"max-width:100%;border-radius:8px;\" />")
                        if (block.alt.isNotBlank()) {
                            append("<figcaption>$alt</figcaption>")
                        }
                        append("</figure>\n")
                    }
                }
                is MdBlock.HorizontalRule -> append("<hr />\n")
            }
        }
    }

    private fun renderInlines(inlines: List<MdInline>, knownTitlesLower: Set<String>): String = buildString {
        for (item in inlines) {
            when (item) {
                is MdInline.Text -> append(SyntaxHighlighter.escapeHtml(item.text))
                is MdInline.Bold -> append("<strong>").append(renderInlines(item.children, knownTitlesLower)).append("</strong>")
                is MdInline.Italic -> append("<em>").append(renderInlines(item.children, knownTitlesLower)).append("</em>")
                is MdInline.BoldItalic -> append("<strong><em>").append(renderInlines(item.children, knownTitlesLower)).append("</em></strong>")
                is MdInline.Strikethrough -> append("<del>").append(renderInlines(item.children, knownTitlesLower)).append("</del>")
                is MdInline.InlineCode -> append("<code>").append(SyntaxHighlighter.escapeHtml(item.code)).append("</code>")
                is MdInline.Link -> {
                    val safeUrl = sanitizeUrl(item.url)
                    append("<a href=\"${SyntaxHighlighter.escapeHtml(safeUrl)}\">")
                        .append(renderInlines(item.text, knownTitlesLower))
                        .append("</a>")
                }
                is MdInline.Image -> {
                    val alt = SyntaxHighlighter.escapeHtml(item.alt.ifBlank { "Image" })
                    append("<span class=\"tag\">[Image: $alt]</span>")
                }
                is MdInline.WikiLink -> {
                    val resolved = knownTitlesLower.isEmpty() || item.target.lowercase() in knownTitlesLower
                    val cls = if (resolved) "wikilink" else "wikilink unresolved"
                    append("<span class=\"$cls\">").append(SyntaxHighlighter.escapeHtml(item.display)).append("</span>")
                }
                is MdInline.Tag -> {
                    append("<span class=\"tag\">#").append(SyntaxHighlighter.escapeHtml(item.path)).append("</span>")
                }
            }
        }
    }

    private fun alignCss(align: TableAlignment): String = when (align) {
        TableAlignment.LEFT -> "left"
        TableAlignment.CENTER -> "center"
        TableAlignment.RIGHT -> "right"
    }

    private fun sanitizeUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true) ||
            trimmed.startsWith("mailto:", true) ||
            trimmed.startsWith("#")
        ) {
            trimmed
        } else {
            "#"
        }
    }
}
