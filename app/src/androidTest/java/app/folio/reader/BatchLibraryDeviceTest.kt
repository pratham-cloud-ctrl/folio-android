package app.folio.reader

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.core.Document
import app.folio.reader.core.DraftStore
import app.folio.reader.core.ReadingSettings
import app.folio.reader.pdf.Mark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BatchLibraryDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[AppModel::class.java]
    private val prefix = "Batch QA ${System.currentTimeMillis()}"
    private val generatedSources = mutableListOf<File>()
    private var previousSettings: ReadingSettings? = null

    private fun libraryNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        // Ask the lazy collection to compose off-screen items before looking up a row/control.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return compose.onNode(matcher)
    }

    private fun search(value: String) {
        libraryNode(hasText("Find a document")).performTextReplacement(value)
        compose.onNodeWithText("Find a document").performImeAction()
        compose.waitForIdle()
    }

    private fun selectFirstTwo(second: Document, third: Document) {
        libraryNode(hasContentDescription("Select documents")).performClick()
        compose.onNodeWithText("Select all shown").performClick()
        libraryNode(hasText(third.name)).performClick()
        // Reselect Beta last so merge order is explicit regardless of the current sort.
        libraryNode(hasText(second.name)).performClick()
        compose.onNodeWithText(second.name).performClick()
        compose.onNodeWithText("2 selected").assertExists()
    }

    private fun screenshotSelection() {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val directory = File(requireNotNull(instrumentation.targetContext.getExternalFilesDir(null)), "screenshots-0.3.0")
        check(directory.isDirectory || directory.mkdirs())
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try { File(directory, "03-library-selection.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { image.recycle() }
    }

    @After fun removeOnlyGeneratedFixtures() {
        if (previousSettings == null) return
        // Clear any test dialog through its window, without invoking the Activity reader handler.
        if (compose.onAllNodesWithText("Cancel", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        }
        compose.runOnIdle {
            model.closeReader()
            model.settings(previousSettings!!)
            val generated = model.state.value.documents.filter { it.name.startsWith(prefix) }
            if (generated.isNotEmpty()) model.batchRemove(generated)
        }
        compose.waitUntil(30_000) { model.state.value.busy == null && model.state.value.documents.none { it.name.startsWith(prefix) } }
        generatedSources.forEach { it.delete() }
    }

    @Test fun selectStarCollectFilterMergeInOrderAndRemoveOnlyLocalCopies() {
        compose.waitUntil(30_000) { model.state.value.ready && model.state.value.busy == null }
        compose.runOnIdle {
            previousSettings = model.state.value.settings
            model.closeReader()
            model.settings(ReadingSettings(theme = "light"))
        }
        compose.onNodeWithText("Library", useUnmergedTree = true).performClick()
        val fixtures = runBlocking(Dispatchers.IO) {
            val guide = model.engine.welcome()
            try {
                listOf("Alpha", "Beta", "Gamma").mapIndexed { page, label ->
                    val source = model.engine.select(guide, listOf(page)).also(generatedSources::add)
                    model.store.add(source, "$prefix $label", 1)
                }
            } finally { guide.delete() }
        }
        val (alpha, beta, gamma) = fixtures
        val bytesBefore = fixtures.associate { it.id to model.store.file(it).readBytes() }
        runBlocking(Dispatchers.IO) {
            model.store.bookmark(alpha.id, 0, true)
            DraftStore(compose.activity).write(alpha.id, listOf(Mark(0, "draw", listOf(.1f to .1f, .3f to .3f))))
        }
        compose.runOnIdle { model.update(alpha) }
        compose.waitUntil(10_000) { fixtures.all { source -> model.state.value.documents.any { it.id == source.id } } }
        search(prefix)

        selectFirstTwo(beta, gamma)
        compose.onNodeWithText("Star", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { model.state.value.busy == null && model.state.value.documents.filter { it.id == alpha.id || it.id == beta.id }.all { it.starred } }
        assertFalse(model.state.value.documents.first { it.id == gamma.id }.starred)

        selectFirstTwo(beta, gamma)
        compose.onNodeWithText("Collection", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Collection name").performTextReplacement("Batch reading")
        compose.onNodeWithText("Apply", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { model.state.value.busy == null && model.state.value.documents.count { it.id in setOf(alpha.id, beta.id) && it.collection == "Batch reading" } == 2 }
        assertEquals("", model.state.value.documents.first { it.id == gamma.id }.collection)

        selectFirstTwo(beta, gamma)
        search(alpha.name)
        compose.onNodeWithText("2 selected").assertExists()
        compose.onNodeWithText("1 outside these results").assertExists()
        screenshotSelection()
        search(prefix)
        compose.onNodeWithText("2 selected").assertExists()
        compose.onNodeWithText("Merge", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Move ${beta.name} earlier").performClick()
        compose.onNodeWithText("1. ${beta.name}").assertExists()
        val mergedName = "$prefix Merged"
        compose.onNodeWithText("New document name").performTextReplacement(mergedName)
        compose.onNodeWithContentDescription("Confirm PDF merge").performClick()
        compose.waitUntil(30_000) { model.state.value.busy == null && model.state.value.documents.any { it.name == mergedName } }
        val merged = model.state.value.documents.first { it.name == mergedName }
        val text = runBlocking(Dispatchers.IO) { model.engine.extract(model.store.file(merged)) }
        assertEquals(2, text.size)
        assertTrue(text[0].contains("Find your reading rhythm."))
        assertTrue(text[1].contains("A little more space."))
        fixtures.forEach { assertArrayEquals(bytesBefore.getValue(it.id), model.store.file(it).readBytes()) }

        // Explicitly select only Alpha/Beta, leaving Gamma and the merged copy out of removal.
        libraryNode(hasContentDescription("Select documents")).performClick()
        libraryNode(hasText(alpha.name)).performClick()
        libraryNode(hasText(beta.name)).performClick()
        compose.onNodeWithText("2 selected").assertExists()
        compose.onNodeWithText("Remove", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Remove 2 local copies?").assertExists()
        compose.onNodeWithText("Only the selected Folio copies, their local bookmarks and editing drafts will be removed. Imported originals and files already saved or shared elsewhere stay in their locations.").assertExists()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        assertTrue(model.store.file(alpha).exists())
        compose.onNodeWithText("Remove", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Remove local copies", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { model.state.value.busy == null && model.state.value.documents.none { it.id == alpha.id || it.id == beta.id } }
        assertFalse(model.store.file(alpha).exists())
        assertFalse(model.store.file(beta).exists())
        assertTrue(model.store.file(gamma).exists())
        assertTrue(model.store.file(merged).exists())
        assertTrue(runBlocking(Dispatchers.IO) { model.store.bookmarks(alpha.id).isEmpty() })
        assertFalse(DraftStore(compose.activity).exists(alpha.id))
        generatedSources.forEachIndexed { index, source -> assertArrayEquals("Generated import source remains untouched", bytesBefore.getValue(fixtures[index].id), source.readBytes()) }
    }
}
