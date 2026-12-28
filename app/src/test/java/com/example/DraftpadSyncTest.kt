package com.example

import com.example.sync.ChunkCodec
import com.example.sync.MergeAction
import com.example.sync.SyncHashUtil
import com.example.sync.SyncthingConflictParser
import com.example.sync.ThreeWayMerge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DraftpadSyncTest {

    @Test
    fun `three way merge handles no-op, push, pull, and keep-both conflicts`() {
        assertEquals(MergeAction.NO_OP, ThreeWayMerge.decide("a", "a", "a"))
        assertEquals(MergeAction.NO_OP, ThreeWayMerge.decide("a", "a", null))
        assertEquals(MergeAction.PUSH_LOCAL, ThreeWayMerge.decide("b", "a", "a"))
        assertEquals(MergeAction.PULL_REMOTE, ThreeWayMerge.decide("a", "c", "a"))
        assertEquals(MergeAction.CONFLICT_KEEP_BOTH, ThreeWayMerge.decide("b", "c", "a"))
        assertEquals(MergeAction.CONFLICT_KEEP_BOTH, ThreeWayMerge.decide("a", "b", null))
    }

    @Test
    fun `chunk codec splits and reassembles binary payload safely under Firestore limits`() {
        // 650 KiB synthetic image payload -> 3 chunks (~262 KiB each)
        val payload = ByteArray(650_000) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
        val expectedHash = SyncHashUtil.sha256Hex(payload)

        val chunks = ChunkCodec.splitToBase64Chunks(payload)
        assertEquals(3, chunks.size)
        chunks.forEach { chunk ->
            assertTrue(chunk.length in 1..ChunkCodec.MAX_BASE64_CHUNK_LENGTH)
            assertFalse(chunk.contains('\n'))
        }

        val reassembled = ChunkCodec.reassembleFromBase64Chunks(chunks, expectedHash)
        assertNotNull(reassembled)
        assertArrayEquals(payload, reassembled)

        // Tampered checksum rejected
        assertNull(ChunkCodec.reassembleFromBase64Chunks(chunks, "0000badhash"))
    }

    @Test
    fun `syncthing conflict parser detects conflicts and guards paths`() {
        val conflictName = "Wind Turbine 14.sync-conflict-20261227-081500-ABCDEFG.md"
        assertTrue(SyncthingConflictParser.isConflictFileName(conflictName))
        assertEquals("Wind Turbine 14", SyncthingConflictParser.cleanTitleFromFileName(conflictName))

        assertFalse(SyncthingConflictParser.isConflictFileName("Wind Turbine 14.md"))
        assertEquals("Wind Turbine 14", SyncthingConflictParser.cleanTitleFromFileName("Wind Turbine 14.md"))

        assertTrue(SyncthingConflictParser.isSafeRelativePath("Work/Site Notes.md"))
        assertFalse(SyncthingConflictParser.isSafeRelativePath("../secret.md"))
        assertFalse(SyncthingConflictParser.isSafeRelativePath("/etc/passwd"))
        assertFalse(SyncthingConflictParser.isSafeRelativePath("Work/../Inbox/a.md"))
    }

    @Test
    fun `sync hash util produces safe Firestore keys and reacts to metadata changes`() {
        val key = SyncHashUtil.firestoreFileKey("photo_20261227_081500_ab12.jpg")
        assertTrue(SyncHashUtil.isSafeFirestoreId(key))
        assertFalse(SyncHashUtil.isSafeFirestoreId("photo_1.jpg"))

        val h1 = SyncHashUtil.noteHash("Title", "Work", "Body", false)
        val h2 = SyncHashUtil.noteHash("Title", "Work", "Body", true)
        assertNotEquals(h1, h2)
    }
}
