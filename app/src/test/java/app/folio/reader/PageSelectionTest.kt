package app.folio.reader

import app.folio.reader.core.PageSelection
import org.junit.Assert.*
import org.junit.Test

class PageSelectionTest {
    @Test fun preservesRequestedOrderIncludingReverseRanges() { assertEquals(listOf(4,2,1,0,5),PageSelection.parse("5,3-1,6",6)) }
    @Test fun acceptsTypographicRanges() { assertEquals(listOf(0,1,2,4),PageSelection.parse("1–3, 5",8)) }
    @Test fun rejectsOverlappingRanges() { assertThrows(IllegalArgumentException::class.java) { PageSelection.parse("1-3,2",4) } }
    @Test fun rejectsZeroAndOutOfBounds() { listOf("0","6","1-9").forEach { input -> assertThrows(IllegalArgumentException::class.java) { PageSelection.parse(input,5) } } }
    @Test fun rejectsMalformedInput() { listOf("","1,,2","foo","1-2-3",",1").forEach { input -> assertThrows(RuntimeException::class.java) { PageSelection.parse(input,5) } } }
    @Test fun rejectsUnboundedRangeBeforeAllocating() { assertThrows(IllegalArgumentException::class.java) { PageSelection.parse("1-2147483647",Int.MAX_VALUE) } }
}
