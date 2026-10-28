package app.folio.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.folio.reader.core.DraftStore
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class MarkupTest {
    private lateinit var context:Context
    private lateinit var engine:PdfEngine
    private lateinit var source:File
    private val files=mutableListOf<File>()
    private fun keep(file:File)=file.also(files::add)
    private fun hash(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext(); PDFBoxResourceLoader.init(context)
        engine=PdfEngine(context); source=keep(engine.welcome())
    }
    @After fun cleanup() { files.forEach { it.delete() }; DraftStore(context).delete("markup-test") }

    @Test fun colorsStylesOpacityFontsAndPressureRoundTripAsEditableAnnotations() {
        val before=hash(source)
        val marks=listOf(
            Mark(0,"draw",listOf(.1f to .1f,.2f to .3f,.4f to .2f),color=0xFFBD2436.toInt(),width=.008f,opacity=.65f,style="calligraphy",pressures=listOf(.2f,.9f,.4f)),
            Mark(0,"highlight",listOf(.2f to .4f,.6f to .4f),color=0xFFE6C534.toInt(),width=.025f,opacity=.35f),
            Mark(1,"text",listOf(.2f to .5f),"Reviewed in blue",color=0xFF1A65BF.toInt(),textSize=23f,font="serif-bold"),
            Mark(2,"note",listOf(.4f to .6f),"A note with Unicode: नमस्ते"),
            Mark(3,"rectangle",listOf(.1f to .1f,.7f to .4f),color=0xFF7733AA.toInt()),
            Mark(3,"ellipse",listOf(.2f to .6f,.5f to .8f)),
            Mark(4,"arrow",listOf(.1f to .3f,.6f to .6f)),
            Mark(5,"stamp",listOf(.1f to .2f),"APPROVED",font="sans-bold",textSize=20f)
        )
        val output=keep(engine.annotate(source,marks))
        assertEquals(marks,engine.annotations(output))
        assertEquals(before,hash(source))
        engine.load(output).use { doc ->
            val annotations=doc.pages.flatMap { it.annotations }
            assertEquals(marks.size,annotations.size)
            assertTrue(annotations.all { it.normalAppearanceStream!=null && it.normalAppearanceStream.contents.readBytes().isNotEmpty() })
            assertTrue(annotations.all { it.isPrinted && !it.isReadOnly && !it.isLocked })
            assertTrue(annotations.any { it.subtype=="Ink" }); assertTrue(annotations.any { it.subtype=="FreeText" }); assertTrue(annotations.any { it.subtype=="Highlight" })
            assertTrue(annotations.any { it.subtype=="Square" }); assertTrue(annotations.any { it.subtype=="Circle" }); assertTrue(annotations.any { it.subtype=="Line" })
            assertEquals(.65f,(annotations.first() as com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup).constantOpacity,.0001f)
        }
        // Labels are PDF comments/FreeText, not destructive page-content insertions.
        assertFalse(engine.extract(output)[1].contains("Reviewed in blue"))
    }

    @Test fun replacingOrDeletingAllFolioMarksKeepsOtherApplicationsComments() {
        val withForeign=keep(engine.output())
        engine.load(source).use { doc ->
            doc.getPage(0).annotations.add(PDAnnotationText().apply { contents="Keep this other app's note"; rectangle=PDRectangle(40f,40f,22f,22f) })
            doc.save(withForeign)
        }
        val original=Mark(0,"draw",listOf(.1f to .2f,.4f to .3f))
        val annotated=keep(engine.annotate(withForeign,listOf(original)))
        val changed=original.copy(color=0xFF2244AA.toInt(),width=.012f,opacity=.5f)
        val edited=keep(engine.annotate(annotated,listOf(changed),replaceFolio=true))
        assertEquals(listOf(changed),engine.annotations(edited))
        val cleared=keep(engine.annotate(edited,emptyList(),replaceFolio=true))
        assertTrue(engine.annotations(cleared).isEmpty())
        engine.load(cleared).use { doc -> assertEquals("Keep this other app's note",doc.getPage(0).annotations.single().contents) }
    }

    @Test fun readingCopyCanHideEditableFolioMarksWithoutAlteringOriginal() {
        val mark=Mark(0,"line",listOf(.1f to .2f,.4f to .3f))
        val annotated=keep(engine.annotate(source,listOf(mark)))
        val before=hash(annotated)
        val reading=keep(engine.readingCopy(annotated,"",hideFolio=true))
        engine.load(reading).use { assertTrue(it.getPage(0).annotations.isEmpty()) }
        assertEquals(listOf(mark),engine.annotations(annotated)); assertEquals(before,hash(annotated))
    }

    @Test fun annotationPermissionIsIndependentOfPageModificationPermission() {
        val allowed=keep(engine.output())
        engine.load(source).use { doc ->
            doc.protect(StandardProtectionPolicy("owner","reader",AccessPermission().apply { setCanModify(false); setCanModifyAnnotations(true) }).apply { encryptionKeyLength=128 })
            doc.save(allowed)
        }
        val mark=Mark(0,"note",listOf(.2f to .3f),"Comment allowed")
        val annotated=keep(engine.annotate(allowed,listOf(mark),"reader"))
        assertEquals(listOf(mark),engine.annotations(annotated,"reader"))
        engine.load(annotated,"reader").use { assertFalse(it.currentAccessPermission.isOwnerPermission); assertFalse(it.currentAccessPermission.canModify()); assertTrue(it.currentAccessPermission.canModifyAnnotations()) }
        engine.load(annotated,"owner").use { assertTrue(it.currentAccessPermission.isOwnerPermission) }
        assertThrows(com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException::class.java) { engine.info(annotated,"wrong") }
        val blocked=keep(engine.output())
        engine.load(source).use { doc ->
            doc.protect(StandardProtectionPolicy("owner","reader",AccessPermission().apply { setCanModifyAnnotations(false) }).apply { encryptionKeyLength=128 })
            doc.save(blocked)
        }
        assertThrows(IllegalStateException::class.java) { engine.annotate(blocked,listOf(mark),"reader") }
    }

    @Test fun rotatedCroppedCoordinatesMapToExpectedNativeCorners() {
        val page=PDPage(PDRectangle(800f,900f)); page.cropBox=PDRectangle(50f,100f,400f,600f)
        val expected=listOf((50f to 700f) to (450f to 100f),(50f to 100f) to (450f to 700f),(450f to 100f) to (50f to 700f),(450f to 700f) to (50f to 100f))
        listOf(0,90,180,270).forEachIndexed { i,angle ->
            page.rotation=angle; val space=FolioAnnotations.PageSpace(page)
            assertEquals(expected[i].first,space.position(0f to 0f)); assertEquals(expected[i].second,space.position(1f to 1f))
            assertEquals(if(angle%180==0) 400f else 600f,space.width)
        }
    }

    @Test fun allKindsProduceValidAppearanceOnRotatedCropBoxes() {
        val rotated=keep(engine.output())
        PDDocument().use { doc ->
            repeat(4) { i -> doc.addPage(PDPage(PDRectangle(800f,900f)).apply { cropBox=PDRectangle(50f,100f,400f,600f); rotation=i*90 }) }
            doc.save(rotated)
        }
        val kinds=listOf("draw","highlight","text","note","line","arrow","rectangle","ellipse","underline","strikeout","check","cross","stamp")
        val marks=(0..3).flatMap { page -> kinds.map { kind -> Mark(page,kind,listOf(.1f to .2f,.6f to .4f),text=if(kind in listOf("text","stamp")) "TEST" else "",opacity=.5f) } }
        val output=keep(engine.annotate(rotated,marks))
        assertEquals(marks,engine.annotations(output))
        engine.load(output).use { doc -> doc.pages.forEach { page -> page.annotations.forEach { annotation -> assertTrue(annotation.rectangle.width>0); assertTrue(annotation.rectangle.height>0); assertNotNull(annotation.normalAppearanceStream) } } }
    }

    @Test fun sharedStylesUseDifferentWidthsAndPressureWithoutChangingOpacity() {
        val base=Mark(0,"draw",listOf(.1f to .1f,.2f to .3f,.3f to .3f),width=.01f,opacity=.4f)
        val pen=StrokeGeometry.segments(base)
        val marker=StrokeGeometry.segments(base.copy(style="marker"))
        val calligraphy=StrokeGeometry.segments(base.copy(style="calligraphy"))
        val pencil=StrokeGeometry.segments(base.copy(style="pencil"))
        assertTrue(marker.all { it.width>pen.first().width }); assertTrue(pencil.all { it.width<pen.first().width })
        assertTrue(calligraphy.map { it.width }.distinct().size>1)
        assertTrue(StrokeGeometry.segments(base.copy(pressures=listOf(.2f,.2f,.2f))).all { it.width<pen.first().width })
        assertEquals(.4f,StrokeGeometry.opacity(base.copy(style="pencil")),0f)
    }

    @Test fun legacyDraftIdsAreStableAndEmptyDraftIsDistinguishableFromNoDraft() {
        val folder=File(context.filesDir,"drafts").apply { mkdirs() }
        val legacy="""[{"page":0,"kind":"highlight","points":[[0.1,0.2],[0.5,0.2]],"text":"","color":-256,"width":0.025}]"""
        File(folder,"markup-test.json").writeText(legacy)
        val store=DraftStore(context)
        val first=store.read("markup-test").single(); assertEquals(first.id,store.read("markup-test").single().id)
        assertEquals(.3f,first.opacity,0f)
        store.write("markup-test",emptyList()); assertTrue(store.exists("markup-test")); assertTrue(store.read("markup-test").isEmpty())
        store.delete("markup-test"); assertFalse(store.exists("markup-test"))
    }

    @Test fun invalidCoordinatesOpacityAndPressureAreRejected() {
        val base=Mark(0,"draw",listOf(.1f to .2f))
        assertThrows(IllegalArgumentException::class.java) { base.copy(points=listOf(Float.NaN to .5f)).validated() }
        assertThrows(IllegalArgumentException::class.java) { base.copy(opacity=1.2f).validated() }
        assertThrows(IllegalArgumentException::class.java) { base.copy(pressures=listOf(.2f,.3f)).validated() }
        assertThrows(IllegalArgumentException::class.java) { base.copy(kind="text",text="unsupported नमस्ते").validated() }
    }

    @Test fun temporaryFlatteningBakesAppearancesWithoutChangingEditableSource() {
        val label=Mark(0,"text",listOf(.15f to .7f),"Visible annotation",font="sans-bold",textSize=21f)
        val annotated=keep(engine.annotate(source,listOf(label)))
        val before=hash(annotated)
        val snapshot=keep(engine.flattenedReadingCopy(annotated))
        assertTrue(engine.extract(snapshot)[0].contains("Visible annotation"))
        engine.load(snapshot).use { assertTrue(it.getPage(0).annotations.isEmpty()) }
        assertEquals(listOf(label),engine.annotations(annotated)); assertEquals(before,hash(annotated))
        val editing=keep(engine.flattenedReadingCopy(annotated,hideFolio=true))
        assertFalse(engine.extract(editing)[0].contains("Visible annotation"))
        assertEquals(before,hash(annotated))
    }

    @Test fun foreignAppearanceMatrixAndBboxMapExactlyIntoAnnotationRectangle() {
        val custom=keep(engine.output())
        PDDocument().use { doc ->
            val page=PDPage(PDRectangle.A4); doc.addPage(page)
            val annotation=com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle("Square").apply { rectangle=PDRectangle(100f,200f,60f,120f) }
            val appearance=com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream(doc).apply {
                resources=com.tom_roush.pdfbox.pdmodel.PDResources()
                setBBox(PDRectangle(10f,20f,30f,40f))
                setMatrix(com.tom_roush.pdfbox.util.Matrix(0f,2f,-3f,0f,5f,7f).createAffineTransform())
            }
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc,appearance).use { it.addRect(10f,20f,30f,40f); it.stroke() }
            annotation.appearance=com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary().apply { setNormalAppearance(appearance) }
            page.annotations.add(annotation); doc.save(custom)
        }
        val snapshot=keep(engine.flattenedReadingCopy(custom))
        engine.load(snapshot).use { doc ->
            val page=doc.getPage(0)
            val contents=page.contents.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
            assertTrue(contents.contains("0.5 0 0 2 187.5 146 cm"))
            assertTrue(page.annotations.isEmpty())
            assertEquals(1,page.resources.xObjectNames.count())
        }
    }

    @Test fun temporaryFlatteningKeepsHiddenObjectsHiddenAndUsesPrintFlagForPrintSnapshot() {
        val visible=Mark(0,"text",listOf(.1f to .2f),"VISIBLE")
        val hidden=Mark(0,"text",listOf(.1f to .3f),"HIDDEN")
        val screenOnly=Mark(0,"text",listOf(.1f to .4f),"SCREEN_ONLY")
        val annotated=keep(engine.annotate(source,listOf(visible,hidden,screenOnly)))
        val modified=keep(engine.output())
        engine.load(annotated).use { doc ->
            doc.getPage(0).annotations[1].isHidden=true
            doc.getPage(0).annotations[2].isPrinted=false
            doc.save(modified)
        }
        val printSnapshot=keep(engine.flattenedReadingCopy(modified,forPrinting=true))
        val text=engine.extract(printSnapshot)[0]
        assertTrue(text.contains("VISIBLE")); assertFalse(text.contains("HIDDEN")); assertFalse(text.contains("SCREEN_ONLY"))
    }
}
