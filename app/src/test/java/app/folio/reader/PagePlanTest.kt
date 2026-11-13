package app.folio.reader

import app.folio.reader.core.PagePlan
import app.folio.reader.core.PlannedPage
import org.junit.Assert.*
import org.junit.Test

class PagePlanTest {
    @Test fun selectedGroupsMoveWithoutReversingTheirOrder() {
        val plan=PagePlan.original(6)
        val selected=setOf(plan.pages[1].id,plan.pages[2].id,plan.pages[4].id)
        assertEquals(listOf(1,2,0,4,3,5),plan.moveEarlier(selected).pages.map { it.sourcePage })
        assertEquals(listOf(0,3,1,2,5,4),plan.moveLater(selected).pages.map { it.sourcePage })
        assertEquals(plan,plan.moveEarlier(setOf(plan.pages.first().id)))
        assertEquals(plan,plan.moveLater(setOf(plan.pages.last().id)))
        assertEquals(plan,plan.moveLater(plan.pages.map { it.id }.toSet()))
    }
    @Test fun copiesKeepTheirSourceAndRotationButHaveIndependentIdentities() {
        val original=PagePlan.original(3)
        val selected=setOf(original.pages[1].id)
        val rotated=original.rotate(selected)
        val duplicate=rotated.duplicate(selected)
        assertEquals(listOf(0,1,1,2),duplicate.pages.map { it.sourcePage })
        assertEquals(listOf(0,90,90,0),duplicate.pages.map { it.rotation })
        assertNotEquals(duplicate.pages[1].id,duplicate.pages[2].id)
        val newCopy=setOf(duplicate.pages[2].id)
        assertEquals(listOf(0,90,180,0),duplicate.rotate(newCopy).pages.map { it.rotation })
        assertEquals(duplicate,duplicate.rotate(emptySet()))
        assertEquals(rotated,duplicate.delete(newCopy))
        assertFalse(original.changedFrom(3)); assertTrue(rotated.changedFrom(3)); assertTrue(duplicate.changedFrom(3))
        var fullTurn=original
        repeat(4) { fullTurn=fullTurn.rotate(selected) }
        assertEquals(original,fullTurn)
    }
    @Test fun deletionAndValidationRejectEmptyInvalidOrAmbiguousPlans() {
        val one=PagePlan.original(1)
        assertThrows(IllegalArgumentException::class.java) { one.delete(setOf(one.pages[0].id)) }
        assertThrows(IllegalArgumentException::class.java) { PagePlan.original(0) }
        assertThrows(IllegalArgumentException::class.java) { PagePlan(listOf(PlannedPage(3))).validated(3) }
        assertThrows(IllegalArgumentException::class.java) { PagePlan(listOf(PlannedPage(0,45))).validated(1) }
        assertThrows(IllegalArgumentException::class.java) { PagePlan(listOf(one.pages[0],one.pages[0])).validated(1) }
        val full=PagePlan.original(PagePlan.MaxPages)
        assertThrows(IllegalArgumentException::class.java) { full.duplicate(setOf(full.pages[0].id)) }
    }
}
