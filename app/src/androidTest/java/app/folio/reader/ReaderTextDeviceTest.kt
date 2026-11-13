package app.folio.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.core.Document
import app.folio.reader.core.ReadingSettings
import app.folio.reader.pdf.Mark
import app.folio.reader.ui.PageHeightKey
import app.folio.reader.ui.PageWidthKey
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** Generated public fixtures only. Exercises pointer selection, real clipboard text and PDF quads. */
@RunWith(AndroidJUnit4::class)
class ReaderTextDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val model get()=ViewModelProvider(compose.activity)[AppModel::class.java]
    private val created=mutableListOf<Document>()
    private var fixture:Document?=null
    private var sourceDigest:ByteArray?=null
    private var previousSettings:ReadingSettings?=null
    private var previousStylusOnly=false
    private var previousClipboard:ClipData?=null
    private var clipboardChanged=false
    private val clipboard get()=compose.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun page(index:Int=0)=compose.onNodeWithTag("pdf-page-$index",useUnmergedTree=true)
    private fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes())

    private fun openFixture() {
        compose.waitUntil(30_000) { model.state.value.ready && model.state.value.busy==null }
        compose.runOnIdle {
            previousSettings=model.state.value.settings
            val preferences=compose.activity.getSharedPreferences("editor",0)
            previousStylusOnly=preferences.getBoolean("stylusOnly",false)
            preferences.edit().putBoolean("stylusOnly",false).commit()
            previousClipboard=clipboard.primaryClip
            model.closeReader()
            model.settings(ReadingSettings(theme="light",horizontal=false))
        }
        compose.waitForIdle()
        val document=runBlocking(Dispatchers.IO) {
            val source=model.engine.output()
            try {
                PDDocument().use { pdf ->
                    repeat(2) { index ->
                        val page=PDPage(PDRectangle(600f,700f)); pdf.addPage(page)
                        PDPageContentStream(pdf,page).use { stream ->
                            fun line(text:String,y:Float) {
                                stream.beginText(); stream.setFont(PDType1Font.HELVETICA,16f)
                                stream.newLineAtOffset(120f,y); stream.showText(text); stream.endText()
                            }
                            if(index==0) {
                                line("Alpha beta ALPHA alphabet.",530f)
                                line("Caf\u00e9 selection keeps real text.",485f)
                            } else line("Alpha beta alpha.",530f)
                        }
                    }
                    pdf.save(source)
                }
                model.store.add(source,"Reader text fixture",2)
            } finally { source.delete() }
        }
        created+=document; fixture=document
        sourceDigest=runBlocking(Dispatchers.IO) { digest(model.store.file(document)) }
        compose.runOnIdle { model.open(document) }
        compose.waitUntil(30_000) {
            model.state.value.active?.id==document.id &&
                compose.onAllNodesWithContentDescription("Page 1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            runCatching { page().fetchSemanticsNode().config[PageHeightKey]>0f }.getOrDefault(false)
        }
    }

    @After fun removeOnlyGeneratedDocumentsAndRestorePreferences() {
        if(previousSettings==null) return
        compose.runOnIdle {
            if(created.any { it.id==model.state.value.active?.id }) model.discardDraft()
            model.closeReader()
            model.settings(previousSettings!!)
            compose.activity.getSharedPreferences("editor",0).edit().putBoolean("stylusOnly",previousStylusOnly).commit()
            if(clipboardChanged) {
                previousClipboard?.let { clipboard.setPrimaryClip(it) } ?: clipboard.clearPrimaryClip()
            }
        }
        created.asReversed().forEach { document ->
            compose.waitUntil(30_000) { model.state.value.busy==null }
            compose.runOnIdle { model.remove(document) }
            compose.waitUntil(30_000) {
                model.state.value.busy==null && model.state.value.documents.none { it.id==document.id }
            }
        }
    }

    private fun selectBothFixtureLines() {
        compose.onNodeWithText("Select text",useUnmergedTree=true).performScrollTo().performClick()
        val node=page().fetchSemanticsNode()
        val width=node.config[PageWidthKey]; val height=node.config[PageHeightKey]
        assertTrue("Fixture text must be visible for a real selection drag",node.boundsInRoot.height>height*.35f)
        page().performTouchInput {
            swipe(Offset(width*.16f,height*.20f),Offset(width*.86f,height*.34f),durationMillis=450)
        }
        waitForAction("Copy selected text")
    }

    private fun waitForAction(description:String) {
        compose.waitUntil(20_000) {
            runCatching { compose.onNodeWithContentDescription(description).assertIsEnabled(); true }.getOrDefault(false)
        }
    }

    private fun screenshot(name:String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val folder=File(instrumentation.targetContext.getExternalFilesDir(null),"screenshots-0.3.0").apply { mkdirs() }
        val bitmap=instrumentation.uiAutomation.takeScreenshot()
        try { File(folder,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
        finally { bitmap.recycle() }
    }

    @Test fun selectedPdfTextCopiesAndSavesAsEditableMultiLineHighlight() {
        openFixture()
        compose.onNodeWithText("Pen",useUnmergedTree=true).assertExists()
        compose.onNodeWithText("Save copy",useUnmergedTree=true).assertDoesNotExist()
        screenshot("00-reader.png")
        selectBothFixtureLines()
        screenshot("01-text-selection.png")
        clipboardChanged=true
        compose.onNodeWithContentDescription("Copy selected text").performClick()
        var copied=""
        compose.runOnIdle { copied=clipboard.primaryClip?.getItemAt(0)?.coerceToText(compose.activity)?.toString().orEmpty() }
        assertTrue("Copy contains actual first-line PDF text",copied.contains("Alpha beta ALPHA alphabet."))
        assertTrue("Copy preserves source Unicode",copied.contains("Caf\u00e9 selection keeps real text."))
        assertTrue("Selection is not a freehand drawing",model.state.value.draft.isEmpty())

        waitForAction("Highlight selected text")
        compose.onNodeWithContentDescription("Highlight selected text").performClick()
        compose.waitUntil(10_000) { model.state.value.draft.size==1 }
        val mark=model.state.value.draft.single()
        assertEquals("highlight",mark.kind)
        assertEquals("A multiline selection is one undo operation",2,mark.textBounds.size)
        assertTrue(mark.text.contains("Caf\u00e9"))
        assertTrue(mark.pressures.isEmpty())
        compose.onNodeWithContentDescription("Undo edit").performClick()
        compose.waitUntil { model.state.value.draft.isEmpty() }
        compose.onNodeWithContentDescription("Redo edit").performClick()
        compose.waitUntil { model.state.value.draft.singleOrNull()?.id==mark.id }

        val originalId=fixture!!.id
        compose.onNodeWithText("Save copy",useUnmergedTree=true).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Save marked copy").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save",useUnmergedTree=true).performClick()
        compose.waitUntil(30_000) { model.state.value.active?.id!=originalId && model.state.value.active!=null && model.state.value.busy==null }
        val saved=model.state.value.active!!; created+=saved
        compose.waitUntil(30_000) { model.state.value.savedMarks.singleOrNull()?.id==mark.id }
        assertEquals(mark,model.state.value.savedMarks.single())
        assertEquals(mark,model.state.value.draft.single())
        assertSavedHighlight(mark,saved)
        assertSourceUnchanged()
    }

    private fun assertSavedHighlight(mark:Mark,saved:Document) = runBlocking(Dispatchers.IO) {
        model.engine.load(model.store.file(saved)).use { pdf ->
            val annotation=pdf.getPage(0).annotations.filterIsInstance<PDAnnotationTextMarkup>().single()
            assertEquals(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT,annotation.subtype)
            assertEquals("Every selected line has standard PDF QuadPoints",mark.textBounds.size*8,annotation.quadPoints.size)
            assertEquals(mark.text,annotation.contents)
            assertNotNull(annotation.normalAppearanceStream)
        }
    }

    private fun assertSourceUnchanged() = runBlocking(Dispatchers.IO) {
        assertArrayEquals("The imported original remains byte-for-byte unchanged",sourceDigest,digest(model.store.file(fixture!!)))
    }

    @Test fun searchNavigatesOccurrencesAndHonorsCaseAndWholeWords() {
        openFixture()
        compose.onNodeWithContentDescription("Find in document").performClick()
        compose.onNode(hasSetTextAction() and hasText("Search this document")).performTextInput("Alpha")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("5 matches across 2 pages").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Whole words",useUnmergedTree=true).performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("4 matches across 2 pages").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Match case",useUnmergedTree=true).performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("2 matches across 2 pages").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Show match 1 on page 1").performClick()
        waitForAction("Next match")
        compose.onNodeWithText("1 of 2 · Page 1").assertExists()
        screenshot("02-search-highlight.png")
        compose.onNodeWithContentDescription("Next match").performClick()
        compose.waitUntil(10_000) { model.state.value.active?.page==1 }
        compose.onNodeWithText("2 of 2 · Page 2").assertExists()
        page(1).assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous match").performClick()
        compose.waitUntil(10_000) { model.state.value.active?.page==0 }
        compose.onNodeWithText("1 of 2 · Page 1").assertExists()
        page().assertIsDisplayed()
        assertTrue("Searching does not add editing marks",model.state.value.draft.isEmpty())
        assertSourceUnchanged()
    }
}
