package app.folio.reader

import app.folio.reader.pdf.Mark
import app.folio.reader.ui.MarkHitTest
import org.junit.Assert.*
import org.junit.Test

class EditorHitTest {
    @Test fun selectionUsesTopmostMarkAndCanHitSinglePointInk() {
        val first=Mark(0,"draw",listOf(.1f to .2f,.8f to .2f))
        val second=Mark(0,"draw",listOf(.4f to .2f))
        assertEquals(second.id,MarkHitTest.hit(listOf(first,second),.4f to .2f,1.5f)?.id)
        assertEquals(first.id,MarkHitTest.hit(listOf(first,second),.65f to .2f,1.5f)?.id)
        assertNull(MarkHitTest.hit(listOf(first,second),.4f to .7f,1.5f))
    }
    @Test fun hitToleranceUsesDisplayAspectAndTextBounds() {
        val line=Mark(0,"line",listOf(.2f to .4f,.8f to .4f))
        assertNotNull(MarkHitTest.hit(listOf(line),.5f to .405f,2f))
        assertNull(MarkHitTest.hit(listOf(line),.5f to .45f,2f))
        val text=Mark(0,"text",listOf(.2f to .2f),"Test label",textSize=20f)
        assertNotNull(MarkHitTest.hit(listOf(text),.25f to .22f,1.4f))
        assertNull(MarkHitTest.hit(listOf(text),.8f to .8f,1.4f))
    }
    @Test fun projectionHandlesReverseAndZeroLengthSegments() {
        assertEquals(0f,MarkHitTest.distance(.5f to .5f,.8f to .5f,.2f to .5f,1f),.0001f)
        assertEquals(.5f,MarkHitTest.distance(.5f to .5f,0f to .5f,0f to .5f,1f),.0001f)
    }
}
