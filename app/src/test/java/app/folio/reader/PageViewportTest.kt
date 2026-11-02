package app.folio.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.folio.reader.ui.PageViewport
import org.junit.Assert.*
import org.junit.Test

class PageViewportTest {
    private val page=Size(400f,600f)
    private fun assertPoint(expected:Offset,actual:Offset) {
        assertEquals(expected.x,actual.x,.0001f)
        assertEquals(expected.y,actual.y,.0001f)
    }

    @Test fun zoomKeepsTheFocalPagePointUnderTheFinger() {
        val current=PageViewport(2f,Offset(40f,-30f))
        val focal=Offset(310f,180f)
        val pagePoint=current.mapToPage(focal,page)
        val next=current.transform(page,focal,1.5f)
        assertEquals(3f,next.scale,0f)
        assertPoint(pagePoint,next.mapToPage(focal,page))
        assertPoint(Offset(5f,15f),next.pan)
    }

    @Test fun simultaneousPanMovesTheFocalPointByTheExactGestureDelta() {
        val current=PageViewport(1.5f,Offset(10f,20f))
        val focal=Offset(250f,240f); val delta=Offset(25f,-15f)
        val pointBefore=current.mapToPage(focal,page)
        val next=current.transform(page,focal,1.2f,delta)
        assertPoint(pointBefore,next.mapToPage(focal+delta,page))
    }

    @Test fun repeatedOffCenterZoomDoesNotDriftTheDocument() {
        val focal=Offset(275f,235f)
        val original=PageViewport()
        var current=original
        repeat(10) { current=current.transform(page,focal,1.05f) }
        assertPoint(original.mapToPage(focal,page),current.mapToPage(focal,page))
        repeat(10) { current=current.transform(page,focal,1f/1.05f) }
        assertEquals(1f,current.scale,.00001f)
        assertPoint(Offset.Zero,current.pan)
    }

    @Test fun limitsUseTheActualClampedZoomRatioAndResetPanWhenFitted() {
        val focal=Offset(240f,280f)
        val original=PageViewport(4f,Offset(20f,30f))
        val next=original.transform(page,focal,100f)
        assertEquals(5f,next.scale,0f)
        assertPoint(original.mapToPage(focal,page),next.mapToPage(focal,page))
        assertPoint(Offset(15f,42.5f),next.pan)
        assertEquals(PageViewport(),next.transform(page,focal,.001f,Offset(100f,-100f)))
    }

    @Test fun panBoundsAndResidualDeltaCanHandOffEachAxisIndependently() {
        val result=PageViewport(2f,Offset(180f,-290f)).applyPan(page,Offset(50f,-40f))
        assertPoint(Offset(200f,-300f),result.viewport.pan)
        assertPoint(Offset(30f,-30f),result.remaining)
        val reverse=result.viewport.applyPan(page,Offset(-50f,40f))
        assertPoint(Offset(150f,-260f),reverse.viewport.pan)
        assertPoint(Offset.Zero,reverse.remaining)
    }

    @Test fun fittedPageHandsAllPanToTheParent() {
        val delta=Offset(-90f,125f)
        val result=PageViewport().applyPan(page,delta)
        assertEquals(PageViewport(),result.viewport)
        assertPoint(delta,result.remaining)
    }

    @Test fun resizeClampsStalePanToTheNewPageBounds() {
        val current=PageViewport(2f,Offset(190f,-290f))
        val resized=current.normalized(Size(200f,300f))
        assertEquals(2f,resized.scale,0f)
        assertPoint(Offset(100f,-150f),resized.pan)
        assertPoint(Offset(190f,-290f),current.pan)
    }

    @Test fun inverseMappingMatchesTheGraphicsLayerTransform() {
        val current=PageViewport(2.5f,Offset(-70f,110f))
        val center=Offset(page.width/2,page.height/2)
        val points=listOf(Offset.Zero,center,Offset(155f,420f),Offset(page.width,page.height))
        points.forEach { point ->
            val displayed=center+(point-center)*current.scale+current.pan
            assertPoint(point,current.mapToPage(displayed,page))
        }
    }

    @Test fun doubleTapAnchorsToTheTapAndResetsOnTheNextTap() {
        val tap=Offset(330f,150f)
        val zoomed=PageViewport().doubleTap(page,tap)
        assertEquals(2.5f,zoomed.scale,0f)
        assertPoint(tap,zoomed.mapToPage(tap,page))
        assertPoint(Offset(-195f,225f),zoomed.pan)
        assertEquals(PageViewport(),zoomed.doubleTap(page,Offset(50f,500f)))
        assertEquals(5f,PageViewport().doubleTap(page,tap,99f).scale,0f)
    }

    @Test fun malformedAndUnmeasuredInputsCannotPoisonFutureGestures() {
        val normalized=PageViewport(Float.NaN,Offset(Float.NaN,Float.POSITIVE_INFINITY)).normalized(page)
        assertEquals(PageViewport(),normalized)
        assertEquals(PageViewport(5f,Offset(800f,-1200f)),PageViewport(10f,Offset(9999f,-9999f)).normalized(page))
        val current=PageViewport(2f,Offset(20f,30f))
        assertEquals(current,current.transform(page,Offset.Unspecified,Float.NaN,Offset.Unspecified))
        assertEquals(current,current.transform(page,Offset(100f,100f),-1f))
        assertPoint(Offset.Zero,current.mapToPage(Offset(10f,10f),Size.Zero))
        assertPoint(Offset.Zero,current.normalized(Size.Unspecified).pan)
        val delta=Offset(10f,15f)
        assertPoint(delta,current.applyPan(Size.Zero,delta).remaining)
        val recovered=current.normalized(Size.Zero).transform(page,Offset(250f,250f),1.1f)
        assertTrue(recovered.scale.isFinite() && recovered.pan.x.isFinite() && recovered.pan.y.isFinite())
    }
}
