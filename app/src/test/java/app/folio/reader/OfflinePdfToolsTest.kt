package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class OfflinePdfToolsTest {
    private lateinit var engine:PdfEngine
    private lateinit var source:File
    private val outputs=mutableListOf<File>()
    @Before fun setup() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        engine=PdfEngine(context)
        source=track(engine.welcome())
    }
    @After fun cleanup() { outputs.forEach { it.delete() } }
    private fun track(file:File)=file.also(outputs::add)
    private fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()

    @Test fun watermarkAndPageNumbersAreSavedOnlyOnSelectedPages() {
        val before=digest(source)
        val marked=track(engine.watermark(source,listOf(1,4),"FOR REVIEW",.25f))
        val text=engine.extract(marked)
        assertFalse(text[0].contains("FOR REVIEW"))
        assertTrue(text[1].contains("FOR REVIEW")); assertTrue(text[4].contains("FOR REVIEW"))
        val numbered=track(engine.pageNumbers(marked,listOf(4,1),42,"Section "))
        val numberedText=engine.extract(numbered)
        assertTrue(numberedText[4].contains("Section 42")); assertTrue(numberedText[1].contains("Section 43"))
        assertEquals(before,digest(source))
    }

    @Test fun cropChangesVisibleBoundsWithoutRemovingContent() {
        val originalContent=engine.load(source).use { it.getPage(0).contents.use { stream -> stream.readBytes().toList() } }
        val cropped=track(engine.cropMargins(source,listOf(0),10f))
        engine.load(cropped).use { doc ->
            val first=doc.getPage(0)
            assertEquals(first.mediaBox.width*.8f,first.cropBox.width,.01f)
            assertEquals(first.mediaBox.height*.8f,first.cropBox.height,.01f)
            assertEquals(doc.getPage(1).mediaBox.width,doc.getPage(1).cropBox.width,.01f)
            assertEquals(originalContent,first.contents.use { it.readBytes().toList() })
        }
        assertTrue(engine.extract(cropped)[0].contains("A little more space."))
    }

    @Test fun blankPagesCanBeInsertedAtStartMiddleAndEnd() {
        listOf(0,3,6).forEach { after ->
            val blank=track(engine.insertBlankPages(source,after,2))
            assertEquals(8,engine.info(blank))
            val text=engine.extract(blank)
            assertTrue(text[after].isBlank()); assertTrue(text[after+1].isBlank())
            assertTrue(text.filter { it.isNotBlank() }.first().contains("A little more space."))
        }
    }

    @Test fun pageDuplicationPreservesOriginalOrderAndCount() {
        val output=track(engine.duplicatePages(source,listOf(0,5),2))
        val text=engine.extract(output)
        assertEquals(10,text.size)
        assertEquals(text[0],text[1]); assertEquals(text[1],text[2])
        assertTrue(text[3].contains("Find your reading rhythm."))
        assertEquals(text[7],text[8]); assertEquals(text[8],text[9])
        assertEquals(6,engine.info(source))
    }

    @Test fun splitZipContainsSeparateCorrectlyOrderedPdfs() {
        val output=track(engine.splitToZip(source,"6,1; 2-3"))
        ZipFile(output).use { zip ->
            assertEquals(2,zip.size())
            val first=track(engine.output())
            zip.getInputStream(zip.getEntry("part-001.pdf")).use { input -> first.outputStream().use { input.copyTo(it) } }
            val text=engine.extract(first)
            assertEquals(2,text.size); assertTrue(text[0].contains("Ready when you are.")); assertTrue(text[1].contains("A little more space."))
        }
    }

    @Test fun textExportIsUtf8AndFollowsRequestedPageOrder() {
        val output=track(engine.exportText(source,listOf(5,0)))
        val text=output.readText(Charsets.UTF_8)
        assertTrue(text.indexOf("Ready when you are.")<text.indexOf("A little more space."))
        assertTrue(text.contains('\u000c'))
    }

    @Test fun restrictionsAndInvalidInputsAreRejected() {
        val restricted=track(engine.output())
        engine.load(source).use { doc ->
            doc.protect(StandardProtectionPolicy("owner","reader",AccessPermission().apply {
                setCanModify(false); setCanAssembleDocument(false); setCanExtractContent(false)
            }).apply { encryptionKeyLength=128 })
            doc.save(restricted)
        }
        assertThrows(IllegalStateException::class.java) { engine.watermark(restricted,listOf(0),"PRIVATE",password="reader") }
        assertThrows(IllegalStateException::class.java) { engine.cropMargins(restricted,listOf(0),5f,"reader") }
        assertThrows(IllegalStateException::class.java) { engine.insertBlankPages(restricted,0,1,"reader") }
        assertThrows(IllegalStateException::class.java) { engine.duplicatePages(restricted,listOf(0),1,"reader") }
        assertThrows(IllegalStateException::class.java) { engine.exportText(restricted,listOf(0),"reader") }
        assertThrows(IllegalArgumentException::class.java) { engine.cropMargins(source,listOf(0),40f) }
        assertThrows(IllegalArgumentException::class.java) { engine.insertBlankPages(source,9,1) }
        assertThrows(IllegalArgumentException::class.java) { engine.duplicatePages(source,listOf(0),0) }
        assertThrows(IllegalArgumentException::class.java) { engine.watermark(source,listOf(0),"∑") }
    }

    @Test fun inheritedResourcesAndRotatedCropGeometrySurviveDuplicationAndExtraction() {
        val inherited=track(engine.output())
        PDDocument().use { doc ->
            repeat(2) { index ->
                val page=PDPage(PDRectangle(20f,30f,600f,800f))
                doc.addPage(page)
                page.cropBox=PDRectangle(60f,70f,500f,650f)
                page.rotation=90
                PDPageContentStream(doc,page).use { stream ->
                    stream.beginText(); stream.setFont(PDType1Font.HELVETICA,14f)
                    stream.newLineAtOffset(120f,300f); stream.showText("Inherited page ${index+1}"); stream.endText()
                }
            }
            val root=doc.pages.cosObject
            val original=doc.getPage(0)
            root.setItem(COSName.RESOURCES,original.resources)
            root.setItem(COSName.MEDIA_BOX,original.mediaBox)
            root.setItem(COSName.CROP_BOX,original.cropBox)
            root.setInt(COSName.ROTATE,90)
            doc.pages.forEach { page ->
                listOf(COSName.RESOURCES,COSName.MEDIA_BOX,COSName.CROP_BOX,COSName.ROTATE).forEach(page.cosObject::removeItem)
            }
            doc.save(inherited)
        }
        val before=digest(inherited)
        val duplicate=track(engine.duplicatePages(inherited,listOf(0)))
        engine.load(duplicate).use { doc ->
            assertEquals(3,doc.numberOfPages)
            repeat(3) { index ->
                assertEquals(90,doc.getPage(index).rotation)
                assertEquals(60f,doc.getPage(index).cropBox.lowerLeftX,.01f)
                assertNotNull(doc.getPage(index).resources)
            }
        }
        val duplicateText=engine.extract(duplicate)
        assertEquals(duplicateText[0],duplicateText[1])
        assertTrue(duplicateText[2].contains("Inherited page 2"))
        val selected=track(engine.select(inherited,listOf(1,0)))
        assertTrue(engine.extract(selected)[0].contains("Inherited page 2"))
        val cropped=track(engine.cropMargins(inherited,listOf(0),10f))
        engine.load(cropped).use { doc ->
            val page=doc.getPage(0)
            assertEquals(90,page.rotation)
            assertEquals(110f,page.cropBox.lowerLeftX,.01f)
            assertEquals(135f,page.cropBox.lowerLeftY,.01f)
            assertEquals(400f,page.cropBox.width,.01f)
            assertEquals(520f,page.cropBox.height,.01f)
        }
        val watermark=track(engine.watermark(inherited,listOf(0),"ROTATED VIEW"))
        assertTrue(engine.extract(watermark)[0].contains("ROTATED VIEW"))
        val blank=track(engine.insertBlankPages(inherited,1,1))
        engine.load(blank).use { doc ->
            assertEquals(90,doc.getPage(1).rotation)
            assertEquals(doc.getPage(0).cropBox.width,doc.getPage(1).cropBox.width,.01f)
            assertEquals(doc.getPage(0).cropBox.lowerLeftX,doc.getPage(1).cropBox.lowerLeftX,.01f)
        }
        assertEquals(before,digest(inherited))
    }

    @Test fun editingProtectedDocumentsKeepsTheirOpenPassword() {
        val locked=track(engine.protect(source,"keep this password"))
        val cropped=track(engine.cropMargins(locked,listOf(0),5f,"keep this password"))
        val marked=track(engine.watermark(locked,listOf(0),"PROTECTED",password="keep this password"))
        val blank=track(engine.insertBlankPages(locked,0,1,"keep this password"))
        listOf(cropped,marked,blank).forEach { output ->
            assertThrows(InvalidPasswordException::class.java) { engine.info(output) }
            engine.load(output,"keep this password").use { assertTrue(it.isEncrypted) }
        }
        assertEquals(7,engine.info(blank,"keep this password"))
    }

    @Test fun permittedEditingWithUserPasswordPreservesSeparateOwnerCredentialsAndRestrictions() {
        val locked=track(engine.output())
        engine.load(source).use { doc ->
            doc.protect(StandardProtectionPolicy("separate owner key","reader key",AccessPermission().apply {
                setCanModify(true); setCanAssembleDocument(true); setCanExtractContent(false); setCanPrint(false)
            }).apply { encryptionKeyLength=256; setPreferAES(true) })
            doc.save(locked)
        }
        val cropped=track(engine.cropMargins(locked,listOf(0),5f,"reader key"))
        val marked=track(engine.watermark(locked,listOf(0),"EDIT PERMITTED",password="reader key"))
        val blank=track(engine.insertBlankPages(locked,0,1,"reader key"))
        listOf(cropped,marked,blank).forEach { output ->
            assertThrows(InvalidPasswordException::class.java) { engine.info(output) }
            engine.load(output,"reader key").use { doc ->
                assertFalse(doc.currentAccessPermission.isOwnerPermission)
                assertTrue(doc.currentAccessPermission.canModify())
                assertFalse(doc.currentAccessPermission.canExtractContent())
                assertFalse(doc.currentAccessPermission.canPrint())
            }
            engine.load(output,"separate owner key").use { assertTrue(it.currentAccessPermission.isOwnerPermission) }
        }
        assertTrue(engine.extract(marked,"separate owner key")[0].contains("EDIT PERMITTED"))
        engine.load(cropped,"separate owner key").use { assertEquals(it.getPage(0).mediaBox.width*.9f,it.getPage(0).cropBox.width,.01f) }
        assertEquals(7,engine.info(blank,"reader key"))
    }

    @Test fun croppingPreservesSavedAnnotationAppearanceWithoutUsingStaleEditingCoordinates() {
        val marked=track(engine.annotate(source,listOf(Mark(0,"draw",listOf(.2f to .2f,.7f to .4f)))))
        assertEquals(1,engine.annotations(marked).size)
        val cropped=track(engine.cropMargins(marked,listOf(0),5f))
        assertTrue(engine.annotations(cropped).isEmpty())
        engine.load(cropped).use { doc ->
            val annotation=doc.getPage(0).annotations.single()
            assertNotNull(annotation.appearance?.normalAppearance)
            assertTrue(annotation.isPrinted)
            assertNull(annotation.cosObject.getString(FolioAnnotations.METADATA))
        }
        assertEquals(1,engine.annotations(marked).size)
    }
}
