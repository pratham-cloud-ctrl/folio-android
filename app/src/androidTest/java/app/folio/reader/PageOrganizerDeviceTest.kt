package app.folio.reader

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.core.Document
import app.folio.reader.core.ReadingSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Actual thumbnail/actions/save flow on generated documents; never uses existing personal PDFs. */
@RunWith(AndroidJUnit4::class)
class PageOrganizerDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val model get()=ViewModelProvider(compose.activity)[AppModel::class.java]
    private var previousSettings:ReadingSettings?=null
    private val fixtures=mutableListOf<Document>()
    private fun hash(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
    private fun button(text:String)=compose.onNode(hasClickAction() and hasText(text))
    private fun label(text:String)=compose.onNodeWithText(text)
    private fun field(value:String)=compose.onNode(hasSetTextAction() and hasText(value))
    private fun click(text:String) {
        val control=button(text)
        if(text in listOf("Select all","Clear selection","Undo","Reset","Move earlier","Move later","Rotate 90°","Duplicate","Delete","Organize pages")) control.performScrollTo()
        control.performClick(); compose.waitForIdle()
    }
    private fun select(position:Int,source:Int,rotation:Int=0) {
        val label="Position $position, original page $source"+if(rotation==0) "" else ", rotated $rotation degrees clockwise"
        compose.onNodeWithContentDescription(label).performScrollTo().performClick()
    }
    private fun openOrganizer():Document {
        compose.waitUntil(30_000) { model.state.value.ready && model.state.value.busy==null }
        compose.runOnIdle { previousSettings=model.state.value.settings; model.closeReader(); model.settings(ReadingSettings(theme="light",horizontal=false)) }
        val fixture=runBlocking(Dispatchers.IO) {
            val sample=model.engine.welcome()
            try { model.store.add(sample,"Organizer fixture ${UUID.randomUUID().toString().take(8)}",6) } finally { sample.delete() }
        }.also(fixtures::add)
        compose.runOnIdle { model.open(fixture) }
        compose.waitUntil(30_000) { model.state.value.active?.id==fixture.id && compose.onAllNodesWithContentDescription("Page 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Reader options").performClick()
        click("Organize pages")
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("Position 1, original page 1").fetchSemanticsNodes().isNotEmpty() }
        return fixture
    }
    @After fun cleanup() {
        if(previousSettings==null) return
        compose.runOnIdle { model.closeReader(); model.settings(previousSettings!!) }
        runBlocking(Dispatchers.IO) { fixtures.forEach { model.store.remove(it) } }
    }
    private fun screenshot() {
        compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync(); Thread.sleep(200)
        val directory=File(requireNotNull(instrumentation.targetContext.getExternalFilesDir(null)),"screenshots-0.3.0").apply { mkdirs() }
        val bitmap=requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try { File(directory,"02-organizer.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bitmap.recycle() }
    }
    @Test fun thumbnailsRotateDuplicateMoveDeleteUndoAndSaveAnIndependentCopy() {
        val fixture=openOrganizer()
        val before=runBlocking(Dispatchers.IO) { hash(model.store.file(fixture)) }
        val sourceContent=runBlocking(Dispatchers.IO) { model.engine.load(model.store.file(fixture)).use { pdf -> pdf.pages.map { it.contents.use { stream -> stream.readBytes().toList() } } } }
        select(1,1); click("Rotate 90°"); click("Duplicate"); click("Rotate 90°")
        click("Move later"); click("Move later"); click("Delete")
        label("6 pages · 0 selected").assertExists()
        click("Undo")
        label("7 pages · 0 selected").assertExists()
        compose.onNodeWithContentDescription("Position 1, original page 1, rotated 90 degrees clockwise").assertExists()
        compose.onNodeWithContentDescription("Position 3, original page 1, rotated 180 degrees clockwise").assertExists()
        screenshot()
        val outputName="${fixture.name} saved plan"
        field("${fixture.name} - organized").performTextReplacement(outputName)
        click("Save organized copy")
        compose.waitUntil(30_000) { model.state.value.busy==null && model.state.value.documents.any { it.name==outputName } }
        val output=model.state.value.documents.first { it.name==outputName }.also(fixtures::add)
        runBlocking(Dispatchers.IO) {
            model.engine.load(model.store.file(output)).use { pdf ->
                assertEquals(listOf(0,1,0,2,3,4,5).map { sourceContent[it] },pdf.pages.map { it.contents.use { stream -> stream.readBytes().toList() } })
                assertEquals(listOf(90,0,180,0,0,0,0),pdf.pages.map { page -> page.rotation })
            }
            assertEquals(before,hash(model.store.file(fixture)))
        }
    }
    @Test fun selectAllCannotDeleteTheDocumentAndResetRestoresSourceOrder() {
        val fixture=openOrganizer()
        val before=runBlocking(Dispatchers.IO) { hash(model.store.file(fixture)) }
        click("Select all"); button("Delete").performScrollTo().assertIsNotEnabled()
        click("Rotate 90°"); click("Clear selection")
        select(1,1,90); click("Move later")
        click("Reset"); button("Reset pages").performClick()
        label("6 pages · 0 selected").assertExists()
        compose.onNodeWithContentDescription("Position 1, original page 1").assertExists()
        button("Save organized copy").assertIsNotEnabled()
        click("Undo"); button("Save organized copy").assertIsEnabled()
        click("Reset"); button("Reset pages").performClick()
        compose.onNodeWithContentDescription("Close page organizer").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Close page organizer").fetchSemanticsNodes().isEmpty() }
        runBlocking(Dispatchers.IO) { assertEquals(before,hash(model.store.file(fixture))) }
    }
}
