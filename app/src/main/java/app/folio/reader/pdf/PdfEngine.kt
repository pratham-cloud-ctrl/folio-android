package app.folio.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import app.folio.reader.core.*
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.form.*
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.security.SecureRandom
import kotlin.math.min

data class Mark(
    val page:Int,val kind:String,val points:List<Pair<Float,Float>>,val text:String="",
    val color:Int=0xFF264F3D.toInt(),val width:Float=.004f,
    val opacity:Float=1f,val style:String="pen",val textSize:Float=14f,val font:String="sans",
    val id:String=java.util.UUID.randomUUID().toString(),val pressures:List<Float> = emptyList(),
    val textBounds:List<PdfTextRect> = emptyList()
)

class PdfEngine(private val context: Context) {
    private fun memory() = MemoryUsageSetting.setupMixed(24L * 1024 * 1024).setTempDir(context.cacheDir)
    fun load(file: File, password: String = "") = PDDocument.load(file, password, memory())
    fun info(file: File, password: String = ""): Int = load(file, password).use { it.numberOfPages }
    fun output() = File.createTempFile("folio-", ".pdf", File(context.cacheDir, "work").apply { mkdirs() })
    private inline fun create(block: (File) -> Unit): File {
        val out = output()
        try { block(out); check(out.length() > 0); return out } catch(e: Exception) { out.delete(); throw e }
    }
    fun readingCopy(file: File, password: String, hideFolio:Boolean=false): File = create { out ->
        load(file, password).use { doc ->
            if(hideFolio) doc.pages.forEach { page -> page.annotations=page.annotations.filterNot { FolioAnnotations.isFolio(it) } }
            doc.isAllSecurityToBeRemoved = true; doc.save(out)
        }
    }
    fun extract(file: File, password: String = ""): List<String> = load(file, password).use { doc ->
        check(doc.currentAccessPermission.canExtractContent()) { "The document owner disabled text extraction." }
        require(doc.numberOfPages <= 2500) { "Text tools currently support documents up to 2,500 pages." }
        val stripper = PDFTextStripper().apply { sortByPosition = true }
        var total = 0
        (1..doc.numberOfPages).map { n ->
            stripper.startPage = n; stripper.endPage = n
            stripper.getText(doc).also { total += it.length; require(total <= 8_000_000) { "This document is too large for text tools." } }
        }
    }
    fun select(file: File, pages: List<Int>, password: String = "", rotate: Boolean = false): File = create { out ->
        load(file, password).use { source ->
            check(source.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." }
            PDDocument(memory()).use { target ->
                pages.forEach { index ->
                    require(index in 0 until source.numberOfPages)
                    val original=source.getPage(index)
                    target.importPage(original).also {
                        // PDFBox does not import inherited page resources automatically.
                        it.resources=original.resources
                        if(rotate) {
                            // Imported appearances remain correct. Old normalized editing coordinates do not.
                            it.annotations.forEach(FolioAnnotations::detachEditingMetadata)
                            it.rotation = (it.rotation + 90) % 360
                        }
                    }
                }
                target.save(out)
            }
        }
    }
    fun merge(files: List<File>): File = create { out ->
        require(files.size >= 2) { "Choose at least two PDFs." }
        files.forEach { file -> load(file).use { source -> check(source.currentAccessPermission.canAssembleDocument()) { "A document owner disabled merging." } } }
        com.tom_roush.pdfbox.multipdf.PDFMergerUtility().apply {
            destinationFileName=out.absolutePath
            files.forEach { addSource(it) }
            mergeDocuments(memory())
        }
    }
    fun protect(file: File, password: String, originalPassword: String = ""): File = create { out ->
        require(password.length >= 6) { "Use at least 6 characters." }
        load(file, originalPassword).use { doc ->
            check(doc.currentAccessPermission.isOwnerPermission) { "Use the owner's password to change security." }
            // Folio adds an open password without imposing owner restrictions.
            // The user's password must also let them remove protection later.
            doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256; setPreferAES(true) })
            doc.save(out)
        }
    }
    fun removePassword(file: File, password: String): File = create { out ->
        load(file, password).use { doc ->
            check(doc.currentAccessPermission.isOwnerPermission) { "The owner's password is required." }
            doc.isAllSecurityToBeRemoved = true; doc.save(out)
        }
    }
    fun compress(file: File, password: String = ""): File = create { out ->
        load(file,password).use { doc ->
            check(doc.currentAccessPermission.canModify()) { "The document owner disabled editing." }
            val visited=mutableSetOf<com.tom_roush.pdfbox.cos.COSDictionary>()
            fun optimize(resources:com.tom_roush.pdfbox.pdmodel.PDResources?) {
                if(resources==null || !visited.add(resources.cosObject)) return
                resources.xObjectNames.toList().forEach { name ->
                    when(val obj=resources.getXObject(name)) {
                        is com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject -> {
                            // Preserve transparency, stencils and small graphics.
                            if(obj.width*obj.height.toLong() in 1_000_001..30_000_000 && obj.softMask==null && obj.mask==null && !obj.isStencil) {
                                val bitmap=obj.image
                                try {
                                    val scale=min(1f,1800f/maxOf(bitmap.width,bitmap.height))
                                    val resized=if(scale<1) Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt(),(bitmap.height*scale).toInt(),true) else bitmap
                                    try {
                                        val replacement=JPEGFactory.createFromImage(doc,resized,0.72f)
                                        if(replacement.cosObject.length<obj.cosObject.length) resources.put(name,replacement)
                                    } finally { if(resized!==bitmap) resized.recycle() }
                                } finally { bitmap.recycle() }
                            }
                        }
                        is com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject -> optimize(obj.resources)
                    }
                }
            }
            doc.pages.forEach { optimize(it.resources) }; saveEditedPdf(doc,out)
        }
        if(out.length()>=file.length()) file.copyTo(out,overwrite=true)
    }
    fun images(uris: List<Uri>, grayscale: Boolean = false): File = create { out ->
        require(uris.isNotEmpty()) { "Choose images first." }
        PDDocument(memory()).use { doc ->
            uris.forEach { uri ->
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val scale = min(1f, 2400f / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = grayscale
                }
                try {
                    if(grayscale) {
                        val canvas = android.graphics.Canvas(bitmap)
                        val paint = android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) }
                        canvas.drawBitmap(bitmap, 0f, 0f, paint)
                    }
                    val page = PDPage(if(bitmap.width > bitmap.height) PDRectangle(842f, 595f) else PDRectangle.A4)
                    doc.addPage(page)
                    val box = page.mediaBox; val scale = min((box.width-40) / bitmap.width, (box.height-40) / bitmap.height)
                    val w = bitmap.width * scale; val h = bitmap.height * scale
                    PDPageContentStream(doc,page).use { it.drawImage(JPEGFactory.createFromImage(doc,bitmap,0.88f), (box.width-w)/2, (box.height-h)/2, w, h) }
                } finally { bitmap.recycle() }
            }
            doc.save(out)
        }
    }
    fun annotations(file:File,password:String=""):List<Mark> = load(file,password).use { doc ->
        val output=mutableListOf<Mark>()
        val identities=mutableSetOf<String>()
        doc.pages.forEachIndexed { pageIndex,page ->
            page.annotations.forEachIndexed { annotationIndex,annotation ->
                FolioAnnotations.read(annotation,pageIndex)?.let { mark ->
                    // Merging/duplicating pages can copy /NM identities. Keep edit selections unambiguous.
                    val unique=if(identities.add(mark.id)) mark else mark.copy(id=java.util.UUID.nameUUIDFromBytes("${mark.id}:$pageIndex:$annotationIndex".toByteArray(Charsets.UTF_8)).toString())
                    identities.add(unique.id); output+=unique
                }
                require(output.size<=5000) { "This PDF has too many editable annotations." }
            }
        }
        output
    }
    fun annotate(file:File,marks:List<Mark>,password:String="",replaceFolio:Boolean=false):File = create { out ->
        require(replaceFolio || marks.isNotEmpty()) { "Add a mark first." }
        require(marks.size<=5000) { "Save documents with at most 5,000 editable annotations." }
        require(marks.sumOf { it.points.size.toLong() }<=1_000_000) { "This editing draft is too large. Save part of your work first." }
        require(marks.map { it.id }.distinct().size==marks.size) { "Annotation identities must be unique." }
        marks.forEach { it.validated() }
        load(file,password).use { doc ->
            check(doc.currentAccessPermission.canModifyAnnotations()) { "The document owner disabled annotations." }
            if(replaceFolio) doc.pages.forEach { page -> page.annotations=page.annotations.filterNot { FolioAnnotations.isFolio(it) } }
            marks.forEach { FolioAnnotations.add(doc,it) }
            saveEditedPdf(doc,out)
        }
    }
    fun fields(file: File, password: String): List<FormEntry> = load(file,password).use { doc ->
        val form = doc.documentCatalog.acroForm ?: return@use emptyList()
        form.fieldTree.mapNotNull { field -> when(field) {
            is PDTextField -> if(field.isReadOnly) null else FormEntry(field.fullyQualifiedName,field.alternateFieldName ?: field.partialName,field.value,"text")
            is PDCheckBox -> if(field.isReadOnly) null else FormEntry(field.fullyQualifiedName,field.alternateFieldName ?: field.partialName,field.isChecked.toString(),"check")
            is PDChoice -> if(field.isReadOnly) null else FormEntry(field.fullyQualifiedName,field.alternateFieldName ?: field.partialName,field.value.firstOrNull().orEmpty(),"choice",field.options)
            else -> null
        } }
    }
    fun fill(file: File, values: Map<String,String>, password: String): File = create { out ->
        load(file,password).use { doc ->
            check(doc.currentAccessPermission.canFillInForm()) { "The document owner disabled form filling." }
            val form = requireNotNull(doc.documentCatalog.acroForm) { "No fillable fields in this PDF." }
            values.forEach { (name,value) ->
                val field = requireNotNull(form.getField(name))
                require(!field.isReadOnly)
                if(field is PDCheckBox) { if(value.toBoolean()) field.check() else field.unCheck() } else field.setValue(value)
            }
            form.refreshAppearances(); saveEditedPdf(doc,out)
        }
    }
    fun outline(file: File, password: String): List<OutlineEntry> = load(file,password).use { doc ->
        val entries = mutableListOf<OutlineEntry>()
        val visited = mutableSetOf<com.tom_roush.pdfbox.cos.COSDictionary>()
        fun visit(item: com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem?, depth: Int) {
            var current = item
            while(current != null && entries.size < 500 && depth < 16 && visited.add(current.cosObject)) {
                val node = current
                runCatching { node.findDestinationPage(doc) }.getOrNull()?.let { target ->
                    val index = doc.pages.indexOf(target)
                    if(index >= 0) entries += OutlineEntry("  ".repeat(depth) + node.title,index)
                }
                visit(node.firstChild,depth+1); current = node.nextSibling
            }
        }
        visit(doc.documentCatalog.documentOutline?.firstChild,0); entries
    }
    fun welcome(): File = create { out ->
        val titles = listOf("A little more space.", "Find your reading rhythm.", "Make it yours.", "Less paperwork. More possibility.", "Your files stay with you.", "Ready when you are.")
        val body = listOf(
            "Welcome to Folio. A quieter place for your documents, ideas and everything worth keeping.",
            "Pinch to zoom. Double tap to get closer. Pick a warm paper tone, hide the controls, and carry on where you left off.",
            "Underline a thought. Highlight a passage. Draw in the margins. Add text or a handwritten signature, then save a separate copy.",
            "Combine reports. Extract the pages you need. Reorder, rotate, protect and turn photos into beautifully portable documents.",
            "Folio processes documents on your device. There is no account, advertising or analytics. Importing keeps the original file untouched.",
            "Open a PDF with the plus button. Star your essentials, create a collection, and build a library that feels like your own.")
        PDDocument(memory()).use { doc ->
            titles.indices.forEach { index ->
                val page = PDPage(PDRectangle.A4); doc.addPage(page)
                PDPageContentStream(doc,page).use { s ->
                    s.setNonStrokingColor(247,247,240); s.addRect(0f,0f,595f,842f); s.fill()
                    s.setNonStrokingColor(46,79,61); s.addRect(45f,745f,32f,5f); s.fill()
                    fun text(value:String,x:Float,y:Float,size:Float,bold:Boolean=false) {
                        s.beginText(); s.setFont(if(bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA,size); s.newLineAtOffset(x,y); s.showText(value); s.endText()
                    }
                    text("F O L I O   /   A FIELD GUIDE",45f,715f,10f)
                    val titleWords = titles[index].split(' '); var line=""; var y=590f
                    titleWords.forEach { word -> if((line+word).length>25) { text(line.trim(),45f,y,34f,true); y-=45; line="" }; line+="$word " }; text(line.trim(),45f,y,34f,true)
                    y-=66
                    line=""
                    body[index].split(' ').forEach { word -> if((line+word).length>60) { text(line.trim(),45f,y,14f); y-=24; line="" }; line+="$word " }; text(line.trim(),45f,y,14f)
                    s.setNonStrokingColor(218,226,204); s.addRect(45f,160f,505f,70f); s.fill()
                    s.setNonStrokingColor(46,79,61); text("A little less friction. A little more focus.",65f,190f,15f)
                    text("FOLIO",45f,50f,10f,true); text("0${index+1} / 06",488f,50f,10f)
                }
            }
            doc.documentInformation.title="Welcome to Folio"; doc.save(out)
        }
    }
}
