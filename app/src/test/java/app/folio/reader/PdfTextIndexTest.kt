package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.CancellationException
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
class PdfTextIndexTest {
    private lateinit var engine:PdfEngine
    private val files=mutableListOf<File>()
    private fun keep(file:File)=file.also(files::add)

    @Before fun setup() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        engine=PdfEngine(context)
    }
    @After fun cleanup() { files.forEach { it.delete() } }

    private fun fixture():File = keep(engine.output()).also { file ->
        PDDocument().use { document ->
            repeat(4) { rotation ->
                val page=PDPage(PDRectangle(800f,900f)).apply { cropBox=PDRectangle(50f,100f,400f,600f); this.rotation=rotation*90 }
                document.addPage(page)
                PDPageContentStream(document,page).use { stream ->
                    fun line(text:String,x:Float,y:Float) {
                        stream.beginText(); stream.setFont(PDType1Font.HELVETICA,16f)
                        stream.newLineAtOffset(x,y); stream.showText(text); stream.endText()
                    }
                    line("Alpha beta ALPHA alphabet.",100f,500f)
                    line("Second line with beta.   ",100f,450f)
                    line("OUTSIDE",100f,800f)
                }
            }
            val other=PDPage(PDRectangle.A4); document.addPage(other)
            PDPageContentStream(document,other).use { stream ->
                stream.beginText(); stream.setFont(PDType1Font.HELVETICA,16f)
                stream.newLineAtOffset(60f,700f); stream.showText("Other page only."); stream.endText()
            }
            document.save(file)
        }
    }

    @Test fun indexContainsVisiblePageTextAndActualWordsWithoutChangingSource() {
        val source=fixture(); val before=MessageDigest.getInstance("SHA-256").digest(source.readBytes())
        val page=engine.textIndex(source,0)
        assertTrue(page.text.contains("Alpha beta ALPHA alphabet."))
        assertTrue(page.text.contains("Second line with beta."))
        assertFalse(page.text.contains("OUTSIDE")); assertFalse(page.text.contains("Other page"))
        assertEquals(400f,page.displayWidth,0f); assertEquals(600f,page.displayHeight,0f)
        assertEquals(2,page.lines.size)
        assertTrue(page.glyphs.all { it.start>=0 && it.end<=page.text.length })
        val word=page.words.first { it.text=="beta" }
        val selected=page.wordAt((word.bounds.left+word.bounds.right)/2,(word.bounds.top+word.bounds.bottom)/2)
        assertEquals("beta",selected?.text)
        assertEquals(1,selected?.rects?.size)
        assertNull(page.wordAt(.99f,.99f)); assertNull(page.wordAt(Float.NaN,.2f))
        assertArrayEquals(before,MessageDigest.getInstance("SHA-256").digest(source.readBytes()))
    }

    @Test fun cropRelativeBoxesRotateWithTheDisplayedPageForAllFourRotations() {
        val source=fixture()
        val base=engine.textIndex(source,0).find("Alpha",caseSensitive=true,wholeWord=true).single().rects.single()
        // PDF coordinates (100,500) minus CropBox origin (50,100), then top-left conversion.
        assertEquals(.125f,base.left,.002f)
        assertTrue(base.top<1-400f/600f && base.bottom>1-400f/600f)
        val expected=listOf(
            base,
            PdfTextRect(1-base.bottom,base.left,1-base.top,base.right),
            PdfTextRect(1-base.right,1-base.bottom,1-base.left,1-base.top),
            PdfTextRect(base.top,1-base.right,base.bottom,1-base.left)
        )
        repeat(4) { rotation ->
            val page=engine.textIndex(source,rotation)
            val match=page.find("Alpha",caseSensitive=true,wholeWord=true).single()
            assertRect(expected[rotation],match.rects.single())
            assertEquals("Alpha",page.select(match.rects.single()).text)
            assertEquals(if(rotation%2==0) 400f else 600f,page.displayWidth,0f)
            assertEquals(if(rotation%2==0) 600f else 400f,page.displayHeight,0f)
            assertTrue(page.glyphs.all { it.bounds.left>=0f && it.bounds.top>=0f && it.bounds.right<=1f && it.bounds.bottom<=1f })
        }
    }

    @Test fun rotatedTextMatricesProduceCorrectWordGeometry() {
        val source=keep(engine.output())
        PDDocument().use { document ->
            repeat(4) { rotation ->
                val page=PDPage(PDRectangle(800f,900f)).apply { cropBox=PDRectangle(50f,100f,400f,600f); this.rotation=rotation*90 }
                document.addPage(page)
                val space=FolioAnnotations.PageSpace(page)
                val baseline=space.position(.25f to .4f)
                PDPageContentStream(document,page).use { stream ->
                    stream.beginText(); stream.setFont(PDType1Font.HELVETICA,18f)
                    stream.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(rotation*90.0),baseline.first,baseline.second))
                    stream.showText("Upright"); stream.endText()
                }
            }
            document.save(source)
        }
        repeat(4) { rotation ->
            val page=engine.textIndex(source,rotation)
            val box=page.find("Upright").single().rects.single()
            assertEquals(.25f,box.left,.003f)
            assertTrue(box.top<.4f && box.bottom>.4f)
            assertTrue(box.width>box.height)
            assertEquals("Upright",page.wordAt((box.left+box.right)/2,(box.top+box.bottom)/2)?.text)
        }
    }

    @Test fun searchCountsOccurrencesAndHonorsCaseWholeWordsAndPhrases() {
        val page=engine.textIndex(fixture(),0)
        assertEquals(3,page.find("alpha").size)
        assertEquals(2,page.find("alpha",wholeWord=true).size)
        assertEquals(1,page.find("ALPHA",caseSensitive=true).size)
        assertEquals(2,page.find("beta",wholeWord=true).size)
        val multiline=page.find("alphabet. Second line").single()
        assertEquals(2,multiline.rects.size)
        assertTrue(multiline.text.contains('\n'))
        assertTrue(multiline.snippet.contains("Second line"))
        assertTrue(page.find("Alpha.*").isEmpty()) // Literal input, not a regular expression.
        assertEquals(1,page.find("alpha",maxMatches=1).size)
        assertThrows(IllegalArgumentException::class.java) { page.find("x".repeat(257)) }
    }

    @Test fun rectangleSelectionReturnsExtractedTextAndSeparateLineRegions() {
        val page=engine.textIndex(fixture(),0)
        val selected=page.select(PdfTextRect(0f,0f,1f,1f))
        assertEquals(page.text,selected.text)
        assertEquals(2,selected.rects.size)
        val beta=page.find("beta").first().rects.single()
        assertEquals("beta",page.select(beta).text)
        assertTrue(page.select(PdfTextRect(.9f,.8f,1f,1f)).text.isEmpty())
        assertTrue(page.select(PdfTextRect(Float.NaN,0f,1f,1f)).rects.isEmpty())
    }

    @Test fun documentSearchHasPageIndicesAndAResultLimit() {
        val source=fixture()
        val matches=engine.searchText(source,"beta",wholeWord=true)
        assertEquals(8,matches.size)
        assertEquals(listOf(0,0,1,1,2,2,3,3),matches.map { it.page })
        assertEquals(3,engine.searchText(source,"beta",maxMatches=3).size)
        assertEquals(4,engine.searchText(source,"Other page").single().page)
        assertTrue(engine.textIndex(source,4).find("beta").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { engine.textIndex(source,5) }
    }

    @Test fun originalPasswordAndOwnerExtractionRestrictionsAreRespected() {
        val source=fixture(); val protected=keep(engine.output())
        engine.load(source).use { document ->
            val permissions=AccessPermission().apply { setCanExtractContent(false) }
            document.protect(StandardProtectionPolicy("owner-secret","reader-secret",permissions).apply { encryptionKeyLength=256; isPreferAES=true })
            document.save(protected)
        }
        assertThrows(InvalidPasswordException::class.java) { engine.textIndex(protected,0,"wrong") }
        assertThrows(IllegalStateException::class.java) { engine.textIndex(protected,0,"reader-secret") }
        assertThrows(IllegalStateException::class.java) { engine.searchText(protected,"Alpha","reader-secret") }
        assertTrue(engine.textIndex(protected,0,"owner-secret").text.contains("Alpha"))
    }

    @Test fun extractionChecksCancellationAndRejectsExcessivePageGlyphs() {
        val source=fixture()
        assertThrows(CancellationException::class.java) { engine.textIndex(source,0,checkCancelled={ throw CancellationException("test") }) }
        val large=keep(engine.output())
        PDDocument().use { document ->
            val page=PDPage(PDRectangle.A4); document.addPage(page)
            PDPageContentStream(document,page).use { stream ->
                stream.beginText(); stream.setFont(PDType1Font.HELVETICA,10f)
                stream.newLineAtOffset(30f,700f)
                // The bound counts parsed positions even outside the CropBox, before storage/sort.
                stream.showText("A".repeat(50_001)); stream.endText()
            }
            document.save(large)
        }
        assertThrows(IllegalArgumentException::class.java) { engine.textIndex(large,0) }
    }

    private fun assertRect(expected:PdfTextRect,actual:PdfTextRect) {
        assertEquals(expected.left,actual.left,.003f); assertEquals(expected.top,actual.top,.003f)
        assertEquals(expected.right,actual.right,.003f); assertEquals(expected.bottom,actual.bottom,.003f)
    }
}
