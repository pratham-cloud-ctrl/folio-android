package app.folio.reader

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.pdf.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FolioDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun screenshot(name:String) {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val folder=File(instrumentation.targetContext.getExternalFilesDir(null),"screenshots").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { image -> File(folder,"$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }; image.recycle() }
    }
    @Test fun libraryReadingNavigationThemesAndTools() {
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Your library.").fetchSemanticsNodes().isNotEmpty() }
        screenshot("01-library")
        compose.onNodeWithText("Welcome to Folio").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("Page 1").fetchSemanticsNodes().isNotEmpty() }
        screenshot("02-reader")
        compose.onNodeWithContentDescription("Bookmark page").performClick()
        compose.waitUntil { compose.onAllNodesWithContentDescription("Remove bookmark").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1 / 6").performClick()
        compose.onNodeWithText("Page 1–6").performTextClearance()
        compose.onNodeWithText("Page 1–6").performTextInput("3")
        compose.onNodeWithText("Go",useUnmergedTree=true).performClick()
        compose.waitUntil { compose.onAllNodesWithText("3 / 6").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        compose.onNodeWithText("Warm").performClick()
        screenshot("03-reading-appearance")
        compose.onNodeWithText("Enter focus mode").performClick()
        compose.onNodeWithContentDescription("Show reading controls").assertExists().performClick()
        compose.onNodeWithContentDescription("Reader options").performClick()
        compose.onNodeWithText("Text view").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Just the words.").fetchSemanticsNodes().isNotEmpty() }
        screenshot("04-text-view")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Back to library").performClick()
        compose.onNodeWithText("Tools",useUnmergedTree=true).performClick()
        compose.onNodeWithText("Merge PDFs").assertExists()
        screenshot("05-tools")
        compose.onNodeWithText("Settings",useUnmergedTree=true).performClick()
        compose.onNodeWithText("Dark",useUnmergedTree=true).performClick()
        screenshot("06-dark-settings")
    }
    @Test fun nativeRendererProducesRealPixels() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val engine=PdfEngine(context); val source=engine.welcome()
        try {
            val renderer=RenderClient.open(context,source)
            try {
                assertEquals(6,renderer.pages)
                val image=renderer.render(0,768)
                assertTrue(image.width>=768); assertTrue(image.height>image.width)
                assertTrue((0 until image.width step 10).any { x -> (0 until image.height step 10).any { y -> image.getPixel(x,y)!=android.graphics.Color.WHITE } })
            } finally { renderer.close() }
        } finally { source.delete() }
    }
}
