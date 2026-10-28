package app.folio.reader.pdf

import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import java.io.File
import java.net.URI

data class DocumentLink(val sourcePage:Int,val label:String,val targetPage:Int?=null,val uri:String?=null)
data class DocumentDetails(
    val title:String,val author:String,val subject:String,val producer:String,
    val pages:Int,val encrypted:Boolean,val formFields:Int,val permissions:List<String>,val pageSize:String
)

/** Inspects local annotations only. No link is opened during inspection. */
fun PdfEngine.documentLinks(file:File,password:String=""):List<DocumentLink> = load(file,password).use { document ->
    require(document.numberOfPages <= 2500) { "Link inspection supports documents up to 2,500 pages." }
    val result=mutableListOf<DocumentLink>()
    document.pages.forEachIndexed { pageIndex,page ->
        page.annotations.filterIsInstance<PDAnnotationLink>().forEach { annotation ->
            if(result.size>=3000) return@forEach
            val action=annotation.action
            val destination=if(action is PDActionGoTo) action.destination else annotation.destination
            val pageDestination=when(destination) {
                is PDPageDestination -> destination
                is PDNamedDestination -> document.documentCatalog.findNamedDestinationPage(destination)
                else -> null
            }
            if(pageDestination!=null) {
                val target=pageDestination.page?.let { document.pages.indexOf(it) } ?: pageDestination.retrievePageNumber()
                if(target in 0 until document.numberOfPages) result+=DocumentLink(pageIndex,"Go to page ${target+1}",targetPage=target)
            } else if(action is PDActionURI) {
                val url=action.uri?.trim().orEmpty()
                // PDF JavaScript, Launch actions and arbitrary file/content schemes are never executed.
                if(isSupportedDocumentUrl(url)) result+=DocumentLink(pageIndex,url,uri=url)
            }
        }
    }
    result.distinct()
}

fun isSupportedDocumentUrl(value:String):Boolean = runCatching {
    val uri=URI(value)
    when(uri.scheme?.lowercase()) {
        "https","http" -> !uri.host.isNullOrBlank()
        "mailto" -> !uri.schemeSpecificPart.isNullOrBlank()
        else -> false
    }
}.getOrDefault(false)

fun PdfEngine.documentDetails(file:File,password:String=""):DocumentDetails = load(file,password).use { document ->
    val info=document.documentInformation
    val permission=document.currentAccessPermission
    val page=document.pages.firstOrNull()
    DocumentDetails(
        info.title.orEmpty(),info.author.orEmpty(),info.subject.orEmpty(),info.producer.orEmpty(),
        document.numberOfPages,document.isEncrypted,document.documentCatalog.acroForm?.fieldTree?.count() ?: 0,
        buildList {
            if(permission.canPrint()) add("Print")
            if(permission.canExtractContent()) add("Extract text")
            if(permission.canModify()) add("Edit")
            if(permission.canModifyAnnotations()) add("Annotate")
            if(permission.canFillInForm()) add("Fill forms")
            if(permission.canAssembleDocument()) add("Organize pages")
        },page?.let { "%.0f × %.0f pt · rotation %d°".format(it.cropBox.width,it.cropBox.height,it.rotation) }.orEmpty()
    )
}

/** Bound utterances and avoid cutting a UTF-16 surrogate pair in half. */
fun speechChunks(text:String,limit:Int=3000):List<String> {
    require(limit>=32)
    val clean=text.replace(Regex("\\s+")," ").trim()
    if(clean.isEmpty()) return emptyList()
    val chunks=mutableListOf<String>()
    var from=0
    while(from<clean.length) {
        var to=(from+limit).coerceAtMost(clean.length)
        if(to<clean.length) {
            val whitespace=clean.lastIndexOf(' ',to)
            if(whitespace>from+limit/2) to=whitespace
            if(to>from && Character.isHighSurrogate(clean[to-1])) to--
        }
        chunks+=clean.substring(from,to).trim()
        from=to
        while(from<clean.length && clean[from].isWhitespace()) from++
    }
    return chunks.filter { it.isNotEmpty() }
}
