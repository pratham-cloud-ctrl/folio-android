@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.folio.reader.AppModel
import app.folio.reader.core.*
import app.folio.reader.pdf.RenderClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun PageJumpDialog(count:Int,current:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    var page by rememberSaveable { mutableStateOf((current+1).toString()) }
    val valid=page.toIntOrNull()?.let { it in 1..count } ?: false
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Go to page") },text={ Column {
        OutlinedTextField(page,{ page=it.filter(Char::isDigit).take(7) },label={ Text("Page 1–$count") },singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),isError=!valid)
        if(count>1) Slider(value=(page.toIntOrNull() ?: current+1).coerceIn(1,count).toFloat(),onValueChange={ page=it.toInt().coerceIn(1,count).toString() },valueRange=1f..count.toFloat(),modifier=Modifier.padding(top=16.dp).semantics { contentDescription="Document position" })
        Text("Drag to browse, or enter a page number.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    } },confirmButton={ TextButton(enabled=valid,onClick={ onJump(page.toInt()-1) }) { Text("Go") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable fun PageGrid(renderer:RenderClient,count:Int,current:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal=24.dp)) {
            Text("A bird's-eye view.",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.padding(bottom=20.dp))
            LazyVerticalGrid(columns=GridCells.Adaptive(95.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(14.dp),state=rememberLazyGridState(initialFirstVisibleItemIndex=current)) {
                items(count) { page ->
                    var bitmap by remember(renderer,page) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(renderer,page) { runCatching { renderer.render(page,240) }.onSuccess { bitmap=it } }
                    Column(Modifier.clickable { onJump(page) },horizontalAlignment=Alignment.CenterHorizontally) {
                        Surface(shape=RoundedCornerShape(6.dp),border=if(page==current) BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null) {
                            Box(Modifier.fillMaxWidth().aspectRatio(.707f),contentAlignment=Alignment.Center) { bitmap?.let { Image(it.asImageBitmap(),"Thumbnail of page ${page+1}",Modifier.fillMaxSize()) } ?: CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp) }
                        }
                        Text("${page+1}",modifier=Modifier.padding(top=5.dp),color=if(page==current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable fun ContentsDialog(model:AppModel,doc:Document,bookmarks:Set<Int>,onDismiss:()->Unit,onJump:(Int)->Unit) {
    var entries by remember { mutableStateOf<List<OutlineEntry>?>(null) }
    LaunchedEffect(doc.id) { entries=withContext(Dispatchers.IO) { runCatching { model.engine.outline(model.store.file(doc),model.password) }.getOrDefault(emptyList()) } }
    ModalBottomSheet(onDismissRequest=onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=650.dp),contentPadding=PaddingValues(horizontal=24.dp,vertical=12.dp)) {
            item { Text("Your place, saved.",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.padding(bottom=20.dp)) }
            item { Text("BOOKMARKS",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary) }
            if(bookmarks.isEmpty()) item { Text("Tap the bookmark icon while reading to save a page.",modifier=Modifier.padding(vertical=16.dp),color=MaterialTheme.colorScheme.onSurfaceVariant) }
            items(bookmarks.sorted()) { page -> ListItem(headlineContent={ Text("Page ${page+1}") },modifier=Modifier.clickable { onJump(page) }) }
            item { HorizontalDivider(Modifier.padding(vertical=20.dp)); Text("DOCUMENT CONTENTS",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary) }
            if(entries==null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=12.dp)) }
            else if(entries!!.isEmpty()) item { Text("This PDF doesn't include a table of contents.",modifier=Modifier.padding(vertical=16.dp),color=MaterialTheme.colorScheme.onSurfaceVariant) }
            items(entries.orEmpty()) { entry -> ListItem(headlineContent={ Text(entry.title) },trailingContent={ Text("${entry.page+1}") },modifier=Modifier.clickable { onJump(entry.page) }) }
        }
    }
}

@Composable fun FormDialog(model:AppModel,doc:Document,onDismiss:()->Unit) {
    var fields by remember { mutableStateOf<List<FormEntry>?>(null) }
    var values by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("${doc.name} - filled") }
    LaunchedEffect(doc.id) {
        try { fields=withContext(Dispatchers.IO) { model.engine.fields(model.store.file(doc),model.password) }; values=fields!!.associate { it.name to it.value } }
        catch(e:Exception) { error=e.message; fields=emptyList() }
    }
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Fill a form") },text={
        Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(fields==null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(fields?.isEmpty()==true) Text(error ?: "No supported fillable fields were found. You can use the Text tool to write on a flat form.")
            fields.orEmpty().forEach { field ->
                when(field.kind) {
                    "check" -> Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(values[field.name].toBoolean(),{ values=values+(field.name to it.toString()) }); Text(field.label) }
                    "choice" -> { Text(field.label,style=MaterialTheme.typography.labelLarge); field.options.forEach { option -> Row(Modifier.clickable { values=values+(field.name to option) },verticalAlignment=Alignment.CenterVertically) { RadioButton(values[field.name]==option,{ values=values+(field.name to option) }); Text(option) } } }
                    else -> OutlinedTextField(values[field.name].orEmpty(),{ values=values+(field.name to it) },label={ Text(field.label) },modifier=Modifier.fillMaxWidth())
                }
            }
            if(!fields.isNullOrEmpty()) OutlinedTextField(name,{ name=it },label={ Text("New document name") },singleLine=true)
        }
    },confirmButton={ if(!fields.isNullOrEmpty()) TextButton(enabled=name.isNotBlank(),onClick={
        val password=model.password
        model.result("Saving form…",name) { model.engine.fill(model.store.file(doc),values,password) }; onDismiss()
    }) { Text("Save copy") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Close") } })
}
