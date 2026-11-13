package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.core.PagePlan
import app.folio.reader.core.PlannedPage
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PageOrganizationTest {
    private lateinit var engine:PdfEngine
    private lateinit var source:File
    private val files=mutableListOf<File>()
    private fun track(file:File)=file.also(files::add)
    private fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
    @Before fun setup() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context); engine=PdfEngine(context); source=track(engine.output())
        PDDocument().use { document ->
            repeat(3) { index ->
                val page=PDPage(PDRectangle(400f+index*20,600f)).apply { rotation=index*90 }
                document.addPage(page)
                PDPageContentStream(document,page).use { stream -> stream.beginText(); stream.setFont(PDType1Font.HELVETICA,14f); stream.newLineAtOffset(50f,100f); stream.showText("SOURCE ${index+1}"); stream.endText() }
            }
            document.documentInformation.title="Organization fixture"
            val link=PDAnnotationLink().apply {
                rectangle=PDRectangle(20f,20f,80f,30f)
                destination=PDPageFitDestination().apply { page=document.getPage(1) }
            }
            document.getPage(0).annotations.add(link)
            document.getPage(1).annotations.add(PDAnnotationText().apply { contents="Foreign comment"; rectangle=PDRectangle(40f,60f,22f,22f) })
            document.save(source)
        }
    }
    @After fun cleanup() { files.forEach { it.delete() } }

    @Test fun outputFollowsThumbnailOrderAndRotatesEachOccurrenceIndependently() {
        val before=digest(source)
        val plan=PagePlan(listOf(PlannedPage(2,90),PlannedPage(0),PlannedPage(2,270),PlannedPage(1,180)))
        val output=track(engine.organizePlan(source,plan=plan))
        val text=engine.extract(output)
        assertEquals(listOf("SOURCE 3","SOURCE 1","SOURCE 3","SOURCE 2"),text.map(String::trim))
        engine.load(output).use { document ->
            assertEquals(listOf(270,0,90,270),document.pages.map { it.rotation })
            assertEquals(listOf(440f,400f,440f,420f),document.pages.map { it.mediaBox.width })
            assertEquals("Organization fixture",document.documentInformation.title)
            assertNotSame(document.getPage(0).cosObject,document.getPage(2).cosObject)
        }
        assertEquals(before,digest(source)); assertEquals(3,engine.info(source))
    }

    @Test fun annotationsAppearancesAndInternalDestinationsSurviveReorderingAndDuplication() {
        val marked=track(engine.annotate(source,listOf(Mark(1,"draw",listOf(.2f to .3f,.6f to .4f),color=0xFF285EDD.toInt()))))
        val before=digest(marked)
        val output=track(engine.organizePlan(marked,plan=PagePlan(listOf(PlannedPage(1),PlannedPage(0),PlannedPage(1,90),PlannedPage(2)))))
        engine.load(output).use { document ->
            val first=document.getPage(0); val duplicate=document.getPage(2)
            assertEquals(2,first.annotations.size); assertEquals(2,duplicate.annotations.size)
            val firstInk=first.annotations.first { it.subtype=="Ink" }; val secondInk=duplicate.annotations.first { it.subtype=="Ink" }
            assertNotSame(firstInk.cosObject,secondInk.cosObject)
            assertNotNull(firstInk.normalAppearanceStream); assertNotNull(secondInk.normalAppearanceStream)
            assertEquals(firstInk.normalAppearanceStream.cosObject.createInputStream().use { it.readBytes().toList() },secondInk.normalAppearanceStream.cosObject.createInputStream().use { it.readBytes().toList() })
            assertNotNull(firstInk.cosObject.getDictionaryObject(COSName.getPDFName("FolioMark")))
            assertNull(secondInk.cosObject.getDictionaryObject(COSName.getPDFName("FolioMark")))
            assertEquals("Foreign comment",duplicate.annotations.first { it.subtype=="Text" }.contents)
            assertSame(first.cosObject,firstInk.page.cosObject); assertSame(duplicate.cosObject,secondInk.page.cosObject)
            val link=document.getPage(1).annotations.single() as PDAnnotationLink
            assertSame(first.cosObject,(link.destination as PDPageFitDestination).page.cosObject)
        }
        assertEquals(listOf(0),engine.annotations(output).map { it.page })
        assertEquals(before,digest(marked))
    }

    @Test fun inheritedResourcesRemainAvailableAfterTheirPageTreeIsRebuilt() {
        val inherited=track(engine.output())
        engine.load(source).use { document ->
            val page=document.getPage(0)
            document.pages.cosObject.setItem(COSName.RESOURCES,page.resources)
            page.cosObject.removeItem(COSName.RESOURCES)
            document.save(inherited)
        }
        val output=track(engine.organizePlan(inherited,plan=PagePlan(listOf(PlannedPage(0),PlannedPage(0,90)))))
        assertEquals(listOf("SOURCE 1","SOURCE 1"),engine.extract(output).map(String::trim))
        engine.load(output).use { document -> document.pages.forEach { assertNotNull(it.resources); assertTrue(it.resources.fontNames.iterator().hasNext()) } }
    }

    @Test fun duplicatedEditableMarksHaveIndependentPersistentIdsAndCanBeRecoloredAlone() {
        val original=Mark(1,"draw",listOf(.2f to .3f,.6f to .4f),color=0xFF285EDD.toInt(),style="calligraphy",width=.009f,opacity=.7f)
        val marked=track(engine.annotate(source,listOf(original)))
        val before=digest(marked)
        val organized=track(engine.organizePlan(marked,plan=PagePlan(listOf(PlannedPage(1),PlannedPage(1)))))
        val restored=engine.annotations(organized)
        assertEquals(2,restored.size)
        assertEquals(original.copy(page=0),restored[0])
        assertNotEquals(original.id,restored[1].id)
        assertEquals(original.copy(page=1,id=restored[1].id),restored[1])
        engine.load(organized).use { document ->
            val annotations=document.pages.map { page -> page.annotations.first { it.subtype=="Ink" } }
            assertEquals(restored.map { "folio:${it.id}" },annotations.map { it.annotationName })
            assertEquals(annotations[0].normalAppearanceStream.cosObject.createInputStream().use { it.readBytes().toList() },annotations[1].normalAppearanceStream.cosObject.createInputStream().use { it.readBytes().toList() })
        }
        val recolored=track(engine.annotate(organized,restored.map { if(it.id==restored[1].id) it.copy(color=0xFFD63C42.toInt()) else it },replaceFolio=true))
        val edited=engine.annotations(recolored)
        assertEquals(restored[0],edited[0])
        assertEquals(restored[1].copy(color=0xFFD63C42.toInt()),edited[1])
        assertEquals(before,digest(marked)); assertEquals(listOf(original),engine.annotations(marked))
    }

    @Test fun protectedAssemblyKeepsReaderAndOwnerPasswordsAndRestrictions() {
        val protected=track(engine.output())
        engine.load(source).use { document ->
            val rights=AccessPermission().apply { setCanAssembleDocument(true); setCanModify(false); setCanModifyAnnotations(false); setCanExtractContent(false) }
            document.protect(StandardProtectionPolicy("owner-secret","reader-secret",rights).apply { encryptionKeyLength=128; setPreferAES(true) })
            document.save(protected)
        }
        val before=digest(protected)
        val output=track(engine.organizePlan(protected,"reader-secret",PagePlan(listOf(PlannedPage(2,90),PlannedPage(0),PlannedPage(0)))))
        engine.load(output,"reader-secret").use { document ->
            assertEquals(3,document.numberOfPages); assertTrue(document.isEncrypted)
            assertFalse(document.currentAccessPermission.isOwnerPermission); assertFalse(document.currentAccessPermission.canExtractContent()); assertFalse(document.currentAccessPermission.canModifyAnnotations())
            assertEquals(270,document.getPage(0).rotation)
        }
        engine.load(output,"owner-secret").use { assertTrue(it.currentAccessPermission.isOwnerPermission) }
        assertThrows(InvalidPasswordException::class.java) { engine.info(output,"wrong") }
        assertEquals(before,digest(protected))
    }

    @Test fun invalidPlansAndOwnerAssemblyRestrictionCannotProduceAnOutput() {
        assertThrows(IllegalArgumentException::class.java) { engine.organizePlan(source,plan=PagePlan(emptyList())) }
        assertThrows(IllegalArgumentException::class.java) { engine.organizePlan(source,plan=PagePlan(listOf(PlannedPage(3)))) }
        val restricted=track(engine.output())
        engine.load(source).use { document ->
            document.protect(StandardProtectionPolicy("owner","reader",AccessPermission().apply { setCanAssembleDocument(false) }).apply { encryptionKeyLength=128 })
            document.save(restricted)
        }
        assertThrows(IllegalStateException::class.java) { engine.organizePlan(restricted,"reader",PagePlan.original(3)) }
        assertEquals(3,engine.info(restricted,"owner"))
    }
}
