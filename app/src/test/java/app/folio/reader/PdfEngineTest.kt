package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.core.LibraryStore
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.*
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PdfEngineTest {
    private lateinit var context:Context
    private lateinit var engine:PdfEngine
    private lateinit var source:File
    private val created=mutableListOf<File>()
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context); engine=PdfEngine(context)
        source=engine.welcome().also(created::add)
    }
    @After fun cleanup() { created.forEach { it.delete() } }
    private fun track(file:File)=file.also(created::add)
    private fun digest(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
    @Test fun generatedGuideIsReadableAndHasSixPages() {
        assertEquals(6,engine.info(source)); val text=engine.extract(source)
        assertTrue(text[0].contains("A little more space.")); assertTrue(text[5].contains("Ready when you are."))
    }
    @Test fun extractionReordersPagesAndPreservesSourceBytes() {
        val before=digest(source)
        val output=track(engine.select(source,listOf(5,0,2)))
        assertEquals(3,engine.info(output)); val text=engine.extract(output)
        assertTrue(text[0].contains("Ready when you are.")); assertTrue(text[1].contains("A little more space."))
        assertEquals(before,digest(source))
    }
    @Test fun mergeKeepsPageOrderAndRotationIsStored() {
        val first=track(engine.select(source,listOf(4))); val second=track(engine.select(source,listOf(1)))
        val merged=track(engine.merge(listOf(first,second)))
        assertEquals(2,engine.info(merged)); assertTrue(engine.extract(merged)[0].contains("Your files stay with you."))
        val rotated=track(engine.select(merged,listOf(0,1),rotate=true))
        engine.load(rotated).use { assertEquals(90,it.getPage(0).rotation); assertEquals(90,it.getPage(1).rotation) }
    }
    @Test fun aesPasswordRoundTripAndWrongPasswordIsRejected() {
        val protected=track(engine.protect(source,"correct horse"))
        assertThrows(InvalidPasswordException::class.java) { engine.info(protected,"wrong") }
        assertEquals(6,engine.info(protected,"correct horse"))
        engine.load(protected,"correct horse").use { assertEquals(256,it.encryption.length) }
        // A user's open password with unrestricted permissions can produce an unprotected reading copy.
        val copy=track(engine.readingCopy(protected,"correct horse")); assertEquals(6,engine.info(copy))
        val unlocked=track(engine.removePassword(protected,"correct horse")); assertEquals(6,engine.info(unlocked))
    }
    @Test fun respectsDocumentExtractionAndModificationRestrictions() {
        val restricted=track(engine.output())
        engine.load(source).use { doc ->
            doc.protect(StandardProtectionPolicy("owner-password","reader-password",AccessPermission().apply { setCanExtractContent(false); setCanModify(false); setCanAssembleDocument(false) }).apply { encryptionKeyLength=128 })
            doc.save(restricted)
        }
        assertThrows(IllegalStateException::class.java) { engine.extract(restricted,"reader-password") }
        assertThrows(IllegalStateException::class.java) { engine.select(restricted,listOf(0),"reader-password") }
        assertThrows(IllegalStateException::class.java) { engine.removePassword(restricted,"reader-password") }
        val unlocked=track(engine.removePassword(restricted,"owner-password")); assertEquals(6,engine.info(unlocked))
    }
    @Test fun stampedTextIsPersistedAndOriginalStaysUnchanged() {
        val before=digest(source)
        val output=track(engine.annotate(source,listOf(Mark(0,"text",listOf(.15f to .8f),"Reviewed by Folio"),Mark(1,"draw",listOf(.1f to .1f,.5f to .3f)))))
        assertTrue(engine.annotations(output).any { it.text=="Reviewed by Folio" }); assertEquals(before,digest(source))
    }
    @Test fun formFieldsRoundTrip() {
        val formFile=track(engine.output())
        PDDocument().use { doc ->
            val page=PDPage(PDRectangle.A4); doc.addPage(page)
            val form=PDAcroForm(doc); doc.documentCatalog.acroForm=form
            val resources=com.tom_roush.pdfbox.pdmodel.PDResources(); resources.put(com.tom_roush.pdfbox.cos.COSName.getPDFName("Helv"),PDType1Font.HELVETICA)
            form.defaultResources=resources; form.defaultAppearance="/Helv 12 Tf 0 g"
            val field=PDTextField(form).apply { partialName="full_name"; alternateFieldName="Full name" }
            field.widgets.first().apply { rectangle=PDRectangle(50f,700f,300f,30f); setPage(page) }
            page.annotations.add(field.widgets.first()); form.fields.add(field); doc.save(formFile)
        }
        assertEquals("Full name",engine.fields(formFile,"").single().label)
        val filled=track(engine.fill(formFile,mapOf("full_name" to "Pratham"),""))
        assertEquals("Pratham",engine.fields(filled,"").single().value)
    }
    @Test fun libraryBookmarkPersistenceAndMetadataCannotResetProgress() {
        context.deleteDatabase("folio.db")
        val store=LibraryStore(context)
        val doc=store.add(source,"Test document",6)
        try {
            store.reading(doc.id,4,6,1234)
            store.update(doc.copy(starred=true,collection="Research"))
            store.bookmark(doc.id,4,true)
            val updated=store.all().single()
            assertEquals(4,updated.page); assertTrue(updated.starred); assertEquals("Research",updated.collection)
            assertEquals(setOf(4),store.bookmarks(doc.id))
            store.remove(updated); assertTrue(store.bookmarks(doc.id).isEmpty()); assertFalse(store.file(doc).exists())
        } finally { store.close() }
    }
    @Test fun compressionNeverGrowsOutput() {
        val output=track(engine.compress(source)); assertTrue(output.length()<=source.length()); assertEquals(6,engine.info(output))
    }
    @Test fun editingDraftSurvivesStoreRecreationAndCanBeDiscarded() {
        val marks=listOf(Mark(2,"draw",listOf(.1f to .2f,.4f to .6f)),Mark(3,"text",listOf(.25f to .75f),"Saved draft"))
        app.folio.reader.core.DraftStore(context).write("test-draft",marks)
        val reopened=app.folio.reader.core.DraftStore(context)
        assertEquals(marks,reopened.read("test-draft"))
        reopened.write("test-draft",emptyList())
        assertTrue(reopened.read("test-draft").isEmpty())
    }
}
