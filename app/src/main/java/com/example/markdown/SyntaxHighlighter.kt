package com.example.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.theme.SyntaxColors

enum class TokenKind {
    PLAIN,
    KEYWORD,
    STRING,
    COMMENT,
    NUMBER,
    TYPE,
    ANNOTATION,
    FUNCTION,
    OPERATOR,
}

data class CodeToken(
    val start: Int,
    val end: Int,
    val kind: TokenKind,
)

object SyntaxHighlighter {

    private val commonKeywords = setOf(
        "if", "else", "for", "while", "do", "switch", "case", "break", "continue",
        "return", "try", "catch", "finally", "throw", "new", "class", "interface",
        "enum", "struct", "import", "export", "from", "as", "in", "is", "of",
        "true", "false", "null", "nil", "none", "undefined", "this", "super", "self",
    )

    private val kotlinJavaKeywords = commonKeywords + setOf(
        "package", "fun", "val", "var", "object", "data", "sealed", "open", "abstract",
        "override", "private", "protected", "public", "internal", "companion", "suspend",
        "inline", "reified", "lateinit", "by", "when", "init", "constructor", "typealias",
        "static", "final", "void", "extends", "implements", "throws", "synchronized",
        "boolean", "int", "long", "float", "double", "char", "byte", "short",
    )

    private val pythonKeywords = setOf(
        "def", "class", "return", "if", "elif", "else", "for", "while", "break", "continue",
        "import", "from", "as", "pass", "try", "except", "finally", "raise", "with", "yield",
        "lambda", "async", "await", "and", "or", "not", "in", "is", "True", "False", "None",
        "global", "nonlocal", "assert", "del", "match", "case", "self",
    )

    private val jsTsKeywords = commonKeywords + setOf(
        "const", "let", "var", "function", "async", "await", "yield", "default", "extends",
        "implements", "type", "typeof", "instanceof", "void", "delete", "readonly", "public",
        "private", "protected", "static", "declare", "namespace", "module", "require",
    )

    private val sqlKeywords = setOf(
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
        "CREATE", "TABLE", "INDEX", "VIEW", "DROP", "ALTER", "ADD", "COLUMN", "JOIN",
        "LEFT", "RIGHT", "INNER", "OUTER", "FULL", "ON", "AS", "AND", "OR", "NOT", "NULL",
        "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "UNIQUE", "DEFAULT", "ORDER", "BY",
        "GROUP", "HAVING", "LIMIT", "OFFSET", "DISTINCT", "UNION", "ALL", "CASE", "WHEN",
        "THEN", "ELSE", "END", "ASC", "DESC", "COUNT", "SUM", "AVG", "MIN", "MAX", "LIKE",
        "IN", "BETWEEN", "EXISTS", "CASCADE", "TRUE", "FALSE", "INTEGER", "TEXT", "REAL",
        "BOOLEAN", "VARCHAR", "BLOB",
    )

    private val bashKeywords = setOf(
        "if", "then", "else", "elif", "fi", "for", "while", "do", "done", "case", "esac",
        "function", "return", "exit", "export", "local", "source", "echo", "cd", "ls",
        "cat", "grep", "awk", "sed", "chmod", "mkdir", "rm", "cp", "mv", "curl", "git",
        "npm", "gradle", "python", "python3", "java", "docker", "sudo", "true", "false",
    )

    fun tokenize(code: String, languageRaw: String): List<CodeToken> {
        val lang = languageRaw.trim().lowercase()
        return when (lang) {
            "json" -> tokenizeJson(code)
            "html", "xml", "svg", "xhtml" -> tokenizeMarkup(code)
            "css", "scss", "less" -> tokenizeCss(code)
            "yaml", "yml", "toml", "ini", "properties" -> tokenizeYaml(code)
            "sql", "sqlite", "postgres", "mysql" -> tokenizeGeneric(
                code = code,
                keywords = sqlKeywords,
                caseInsensitiveKeywords = true,
                lineCommentPrefix = "--",
                allowHashComment = false,
                allowBlockComment = true,
                allowAnnotations = false,
            )
            "python", "py" -> tokenizeGeneric(
                code = code,
                keywords = pythonKeywords,
                caseInsensitiveKeywords = false,
                lineCommentPrefix = null,
                allowHashComment = true,
                allowBlockComment = false,
                allowAnnotations = true,
            )
            "bash", "sh", "zsh", "shell", "console" -> tokenizeGeneric(
                code = code,
                keywords = bashKeywords,
                caseInsensitiveKeywords = false,
                lineCommentPrefix = null,
                allowHashComment = true,
                allowBlockComment = false,
                allowAnnotations = false,
            )
            "js", "javascript", "ts", "typescript", "jsx", "tsx" -> tokenizeGeneric(
                code = code,
                keywords = jsTsKeywords,
                caseInsensitiveKeywords = false,
                lineCommentPrefix = "//",
                allowHashComment = false,
                allowBlockComment = true,
                allowAnnotations = true,
            )
            "kotlin", "kt", "kts", "java", "c", "cpp", "cs", "csharp", "go", "rust", "rs", "swift" -> tokenizeGeneric(
                code = code,
                keywords = kotlinJavaKeywords,
                caseInsensitiveKeywords = false,
                lineCommentPrefix = "//",
                allowHashComment = false,
                allowBlockComment = true,
                allowAnnotations = true,
            )
            else -> tokenizeGeneric(
                code = code,
                keywords = commonKeywords,
                caseInsensitiveKeywords = false,
                lineCommentPrefix = "//",
                allowHashComment = true,
                allowBlockComment = true,
                allowAnnotations = false,
            )
        }
    }

    private fun tokenizeGeneric(
        code: String,
        keywords: Set<String>,
        caseInsensitiveKeywords: Boolean,
        lineCommentPrefix: String?,
        allowHashComment: Boolean,
        allowBlockComment: Boolean,
        allowAnnotations: Boolean,
    ): List<CodeToken> {
        val tokens = mutableListOf<CodeToken>()
        val n = code.length
        var i = 0
        while (i < n) {
            val ch = code[i]
            // Block comment /* ... */
            if (allowBlockComment && ch == '/' && i + 1 < n && code[i + 1] == '*') {
                val end = code.indexOf("*/", i + 2).let { if (it == -1) n else it + 2 }
                tokens.add(CodeToken(i, end, TokenKind.COMMENT))
                i = end
                continue
            }
            // Line comment // or --
            if (lineCommentPrefix != null && code.startsWith(lineCommentPrefix, i)) {
                val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                tokens.add(CodeToken(i, end, TokenKind.COMMENT))
                i = end
                continue
            }
            // Hash comment #
            if (allowHashComment && ch == '#') {
                val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                tokens.add(CodeToken(i, end, TokenKind.COMMENT))
                i = end
                continue
            }
            // Strings
            if (ch == '"' || ch == '\'' || ch == '`') {
                val triple = (ch == '"' || ch == '\'') && i + 2 < n && code[i + 1] == ch && code[i + 2] == ch
                val start = i
                if (triple) {
                    i += 3
                    while (i + 2 < n && !(code[i] == ch && code[i + 1] == ch && code[i + 2] == ch)) {
                        i++
                    }
                    i = if (i + 2 < n) i + 3 else n
                } else {
                    i++
                    while (i < n) {
                        if (code[i] == '\\' && i + 1 < n) {
                            i += 2
                            continue
                        }
                        if (code[i] == ch) {
                            i++
                            break
                        }
                        if (code[i] == '\n' && ch != '`') break
                        i++
                    }
                }
                tokens.add(CodeToken(start, i, TokenKind.STRING))
                continue
            }
            // Annotations / decorators
            if (allowAnnotations && ch == '@' && i + 1 < n && code[i + 1].isLetter()) {
                val start = i
                i++
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '.')) i++
                tokens.add(CodeToken(start, i, TokenKind.ANNOTATION))
                continue
            }
            // Numbers
            if (ch.isDigit()) {
                val start = i
                if (ch == '0' && i + 1 < n && (code[i + 1] == 'x' || code[i + 1] == 'X' || code[i + 1] == 'b')) {
                    i += 2
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                } else {
                    while (i < n && (code[i].isDigit() || code[i] == '.' || code[i] == '_' || code[i] == 'L' || code[i] == 'f' || code[i] == 'F')) i++
                }
                tokens.add(CodeToken(start, i, TokenKind.NUMBER))
                continue
            }
            // Identifiers
            if (ch.isLetter() || ch == '_') {
                val start = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                val word = code.substring(start, i)
                val lookup = if (caseInsensitiveKeywords) word.uppercase() else word
                val kind = when {
                    lookup in keywords -> TokenKind.KEYWORD
                    word.first().isUpperCase() && word.any { it.isLowerCase() } -> TokenKind.TYPE
                    i < n && code[i] == '(' -> TokenKind.FUNCTION
                    else -> TokenKind.PLAIN
                }
                if (kind != TokenKind.PLAIN) {
                    tokens.add(CodeToken(start, i, kind))
                }
                continue
            }
            // Operators
            if (ch in "=+-*/%<>!&|^~?:") {
                val start = i
                i++
                tokens.add(CodeToken(start, i, TokenKind.OPERATOR))
                continue
            }
            i++
        }
        return tokens
    }

    private fun tokenizeJson(code: String): List<CodeToken> {
        val tokens = mutableListOf<CodeToken>()
        val n = code.length
        var i = 0
        while (i < n) {
            val ch = code[i]
            if (ch == '"') {
                val start = i
                i++
                while (i < n) {
                    if (code[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (code[i] == '"') {
                        i++
                        break
                    }
                    i++
                }
                var look = i
                while (look < n && code[look].isWhitespace()) look++
                val isKey = look < n && code[look] == ':'
                tokens.add(CodeToken(start, i, if (isKey) TokenKind.TYPE else TokenKind.STRING))
                continue
            }
            if (ch.isDigit() || (ch == '-' && i + 1 < n && code[i + 1].isDigit())) {
                val start = i
                i++
                while (i < n && (code[i].isDigit() || code[i] in ".eE+-")) i++
                tokens.add(CodeToken(start, i, TokenKind.NUMBER))
                continue
            }
            if (ch.isLetter()) {
                val start = i
                while (i < n && code[i].isLetter()) i++
                val word = code.substring(start, i)
                if (word == "true" || word == "false" || word == "null") {
                    tokens.add(CodeToken(start, i, TokenKind.KEYWORD))
                }
                continue
            }
            i++
        }
        return tokens
    }

    private fun tokenizeMarkup(code: String): List<CodeToken> {
        val tokens = mutableListOf<CodeToken>()
        val n = code.length
        var i = 0
        while (i < n) {
            if (code.startsWith("<!--", i)) {
                val end = code.indexOf("-->", i + 4).let { if (it == -1) n else it + 3 }
                tokens.add(CodeToken(i, end, TokenKind.COMMENT))
                i = end
                continue
            }
            if (code[i] == '<') {
                val close = code.indexOf('>', i + 1)
                if (close == -1) {
                    i++
                    continue
                }
                var j = i + 1
                if (j < close && (code[j] == '/' || code[j] == '!' || code[j] == '?')) j++
                val tagStart = j
                while (j < close && (code[j].isLetterOrDigit() || code[j] in "-_:")) j++
                if (j > tagStart) {
                    tokens.add(CodeToken(tagStart, j, TokenKind.KEYWORD))
                }
                while (j < close) {
                    when {
                        code[j] == '"' || code[j] == '\'' -> {
                            val q = code[j]
                            val s = j
                            j++
                            while (j < close && code[j] != q) j++
                            if (j < close) j++
                            tokens.add(CodeToken(s, j, TokenKind.STRING))
                        }
                        code[j].isLetter() -> {
                            val s = j
                            while (j < close && (code[j].isLetterOrDigit() || code[j] in "-_:")) j++
                            tokens.add(CodeToken(s, j, TokenKind.ANNOTATION))
                        }
                        else -> j++
                    }
                }
                i = close + 1
                continue
            }
            i++
        }
        return tokens
    }

    private fun tokenizeCss(code: String): List<CodeToken> {
        val tokens = mutableListOf<CodeToken>()
        val n = code.length
        var i = 0
        var inBlock = false
        while (i < n) {
            val ch = code[i]
            if (ch == '/' && i + 1 < n && code[i + 1] == '*') {
                val end = code.indexOf("*/", i + 2).let { if (it == -1) n else it + 2 }
                tokens.add(CodeToken(i, end, TokenKind.COMMENT))
                i = end
                continue
            }
            if (ch == '{') {
                inBlock = true
                i++
                continue
            }
            if (ch == '}') {
                inBlock = false
                i++
                continue
            }
            if (ch == '"' || ch == '\'') {
                val s = i
                i++
                while (i < n && code[i] != ch) i++
                if (i < n) i++
                tokens.add(CodeToken(s, i, TokenKind.STRING))
                continue
            }
            if (ch == '#' && inBlock) {
                val s = i
                i++
                while (i < n && (code[i].isLetterOrDigit())) i++
                tokens.add(CodeToken(s, i, TokenKind.NUMBER))
                continue
            }
            if (ch.isDigit() && inBlock) {
                val s = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '.' || code[i] == '%')) i++
                tokens.add(CodeToken(s, i, TokenKind.NUMBER))
                continue
            }
            if (ch.isLetter() || ch in "-.@#") {
                val s = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] in "-_.@#")) i++
                val kind = when {
                    !inBlock -> TokenKind.TYPE
                    i < n && code[i] == ':' -> TokenKind.KEYWORD
                    else -> TokenKind.FUNCTION
                }
                tokens.add(CodeToken(s, i, kind))
                continue
            }
            i++
        }
        return tokens
    }

    private fun tokenizeYaml(code: String): List<CodeToken> {
        val tokens = mutableListOf<CodeToken>()
        var offset = 0
        for (line in code.split('\n')) {
            val trimmedStart = line.indexOfFirst { !it.isWhitespace() }
            if (trimmedStart >= 0) {
                if (line[trimmedStart] == '#') {
                    tokens.add(CodeToken(offset + trimmedStart, offset + line.length, TokenKind.COMMENT))
                } else {
                    val colon = line.indexOf(':', trimmedStart)
                    if (colon > trimmedStart && !line.substring(trimmedStart, colon).contains(' ')) {
                        tokens.add(CodeToken(offset + trimmedStart, offset + colon, TokenKind.TYPE))
                        val valueStart = colon + 1
                        val value = line.substring(valueStart).trim()
                        val vIdx = line.indexOf(value, valueStart)
                        if (value.isNotEmpty() && vIdx >= 0) {
                            val kind = when {
                                value.startsWith("\"") || value.startsWith("'") -> TokenKind.STRING
                                value == "true" || value == "false" || value == "null" -> TokenKind.KEYWORD
                                value.toDoubleOrNull() != null -> TokenKind.NUMBER
                                else -> TokenKind.STRING
                            }
                            tokens.add(CodeToken(offset + vIdx, offset + vIdx + value.length, kind))
                        }
                    }
                }
            }
            offset += line.length + 1
        }
        return tokens
    }

    fun highlightToAnnotatedString(
        code: String,
        language: String,
        syntax: SyntaxColors,
    ): AnnotatedString = buildAnnotatedString {
        append(code)
        val tokens = tokenize(code, language)
        for (token in tokens) {
            val style = when (token.kind) {
                TokenKind.KEYWORD -> SpanStyle(color = syntax.keyword, fontWeight = FontWeight.Medium)
                TokenKind.STRING -> SpanStyle(color = syntax.string)
                TokenKind.COMMENT -> SpanStyle(color = syntax.comment, fontStyle = FontStyle.Italic)
                TokenKind.NUMBER -> SpanStyle(color = syntax.number)
                TokenKind.TYPE -> SpanStyle(color = syntax.type)
                TokenKind.ANNOTATION -> SpanStyle(color = syntax.annotation)
                TokenKind.FUNCTION -> SpanStyle(color = syntax.function)
                TokenKind.OPERATOR -> SpanStyle(color = syntax.operator)
                TokenKind.PLAIN -> null
            }
            if (style != null && token.start < token.end && token.end <= code.length) {
                addStyle(style, token.start, token.end)
            }
        }
    }

    fun colorForKind(kind: TokenKind, syntax: SyntaxColors): Color = when (kind) {
        TokenKind.KEYWORD -> syntax.keyword
        TokenKind.STRING -> syntax.string
        TokenKind.COMMENT -> syntax.comment
        TokenKind.NUMBER -> syntax.number
        TokenKind.TYPE -> syntax.type
        TokenKind.ANNOTATION -> syntax.annotation
        TokenKind.FUNCTION -> syntax.function
        TokenKind.OPERATOR -> syntax.operator
        TokenKind.PLAIN -> Color.Unspecified
    }

    fun highlightToHtml(code: String, language: String): String {
        val tokens = tokenize(code, language).sortedBy { it.start }
        val sb = StringBuilder()
        var cursor = 0
        for (token in tokens) {
            if (token.start < cursor || token.end > code.length) continue
            if (token.start > cursor) {
                sb.append(escapeHtml(code.substring(cursor, token.start)))
            }
            val cssClass = when (token.kind) {
                TokenKind.KEYWORD -> "tok-kw"
                TokenKind.STRING -> "tok-str"
                TokenKind.COMMENT -> "tok-cmt"
                TokenKind.NUMBER -> "tok-num"
                TokenKind.TYPE -> "tok-type"
                TokenKind.ANNOTATION -> "tok-ann"
                TokenKind.FUNCTION -> "tok-fn"
                TokenKind.OPERATOR -> "tok-op"
                TokenKind.PLAIN -> null
            }
            val text = escapeHtml(code.substring(token.start, token.end))
            if (cssClass != null) {
                sb.append("<span class=\"").append(cssClass).append("\">").append(text).append("</span>")
            } else {
                sb.append(text)
            }
            cursor = token.end
        }
        if (cursor < code.length) {
            sb.append(escapeHtml(code.substring(cursor)))
        }
        return sb.toString()
    }

    fun escapeHtml(text: String): String = buildString(text.length + 16) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
