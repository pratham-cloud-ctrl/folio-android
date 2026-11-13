package app.folio.reader.pdf

import app.folio.reader.core.PagePlan
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import java.io.File
import java.util.IdentityHashMap

/** Rebuild only the page tree of a loaded copy; preserve catalog, resources and original encryption. */
fun PdfEngine.organizePlan(file:File,password:String="",plan:PagePlan):File {
    val output=output()
    try {
        load(file,password).use { document ->
            check(document.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." }
            val originals=document.pages.toList()
            plan.validated(originals.size)
            val sourceAnnotations=originals.map { it.annotations.toList() }
            val annotationSnapshots=sourceAnnotations.map { annotations -> annotations.map { COSDictionary(it.cosObject) } }
            // Snapshot inherited properties before removing pages from their original parents.
            val snapshots=originals.map { original ->
                PDPage(COSDictionary(original.cosObject)).apply {
                    cosObject.removeItem(COSName.PARENT)
                    resources=original.resources; mediaBox=original.mediaBox; cropBox=original.cropBox; rotation=original.rotation
                }
            }
            val used=mutableSetOf<Int>()
            val ordered=plan.pages.map { item ->
                val snapshot=snapshots[item.sourcePage]
                // Retain first occurrences' page dictionaries so existing internal destinations keep working.
                val firstOccurrence=used.add(item.sourcePage)
                val page=if(firstOccurrence) originals[item.sourcePage] else PDPage(COSDictionary(snapshot.cosObject))
                page.resources=snapshot.resources; page.mediaBox=snapshot.mediaBox; page.cropBox=snapshot.cropBox
                page.rotation=(snapshot.rotation+item.rotation)%360
                // Each occurrence owns annotation dictionaries and its /P references. Appearance streams and
                // immutable page resources may safely remain shared inside the same document.
                val annotations=sourceAnnotations[item.sourcePage]
                val copies=IdentityHashMap<COSDictionary,COSDictionary>()
                annotations.forEachIndexed { index,annotation ->
                    // Keep existing field/widget catalog references valid on the first occurrence.
                    copies[annotation.cosObject]=if(firstOccurrence) annotation.cosObject else COSDictionary(annotationSnapshots[item.sourcePage][index])
                }
                val copied=annotations.map { annotation ->
                    val dictionary=copies.getValue(annotation.cosObject)
                    listOf(COSName.getPDFName("Popup"),COSName.PARENT,COSName.getPDFName("IRT")).forEach { key ->
                        (annotation.cosObject.getDictionaryObject(key) as? COSDictionary)?.let { related -> copies[related]?.let { dictionary.setItem(key,it) } }
                    }
                    PDAnnotation.createAnnotation(dictionary).apply {
                        setPage(page)
                        if(item.rotation!=0) FolioAnnotations.detachEditingMetadata(this)
                        else if(!firstOccurrence) FolioAnnotations.renewEditingIdentity(this)
                    }
                }
                page.cosObject.setItem(COSName.ANNOTS,COSArray().apply { copied.forEach { add(it.cosObject) } })
                page
            }
            // Remove by original identity before adding any duplicated pages; this also handles nested trees.
            originals.forEach { document.pages.remove(it) }
            ordered.forEach { document.addPage(it) }
            saveEditedPdf(document,output)
        }
        check(output.length()>0) { "No organized PDF was produced." }
        return output
    } catch(error:Throwable) { output.delete(); throw error }
}
