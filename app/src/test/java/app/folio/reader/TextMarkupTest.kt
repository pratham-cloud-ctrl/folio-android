package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.pdf.*
import app.folio.reader.ui.ReaderSelection
import app.folio.reader.ui.mark
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class TextMarkupTest {
    private lateinit var engine:PdfEngine
    private val files=mutableListOf<File>()
    private fun keep(file:File)=file.also { files+=it }
    @Before fun setup() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context); engine=PdfEngine(context)
    }
    @After fun cleanup() { files.forEach { it.delete() } }

    @Test fun selectedTextSavesExactMultilineQuadsAndReopensEditableWithoutChangingSource() {
        val source=keep(engine.welcome())
        val before=MessageDigest.getInstance("SHA-256").digest(source.readBytes())
        val regions=listOf(PdfTextRect(.1f,.2f,.7f,.24f),PdfTextRect(.1f,.27f,.55f,.31f))
        val selection=ReaderSelection(0,PdfTextSelection("Two lines\nUnicode café नमस्ते",regions))
        val mark=selection.mark("highlight",0xFFE5BB31.toInt())
        val output=keep(engine.annotate(source,listOf(mark)))
        assertEquals(listOf(mark),engine.annotations(output))
        assertArrayEquals(before,MessageDigest.getInstance("SHA-256").digest(source.readBytes()))
        engine.load(output).use { pdf ->
            val page=pdf.getPage(0)
            val annotation=page.annotations.single() as PDAnnotationTextMarkup
            assertEquals("Highlight",annotation.subtype)
            assertEquals(selection.content.text,annotation.contents)
            val space=FolioAnnotations.PageSpace(page)
            val expected=regions.flatMap { rect -> listOf(rect.left to rect.top,rect.right to rect.top,rect.left to rect.bottom,rect.right to rect.bottom) }.flatMap { space.position(it).toList() }.toFloatArray()
            assertArrayEquals(expected,annotation.quadPoints,.001f)
            assertTrue(annotation.normalAppearanceStream.contents.readBytes().toString(Charsets.ISO_8859_1).contains("f"))
        }
        assertEquals(mark,MarkJson.decode(MarkJson.encode(mark)))
    }

    @Test fun underlineAndStrikeoutProduceIndependentStandardObjectsAtRotatedCropCoordinates() {
        val source=keep(engine.output())
        engine.load(keep(engine.welcome())).use { pdf ->
            pdf.getPage(0).apply { cropBox=com.tom_roush.pdfbox.pdmodel.common.PDRectangle(30f,40f,400f,600f); rotation=90 }
            pdf.save(source)
        }
        val bounds=listOf(PdfTextRect(.15f,.2f,.75f,.26f))
        val selection=ReaderSelection(0,PdfTextSelection("Selected passage",bounds))
        val marks=listOf(selection.mark("underline",0xFF365D47.toInt()).copy(width=.04f),selection.mark("strikeout",0xFFD63C42.toInt()))
        val result=keep(engine.annotate(source,marks))
        assertEquals(marks,engine.annotations(result))
        engine.load(result).use { doc ->
            assertEquals(listOf("Underline","StrikeOut"),doc.getPage(0).annotations.map { it.subtype })
            doc.getPage(0).annotations.forEach { assertEquals(8,(it as PDAnnotationTextMarkup).quadPoints.size); assertNotNull(it.normalAppearanceStream) }
            val annotation=doc.getPage(0).annotations.first() as PDAnnotationTextMarkup
            val space=FolioAnnotations.PageSpace(doc.getPage(0))
            val bottom=space.position(bounds.single().left to bounds.single().bottom)
            // On a rotated crop, the thick displayed underline extends in native x, not native y.
            val radius=marks.first().width*space.width/2
            assertTrue(annotation.rectangle.lowerLeftX<=bottom.first-radius)
            assertTrue(annotation.rectangle.upperRightX>=bottom.first+radius)
        }
    }

    @Test fun freehandMetadataRemainsBackwardCompatibleAndInvalidRegionsAreRejected() {
        val old=Mark(0,"draw",listOf(.1f to .2f,.3f to .4f))
        val json=MarkJson.encode(old).apply { remove("textBounds") }
        assertEquals(old,MarkJson.decode(json))
        val valid=ReaderSelection(0,PdfTextSelection("text",listOf(PdfTextRect(.1f,.2f,.4f,.25f)))).mark("highlight",0xFFE5BB31.toInt())
        assertTrue(StrokeGeometry.segments(valid).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { valid.copy(kind="draw").validated() }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(textBounds=listOf(PdfTextRect(Float.NaN,0f,1f,1f))).validated() }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(textBounds=listOf(PdfTextRect(.5f,.2f,.3f,.25f))).validated() }
    }

    @Test fun changedForeignQuadPointsAreNeverHiddenBehindStaleFolioCoordinates() {
        val source=keep(engine.welcome())
        val mark=ReaderSelection(0,PdfTextSelection("A passage",listOf(PdfTextRect(.1f,.2f,.5f,.24f)))).mark("highlight",0xFFE5BB31.toInt())
        val annotated=keep(engine.annotate(source,listOf(mark)))
        engine.load(annotated).use { document ->
            val annotation=document.getPage(0).annotations.single() as PDAnnotationTextMarkup
            assertTrue(FolioAnnotations.isFolio(annotation))
            val quads=annotation.quadPoints.clone()
            annotation.cosObject.setName(COSName.SUBTYPE,"Underline")
            assertFalse(FolioAnnotations.isFolio(annotation))
            annotation.cosObject.setName(COSName.SUBTYPE,"Highlight")
            quads[0]+=2f; annotation.quadPoints=quads
            assertFalse(FolioAnnotations.isFolio(annotation))
        }
    }
}
