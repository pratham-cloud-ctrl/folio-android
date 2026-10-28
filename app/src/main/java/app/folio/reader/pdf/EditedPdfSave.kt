package app.folio.reader.pdf

import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Save an edited loaded document without changing its encryption credentials or permission bits.
 * PDFBox's full save of a loaded encrypted document requires a NEW protection policy, which would
 * otherwise replace unknown owner credentials. Incremental saves reuse the original handler/key.
 * This intentionally retains revision history: it is not a redaction or secure-erasure operation.
 */
fun saveEditedPdf(document:PDDocument,output:File) {
    if(!document.isEncrypted || document.isAllSecurityToBeRemoved) {
        document.save(output)
        return
    }
    // New arrays, annotations, resources and page-tree changes need their ancestors flagged too.
    // Use identity-based traversal: COS dictionaries may be cyclic through /P and /Parent.
    val visited=Collections.newSetFromMap(IdentityHashMap<COSBase,Boolean>())
    val pending=ArrayDeque<COSBase>()
    pending.add(document.document.trailer)
    while(pending.isNotEmpty()) {
        val item=pending.removeLast()
        if(!visited.add(item)) continue
        when(item) {
            is COSObject -> { item.isNeedToBeUpdated=true; item.`object`?.let(pending::add) }
            is COSDictionary -> { item.isNeedToBeUpdated=true; item.values.forEach { if(it!=null) pending.add(it) } }
            is COSArray -> { item.isNeedToBeUpdated=true; item.forEach { if(it!=null) pending.add(it) } }
        }
    }
    output.outputStream().buffered().use { document.saveIncremental(it) }
}
