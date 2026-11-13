package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.core.LibraryStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryBatchTest {
    private lateinit var context: Context
    private lateinit var store: LibraryStore
    private lateinit var original: File

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("folio.db")
        store = LibraryStore(context)
        // Metadata operations must leave document bytes untouched, independent of PDF contents.
        original = File.createTempFile("batch-source-", ".pdf", context.cacheDir).apply {
            writeText("%PDF-1.4\nGenerated metadata fixture\n%%EOF")
        }
    }

    @After fun cleanup() {
        store.all().forEach(store::remove)
        store.close()
        original.delete()
        context.deleteDatabase("folio.db")
    }

    @Test fun starringBySnapshotIdsPreservesNewerNamesCollectionsAndReadingProgress() {
        val first = store.add(original, "First", 6)
        val second = store.add(original, "Second", 9)
        val untouched = store.add(original, "Untouched", 2)
        val selectedSnapshot = listOf(first, second)
        val sourceBytes = original.readBytes()
        val firstBytes = store.file(first).readBytes()
        store.update(first.copy(name = "Renamed after selection", collection = "Research"))
        store.reading(first.id, 4, 8, 1234L)
        store.reading(second.id, 5, 9, 5678L)
        store.bookmark(first.id, 4, true)

        assertEquals(2, store.updateBatch(selectedSnapshot.map { it.id }, starred = true))

        val all = store.all().associateBy { it.id }
        val updatedFirst = all.getValue(first.id)
        assertTrue(updatedFirst.starred)
        assertEquals("Renamed after selection", updatedFirst.name)
        assertEquals("Research", updatedFirst.collection)
        assertEquals(4, updatedFirst.page)
        assertEquals(8, updatedFirst.pages)
        assertEquals(1234L, updatedFirst.opened)
        assertEquals(first.added, updatedFirst.added)
        assertEquals(first.bytes, updatedFirst.bytes)
        assertEquals(setOf(4), store.bookmarks(first.id))
        assertTrue(all.getValue(second.id).starred)
        assertEquals(5, all.getValue(second.id).page)
        assertEquals(5678L, all.getValue(second.id).opened)
        assertEquals(untouched, all.getValue(untouched.id))
        assertArrayEquals(sourceBytes, original.readBytes())
        assertArrayEquals(firstBytes, store.file(first).readBytes())
    }

    @Test fun collectionAndStarChangesAreIndependentAndBlankCollectionClearsMembership() {
        val first = store.add(original, "One", 6)
        val second = store.add(original, "Two", 6, locked = true)
        store.updateBatch(listOf(first.id), starred = true)
        assertEquals(2, store.updateBatch(listOf(first.id, second.id), collection = "  Reading list  "))
        var all = store.all().associateBy { it.id }
        assertTrue(all.getValue(first.id).starred)
        assertFalse(all.getValue(second.id).starred)
        assertEquals("Reading list", all.getValue(first.id).collection)
        assertEquals("Reading list", all.getValue(second.id).collection)
        assertTrue(all.getValue(second.id).locked)

        assertEquals(1, store.updateBatch(listOf(first.id), starred = false))
        assertEquals(1, store.updateBatch(listOf(second.id), collection = "   "))
        all = store.all().associateBy { it.id }
        assertFalse(all.getValue(first.id).starred)
        assertEquals("Reading list", all.getValue(first.id).collection)
        assertEquals("", all.getValue(second.id).collection)
        assertEquals(6, all.getValue(second.id).pages)
        assertEquals("Two", all.getValue(second.id).name)
    }

    @Test fun duplicateMissingAndEmptySelectionsDoNotChangeOtherDocuments() {
        val first = store.add(original, "One", 6)
        val other = store.add(original, "Other", 6)
        assertEquals(1, store.updateBatch(listOf(first.id, first.id, "missing-id"), starred = true, collection = "Archive"))
        assertEquals(0, store.updateBatch(emptyList(), starred = false))
        assertEquals(0, store.updateBatch(listOf("unknown"), collection = "No matches"))
        val all = store.all().associateBy { it.id }
        assertTrue(all.getValue(first.id).starred)
        assertEquals("Archive", all.getValue(first.id).collection)
        assertEquals(other, all.getValue(other.id))
        assertThrows(IllegalArgumentException::class.java) { store.updateBatch(listOf(first.id)) }
    }

    @Test fun batchMetadataSurvivesStoreReopeningWithoutTouchingSource() {
        val doc = store.add(original, "Saved", 6)
        store.reading(doc.id, 3, opened = 999L)
        val sourceBytes = original.readBytes()
        store.updateBatch(listOf(doc.id), starred = true, collection = "x".repeat(200))
        store.close()
        store = LibraryStore(context)
        val restored = store.all().single()
        assertTrue(restored.starred)
        assertEquals("x".repeat(160), restored.collection)
        assertEquals(3, restored.page)
        assertEquals(999L, restored.opened)
        assertArrayEquals(sourceBytes, original.readBytes())
        assertArrayEquals(sourceBytes, store.file(doc).readBytes())
    }

    @Test fun failedBatchRollsBackEarlierMetadataWrites() {
        val first = store.add(original, "First", 6)
        val second = store.add(original, "Reject batch", 6)
        store.writableDatabase.execSQL("""
            CREATE TRIGGER reject_batch BEFORE UPDATE OF collection ON documents
            WHEN NEW.name='Reject batch'
            BEGIN SELECT RAISE(ABORT, 'Fixture write failure'); END
        """.trimIndent())
        assertThrows(android.database.sqlite.SQLiteException::class.java) {
            store.updateBatch(listOf(first.id, second.id), starred = true, collection = "Attempt")
        }
        val restored = store.all().associateBy { it.id }
        assertEquals(first, restored.getValue(first.id))
        assertEquals(second, restored.getValue(second.id))
    }
}
