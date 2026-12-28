package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TemplatePlaceholder(
    val token: String,
    val label: String,
    val hint: String,
)

data class RenderedTemplate(
    val title: String,
    val collection: String,
    val content: String,
)

object TemplateEngine {

    const val MAX_NAME_LENGTH = 80

    val supportedPlaceholders: List<TemplatePlaceholder> = listOf(
        TemplatePlaceholder("{{date}}", "Date", "2026-12-25"),
        TemplatePlaceholder("{{time}}", "Time", "09:30"),
        TemplatePlaceholder("{{weekday}}", "Weekday", "Friday"),
        TemplatePlaceholder("{{title}}", "Title", "Note title"),
        TemplatePlaceholder("{{collection}}", "Collection", "Projects"),
    )

    private val placeholderRegex = Regex("""\{\{\s*([a-zA-Z]+)\s*\}\}""")

    fun renderText(
        template: String,
        title: String,
        collection: String,
        nowMs: Long = System.currentTimeMillis(),
        locale: Locale = Locale.US,
    ): String {
        if (!template.contains("{{")) return template
        val date = Date(nowMs)
        val dateStr = SimpleDateFormat("yyyy-MM-dd", locale).format(date)
        val timeStr = SimpleDateFormat("HH:mm", locale).format(date)
        val weekdayStr = SimpleDateFormat("EEEE", locale).format(date)

        return placeholderRegex.replace(template) { match ->
            when (match.groupValues[1].lowercase(Locale.US)) {
                "date" -> dateStr
                "time" -> timeStr
                "weekday" -> weekdayStr
                "title" -> title
                "collection" -> collection
                else -> match.value
            }
        }
    }

    fun renderNote(
        template: NoteTemplate,
        defaultCollection: String,
        nowMs: Long = System.currentTimeMillis(),
        locale: Locale = Locale.US,
    ): RenderedTemplate {
        val fallbackCol = defaultCollection.trim().ifEmpty { "Inbox" }
        val effectiveCollection = if (template.id == "blank") {
            fallbackCol
        } else {
            template.collection.trim().ifEmpty { fallbackCol }
        }

        val expandedTitle = renderText(
            template = template.defaultTitle,
            title = "",
            collection = effectiveCollection,
            nowMs = nowMs,
            locale = locale,
        ).trim().ifEmpty { "Untitled Note" }

        val expandedContent = renderText(
            template = template.content,
            title = expandedTitle,
            collection = effectiveCollection,
            nowMs = nowMs,
            locale = locale,
        )

        return RenderedTemplate(
            title = expandedTitle,
            collection = effectiveCollection,
            content = expandedContent,
        )
    }

    fun detectPlaceholders(vararg texts: String): List<String> {
        val known = supportedPlaceholders.map { it.token }.toSet()
        val found = linkedSetOf<String>()
        for (text in texts) {
            if (!text.contains("{{")) continue
            placeholderRegex.findAll(text).forEach { match ->
                val normalized = "{{${match.groupValues[1].lowercase(Locale.US)}}}"
                if (normalized in known) {
                    found.add(normalized)
                }
            }
        }
        return found.toList()
    }

    fun validateTemplateName(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "Template name is required"
            trimmed.length > MAX_NAME_LENGTH -> "Keep the name under $MAX_NAME_LENGTH characters"
            else -> null
        }
    }
}
