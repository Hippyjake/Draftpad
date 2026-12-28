package com.example

import com.example.data.NoteTemplate
import com.example.data.StarterWikiContent
import com.example.data.TemplateEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class DraftpadTemplateTest {

    private fun fixedTimeMs(): Long {
        val cal = Calendar.getInstance(TimeZone.getDefault(), Locale.US)
        cal.set(2026, Calendar.MAY, 15, 9, 42, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun expandsAllSupportedPlaceholdersAndKeepsUnknownTokens() {
        val raw = "# {{title}} ({{collection}})\nCreated {{date}} at {{time}} on {{weekday}} — {{DATE}} — {{custom}}"
        val rendered = TemplateEngine.renderText(
            template = raw,
            title = "Q2 Onsite",
            collection = "Projects",
            nowMs = fixedTimeMs(),
            locale = Locale.US,
        )
        assertTrue(rendered.contains("# Q2 Onsite (Projects)"))
        assertTrue(rendered.contains("2026-05-15"))
        assertTrue(rendered.contains("09:42"))
        assertTrue(rendered.contains("Friday"))
        assertTrue(rendered.contains("— 2026-05-15 —"))
        assertTrue(rendered.contains("{{custom}}"))
    }

    @Test
    fun renderNoteExpandsTitleAndUsesRenderedTitleInsideBody() {
        val custom = NoteTemplate(
            id = "custom_1",
            name = "Client Sync",
            description = "Recurring sync notes",
            collection = "Projects",
            defaultTitle = "Client Sync - {{date}}",
            content = "# {{title}}\n\nFolder: {{collection}} ({{weekday}})",
            isBuiltIn = false,
        )
        val result = TemplateEngine.renderNote(
            template = custom,
            defaultCollection = "Inbox",
            nowMs = fixedTimeMs(),
            locale = Locale.US,
        )
        assertEquals("Client Sync - 2026-05-15", result.title)
        assertEquals("Projects", result.collection)
        assertEquals("# Client Sync - 2026-05-15\n\nFolder: Projects (Friday)", result.content)
    }

    @Test
    fun blankTemplateRespectsDefaultCollection() {
        val blank = StarterWikiContent.templates.first { it.id == "blank" }
        val result = TemplateEngine.renderNote(blank, defaultCollection = "Journal", nowMs = fixedTimeMs())
        assertEquals("Journal", result.collection)
        assertEquals("Untitled Note", result.title)
    }

    @Test
    fun workTripPlannerBuiltInIsPresentAndRendersCleanly() {
        assertEquals(6, StarterWikiContent.templates.size)
        val trip = StarterWikiContent.templates.firstOrNull { it.id == "work_trip_planner" }
        assertNotNull(trip)
        val rendered = TemplateEngine.renderNote(trip!!, defaultCollection = "Inbox", nowMs = fixedTimeMs(), locale = Locale.US)
        assertEquals("Projects", rendered.collection)
        assertEquals("Work Trip - 2026-05-15", rendered.title)
        assertTrue(rendered.content.contains("# Work Trip - 2026-05-15"))
        assertTrue(rendered.content.contains("Logistics & confirmations"))
        assertTrue(rendered.content.contains("Day 1 — Friday, 2026-05-15"))
        assertTrue(rendered.content.contains("Expenses & receipts"))
        assertTrue(rendered.content.contains("Packing checklist"))
        assertFalse(rendered.content.contains("{{date}}"))
        assertFalse(rendered.content.contains("{{weekday}}"))
        assertFalse(rendered.content.contains("{{title}}"))
    }

    @Test
    fun detectPlaceholdersReturnsUniqueSupportedTokensInOrder() {
        val detected = TemplateEngine.detectPlaceholders(
            "Trip {{date}} {{unknown}}",
            "Title: {{title}} on {{weekday}} ({{DATE}})",
        )
        assertEquals(listOf("{{date}}", "{{title}}", "{{weekday}}"), detected)
    }

    @Test
    fun validateTemplateNameRejectsBlankAndTooLongNames() {
        assertNotNull(TemplateEngine.validateTemplateName(""))
        assertNotNull(TemplateEngine.validateTemplateName("   "))
        assertNotNull(TemplateEngine.validateTemplateName("a".repeat(TemplateEngine.MAX_NAME_LENGTH + 1)))
        assertNull(TemplateEngine.validateTemplateName("Work Trip Checklist"))
    }
}
