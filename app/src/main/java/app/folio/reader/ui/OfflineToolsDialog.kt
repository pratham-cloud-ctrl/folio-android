package app.folio.reader.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.reader.AppModel
import app.folio.reader.core.Document
import app.folio.reader.core.PageSelection
import app.folio.reader.pdf.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class PendingOfflineExport(val tool:String,val document:Document,val pages:String,val password:String,val width:Int)

/** Standalone workbench extension: routes PDF copies to the library and exports through Android SAF. */
@Composable fun OfflineToolsDialog(tool:String,documents:List<Document>,model:AppModel,onDismiss:()->Unit) {
    val context=LocalContext.current
    var selectedId by rememberSaveable(tool) { mutableStateOf<String?>(null) }
    val selected=documents.firstOrNull { it.id==selectedId }
    var pageText by rememberSaveable(tool) { mutableStateOf("") }
    var name by rememberSaveable(tool) { mutableStateOf(tool) }
    var text by rememberSaveable(tool) { mutableStateOf(if(tool=="Watermark") "DRAFT" else "") }
    var countText by rememberSaveable(tool) { mutableStateOf("1") }
    var afterText by rememberSaveable(tool) { mutableStateOf("0") }
    var margin by rememberSaveable(tool) { mutableFloatStateOf(5f) }
    var opacity by rememberSaveable(tool) { mutableFloatStateOf(.18f) }
    var width by rememberSaveable(tool) { mutableIntStateOf(1600) }
    var password by remember(tool) { mutableStateOf("") }
    var error by remember(tool) { mutableStateOf<String?>(null) }
    var pending by remember(tool) { mutableStateOf<PendingOfflineExport?>(null) }
    val export=tool in OfflineTools.exportNames
    val noPages=tool=="Insert blank pages"
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(if(tool=="Export text") "text/plain" else "application/zip")) { target:Uri? ->
        val request=pending
        pending=null
        if(target!=null && request!=null) {
            model.runTask("Creating ${request.tool.lowercase()}…") {
                val source=model.store.file(request.document)
                val count=model.engine.info(source,request.password)
                val indices=if(request.tool=="Split to ZIP") emptyList() else PageSelection.parse(request.pages,count)
                val output=when(request.tool) {
                    "Split to ZIP" -> model.engine.splitToZip(source,request.pages,request.password)
                    "PDF to images" -> model.engine.exportImages(context,source,indices,request.width,request.password)
                    "Export text" -> model.engine.exportText(source,indices,request.password)
                    else -> error("Unknown export")
                }
                try {
                    context.contentResolver.openOutputStream(target,"wt").use { destination ->
                        checkNotNull(destination) { "Couldn't write to the selected location." }
                        output.inputStream().use { it.copyTo(destination) }
                    }
                    withContext(Dispatchers.Main) { Toast.makeText(context,"Export saved",Toast.LENGTH_SHORT).show() }
                } finally { output.delete() }
            }
            onDismiss()
        } else if(target!=null) error="The export was interrupted. Choose the options and save again."
    }
    fun choose(doc:Document) {
        selectedId=doc.id; password=""; error=null
        name="${doc.name} - ${tool.lowercase()}"
        pageText=if(doc.pages>0) "1-${doc.pages}" else ""
        afterText=doc.pages.toString()
    }
    AlertDialog(onDismissRequest=onDismiss,title={ Text(tool) },text={
        Column(Modifier.heightIn(max=560.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if(export) "Export a local copy to a location you choose." else "Save a separate PDF in your library.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(documents.isEmpty()) Text("Import a PDF into your library first.")
            documents.forEach { doc ->
                Row(Modifier.fillMaxWidth().clickable { choose(doc) },verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selectedId==doc.id,{ choose(doc) })
                    Column(Modifier.weight(1f).padding(vertical=8.dp)) {
                        Text(doc.name,style=MaterialTheme.typography.bodyLarge)
                        Text(if(doc.locked) "Password protected" else "${doc.pages} pages",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if(selected!=null) {
                if(selected.locked) OutlinedTextField(password,{ password=it },label={ Text("Current password") },visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
                if(!noPages) OutlinedTextField(pageText,{ pageText=it.take(10000) },label={ Text(if(tool=="Split to ZIP") "Page groups" else "Pages") },supportingText={ Text(if(tool=="Split to ZIP") "Use semicolons between files: 1-3; 4-6; 7" else "Examples: 1-3, 5 or 4-1") },modifier=Modifier.fillMaxWidth())
                when(tool) {
                    "Watermark" -> {
                        OutlinedTextField(text,{ text=it.take(120) },label={ Text("Watermark text") },supportingText={ Text("Basic Latin characters; centered on selected pages.") },singleLine=true,modifier=Modifier.fillMaxWidth())
                        Text("Opacity ${(opacity*100).toInt()}%")
                        Slider(opacity,{ opacity=it },valueRange=.05f..1f)
                    }
                    "Page numbers" -> {
                        OutlinedTextField(countText,{ countText=it.filter(Char::isDigit).take(6) },label={ Text("First number") },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(text,{ text=it.take(40) },label={ Text("Prefix (optional)") },placeholder={ Text("Page ") },supportingText={ Text("Numbers follow the selected page order and appear at the bottom center.") },singleLine=true,modifier=Modifier.fillMaxWidth())
                    }
                    "Crop margins" -> {
                        Text("Crop ${margin.toInt()}% from every edge")
                        Slider(margin,{ margin=it },valueRange=0f..20f,steps=19)
                        Text("Changes the visible page boundary only. Hidden content remains in the PDF and can be recovered. This is not redaction.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    "Insert blank pages" -> {
                        OutlinedTextField(afterText,{ afterText=it.filter(Char::isDigit).take(6) },label={ Text("Insert after page (0 = beginning)") },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(countText,{ countText=it.filter(Char::isDigit).take(3) },label={ Text("Blank pages (1–100)") },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                        Text("Blank pages match the size and orientation of the adjacent page.",style=MaterialTheme.typography.bodySmall)
                    }
                    "Duplicate pages" -> {
                        OutlinedTextField(countText,{ countText=it.filter(Char::isDigit).take(2) },label={ Text("Extra copies per selected page (1–20)") },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
                        Text("Copies appear directly after each selected original. Fillable field behavior on duplicated pages may vary between viewers.",style=MaterialTheme.typography.bodySmall)
                    }
                    "Split to ZIP" -> Text("Each group becomes one PDF in the ZIP. The extracted PDFs have no password. Keep the export in a trusted location.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    "PDF to images" -> {
                        Text("PNG image width: $width px")
                        Slider(width.toFloat(),{ width=(it/100).toInt()*100 },valueRange=400f..2400f,steps=19)
                        Text("One PNG per selected page, packaged into a ZIP. Up to 250 pages per export. Images do not retain PDF passwords, forms or selectable text.",style=MaterialTheme.typography.bodySmall)
                    }
                    "Export text" -> Text("Writes selectable PDF text as UTF-8. Page breaks separate selected pages. Scanned pages without text require OCR first; reading order depends on the PDF.",style=MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(name,{ name=it.take(160) },label={ Text(if(export) "Export filename" else "New document name") },singleLine=true,modifier=Modifier.fillMaxWidth())
            }
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        }
    },confirmButton={ TextButton(enabled=selected!=null && name.isNotBlank() && pending==null,onClick={
        try {
            val doc=checkNotNull(selected)
            // Encrypted page count is checked in the background after the password is supplied.
            // Bound validation even when a protected PDF's page count has not been discovered yet.
            val pageCount=if(doc.pages>0) doc.pages else 10_000
            val pages=if(noPages || tool=="Split to ZIP") emptyList() else PageSelection.parse(pageText,pageCount)
            if(tool=="Split to ZIP") { val groups=pageText.split(';'); require(groups.size in 1..100) { "Use 1–100 groups." }; groups.forEach { PageSelection.parse(it,pageCount) } }
            val count=countText.toIntOrNull() ?: 0
            val after=afterText.toIntOrNull() ?: -1
            when(tool) {
                "Insert blank pages" -> { require(count in 1..100) { "Choose 1–100 blank pages." }; require(after in 0..pageCount) { "Choose a valid insertion page." } }
                "Duplicate pages" -> require(count in 1..20) { "Choose 1–20 extra copies per selected page." }
                "Page numbers" -> require(count in 1..999_999) { "Enter a first number between 1 and 999999." }
                "Watermark" -> require(text.isNotBlank() && text.all { it.code in 32..126 }) { "Use basic Latin watermark text." }
            }
            if(export) {
                pending=PendingOfflineExport(tool,doc,pageText,password,width)
                launcher.launch(name.trim()+if(tool=="Export text") ".txt" else ".zip")
            } else {
                val source=model.store.file(doc); val key=password
                model.result("Creating ${tool.lowercase()}…",name.trim()) {
                    when(tool) {
                        "Watermark" -> model.engine.watermark(source,pages,text,opacity,key)
                        "Page numbers" -> model.engine.pageNumbers(source,pages,count,text,key)
                        "Crop margins" -> model.engine.cropMargins(source,pages,margin,key)
                        "Insert blank pages" -> model.engine.insertBlankPages(source,after,count,key)
                        "Duplicate pages" -> model.engine.duplicatePages(source,pages,count,key)
                        else -> error("Unknown tool")
                    }
                }
                onDismiss()
            }
        } catch(problem:Exception) { error=problem.message ?: "Check the options and try again." }
    }) { Text(if(export) "Export…" else "Create copy") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}
