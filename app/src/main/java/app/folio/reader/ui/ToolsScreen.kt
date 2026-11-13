@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import app.folio.reader.ui.icons.*

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.folio.reader.AppModel
import app.folio.reader.core.*
import app.folio.reader.pdf.OfflineTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Tool(val title:String,val description:String,val icon:ImageVector)
private val tools=listOf(
    Tool("Merge PDFs","Bring documents together",Icons.Outlined.Merge),
    Tool("Extract pages","Keep just what you need",Icons.Outlined.ContentCut),
    Tool("Organize pages","Reorder, remove or rotate",Icons.Outlined.DashboardCustomize),
    Tool("Image to PDF","Photos become documents",Icons.Outlined.Image),
    Tool("Scan document","Capture with your camera",Icons.Outlined.DocumentScanner),
    Tool("Protect PDF","Add a document password",Icons.Outlined.Lock),
    Tool("Unlock PDF","Save an unprotected copy",Icons.Outlined.LockOpen),
    Tool("Compress PDF","Reduce embedded photo size",Icons.Outlined.Compress)
)+OfflineTools.names.map { Tool(it,when(it) { "Watermark" -> "Label a new document copy"; "Page numbers" -> "Number your document"; "Crop margins" -> "Trim the visible margins"; "Insert blank pages" -> "Make room for new notes"; "Duplicate pages" -> "Repeat selected pages"; "Split to ZIP" -> "Export separate documents"; "PDF to images" -> "Save pages as PNG images"; else -> "Export document text" },when(it) { "Watermark" -> Icons.Outlined.BorderColor; "Page numbers","Export text" -> Icons.Outlined.TextFields; "Crop margins" -> Icons.Outlined.ContentCut; "Insert blank pages" -> Icons.Outlined.Add; "Split to ZIP" -> Icons.Outlined.SaveAlt; "PDF to images" -> Icons.Outlined.Image; else -> Icons.Outlined.DashboardCustomize }) }

private val toolGroups=linkedMapOf(
    "Pages & layout" to listOf("Merge PDFs","Extract pages","Organize pages","Crop margins","Insert blank pages","Duplicate pages"),
    "Create & annotate" to listOf("Image to PDF","Scan document","Watermark","Page numbers"),
    "Export" to listOf("Split to ZIP","PDF to images","Export text"),
    "Privacy & size" to listOf("Protect PDF","Unlock PDF","Compress PDF")
)

@Composable fun ToolsScreen(onTool:(String)->Unit) {
    val columnWidth=if(LocalDensity.current.fontScale>1.3f) 232.dp else 144.dp
    LazyVerticalGrid(columns=GridCells.Adaptive(columnWidth),modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(start=24.dp,end=24.dp,bottom=24.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item(span={ GridItemSpan(maxLineSpan) }) { PageHeading("The workbench","Make it yours.","Organize, edit and export. All on your device.") }
        toolGroups.forEach { (group,titles) ->
        item(key=group,span={ GridItemSpan(maxLineSpan) }) { Text(group,style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=12.dp,bottom=4.dp)) }
        items(titles.map { title -> tools.first { it.title==title } },key={ it.title }) { tool ->
            Card(onClick={ onTool(tool.title) },shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(20.dp).heightIn(min=135.dp)) {
                    Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.primaryContainer) { Icon(tool.icon,null,Modifier.padding(10.dp).size(24.dp),tint=MaterialTheme.colorScheme.primary) }
                    Text(tool.title,style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=18.dp))
                    Text(tool.description,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=5.dp))
                }
            }
        }
        }
        item(span={ GridItemSpan(maxLineSpan) }) { Text("Tools create new copies or save exports to a location you choose. Your original stays untouched.",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(top=12.dp)) }
    }
}

@Composable fun ToolDialog(tool:String,documents:List<Document>,model:AppModel,onDismiss:()->Unit) {
    if(tool=="Organize pages") { OrganizerDocumentPicker(documents,model,onDismiss); return }
    var selected by remember { mutableStateOf<List<Document>>(emptyList()) }
    var pages by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var originalPassword by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(tool.removeSuffix(" PDF").removeSuffix(" PDFs")) }
    var rotate by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val merge=tool=="Merge PDFs"
    AlertDialog(onDismissRequest=onDismiss,title={ Text(tool) },text={
        Column(Modifier.heightIn(max=540.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if(merge) "Choose PDFs in the order you want them combined." else "Choose a document from your library.")
            if(documents.isEmpty()) Text("Add PDFs to your library first.")
            documents.forEach { doc ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                    selected=if(merge) { if(doc in selected) selected-doc else selected+doc } else listOf(doc)
                    if(!merge) { pages=if(doc.pages>0) "1-${doc.pages}" else ""; name="${doc.name} - ${tool.lowercase()}" }
                },verticalAlignment=Alignment.CenterVertically) {
                    if(merge) Checkbox(doc in selected,{ selected=if(doc in selected) selected-doc else selected+doc }) else RadioButton(doc in selected,{ selected=listOf(doc); pages=if(doc.pages>0) "1-${doc.pages}" else ""; name="${doc.name} - ${tool.lowercase()}" })
                    Column(Modifier.weight(1f).padding(vertical=8.dp)) { Text(doc.name); Text(if(doc.locked) "Password protected" else "${doc.pages} pages",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if(merge && selected.isNotEmpty()) {
                Text("Merge order",style=MaterialTheme.typography.titleMedium)
                selected.forEachIndexed { index,doc -> Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("${index+1}. ${doc.name}",Modifier.weight(1f))
                    IconButton(onClick={ selected=selected.toMutableList().apply { add(index-1,removeAt(index)) } },enabled=index>0) { Icon(Icons.Outlined.KeyboardArrowUp,"Move ${doc.name} up") }
                    IconButton(onClick={ selected=selected.toMutableList().apply { add(index+1,removeAt(index)) } },enabled=index<selected.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown,"Move ${doc.name} down") }
                } }
                if(selected.any { it.locked }) Text("Unlock protected documents before merging.",color=MaterialTheme.colorScheme.error)
            }
            if(!merge && selected.firstOrNull()?.locked==true) OutlinedTextField(originalPassword,{ originalPassword=it },label={ Text("Current password") },visualTransformation=PasswordVisualTransformation(),singleLine=true)
            if(tool in listOf("Extract pages","Organize pages") && selected.isNotEmpty()) {
                OutlinedTextField(pages,{ pages=it },label={ Text("Pages in output order") },supportingText={ Text("Example: 3, 1-2, 5. Omitted pages are removed from the new copy.") },modifier=Modifier.fillMaxWidth())
                if(tool=="Organize pages") Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(rotate,{ rotate=it }); Text("Rotate selected pages 90° clockwise") }
            }
            if(tool=="Protect PDF") OutlinedTextField(password,{ password=it },label={ Text("New password") },supportingText={ Text("At least 6 characters. Store it somewhere safe.") },singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(tool=="Unlock PDF") Text("Requires the owner's password when the PDF restricts changes.")
            if(tool=="Compress PDF") Text("Recompresses large embedded photographs. Text and vector graphics are preserved. Some files are already optimized.")
            if(selected.isNotEmpty()) OutlinedTextField(name,{ name=it.take(160) },label={ Text("New document name") },singleLine=true)
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        }
    },confirmButton={ TextButton(enabled=selected.size>=(if(merge) 2 else 1) && name.isNotBlank() && (!merge || selected.none { it.locked }),onClick={
        try {
            val doc=selected.first(); val file=model.store.file(doc)
            val indices=if(tool in listOf("Extract pages","Organize pages")) PageSelection.parse(pages,if(doc.pages>0) doc.pages else 10_000) else emptyList()
            if(tool=="Protect PDF") require(password.length>=6) { "Use at least 6 characters." }
            model.result("${tool.removeSuffix("s")}…",name.trim()) {
                when(tool) {
                    "Merge PDFs" -> model.engine.merge(selected.map(model.store::file))
                    "Extract pages","Organize pages" -> model.engine.select(file,indices,originalPassword,rotate)
                    "Protect PDF" -> model.engine.protect(file,password,originalPassword)
                    "Unlock PDF" -> model.engine.removePassword(file,originalPassword)
                    "Compress PDF" -> model.engine.compress(file,originalPassword)
                    else -> error("Unknown tool")
                }
            }; onDismiss()
        } catch(e:Exception) { error=e.message }
    }) { Text(if(merge) "Merge" else "Create copy") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable fun ImageImportDialog(uris:List<Uri>,onDismiss:()->Unit,onCreate:(String,List<Uri>)->Unit) {
    var order by remember { mutableStateOf(uris) }
    var name by rememberSaveable { mutableStateOf("New document") }
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Images to PDF") },text={ Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState())) {
        Text("${order.size} image${if(order.size==1) "" else "s"}. Each image becomes a page, in the order below.")
        order.forEachIndexed { index,uri -> Row(verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Outlined.Image,null,Modifier.padding(end=10.dp)); Text("Image ${uris.indexOf(uri)+1}",Modifier.weight(1f))
            IconButton(onClick={ order=order.toMutableList().apply { add(index-1,removeAt(index)) } },enabled=index>0) { Icon(Icons.Outlined.KeyboardArrowUp,"Move image up") }
            IconButton(onClick={ order=order-uri },enabled=order.size>1) { Icon(Icons.Outlined.Close,"Remove image") }
        } }
        OutlinedTextField(name,{ name=it.take(160) },label={ Text("Document name") },modifier=Modifier.fillMaxWidth(),singleLine=true)
    } },confirmButton={ TextButton(onClick={ onCreate(name.trim(),order) },enabled=name.isNotBlank()) { Text("Create PDF") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable fun SettingsScreen(settings:ReadingSettings,onSettings:(ReadingSettings)->Unit) {
    val context=LocalContext.current
    var showLicenses by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("") }
    LaunchedEffect(showLicenses) {
        if(showLicenses && licenseText.isEmpty()) licenseText=withContext(Dispatchers.IO) {
            "Folio uses AndroidX, Jetpack Compose and Material icons (Apache 2.0), Kotlin and kotlinx.coroutines (Apache 2.0), PDFBox Android / FontBox (Apache 2.0 and included notices), and Bouncy Castle (license below). Selected Material icon source packages were relocated; their original copyright headers are retained.\n\n"+
                context.assets.list("licenses").orEmpty().sorted().joinToString("\n\n") { name -> "--- $name ---\n\n"+context.assets.open("licenses/$name").bufferedReader().use { it.readText() } }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=24.dp)) {
        PageHeading("Make yourself at home","Your reading ritual.","Comfort, down to the details.")
        Text("APPEARANCE",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=18.dp,bottom=8.dp))
        listOf("system" to "Follow device","light" to "Light","dark" to "Dark").forEach { (value,label) -> Row(Modifier.fillMaxWidth().clickable { onSettings(settings.copy(theme=value)) }.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically) { Text(label,Modifier.weight(1f)); RadioButton(settings.theme==value,{ onSettings(settings.copy(theme=value)) }) } }
        HorizontalDivider(Modifier.padding(vertical=20.dp))
        Text("WHILE READING",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().padding(vertical=15.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Keep screen awake"); Text("Settle in without interruptions.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(settings.keepAwake,{ onSettings(settings.copy(keepAwake=it)) }) }
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Swipe between pages"); Text("Use horizontal page turns.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(settings.horizontal,{ onSettings(settings.copy(horizontal=it)) }) }
        HorizontalDivider(Modifier.padding(vertical=20.dp))
        Text("A quieter kind of reader.",style=MaterialTheme.typography.headlineMedium)
        Text("No accounts. No ads. No analytics. Documents are processed locally and excluded from Android cloud backup. Imported originals stay where they are.",modifier=Modifier.padding(top=12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Folio ${app.folio.reader.BuildConfig.VERSION_NAME} · Development preview",style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(top=24.dp,bottom=24.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick={ showLicenses=true },modifier=Modifier.padding(bottom=24.dp)) { Text("Open-source licenses") }
    }
    if(showLicenses) AlertDialog(onDismissRequest={ showLicenses=false },title={ Text("Open-source licenses") },text={ SelectionContainer { Text(licenseText.ifEmpty { "Loading licenses…" },style=MaterialTheme.typography.bodySmall,modifier=Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState())) } },confirmButton={ TextButton(onClick={ showLicenses=false }) { Text("Close") } })
}
