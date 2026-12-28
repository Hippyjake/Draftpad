package com.example

import com.example.data.VaultAttachmentRecord
import com.example.data.VaultBackupCodec
import com.example.data.VaultExportOptions
import com.example.data.VaultNoteRecord
import com.example.data.VaultTemplateRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DraftpadVaultBackupTest {

    @Test
    fun roundTripsVaultWithManifestAndCollectionFolders() {
        val notes = listOf(
            VaultNoteRecord(
                title = "Welcome Note",
                collection = "Inbox",
                content = "# Welcome Note\n\nLinked to [[Guide]].",
                isPinned = true,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_500_000L,
            ),
            VaultNoteRecord(
                title = "Sprint Plan",
                collection = "Work",
                content = "- [ ] Ship backup",
                isPinned = false,
                createdAt = 1_700_001_000_000L,
                updatedAt = 1_700_002_000_000L,
            ),
        )
        val out = ByteArrayOutputStream()
        val written = VaultBackupCodec.writeVaultZip(
            output = out,
            notes = notes,
            options = VaultExportOptions(includeManifest = true, organizeByCollection = true),
        )
        assertEquals(2, written)

        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "test.zip")
        assertTrue(preview.hasManifest)
        assertEquals(2, preview.notes.size)
        assertEquals(setOf("Inbox", "Work"), preview.collections)
        assertTrue(preview.notes[0].isPinned)
        assertEquals(1_700_000_000_000L, preview.notes[0].createdAt)
        assertEquals("Sprint Plan", preview.notes[1].title)
    }

    @Test
    fun supportsFlatExportWithoutManifestAndHandlesDuplicateTitles() {
        val notes = listOf(
            VaultNoteRecord(title = "Notes", collection = "Inbox", content = "First"),
            VaultNoteRecord(title = "Notes", collection = "Work", content = "Second"),
        )
        val out = ByteArrayOutputStream()
        VaultBackupCodec.writeVaultZip(
            output = out,
            notes = notes,
            options = VaultExportOptions(includeManifest = false, organizeByCollection = false),
        )
        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "flat.zip")
        assertFalse(preview.hasManifest)
        assertEquals(2, preview.notes.size)
        assertEquals("First", preview.notes[0].content)
        assertEquals("Second", preview.notes[1].content)
    }

    @Test
    fun blocksPathTraversalAndFiltersJunkAndNonMarkdown() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.md"))
            zip.write("bad".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("__MACOSX/._hidden.md"))
            zip.write("junk".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("image.png"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Journal/Good_Day.md"))
            zip.write("# Good Day\nNice weather.".toByteArray())
            zip.closeEntry()
        }

        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "mixed.zip")
        assertEquals(1, preview.notes.size)
        assertEquals("Good Day", preview.notes[0].title)
        assertEquals("Journal", preview.notes[0].collection)
        assertEquals(1, preview.rejectedUnsafeEntries)
        assertEquals(1, preview.skippedNonMarkdown)
        assertNull(VaultBackupCodec.normalizeSafePath("../secret.md"))
        assertNull(VaultBackupCodec.normalizeSafePath("/etc/passwd"))
    }

    @Test
    fun roundTripsSchemaV2WithTemplatesAndBinaryAttachments() {
        val notes = listOf(
            VaultNoteRecord(
                title = "Turbine 12",
                collection = "Field",
                content = "# Turbine 12\n\n![Hub](attachment://photo_01.jpg)\n- [ ] Check oil",
            ),
        )
        val templates = listOf(
            VaultTemplateRecord(
                name = "Wind Turbine Site",
                description = "Field inspection log",
                defaultTitle = "Turbine {{title}} - {{date}}",
                collection = "Field",
                content = "# {{title}}\n\n- [ ] Safety check",
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_100_000L,
            ),
        )
        val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3, 4)
        val attachments = listOf(
            VaultAttachmentRecord(fileName = "photo_01.jpg", bytes = photoBytes),
        )

        val out = ByteArrayOutputStream()
        val counts = VaultBackupCodec.writeVaultZipDetailed(
            output = out,
            notes = notes,
            options = VaultExportOptions(
                includeManifest = true,
                organizeByCollection = true,
                includeTemplates = true,
                includeAttachments = true,
            ),
            templates = templates,
            attachments = attachments,
        )
        assertEquals(1, counts.noteCount)
        assertEquals(1, counts.templateCount)
        assertEquals(1, counts.attachmentCount)

        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "v2.zip")
        assertEquals(2, preview.schemaVersion)
        assertEquals(1, preview.notes.size)
        assertEquals(1, preview.templates.size)
        assertEquals("Wind Turbine Site", preview.templates[0].name)
        assertEquals("Field inspection log", preview.templates[0].description)
        assertEquals(1, preview.attachments.size)
        assertEquals("photo_01.jpg", preview.attachments[0].fileName)
        assertTrue(preview.attachments[0].bytes.contentEquals(photoBytes))
    }

    @Test
    fun readsTemplateOnlyArchiveAndBlocksUnsafeTemplateOrAttachmentPaths() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("_templates/Site_Log.md"))
            zip.write("# Site Log\n- [ ] Torque check".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_templates/../evil.md"))
            zip.write("bad".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_attachments/not_an_image.exe"))
            zip.write(byteArrayOf(9, 8, 7))
            zip.closeEntry()
        }

        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "tpl_only.zip")
        assertTrue(preview.notes.isEmpty())
        assertEquals(1, preview.templates.size)
        assertEquals("Site Log", preview.templates[0].name)
        assertTrue(preview.attachments.isEmpty())
        assertEquals(1, preview.rejectedUnsafeEntries)
        assertEquals(1, preview.skippedNonMarkdown)
    }

    @Test
    fun staysBackwardCompatibleWithLegacyV1ManifestArchives() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("Work/Legacy.md"))
            zip.write("# Legacy Note".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(VaultBackupCodec.MANIFEST_FILE_NAME))
            zip.write(
                """
                {
                  "schemaVersion": 1,
                  "app": "Draftpad",
                  "notes": [
                    {
                      "title": "Legacy Note",
                      "collection": "Work",
                      "isPinned": true,
                      "createdAt": 1700000000000,
                      "updatedAt": 1700000000500,
                      "relativePath": "Work/Legacy.md"
                    }
                  ]
                }
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        val preview = VaultBackupCodec.readVaultZip(ByteArrayInputStream(out.toByteArray()), "legacy_v1.zip")
        assertEquals(1, preview.schemaVersion)
        assertEquals(1, preview.notes.size)
        assertTrue(preview.notes[0].isPinned)
        assertTrue(preview.templates.isEmpty())
        assertTrue(preview.attachments.isEmpty())
    }
}
