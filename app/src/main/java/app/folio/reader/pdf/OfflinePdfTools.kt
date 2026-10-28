package app.folio.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import app.folio.reader.core.PageSelection
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

object OfflineTools {
    val names = listOf("Watermark", "Page numbers", "Crop margins", "Insert blank pages", "Duplicate pages", "Split to ZIP", "PDF to images", "Export text")
    val exportNames = setOf("Split to ZIP", "PDF to images", "Export text")
}

private inline fun PdfEngine.toolOutput(action:(File)->Unit):File {
    val output=output()
    try { action(output); require(output.length()>0) { "No output was produced." }; return output }
    catch(error:Throwable) { output.delete(); throw error }
}

private fun validateToolPages(doc:PDDocument,pages:List<Int>) {
    require(pages.isNotEmpty()) { "Choose at least one page." }
    require(pages.all { it in 0 until doc.numberOfPages }) { "A selected page is outside this document." }
}

private fun ascii(value:String,label:String) {
    require(value.isNotBlank()) { "Enter $label." }
    require(value.length<=120 && value.all { it.code in 32..126 }) { "Use up to 120 basic Latin characters for $label." }
}

/** View-space origin: bottom-left after page rotation. Dimensions are in PDF points. */
private fun viewGeometry(page:PDPage):Triple<Float,Float,Matrix> {
    val box=page.cropBox
    return when((page.rotation%360+360)%360) {
        90 -> Triple(box.height,box.width,Matrix(0f,1f,-1f,0f,box.upperRightX,box.lowerLeftY))
        180 -> Triple(box.width,box.height,Matrix(-1f,0f,0f,-1f,box.upperRightX,box.upperRightY))
        270 -> Triple(box.height,box.width,Matrix(0f,-1f,1f,0f,box.lowerLeftX,box.upperRightY))
        else -> Triple(box.width,box.height,Matrix.getTranslateInstance(box.lowerLeftX,box.lowerLeftY))
    }
}

fun PdfEngine.watermark(file:File,pages:List<Int>,text:String,opacity:Float=.18f,password:String=""):File = toolOutput { out ->
    ascii(text,"watermark text"); require(opacity in .05f..1f) { "Choose an opacity between 5% and 100%." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canModify()) { "The document owner disabled editing." }
        validateToolPages(doc,pages)
        pages.forEach { index ->
            val page=doc.getPage(index); val (width,height,matrix)=viewGeometry(page)
            val font=PDType1Font.HELVETICA_BOLD
            val size=min(52f,(width*.8f)/(font.getStringWidth(text)/1000f)).coerceAtLeast(1f)
            PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true).use { stream ->
                stream.transform(matrix)
                stream.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant=opacity })
                stream.setNonStrokingColor(.25f,.32f,.28f)
                stream.beginText(); stream.setFont(font,size)
                stream.newLineAtOffset((width-font.getStringWidth(text)/1000f*size)/2,height/2)
                stream.showText(text); stream.endText()
            }
        }
        saveEditedPdf(doc,out)
    }
}

fun PdfEngine.pageNumbers(file:File,pages:List<Int>,start:Int=1,prefix:String="",password:String=""):File = toolOutput { out ->
    require(start in 1..999_999) { "The first number must be between 1 and 999999." }
    require(prefix.length<=40 && prefix.all { it.code in 32..126 }) { "Use up to 40 basic Latin characters for the prefix." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canModify()) { "The document owner disabled editing." }
        validateToolPages(doc,pages)
        pages.forEachIndexed { order,index ->
            val page=doc.getPage(index); val (width,height,matrix)=viewGeometry(page)
            val value="$prefix${start+order}"; val font=PDType1Font.HELVETICA
            PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true).use { stream ->
                stream.transform(matrix); stream.setNonStrokingColor(.18f,.24f,.2f)
                val size=min(11f,width*.8f/(font.getStringWidth(value)/1000f)).coerceAtLeast(1f)
                stream.beginText(); stream.setFont(font,size)
                stream.newLineAtOffset((width-font.getStringWidth(value)/1000f*size)/2,min(20f,height*.04f))
                stream.showText(value); stream.endText()
            }
        }
        saveEditedPdf(doc,out)
    }
}

/** Changes the visible CropBox only. Hidden content remains recoverable; this is never redaction. */
fun PdfEngine.cropMargins(file:File,pages:List<Int>,percent:Float,password:String=""):File = toolOutput { out ->
    require(percent in 0f..20f) { "Crop between 0% and 20% from every edge." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canModify()) { "The document owner disabled editing." }
        validateToolPages(doc,pages)
        pages.forEach { index ->
            val page=doc.getPage(index); val box=page.cropBox; val fraction=percent/100f
            if(percent>0f) page.annotations.forEach(FolioAnnotations::detachEditingMetadata)
            page.cropBox=PDRectangle(box.lowerLeftX+box.width*fraction,box.lowerLeftY+box.height*fraction,box.width*(1-2*fraction),box.height*(1-2*fraction))
        }
        saveEditedPdf(doc,out)
    }
}

fun PdfEngine.insertBlankPages(file:File,afterPage:Int,count:Int=1,password:String=""):File = toolOutput { out ->
    require(count in 1..100) { "Insert between 1 and 100 blank pages." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." }
        require(afterPage in 0..doc.numberOfPages) { "Choose 0 for the beginning, or an existing page number." }
        require(doc.numberOfPages>0) { "This PDF has no pages." }
        val reference=doc.getPage((afterPage-1).coerceAtLeast(0))
        val box=reference.mediaBox
        val crop=reference.cropBox
        var previous=if(afterPage>0) doc.getPage(afterPage-1) else null
        repeat(count) {
            val blank=PDPage(PDRectangle(box.lowerLeftX,box.lowerLeftY,box.width,box.height)).apply {
                cropBox=PDRectangle(crop.lowerLeftX,crop.lowerLeftY,crop.width,crop.height)
                rotation=reference.rotation
            }
            if(previous==null) doc.pages.insertBefore(blank,doc.getPage(0)) else doc.pages.insertAfter(blank,previous)
            previous=blank
        }
        saveEditedPdf(doc,out)
    }
}

/** Duplicate selected pages immediately after each original, retaining the rest of the document. */
fun PdfEngine.duplicatePages(file:File,pages:List<Int>,copies:Int=1,password:String=""):File = toolOutput { out ->
    require(copies in 1..20) { "Choose 1–20 additional copies per page." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." }
        validateToolPages(doc,pages)
        val originals=doc.pages.toList()
        require(originals.size+pages.distinct().size*copies<=10_000) { "The resulting document would exceed 10000 pages." }
        pages.distinct().forEach { index ->
            val original=originals[index]; var previous=original
            repeat(copies) {
                // Import creates a separate page dictionary; the source document remains open through save.
                val duplicate=doc.importPage(original).apply { resources=original.resources }
                doc.pages.remove(duplicate)
                doc.pages.insertAfter(duplicate,previous); previous=duplicate
            }
        }
        saveEditedPdf(doc,out)
    }
}

/** Each semicolon-delimited expression becomes a PDF entry. ZIP contains unprotected copies. */
fun PdfEngine.splitToZip(file:File,expressions:String,password:String=""):File = toolOutput { out ->
    val count=info(file,password)
    val parts=expressions.split(';')
    require(parts.size in 1..100) { "Use 1–100 groups separated by semicolons." }
    val groups=parts.map { PageSelection.parse(it,count) }
    load(file,password).use { check(it.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." } }
    ZipOutputStream(out.outputStream().buffered()).use { zip ->
        groups.forEachIndexed { index,pages ->
            val part=select(file,pages,password)
            try {
                zip.putNextEntry(ZipEntry("part-${(index+1).toString().padStart(3,'0')}.pdf"))
                part.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            } finally { part.delete() }
        }
    }
}

fun PdfEngine.exportText(file:File,pages:List<Int>,password:String=""):File = toolOutput { out ->
    val text=extract(file,password)
    require(pages.isNotEmpty() && pages.all { it in text.indices }) { "Choose valid pages." }
    out.bufferedWriter(Charsets.UTF_8).use { writer ->
        pages.forEachIndexed { index,page ->
            if(index>0) writer.write("\n\n\u000c\n\n")
            writer.write(text[page])
        }
    }
    // A valid image-only document can produce no text, which must not look like a successful export.
    require(pages.any { text[it].isNotBlank() }) { "These pages have no extractable text. They may need OCR." }
}

/** Stream one rasterized page at a time into a bounded ZIP; no whole-document bitmap list. */
suspend fun PdfEngine.exportImages(context:Context,file:File,pages:List<Int>,width:Int=1600,password:String=""):File = withContext(Dispatchers.IO) {
    require(width in 400..2400) { "Choose an image width between 400 and 2400 pixels." }
    require(pages.size in 1..250) { "Export up to 250 pages at a time." }
    load(file,password).use { doc ->
        check(doc.currentAccessPermission.canExtractContent()) { "The document owner disabled extraction." }
        validateToolPages(doc,pages)
    }
    val output=output()
    var reading:File?=null
    try {
        reading=flattenedReadingCopy(file,password)
        val renderer=RenderClient.open(context,reading)
        try {
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                pages.forEach { page ->
                    currentCoroutineContext().ensureActive()
                    val bitmap=renderer.render(page,width)
                    zip.putNextEntry(ZipEntry("page-${(page+1).toString().padStart(4,'0')}.png"))
                    check(bitmap.compress(Bitmap.CompressFormat.PNG,100,zip)) { "Couldn't encode page ${page+1}." }
                    zip.closeEntry(); zip.flush()
                    require(output.length()<=1024L*1024*1024) { "The export exceeded 1 GB. Choose fewer pages or a smaller width." }
                }
            }
        } finally { renderer.close() }
        output
    } catch(error:Throwable) { output.delete(); throw error }
    finally { reading?.delete() }
}
