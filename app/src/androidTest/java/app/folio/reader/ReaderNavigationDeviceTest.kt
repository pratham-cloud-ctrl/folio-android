package app.folio.reader

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.folio.reader.core.Document
import app.folio.reader.core.ReadingSettings
import app.folio.reader.ui.PageHeightKey
import app.folio.reader.ui.PagePanXKey
import app.folio.reader.ui.PagePanYKey
import app.folio.reader.ui.PageScaleKey
import app.folio.reader.ui.PageWidthKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Real pointer input against a generated guide; assertions concern behavior, not device latency. */
@RunWith(AndroidJUnit4::class)
class ReaderNavigationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val model get() = ViewModelProvider(compose.activity)[AppModel::class.java]
    private var fixture: Document? = null
    private var previousSettings: ReadingSettings? = null
    private var previousStylusOnly = false

    private data class Viewport(
        val scale: Float,
        val pan: Offset,
        val width: Float,
        val height: Float,
        val visibleWidth: Float,
        val visibleHeight: Float,
        val rootOrigin: Offset
    ) {
        fun normalized(point: Offset): Offset = Offset(
            ((point.x - width / 2 - pan.x) / scale + width / 2) / width,
            ((point.y - height / 2 - pan.y) / scale + height / 2) / height
        )
    }

    private fun page(index: Int = 0) = compose.onNodeWithTag("pdf-page-$index", useUnmergedTree = true)

    private fun viewport(index: Int = 0): Viewport {
        val node = page(index).fetchSemanticsNode()
        val bounds = node.boundsInRoot
        return Viewport(
            node.config[PageScaleKey],
            Offset(node.config[PagePanXKey], node.config[PagePanYKey]),
            node.config[PageWidthKey], node.config[PageHeightKey],
            bounds.width, bounds.height, bounds.topLeft
        )
    }

    private fun openFixture(horizontal: Boolean = false) {
        compose.waitUntil(30_000) { model.state.value.ready && model.state.value.busy == null }
        compose.runOnIdle {
            previousSettings = model.state.value.settings
            val preferences = compose.activity.getSharedPreferences("editor", 0)
            previousStylusOnly = preferences.getBoolean("stylusOnly", false)
            preferences.edit().putBoolean("stylusOnly", false).commit()
            model.closeReader()
            model.settings(ReadingSettings(theme = "light", horizontal = horizontal))
        }
        val created = runBlocking(Dispatchers.IO) {
            val source = model.engine.welcome()
            try { model.store.add(source, "Reader navigation fixture", 6) }
            finally { source.delete() }
        }
        fixture = created
        compose.runOnIdle { model.open(created) }
        compose.waitUntil(30_000) {
            model.state.value.active?.id == created.id &&
                compose.onAllNodesWithContentDescription("Page 1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            runCatching { viewport().let { it.width > 0 && it.height > 0 && it.visibleHeight > 0 } }.getOrDefault(false)
        }
        assertEquals(1f, viewport().scale, .01f)
    }

    @After fun removeGeneratedFixtureAndRestorePreferences() {
        if (previousSettings == null) return
        compose.runOnIdle {
            if (model.state.value.active?.id == fixture?.id) model.discardDraft()
            model.closeReader()
            model.settings(previousSettings!!)
            compose.activity.getSharedPreferences("editor", 0).edit()
                .putBoolean("stylusOnly", previousStylusOnly).commit()
            fixture?.let(model::remove)
        }
        fixture?.let { created ->
            compose.waitUntil(30_000) {
                model.state.value.busy == null && model.state.value.documents.none { it.id == created.id }
            }
        }
    }

    /** Both pointer positions are updated before each move, keeping the centroid stationary. */
    private fun pinchOut(index: Int = 0, centerX: Float = .5f, centerY: Float = .45f) {
        val view = viewport(index)
        val center = Offset(view.visibleWidth * centerX, view.visibleHeight * centerY)
        val startRadius = view.visibleWidth * .12f
        val endRadius = view.visibleWidth * .28f
        page(index).performTouchInput {
            down(0, center - Offset(startRadius, 0f))
            down(1, center + Offset(startRadius, 0f))
            repeat(12) { step ->
                val radius = startRadius + (endRadius - startRadius) * (step + 1) / 12
                updatePointerTo(0, center - Offset(radius, 0f))
                updatePointerTo(1, center + Offset(radius, 0f))
                move()
            }
            up(1)
            up(0)
        }
        compose.waitForIdle()
    }

    private fun pan(index: Int = 0, deltaX: Float = .18f, deltaY: Float = .08f) {
        val view = viewport(index)
        val start = Offset(view.visibleWidth * .5f, view.visibleHeight * .5f)
        val end = start + Offset(view.visibleWidth * deltaX, view.visibleHeight * deltaY)
        page(index).performTouchInput { dragAndHold(start, end) }
        compose.waitForIdle()
    }

    /** Stop the finger before release so pan-only assertions do not accidentally test a fling. */
    private fun TouchInjectionScope.dragAndHold(start: Offset, end: Offset) {
        down(start)
        repeat(16) { step -> moveTo(start + (end - start) * ((step + 1) / 16f), 16) }
        moveTo(end, 160)
        up()
    }

    private fun doubleTap(index: Int = 0, point: Offset? = null) {
        val view = viewport(index)
        val target = point ?: Offset(view.visibleWidth * .5f, view.visibleHeight * .45f)
        page(index).performTouchInput { doubleClick(target) }
        compose.waitForIdle()
    }

    private fun assertReset(index: Int = 0) {
        compose.waitUntil(10_000) { abs(viewport(index).scale - 1f) < .01f }
        val view = viewport(index)
        assertEquals("Reset removes horizontal translation", 0f, view.pan.x, 1f)
        assertEquals("Reset removes vertical translation", 0f, view.pan.y, 1f)
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        // Let the debounced high-resolution render and compositor settle for this QA image only.
        Thread.sleep(800)
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val directory = File(requireNotNull(instrumentation.targetContext.getExternalFilesDir(null)), "screenshots-0.2.2")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        } finally { bitmap.recycle() }
    }

    private fun setLayoutThroughReadingAppearance(horizontal: Boolean) {
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        val switch = compose.onNodeWithContentDescription("Horizontal page turns", useUnmergedTree = true)
        if (horizontal) switch.assertIsOff() else switch.assertIsOn()
        switch.performClick()
        compose.waitUntil(10_000) { model.state.value.settings.horizontal == horizontal }
        compose.waitForIdle()
        // Back must reach the sheet's dialog window rather than the reader Activity's handler.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Horizontal page turns").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
    }

    private fun waitForCounter(pageNumber: Int) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("$pageNumber / 6").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun pinchZoomThenSingleFingerPanAndDoubleTapReset() {
        openFixture()
        pinchOut()
        val zoomed = viewport()
        assertTrue("Two moving pointers zoom the page", zoomed.scale > 1.3f)
        assertTrue("Zoom stays bounded", zoomed.scale <= 5.01f)
        pan()
        val moved = viewport()
        assertEquals("A one-finger drag does not change scale", zoomed.scale, moved.scale, .02f)
        assertTrue("A one-finger drag pans horizontally after zoom", moved.pan.x - zoomed.pan.x > zoomed.visibleWidth * .05f)
        assertTrue("A one-finger drag pans vertically after zoom", moved.pan.y > zoomed.pan.y)
        compose.onNodeWithText("1 / 6").assertExists()
        screenshot("01-zoomed-reader")
        doubleTap()
        assertReset()
    }

    @Test fun doubleTapKeepsTappedContentAnchoredAndFittedPagesScroll() {
        openFixture()
        val fitted = viewport()
        val tap = Offset(fitted.visibleWidth * .28f, fitted.visibleHeight * .4f)
        val anchor = fitted.normalized(tap)
        doubleTap(point = tap)
        val zoomed = viewport()
        assertEquals("Double tap enters the reading zoom level", 2.5f, zoomed.scale, .05f)
        val anchored = zoomed.normalized(tap)
        assertEquals("The tapped PDF x coordinate stays under the finger", anchor.x, anchored.x, .025f)
        assertEquals("The tapped PDF y coordinate stays under the finger", anchor.y, anchored.y, .025f)
        doubleTap(point = tap)
        assertReset()

        // Use the stable visible reader area even after page 1 has scrolled partly off-screen.
        val view = viewport()
        val start = view.rootOrigin + Offset(view.visibleWidth * .5f, view.visibleHeight * .85f)
        val end = view.rootOrigin + Offset(view.visibleWidth * .5f, view.visibleHeight * .15f)
        val swipes = (view.height / (view.visibleHeight * .7f)).toInt().plus(2).coerceAtMost(8)
        repeat(swipes) {
            compose.onRoot().performTouchInput { swipe(start, end, durationMillis = 350) }
            compose.waitForIdle()
        }
        compose.waitUntil(10_000) { (model.state.value.active?.page ?: 0) > 0 }
        assertTrue("A fitted page lets the document scroll", model.state.value.active!!.page > 0)
    }

    @Test fun horizontalPagerKeepsZoomedPanThenTurnsFittedPage() {
        openFixture(horizontal = true)
        pinchOut()
        val zoomed = viewport()
        assertTrue(zoomed.scale > 1.3f)
        pan(deltaX = -.3f, deltaY = 0f)
        val moved = viewport()
        assertTrue("Horizontal drag moves zoomed page content", moved.pan.x - zoomed.pan.x < -zoomed.visibleWidth * .05f)
        compose.onNodeWithText("1 / 6").assertExists()
        page().assertIsDisplayed()
        doubleTap()
        assertReset()

        val view = viewport()
        page().performTouchInput {
            swipe(Offset(view.visibleWidth * .85f, view.visibleHeight * .5f),
                Offset(view.visibleWidth * .15f, view.visibleHeight * .5f), durationMillis = 300)
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("2 / 6").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { model.state.value.active?.page == 1 }
        page(1).assertIsDisplayed()
        assertEquals("Another page starts fitted", 1f, viewport(1).scale, .01f)
    }

    @Test fun draggingBeyondZoomedBottomContinuesIntoTheDocument() {
        openFixture()
        pinchOut()
        val slop = android.view.ViewConfiguration.get(compose.activity).scaledTouchSlop.toFloat()
        // Reach the real pan boundary with fingers, without first scrolling the list far away.
        var reachedBottom = false
        repeat(12) {
            if (!reachedBottom) {
                val view = viewport()
                val maxY = view.height * (view.scale - 1) / 2
                val remaining = view.pan.y + maxY
                if (remaining <= 3f) reachedBottom = true
                else {
                    val travel = (remaining + slop + 2).coerceAtMost(view.visibleHeight * .6f)
                    val start = Offset(view.visibleWidth * .5f, view.visibleHeight * .8f)
                    page().performTouchInput { dragAndHold(start, start - Offset(0f, travel)) }
                    compose.waitForIdle()
                }
            }
        }
        val edge = viewport()
        assertTrue("The page stays zoomed while reaching its bottom", edge.scale > 1.3f)
        assertEquals("Real drags reach the bottom pan limit", -edge.height * (edge.scale - 1) / 2, edge.pan.y, 4f)
        compose.onNodeWithText("1 / 6").assertExists()

        val start = edge.rootOrigin + Offset(edge.visibleWidth * .5f, edge.visibleHeight * .85f)
        val end = edge.rootOrigin + Offset(edge.visibleWidth * .5f, edge.visibleHeight * .15f)
        val swipes = (edge.height / (edge.visibleHeight * .7f)).toInt().plus(2).coerceAtMost(8)
        repeat(swipes) {
            compose.onRoot().performTouchInput { dragAndHold(start, end) }
            compose.waitForIdle()
        }
        compose.waitUntil(10_000) { (model.state.value.active?.page ?: 0) > 0 }
        assertTrue("Unconsumed edge drag advances the document without resetting zoom first", model.state.value.active!!.page > 0)
    }

    @Test fun twoFingerEditorNavigationAtFitSettlesOnTheNextHorizontalPage() {
        openFixture(horizontal = true)
        compose.onNodeWithText("Pen", useUnmergedTree = true).performScrollTo().performClick()
        val fitted = viewport()
        val first = Offset(fitted.visibleWidth * .72f, fitted.visibleHeight * .35f)
        val second = Offset(fitted.visibleWidth * .84f, fitted.visibleHeight * .6f)
        val travel = Offset(-fitted.visibleWidth * .65f, 0f)
        page().performTouchInput {
            down(0, first)
            down(1, second)
            repeat(16) { step ->
                val delta = travel * ((step + 1) / 16f)
                updatePointerTo(0, first + delta)
                updatePointerTo(1, second + delta)
                move()
            }
            up(1)
            up(0)
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("2 / 6").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val next = viewport(1)
        assertEquals("Two-finger page movement does not zoom", 1f, next.scale, .01f)
        assertEquals("The new page settles at the pager origin", fitted.rootOrigin.x, next.rootOrigin.x, 2f)
        assertEquals("The new page is fully visible after snapping", fitted.visibleWidth, next.visibleWidth, 2f)
        compose.runOnIdle { assertTrue("Two-finger editor navigation creates no ink", model.state.value.draft.isEmpty()) }
        compose.waitUntil(10_000) { model.state.value.active?.page == 1 }
    }

    @Test fun readingAppearanceSwitchPreservesPageAndNavigationInBothLayouts() {
        openFixture()
        compose.onNodeWithContentDescription("Next page").performClick()
        waitForCounter(2)

        setLayoutThroughReadingAppearance(horizontal = true)
        waitForCounter(2)
        page(1).assertIsDisplayed()
        compose.onNodeWithContentDescription("Next page").performClick()
        waitForCounter(3)
        compose.onNodeWithContentDescription("Previous page").performClick()
        waitForCounter(2)

        setLayoutThroughReadingAppearance(horizontal = false)
        waitForCounter(2)
        page(1).assertIsDisplayed()
        compose.onNodeWithContentDescription("Next page").performClick()
        waitForCounter(3)
        compose.waitUntil(10_000) { model.state.value.active?.page == 2 }
    }

    @Test fun editorPinchDoesNotDrawOrEraseAndZoomedDrawingUsesPdfCoordinates() {
        openFixture()
        compose.onNodeWithText("Pen", useUnmergedTree = true).performScrollTo().performClick()
        pinchOut(centerX = .45f)
        assertTrue(viewport().scale > 1.3f)
        compose.runOnIdle { assertTrue("Two-finger zoom in Pen mode adds no mark", model.state.value.draft.isEmpty()) }

        val view = viewport()
        val start = Offset(view.visibleWidth * .32f, view.visibleHeight * .45f)
        val end = Offset(view.visibleWidth * .62f, view.visibleHeight * .5f)
        val expectedStart = view.normalized(start)
        val expectedEnd = view.normalized(end)
        page().performTouchInput { swipe(start, end, durationMillis = 240) }
        compose.waitUntil(10_000) { model.state.value.draft.size == 1 }
        val mark = model.state.value.draft.single()
        assertEquals(0, mark.page)
        assertEquals("draw", mark.kind)
        assertTrue(mark.points.size >= 2)
        assertEquals("Zoomed ink starts at the touched PDF x", expectedStart.x, mark.points.first().first, .025f)
        assertEquals("Zoomed ink starts at the touched PDF y", expectedStart.y, mark.points.first().second, .025f)
        assertEquals("Zoomed ink ends at the touched PDF x", expectedEnd.x, mark.points.last().first, .025f)
        assertEquals("Zoomed ink ends at the touched PDF y", expectedEnd.y, mark.points.last().second, .025f)

        compose.onNodeWithText("Eraser", useUnmergedTree = true).performScrollTo().performClick()
        // First pointer starts on the new stroke; the second must cancel pending erasure.
        pinchOut(centerX = .45f)
        compose.runOnIdle { assertEquals("Two-finger zoom in Eraser mode preserves the stroke", listOf(mark), model.state.value.draft) }
        compose.onNodeWithText("1 / 6").assertExists()
    }
}
