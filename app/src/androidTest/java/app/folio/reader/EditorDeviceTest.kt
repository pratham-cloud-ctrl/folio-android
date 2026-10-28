package app.folio.reader

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.pdf.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EditorDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val model get()=ViewModelProvider(compose.activity)[AppModel::class.java]
    private fun shot(name:String) {
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(200) // Let the emulator compositor publish the final frame after sheet animation.
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val folder=File(instrumentation.targetContext.getExternalFilesDir(null),"screenshots-0.2").apply { mkdirs() }
        val bitmap=instrumentation.uiAutomation.takeScreenshot()
        try { File(folder,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bitmap.recycle() }
    }
    @Test fun writingControlsDrawingUndoRedoAndReopenSavedAnnotations() {
        compose.waitUntil(30_000) { model.state.value.ready }
        compose.runOnIdle { model.closeReader(); model.settings(model.state.value.settings.copy(theme="light",horizontal=false)) }
        compose.waitForIdle()
        val doc=model.state.value.documents.first { it.name=="Welcome to Folio" }
        compose.runOnIdle { model.open(doc) }
        compose.waitUntil(30_000) { model.state.value.active?.id==doc.id }
        compose.runOnIdle { model.discardDraft() }
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("Page ${doc.page+1}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Pen",useUnmergedTree=true).performClick()
        compose.onNodeWithContentDescription("Writing style options").performClick()
        compose.onNodeWithText("Calligraphy",useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Blue ink").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Ink opacity").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(.7f) }
        shot("01-pen-controls")
        compose.onNodeWithText("Done",useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Page ${doc.page+1}").performTouchInput { down(Offset(width*.15f,height*.25f)); moveTo(Offset(width*.35f,height*.3f),100); moveTo(Offset(width*.65f,height*.28f),100); up() }
        compose.waitUntil { model.state.value.draft.isNotEmpty() }
        val mark=model.state.value.draft.last()
        assertEquals("calligraphy",mark.style); assertEquals(0xFF285EDD.toInt(),mark.color); assertEquals(.7f,mark.opacity,.01f)
        assertTrue("Finger input uses the chosen weight without simulated zero pressure",mark.pressures.all { it==1f })
        shot("02-blue-calligraphy")
        compose.onNodeWithText("Eraser",useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Page ${doc.page+1}").performTouchInput {
            down(0,Offset(width*.15f,height*.25f)); down(1,Offset(width*.8f,height*.25f)); move(); up(1); up(0)
        }
        compose.runOnIdle { assertEquals("Two-finger navigation must not erase",listOf(mark),model.state.value.draft) }
        compose.onNodeWithText("Pen",useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Page ${doc.page+1}").performTouchInput {
            down(Offset(width*.8f,height*.6f)); moveBy(Offset(2f,1f),16); up()
        }
        compose.waitUntil { model.state.value.draft.size==2 }
        assertTrue("Small handwriting strokes must survive touch slop",model.state.value.draft.last().points.size>=2)
        compose.onNodeWithContentDescription("Undo edit").performClick()
        compose.waitUntil { model.state.value.draft.size==1 }
        compose.onNodeWithContentDescription("Undo edit").performClick()
        compose.waitUntil { model.state.value.draft.isEmpty() }
        compose.onNodeWithText("Redo",useUnmergedTree=true).performClick()
        compose.waitUntil { model.state.value.draft.single().id==mark.id }
        compose.onNodeWithText("Save copy",useUnmergedTree=true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Save marked copy").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save",useUnmergedTree=true).performClick()
        compose.waitUntil(30_000) { model.state.value.active?.id!=doc.id && model.state.value.active!=null && model.state.value.busy==null }
        assertEquals(mark,model.state.value.savedMarks.single())
        assertEquals(model.state.value.savedMarks,model.state.value.draft)
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("Page ${doc.page+1}").fetchSemanticsNodes().isNotEmpty() }
        shot("03-saved-editable-ink")
        val result=runBlocking(kotlinx.coroutines.Dispatchers.IO) { model.engine.annotate(model.store.file(doc),model.state.value.draft,replaceFolio=true) }
        try {
            val restored=runBlocking(kotlinx.coroutines.Dispatchers.IO) { model.engine.annotations(result) }
            assertEquals(mark,restored.single())
            val copy=runBlocking(kotlinx.coroutines.Dispatchers.IO) { model.engine.readingCopy(result,"",hideFolio=true) }
            try { val renderer=runBlocking { RenderClient.open(compose.activity,copy) }; try { assertEquals(doc.pages,renderer.pages); runBlocking { renderer.render(doc.page,600) } } finally { renderer.close() } } finally { copy.delete() }
        } finally { result.delete() }
        compose.runOnIdle { model.discardDraft(); model.closeReader() }
    }
}
