package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ReadingAssistTest {
    @Test fun speechChunksAreBoundedAndPreserveWords() {
        val source=(1..300).joinToString(" ") { "word$it" }
        val chunks=speechChunks(source,80)
        assertTrue(chunks.all { it.length<=80 })
        assertEquals(source,chunks.joinToString(" "))
        assertTrue(speechChunks(" \n ").isEmpty())
    }
    @Test fun speechDoesNotSplitSurrogatePairs() {
        val source="a".repeat(63)+"\uD83D\uDE03"+"b".repeat(64)
        val chunks=speechChunks(source,64)
        assertTrue(chunks.all { !Character.isHighSurrogate(it.last()) && !Character.isLowSurrogate(it.first()) })
        assertEquals(source,chunks.joinToString(""))
    }
    @Test fun executableAndFileLinksAreNotSupported() {
        assertTrue(isSupportedDocumentUrl("https://example.com/paper?q=1"))
        assertTrue(isSupportedDocumentUrl("mailto:reader@example.com"))
        listOf("javascript:alert(1)","file:///sdcard/x","content://private/x","intent://foo","https://","").forEach { assertFalse(isSupportedDocumentUrl(it)) }
    }
    @Test fun extractsInternalAndWebLinksAndMetadata() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        val engine=PdfEngine(context)
        val file=engine.output()
        try {
            PDDocument().use { document ->
                val first=PDPage(PDRectangle.A4); val second=PDPage(PDRectangle.LETTER)
                document.addPage(first); document.addPage(second)
                document.documentInformation.title="Local references"
                val destination=PDPageFitDestination().apply { page=second }
                first.annotations.add(PDAnnotationLink().apply { action=PDActionGoTo().apply { this.destination=destination }; rectangle=PDRectangle(20f,20f,100f,30f) })
                first.annotations.add(PDAnnotationLink().apply { action=PDActionURI().apply { uri="https://example.com/reference" }; rectangle=PDRectangle(20f,70f,100f,30f) })
                first.annotations.add(PDAnnotationLink().apply { action=PDActionURI().apply { uri="javascript:alert(1)" }; rectangle=PDRectangle(20f,120f,100f,30f) })
                document.save(file)
            }
            val links=engine.documentLinks(file)
            assertEquals(2,links.size)
            assertEquals(1,links.first { it.targetPage!=null }.targetPage)
            assertEquals("https://example.com/reference",links.first { it.uri!=null }.uri)
            val info=engine.documentDetails(file)
            assertEquals("Local references",info.title); assertEquals(2,info.pages)
            assertFalse(info.encrypted); assertTrue("Extract text" in info.permissions)
        } finally { file.delete() }
    }
}
