@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.reader.AppModel
import app.folio.reader.core.Document
import app.folio.reader.pdf.*
import app.folio.reader.ui.icons.*
import kotlinx.coroutines.*

data class ReaderSelection(val page:Int,val content:PdfTextSelection)

/** One undoable mark with genuine PDF text-markup quadrilaterals for every selected line. */
fun ReaderSelection.mark(kind:String,color:Int):Mark {
    val rects=content.rects.take(500)
    require(rects.isNotEmpty()) { "Select some text first." }
    return Mark(page,kind,listOf(rects.minOf { it.left } to rects.minOf { it.top },rects.maxOf { it.right } to rects.maxOf { it.bottom }),
        text=content.text.take(4000),color=color,width=.0018f,opacity=if(kind=="highlight") .32f else 1f,textBounds=rects).validated()
}

@Composable fun TextSelectionBar(selection:ReaderSelection,canAnnotate:Boolean,onMark:(String,Int)->Unit,onClear:()->Unit) {
    val context=LocalContext.current
    var color by remember { mutableIntStateOf(0xFFE5BB31.toInt()) }
    Surface(color=MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(selection.content.text.replace('\n',' '),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                IconButton(onClick=onClear,modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Close,"Clear text selection") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                TextButton(onClick={ (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("PDF text",selection.content.text)) },modifier=Modifier.semantics { contentDescription="Copy selected text" }) { Text("Copy") }
                listOf("highlight" to "Highlight","underline" to "Underline","strikeout" to "Strike through").forEach { (kind,title) ->
                    TextButton(onClick={ onMark(kind,color) },enabled=canAnnotate,modifier=Modifier.semantics { contentDescription="$title selected text" }) { Text(title) }
                }
                listOf("Gold" to 0xFFE5BB31.toInt(),"Green" to 0xFF6FBC80.toInt(),"Pink" to 0xFFE361A5.toInt()).forEach { (label,value) ->
                    FilterChip(selected=color==value,onClick={ color=value },label={ Text(label) },leadingIcon={ Box(Modifier.size(14.dp).background(Color(value),CircleShape)) },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="$label text markup" })
                }
            }
        }
    }
}

@Composable fun DocumentSearchSheet(model:AppModel,doc:Document,onDismiss:()->Unit,onChoose:(List<PdfTextMatch>,Int)->Unit) {
    var query by rememberSaveable(doc.id) { mutableStateOf("") }
    var matchCase by rememberSaveable { mutableStateOf(false) }
    var wholeWord by rememberSaveable { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<PdfTextMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val password=model.password
    LaunchedEffect(doc.id,query,matchCase,wholeWord) {
        matches=emptyList(); error=null; loading=query.isNotBlank()
        if(query.isBlank()) return@LaunchedEffect
        delay(280)
        try {
            val jobContext=currentCoroutineContext()
            matches=runInterruptible(Dispatchers.IO) { model.engine.searchText(model.store.file(doc),query,password,matchCase,wholeWord,500) { jobContext.ensureActive() } }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { error=e.message ?: "Couldn't search this document." }
        finally { loading=false }
    }
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal=24.dp)) {
            Text("Find in document",style=MaterialTheme.typography.headlineMedium)
            OutlinedTextField(query,{ query=it.take(256) },label={ Text("Search this document") },leadingIcon={ Icon(Icons.Outlined.Search,null) },trailingIcon={ if(query.isNotEmpty()) IconButton(onClick={ query="" }) { Icon(Icons.Outlined.Close,"Clear document search") } },singleLine=true,modifier=Modifier.fillMaxWidth().padding(top=16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(matchCase,{ matchCase=!matchCase },label={ Text("Match case") },modifier=Modifier.heightIn(min=48.dp))
                FilterChip(wholeWord,{ wholeWord=!wholeWord },label={ Text("Whole words") },modifier=Modifier.heightIn(min=48.dp))
            }
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=12.dp))
            Text(when { error!=null -> error!!; query.isBlank() -> "Find a word or phrase. Results are highlighted on the page."; loading -> "Searching on your device…"; matches.isEmpty() -> "No text matches. Scanned pages may need OCR."; matches.size==500 -> "First 500 matches · refine your search for more"; else -> "${matches.size} ${if(matches.size==1) "match" else "matches"} across ${matches.map { it.page }.distinct().size} pages" },style=MaterialTheme.typography.bodySmall,color=if(error!=null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=8.dp))
            LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=28.dp)) {
                itemsIndexed(matches,key={ _,match -> "${match.page}:${match.start}" }) { index,match ->
                    ListItem(headlineContent={ Text(match.snippet,maxLines=3,overflow=TextOverflow.Ellipsis) },supportingContent={ Text("Match ${index+1} · Page ${match.page+1}") },modifier=Modifier.fillMaxWidth().clickable { onChoose(matches,index) }.semantics { contentDescription="Show match ${index+1} on page ${match.page+1}" })
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
