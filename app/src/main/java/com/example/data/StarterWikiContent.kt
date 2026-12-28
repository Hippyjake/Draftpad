package com.example.data

data class NoteTemplate(
    val id: String,
    val name: String,
    val description: String,
    val collection: String,
    val defaultTitle: String,
    val content: String,
    val isBuiltIn: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

object StarterWikiContent {

    val defaultCollections = listOf("Inbox", "Projects", "Reference", "Journal")

    val welcomeTitle = "Welcome to Draftpad"
    val welcomeCollection = "Reference"
    val welcomeBody = """
# Welcome to Draftpad

Draftpad is your quiet, offline-first **Markdown editor** and **personal wiki** built for clarity, focus, and true file ownership.

> [!TIP]
> Switch between **Edit** and **Preview** above—or enjoy live **Split View** on tablets and wide windows. Every checkbox below is interactive right in Preview!

## Explore your starter wiki

- Open [[Knowledge Base Guide]] to learn how `[[wiki links]]`, `#tags`, backlinks, and the Graph view work together.
- Review [[Release Notes Template]] for a ready-made engineering structure.
- Type `[[` anywhere in the editor to autocomplete existing notes—or create a link like [[Reading List]] and tap it to spin up a new page!

## Quick checklist

- [x] Write in crisp Markdown with live syntax highlighting
- [x] Organize ideas into collections and `#getting-started` tags
- [ ] Export a polished **HTML** or **PDF** copy from the top menu
- [ ] Try importing a `.md` file from your device

## GitHub Flavored tables

| Feature | Shortcut / Syntax | Status |
| :--- | :---: | ---: |
| Wiki Link | `[[Note Title]]` | Built-in |
| Inline Tag | `#topic/subtopic` | Indexed |
| Code Block | ```` ```kotlin ```` | Highlighted |
| Export | HTML & PDF | Offline |

## Syntax-highlighted code

```kotlin
// Live highlighting works in Edit, Preview, and HTML/PDF exports
data class WikiNote(val title: String, val tags: List<String>)

fun linkPreview(note: WikiNote): String {
    return "[[${'$'}{note.title}]] (${'$'}{note.tags.size} tags)"
}
```

#getting-started #markdown/gfm #wiki
""".trimIndent()

    val guideTitle = "Knowledge Base Guide"
    val guideCollection = "Reference"
    val guideBody = """
# Knowledge Base Guide

Draftpad keeps every note as a plain UTF-8 `.md` file on your device while maintaining a lightning-fast local index for links, backlinks, and tags.

## Connecting notes with wiki links

Use double brackets to link any note in your library:

- Standard link: `[[Welcome to Draftpad]]` → [[Welcome to Draftpad]]
- Aliased link: `[[Release Notes Template|Release Template]]` → [[Release Notes Template|Release Template]]
- Unresolved link: `[[Architecture Decisions]]` stays highlighted in terracotta until you tap it to create the page.

> [!NOTE]
> When you rename a note, Draftpad can automatically rewrite matching `[[Old Title]]` links across your entire library so your graph never breaks.

## Inline tags & collections

Use **Collections** (*Inbox*, *Projects*, *Reference*, *Journal*, or your own) for broad buckets, and drop inline `#tags` anywhere in prose—headings and code blocks are safely ignored.

Nested tags like `#workflow/writing` and `#workflow/export` appear cleanly inside the **Index** tab.

## Sample JSON export structure

```json
{
  "app": "Draftpad",
  "dialect": "GFM + Wiki Links",
  "exports": ["html", "pdf", "markdown"],
  "offlineFirst": true
}
```

#wiki #workflow/writing #guide
""".trimIndent()

    val releaseTitle = "Release Notes Template"
    val releaseCollection = "Projects"
    val releaseBody = """
# Release Notes Template

Duplicate this note for each milestone, link it back to [[Welcome to Draftpad]], and check off items as you ship. See also [[Knowledge Base Guide]] for formatting tips.

## Highlights

- **Added**: Initial feature summary goes here.
- **Improved**: Performance, accessibility, or polish notes.
- **Fixed**: Resolved bugs with concise impact descriptions.

## Pre-ship checklist

- [x] Verify dark, light, and system dynamic themes
- [ ] Run final copy review
- [ ] Export release summary to PDF
- [ ] Tag milestone in version control

## Deployment check

```bash
# Example verification command
./gradlew :app:testDebugUnitTest
```

> [!WARNING]
> Double-check exported HTML and PDF styles in *Light Paper* before sending to external readers.

#projects #workflow/export #template
""".trimIndent()

    fun dailyNoteContent(dateTitle: String): String = """
# $dateTitle

## Focus for today

- [ ] Top priority task
- [ ] Second priority task

## Notes & links

Capture thoughts, meeting takeaways, or link related pages with `[[Note Title]]`.

## End-of-day reflection

- What moved forward?
- What carries over to tomorrow?

#journal/daily
""".trimIndent()

    val templates: List<NoteTemplate> = listOf(
        NoteTemplate(
            id = "blank",
            name = "Blank note",
            description = "Start with a clean slate",
            collection = "Inbox",
            defaultTitle = "Untitled Note",
            content = "# Untitled Note\n\n",
        ),
        NoteTemplate(
            id = "wiki_concept",
            name = "Wiki concept",
            description = "Structured evergreen knowledge page",
            collection = "Reference",
            defaultTitle = "New Concept",
            content = """
# New Concept

## Summary

A concise 1–2 sentence definition.

## Key ideas

- First principle
- Second principle

## Related notes

- [[Welcome to Draftpad]]

#concept
""".trimIndent(),
        ),
        NoteTemplate(
            id = "meeting",
            name = "Meeting notes",
            description = "Agenda, decisions, and action items",
            collection = "Projects",
            defaultTitle = "Meeting Notes - {{date}}",
            content = """
# {{title}}

**Attendees:** 
**Date:** {{weekday}}, {{date}}

## Agenda

1. Topic one
2. Topic two

## Decisions

> [!IMPORTANT]
> Summarize key outcomes here.

## Action items

- [ ] Follow-up owner — task description

#meetings
""".trimIndent(),
        ),
        NoteTemplate(
            id = "work_trip_planner",
            name = "Work trip planner",
            description = "Logistics, itinerary, meetings, and expenses",
            collection = "Projects",
            defaultTitle = "Work Trip - {{date}}",
            content = """
# {{title}}

## Trip overview

- **Destination:** City / Venue
- **Dates:** {{date}} → End date
- **Purpose:** Conference / Client visit / Onsite
- **Trip status:** Planning

## Logistics & confirmations

| Item | Details | Confirmation / Ref |
| :--- | :--- | :--- |
| Outbound flight | Airline & departure time | `#REF` |
| Return flight | Airline & departure time | `#REF` |
| Hotel | Name, address & check-in | `#REF` |
| Ground transport | Rental / train / rideshare | `#REF` |

## Daily itinerary

### Day 1 — {{weekday}}, {{date}}

- **Morning:** Arrival & hotel drop-off
- **Afternoon:** Key session / meeting
- **Evening:** Team dinner

### Day 2

- **Morning:** 
- **Afternoon:** 
- **Evening:** 

### Day 3 / Departure

- **Morning:** Check-out & wrap-up
- **Afternoon:** Return travel

## Meetings & key contacts

- **Contact / Stakeholder:** Role · Phone / Email
  - Goal / agenda:
  - Follow-up:

## Expenses & receipts

- [ ] Flights / rail receipt saved
- [ ] Hotel folio saved
- [ ] Airport transit / parking
- [ ] Meals & per diem logged
- [ ] Submit expense report

## Packing checklist

- [ ] Work laptop, charger & dongles
- [ ] Travel adapter & power bank
- [ ] Company badge / photo ID
- [ ] Business attire & comfortable shoes
- [ ] Notebook & pen

## Post-trip follow-ups

- [ ] Send thank-you & recap notes
- [ ] Share outcomes with team

#work/travel #projects #trip
""".trimIndent(),
        ),
        NoteTemplate(
            id = "tech_spec",
            name = "Technical spec",
            description = "Architecture, APIs, and trade-offs",
            collection = "Projects",
            defaultTitle = "Technical Spec",
            content = """
# Technical Spec

## Context & goal

Describe the problem and desired outcome.

## Design

| Component | Responsibility | Notes |
| :--- | :--- | :--- |
| Module A | Core logic | Offline-first |

## Example

```kotlin
fun greet(name: String) = "Hello, ${'$'}name"
```

## Open questions

- [ ] Validate edge cases

#projects/specs
""".trimIndent(),
        ),
        NoteTemplate(
            id = "readme",
            name = "README",
            description = "Project overview and quickstart",
            collection = "Projects",
            defaultTitle = "README",
            content = """
# Project Name

Brief one-line description of what this project does.

## Features

- Fast and lightweight
- Offline Markdown editing

## Quickstart

```bash
git clone https://example.com/repo.git
```

#projects/docs
""".trimIndent(),
        ),
    )
}
