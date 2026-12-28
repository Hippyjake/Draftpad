package com.example

import com.example.data.NoteEntity
import com.example.data.NoteWithStats
import com.example.data.SourceType
import com.example.search.FullTextSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftpadSearchTest {

    private fun sampleNote(
        id: String,
        title: String,
        collection: String = "Inbox",
        tags: List<String> = emptyList(),
        pinned: Boolean = false,
        sourceType: String = SourceType.INTERNAL,
    ) = NoteWithStats(
        note = NoteEntity(
            id = id,
            title = title,
            titleLower = title.lowercase(),
            fileName = "$id.md",
            collection = collection,
            isPinned = pinned,
            sourceType = sourceType,
        ),
        backlinkCount = 0,
        outgoingCount = 0,
        tags = tags,
    )

    @Test
    fun parsesPhrasesExclusionsAndInlineFilters() {
        val parsed = FullTextSearchEngine.parseQuery(
            """kotlin "design system" -archive -"old draft" tag:android/ui col:"My Notes" is:pinned is:device"""
        )
        assertEquals(listOf("kotlin"), parsed.positiveTerms)
        assertEquals(listOf("design system"), parsed.exactPhrases)
        assertEquals(listOf("archive"), parsed.excludedTerms)
        assertEquals(listOf("old draft"), parsed.excludedPhrases)
        assertEquals("android/ui", parsed.tagFilter)
        assertEquals("My Notes", parsed.collectionFilter)
        assertTrue(parsed.pinnedOnly)
        assertTrue(parsed.deviceOnly)
    }

    @Test
    fun handlesUnmatchedQuotesAndBuildsSafeFtsQuery() {
        val parsed = FullTextSearchEngine.parseQuery("""hello "world view""")
        assertEquals(listOf("hello"), parsed.positiveTerms)
        assertEquals(listOf("world view"), parsed.exactPhrases)

        val fts = FullTextSearchEngine.buildFtsMatchQuery(parsed)
        assertNotNull(fts)
        assertTrue(fts!!.contains(""""world view""""))
        assertTrue(fts.contains("hello*"))

        val symbolsOnly = FullTextSearchEngine.parseQuery("[[ -> ]]")
        assertNull(FullTextSearchEngine.buildFtsMatchQuery(symbolsOnly))
    }

    @Test
    fun enforcesExactPhrasesAndExclusions() {
        val note = sampleNote("n1", "Architecture Notes", collection = "Work", tags = listOf("kotlin"))
        val body = """
            # Architecture Notes
            We built a clean design system for Compose.
            Remember not to reference legacy items.
        """.trimIndent()

        val phraseMatch = FullTextSearchEngine.parseQuery(""""design system"""")
        val hit = FullTextSearchEngine.evaluateCandidate(note, body, phraseMatch)
        assertNotNull(hit)
        assertEquals(1, hit!!.matchCount)
        assertEquals(1, hit.firstMatchLineIndex)
        assertEquals("design system", hit.firstMatchQuery)

        val wrongOrder = FullTextSearchEngine.parseQuery(""""system design"""")
        assertNull(FullTextSearchEngine.evaluateCandidate(note, body, wrongOrder))

        val excluded = FullTextSearchEngine.parseQuery("compose -legacy")
        assertNull(FullTextSearchEngine.evaluateCandidate(note, body, excluded))
    }

    @Test
    fun snippetHighlightsMatchExactSubstrings() {
        val note = sampleNote("n2", "Daily Checklist", collection = "Journal")
        val body = "Intro line\nSecond line mentions Jetpack Compose animations clearly\nThird line"
        val parsed = FullTextSearchEngine.parseQuery("compose")
        val result = FullTextSearchEngine.evaluateCandidate(note, body, parsed)

        assertNotNull(result)
        assertEquals(1, result!!.snippets.size)
        val snippet = result.snippets.first()
        assertEquals(2, snippet.lineNumber)
        assertEquals(1, snippet.lineIndex)
        val highlighted = snippet.text.substring(snippet.highlightRanges.first().first..snippet.highlightRanges.first().last)
        assertEquals("Compose", highlighted)
    }

    @Test
    fun ranksTitleMatchAboveBodyOnlyMatch() {
        val titleNote = sampleNote("t1", "Room Migration Guide")
        val bodyNote = sampleNote("b1", "General Notes")
        val parsed = FullTextSearchEngine.parseQuery("migration")

        val titleHit = FullTextSearchEngine.evaluateCandidate(titleNote, "Steps for Room migration.", parsed)!!
        val bodyHit = FullTextSearchEngine.evaluateCandidate(bodyNote, "See the migration note later.", parsed)!!

        assertTrue(titleHit.score > bodyHit.score)
        assertTrue(titleHit.titleMatchRanges.isNotEmpty())
    }
}
