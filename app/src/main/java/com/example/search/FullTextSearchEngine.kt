package com.example.search

import com.example.data.NoteWithStats
import com.example.data.SourceType
import kotlin.math.min

enum class SearchSort(val label: String) {
    RELEVANCE("Relevance"),
    RECENT("Recent"),
}

data class ParsedSearchQuery(
    val raw: String = "",
    val positiveTerms: List<String> = emptyList(),
    val exactPhrases: List<String> = emptyList(),
    val excludedTerms: List<String> = emptyList(),
    val excludedPhrases: List<String> = emptyList(),
    val collectionFilter: String? = null,
    val tagFilter: String? = null,
    val pinnedOnly: Boolean = false,
    val deviceOnly: Boolean = false,
) {
    val allPositiveNeedles: List<String>
        get() = (exactPhrases + positiveTerms).filter { it.isNotBlank() }.distinctBy { it.lowercase() }

    val hasTextCriteria: Boolean
        get() = positiveTerms.isNotEmpty() || exactPhrases.isNotEmpty()

    val hasExclusionCriteria: Boolean
        get() = excludedTerms.isNotEmpty() || excludedPhrases.isNotEmpty()

    val hasInlineFilters: Boolean
        get() = collectionFilter != null || tagFilter != null || pinnedOnly || deviceOnly

    val hasAnyCriteria: Boolean
        get() = hasTextCriteria || hasExclusionCriteria || hasInlineFilters

    val primaryJumpTerm: String
        get() = exactPhrases.firstOrNull() ?: positiveTerms.firstOrNull() ?: ""
}

data class SearchSnippet(
    val lineNumber: Int,
    val lineIndex: Int,
    val text: String,
    val highlightRanges: List<IntRange>,
)

data class FullTextSearchResult(
    val note: NoteWithStats,
    val matchCount: Int,
    val score: Int,
    val titleMatchRanges: List<IntRange>,
    val snippets: List<SearchSnippet>,
    val firstMatchQuery: String,
    val firstMatchLineIndex: Int,
    val firstMatchCharOffset: Int,
)

data class SearchExecutionResult(
    val parsed: ParsedSearchQuery,
    val items: List<FullTextSearchResult>,
    val totalMatches: Int,
)

object FullTextSearchEngine {

    private val ftsTokenRegex = Regex("""[\p{L}\p{N}_]+""")
    private val ftsReserved = setOf("and", "or", "not", "near")

    fun parseQuery(raw: String): ParsedSearchQuery {
        val positiveTerms = mutableListOf<String>()
        val exactPhrases = mutableListOf<String>()
        val excludedTerms = mutableListOf<String>()
        val excludedPhrases = mutableListOf<String>()
        var collectionFilter: String? = null
        var tagFilter: String? = null
        var pinnedOnly = false
        var deviceOnly = false

        var i = 0
        val n = raw.length
        while (i < n) {
            while (i < n && raw[i].isWhitespace()) i++
            if (i >= n) break

            val isNegated = raw[i] == '-' && i + 1 < n && !raw[i + 1].isWhitespace()
            if (isNegated) i++

            if (i < n && raw[i] == '"') {
                val start = i + 1
                val endQuote = raw.indexOf('"', start)
                val phrase = if (endQuote >= 0) {
                    i = endQuote + 1
                    raw.substring(start, endQuote).trim()
                } else {
                    i = n
                    raw.substring(start).trim()
                }
                if (phrase.isNotEmpty()) {
                    if (isNegated) excludedPhrases.add(phrase) else exactPhrases.add(phrase)
                }
                continue
            }

            // Read key:"quoted value" or plain token
            val tokenStart = i
            var colonIdx = -1
            while (i < n && !raw[i].isWhitespace()) {
                if (raw[i] == ':' && colonIdx == -1) colonIdx = i
                if (raw[i] == '"' && colonIdx != -1 && i == colonIdx + 1) {
                    val qStart = i + 1
                    val qEnd = raw.indexOf('"', qStart)
                    i = if (qEnd >= 0) qEnd + 1 else n
                    break
                }
                i++
            }
            val token = raw.substring(tokenStart, i)
            if (token.isEmpty()) continue

            if (!isNegated && colonIdx in (tokenStart + 1) until (i - 1)) {
                val key = raw.substring(tokenStart, colonIdx).lowercase()
                val rawVal = raw.substring(colonIdx + 1, i).trim().trim('"')
                when (key) {
                    "tag" -> if (rawVal.isNotEmpty()) {
                        tagFilter = rawVal.removePrefix("#")
                        continue
                    }
                    "col", "collection", "folder" -> if (rawVal.isNotEmpty()) {
                        collectionFilter = rawVal
                        continue
                    }
                    "is" -> when (rawVal.lowercase()) {
                        "pinned", "pin" -> {
                            pinnedOnly = true
                            continue
                        }
                        "device", "external", "file" -> {
                            deviceOnly = true
                            continue
                        }
                    }
                }
            }

            if (isNegated) {
                excludedTerms.add(token)
            } else {
                positiveTerms.add(token)
            }
        }

        return ParsedSearchQuery(
            raw = raw,
            positiveTerms = positiveTerms.distinctBy { it.lowercase() },
            exactPhrases = exactPhrases.distinctBy { it.lowercase() },
            excludedTerms = excludedTerms.distinctBy { it.lowercase() },
            excludedPhrases = excludedPhrases.distinctBy { it.lowercase() },
            collectionFilter = collectionFilter,
            tagFilter = tagFilter,
            pinnedOnly = pinnedOnly,
            deviceOnly = deviceOnly,
        )
    }

    /**
     * Produces a safe SQLite FTS4 MATCH expression for prefetching candidates.
     * Returns null when no safe FTS4 prefix token can be formed (e.g. symbol-only queries).
     */
    fun buildFtsMatchQuery(parsed: ParsedSearchQuery): String? {
        val clauses = mutableListOf<String>()
        val sourceTokens = mutableListOf<String>()
        parsed.positiveTerms.forEach { term ->
            ftsTokenRegex.findAll(term).forEach { sourceTokens.add(it.value.lowercase()) }
        }
        parsed.exactPhrases.forEach { phrase ->
            val words = ftsTokenRegex.findAll(phrase).map { it.value.lowercase() }.toList()
            if (words.isNotEmpty()) {
                val safePhrase = words.joinToString(" ")
                clauses.add("\"$safePhrase\"")
            }
        }
        sourceTokens
            .filter { it.length >= 2 && it !in ftsReserved }
            .distinct()
            .forEach { token ->
                clauses.add("$token*")
            }
        return if (clauses.isEmpty()) null else clauses.joinToString(" ")
    }

    fun evaluateCandidate(
        note: NoteWithStats,
        body: String,
        parsed: ParsedSearchQuery,
        effectiveCollection: String? = null,
        effectiveTag: String? = null,
        effectivePinnedOnly: Boolean = false,
        effectiveDeviceOnly: Boolean = false,
        maxSnippets: Int = 3,
    ): FullTextSearchResult? {
        val colFilter = effectiveCollection ?: parsed.collectionFilter
        val tagFilter = effectiveTag ?: parsed.tagFilter
        val requirePinned = effectivePinnedOnly || parsed.pinnedOnly
        val requireDevice = effectiveDeviceOnly || parsed.deviceOnly

        if (requirePinned && !note.note.isPinned) return null
        if (requireDevice && note.note.sourceType != SourceType.LINKED_DEVICE) return null
        if (colFilter != null && !note.note.collection.equals(colFilter, ignoreCase = true)) return null
        if (tagFilter != null && note.tags.none {
                it.equals(tagFilter, ignoreCase = true) || it.startsWith("$tagFilter/", ignoreCase = true)
            }
        ) return null

        val titleLower = note.note.title.lowercase()
        val bodyLower = body.lowercase()
        val metaLower = (note.note.collection + " " + note.tags.joinToString(" ")).lowercase()
        val combinedLower = "$titleLower\n$metaLower\n$bodyLower"

        // Reject if any excluded term or phrase appears in title, metadata, or body
        for (ex in parsed.excludedTerms) {
            if (combinedLower.contains(ex.lowercase())) return null
        }
        for (exPhrase in parsed.excludedPhrases) {
            if (combinedLower.contains(exPhrase.lowercase())) return null
        }

        // Require every positive term and exact phrase somewhere in title, tags, collection, or body
        for (term in parsed.positiveTerms) {
            if (!combinedLower.contains(term.lowercase())) return null
        }
        for (phrase in parsed.exactPhrases) {
            if (!combinedLower.contains(phrase.lowercase())) return null
        }

        val needles = parsed.allPositiveNeedles
        if (needles.isEmpty()) {
            // Pure filter query (e.g., pinned / tag / collection / exclusions only)
            val fallbackSnippet = note.note.snippet.takeIf { it.isNotBlank() }?.let {
                listOf(SearchSnippet(lineNumber = 1, lineIndex = 0, text = it, highlightRanges = emptyList()))
            }.orEmpty()
            return FullTextSearchResult(
                note = note,
                matchCount = 0,
                score = if (note.note.isPinned) 20 else 10,
                titleMatchRanges = emptyList(),
                snippets = fallbackSnippet,
                firstMatchQuery = "",
                firstMatchLineIndex = 0,
                firstMatchCharOffset = 0,
            )
        }

        val titleRanges = findRanges(note.note.title, needles)
        val lines = body.split('\n')

        var totalTitleHits = 0
        var score = 0
        val rawFirstQuery = parsed.primaryJumpTerm.lowercase()
        if (rawFirstQuery.isNotEmpty()) {
            if (titleLower == rawFirstQuery) score += 220
            else if (titleLower.startsWith(rawFirstQuery)) score += 95
        }
        for (phrase in parsed.exactPhrases) {
            val pHitsTitle = countOccurrences(titleLower, phrase.lowercase())
            totalTitleHits += pHitsTitle
            score += pHitsTitle * 45
        }
        for (term in parsed.positiveTerms) {
            val tHitsTitle = countOccurrences(titleLower, term.lowercase())
            totalTitleHits += tHitsTitle
            score += tHitsTitle * 28
        }

        // Scan body lines for counts, first match jump coordinates, and candidate snippets
        data class LineCandidate(
            val lineIndex: Int,
            val text: String,
            val hitCount: Int,
            val distinctNeedles: Int,
            val isTitleHeadingDuplicate: Boolean,
        )

        var totalBodyHits = 0
        var firstMatchLine = -1
        var firstMatchOffset = -1
        var firstMatchNeedle = parsed.primaryJumpTerm
        var runningOffset = 0
        val candidates = mutableListOf<LineCandidate>()
        val needlesLower = needles.map { it to it.lowercase() }

        for ((lineIdx, lineText) in lines.withIndex()) {
            val lineLower = lineText.lowercase()
            var lineHits = 0
            var distinct = 0
            for ((originalNeedle, lowerNeedle) in needlesLower) {
                val c = countOccurrences(lineLower, lowerNeedle)
                if (c > 0) {
                    lineHits += c
                    distinct++
                    if (firstMatchLine == -1) {
                        val pos = lineLower.indexOf(lowerNeedle)
                        if (pos >= 0) {
                            firstMatchLine = lineIdx
                            firstMatchOffset = runningOffset + pos
                            firstMatchNeedle = originalNeedle
                        }
                    }
                    // Weight phrases higher than single terms
                    val weight = if (parsed.exactPhrases.any { it.equals(originalNeedle, ignoreCase = true) }) 16 else 5
                    score += min(c, 5) * weight
                }
            }
            if (lineHits > 0) {
                totalBodyHits += lineHits
                val strippedHeading = lineText.trim().removePrefix("#").trim()
                val isHeadingDup = lineIdx <= 2 &&
                    lineText.trim().startsWith("#") &&
                    strippedHeading.equals(note.note.title, ignoreCase = true)
                candidates.add(
                    LineCandidate(
                        lineIndex = lineIdx,
                        text = lineText,
                        hitCount = lineHits,
                        distinctNeedles = distinct,
                        isTitleHeadingDuplicate = isHeadingDup,
                    )
                )
            }
            runningOffset += lineText.length + 1
        }

        if (note.note.isPinned) score += 6
        if (totalTitleHits > 0) score += 30

        val preferred = candidates
            .sortedWith(
                compareBy<LineCandidate>(
                    { if (it.isTitleHeadingDuplicate && candidates.size > 1) 1 else 0 },
                    { -it.distinctNeedles },
                    { -it.hitCount },
                    { it.lineIndex },
                )
            )
            .take(maxSnippets)
            .sortedBy { it.lineIndex }

        val snippets = preferred.map { cand ->
            buildSnippet(lineIndex = cand.lineIndex, rawLine = cand.text, needles = needles)
        }

        val finalSnippets = if (snippets.isEmpty() && note.note.snippet.isNotBlank()) {
            listOf(
                buildSnippet(lineIndex = 0, rawLine = note.note.snippet, needles = needles)
            )
        } else {
            snippets
        }

        return FullTextSearchResult(
            note = note,
            matchCount = totalTitleHits + totalBodyHits,
            score = score,
            titleMatchRanges = titleRanges,
            snippets = finalSnippets,
            firstMatchQuery = firstMatchNeedle,
            firstMatchLineIndex = if (firstMatchLine >= 0) firstMatchLine else 0,
            firstMatchCharOffset = if (firstMatchOffset >= 0) firstMatchOffset else 0,
        )
    }

    fun buildSnippet(lineIndex: Int, rawLine: String, needles: List<String>, maxChars: Int = 136): SearchSnippet {
        val cleaned = rawLine.trim().replace(Regex("""\s+"""), " ")
        if (cleaned.length <= maxChars) {
            return SearchSnippet(
                lineNumber = lineIndex + 1,
                lineIndex = lineIndex,
                text = cleaned,
                highlightRanges = findRanges(cleaned, needles),
            )
        }
        val firstRange = findRanges(cleaned, needles).firstOrNull()
        val anchor = firstRange?.first ?: 0
        val start = (anchor - maxChars / 3).coerceIn(0, (cleaned.length - maxChars).coerceAtLeast(0))
        val end = (start + maxChars).coerceAtMost(cleaned.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < cleaned.length) "…" else ""
        val windowed = prefix + cleaned.substring(start, end).trim() + suffix
        return SearchSnippet(
            lineNumber = lineIndex + 1,
            lineIndex = lineIndex,
            text = windowed,
            highlightRanges = findRanges(windowed, needles),
        )
    }

    fun findRanges(text: String, needles: List<String>): List<IntRange> {
        if (text.isEmpty() || needles.isEmpty()) return emptyList()
        val lower = text.lowercase()
        val raw = mutableListOf<IntRange>()
        for (needle in needles) {
            val nLower = needle.lowercase()
            if (nLower.isEmpty()) continue
            var idx = lower.indexOf(nLower, 0)
            while (idx >= 0) {
                raw.add(idx until (idx + nLower.length))
                idx = lower.indexOf(nLower, idx + maxOf(1, nLower.length))
            }
        }
        if (raw.isEmpty()) return emptyList()
        raw.sortBy { it.first }
        val merged = mutableListOf<IntRange>()
        var current = raw[0]
        for (i in 1 until raw.size) {
            val next = raw[i]
            if (next.first <= current.last + 1) {
                current = current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    private fun countOccurrences(haystackLower: String, needleLower: String): Int {
        if (needleLower.isEmpty()) return 0
        var count = 0
        var idx = haystackLower.indexOf(needleLower, 0)
        while (idx >= 0) {
            count++
            idx = haystackLower.indexOf(needleLower, idx + maxOf(1, needleLower.length))
        }
        return count
    }
}
