@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.folio.reader.ui

import app.folio.reader.ui.icons.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.reader.AppState
import app.folio.reader.core.*

@Composable fun LibraryScreen(state:AppState,onOpen:(Document)->Unit,onMenu:(Document)->Unit,onStar:(Document)->Unit,onImport:()->Unit,onFolder:()->Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All files") }
    var sort by rememberSaveable { mutableStateOf("Recent") }
    var showSort by remember { mutableStateOf(false) }
    val keyboard=LocalSoftwareKeyboardController.current
    val query=search.trim()
    val largeText=LocalDensity.current.fontScale>=1.5f
    val documents=remember(state.documents,query,filter,sort) {
        state.documents.filter { doc -> (doc.name.contains(query,true) || doc.collection.contains(query,true)) && when(filter) { "All files" -> true; "Starred" -> doc.starred; "Recent" -> doc.opened>0; else -> doc.collection==filter } }.let { docs -> when(sort) { "Name" -> docs.sortedBy { it.name.lowercase() }; "Size" -> docs.sortedByDescending { it.bytes }; "Added" -> docs.sortedByDescending { it.added }; else -> docs.sortedByDescending { maxOf(it.opened,it.added) } } }
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=24.dp,end=24.dp,bottom=104.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { PageHeading("Folio","Your library.","A little less friction. A little more focus.") {
            FilledTonalIconButton(onClick=onFolder,modifier=Modifier.size(52.dp),shape=RoundedCornerShape(18.dp)) { Icon(Icons.Outlined.CreateNewFolder,"Import PDFs from a folder",Modifier.size(26.dp),tint=MaterialTheme.colorScheme.primary) }
        } }
        item { OutlinedTextField(search,{ search=it },label={ Text("Find a document") },placeholder={ Text("Name or collection") },leadingIcon={ Icon(Icons.Outlined.Search,null) },trailingIcon={ if(search.isNotEmpty()) IconButton(onClick={ search="" },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Close,"Clear search") } },singleLine=true,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={ keyboard?.hide() }),shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth(),colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=MaterialTheme.colorScheme.outlineVariant)) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            (listOf("All files","Recent","Starred")+state.documents.map { it.collection }.filter { it.isNotBlank() }.distinct().sorted()).forEach { name ->
                FilterChip(selected=filter==name,onClick={ filter=name },label={ Text(name,maxLines=1) },modifier=Modifier.heightIn(min=48.dp),leadingIcon=if(name=="Starred") { { Icon(Icons.Outlined.StarOutline,null,Modifier.size(16.dp)) } } else null)
            }
        } }
        val recent=state.documents.filter { it.opened>0 && it.page<it.pages-1 }.maxByOrNull { it.opened }
        if(query.isEmpty() && filter=="All files" && recent!=null) item {
            val readingPage=(recent.page+1).coerceIn(1,recent.pages.coerceAtLeast(1))
            Card(onClick={ keyboard?.hide(); onOpen(recent) },shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(22.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Outlined.BookmarkBorder,null,Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("PICK UP WHERE YOU LEFT OFF",style=MaterialTheme.typography.labelSmall,letterSpacing=1.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f)) }
                    Text(recent.name,style=MaterialTheme.typography.headlineMedium,maxLines=3,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=16.dp,bottom=14.dp))
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end=16.dp)) { Text("Page $readingPage of ${recent.pages}",style=MaterialTheme.typography.bodyMedium); LinearProgressIndicator(progress={ readingPage.toFloat()/recent.pages.coerceAtLeast(1) },modifier=Modifier.padding(top=10.dp).fillMaxWidth().clearAndSetSemantics {},color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.primary.copy(alpha=.12f)) }
                        FilledIconButton(onClick={ keyboard?.hide(); onOpen(recent) },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.PlayArrow,"Continue reading ${recent.name}") }
                    }
                }
            }
        }
        item { Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("${documents.size} document${if(documents.size==1) "" else "s"}",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f).padding(end=8.dp).semantics { heading() })
            Box { TextButton(onClick={ keyboard?.hide(); showSort=true },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="Sort documents"; stateDescription="Current order: $sort" }) { Text(sort); Icon(Icons.Outlined.SwapVert,null,Modifier.padding(start=5.dp).size(18.dp)) }; DropdownMenu(showSort,{ showSort=false }) { listOf("Recent","Name","Size","Added").forEach { option -> DropdownMenuItem(text={ Text(option) },onClick={ sort=option; showSort=false },modifier=Modifier.semantics { selected=sort==option }) } } }
        } }
        if(documents.isEmpty()) item {
            LibraryEmptyState(query,filter,state.documents.isEmpty(),onImport=onImport,onClearSearch={ search="" },onShowAll={ filter="All files" })
        }
        items(documents,key={ it.id }) { doc ->
            Surface(Modifier.fillMaxWidth().animateItem().combinedClickable(onClick={ keyboard?.hide(); onOpen(doc) },onClickLabel="Open ${doc.name}",onLongClick={ keyboard?.hide(); onMenu(doc) },onLongClickLabel="Document options",role=Role.Button),shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(start=14.dp,top=14.dp,bottom=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(!largeText) { DocumentCover(doc); Spacer(Modifier.width(14.dp)) }
                    Column(Modifier.weight(1f).padding(end=6.dp)) {
                        Text(doc.name,style=MaterialTheme.typography.titleMedium,maxLines=3,overflow=TextOverflow.Ellipsis)
                        Text("${if(doc.locked) "Locked PDF" else "${doc.pages} ${if(doc.pages==1) "page" else "pages"}"} · ${displaySize(doc.bytes)}",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=5.dp))
                        if(doc.collection.isNotBlank()) Text(doc.collection,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=4.dp))
                    }
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        if(doc.starred) IconButton(onClick={ onStar(doc) },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Star,"Remove star from ${doc.name}",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(20.dp)) }
                        IconButton(onClick={ keyboard?.hide(); onMenu(doc) },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.MoreVert,"Options for ${doc.name}") }
                    }
                }
            }
        }
    }
}

@Composable private fun LibraryEmptyState(query:String,filter:String,libraryEmpty:Boolean,onImport:()->Unit,onClearSearch:()->Unit,onShowAll:()->Unit) {
    val title=when {
        query.isNotEmpty() -> "No matches, yet."
        libraryEmpty -> "Room for something good."
        filter=="Starred" -> "Keep your favorites close."
        filter=="Recent" -> "Your next read starts here."
        else -> "This collection is empty."
    }
    val message=when {
        query.isNotEmpty() -> if(filter=="All files") "Try a shorter name or search for a collection." else "Try another name, or switch to All files to search your whole library."
        libraryEmpty -> "Add your first PDF to make yourself at home."
        filter=="Starred" -> "Star a document from its options to find it here."
        filter=="Recent" -> "The documents you open will appear here."
        else -> "Choose another view to find your documents."
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=32.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Surface(shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.primaryContainer) { Icon(if(query.isNotEmpty()) Icons.Outlined.Search else Icons.Outlined.AutoStories,null,Modifier.padding(18.dp).size(32.dp),tint=MaterialTheme.colorScheme.primary) }
        Text(title,style=MaterialTheme.typography.headlineMedium,textAlign=TextAlign.Center,modifier=Modifier.padding(top=20.dp))
        Text(message,style=MaterialTheme.typography.bodyLarge,textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=10.dp,bottom=16.dp))
        when {
            query.isNotEmpty() -> {
                OutlinedButton(onClick=onClearSearch,modifier=Modifier.heightIn(min=48.dp)) { Text("Clear search") }
                if(filter!="All files") TextButton(onClick=onShowAll,modifier=Modifier.heightIn(min=48.dp)) { Text("Search all files") }
            }
            libraryEmpty -> Button(onClick=onImport,modifier=Modifier.heightIn(min=48.dp)) { Text("Browse files") }
            else -> OutlinedButton(onClick=onShowAll,modifier=Modifier.heightIn(min=48.dp)) { Text("Show all files") }
        }
    }
}

@Composable private fun DocumentCover(doc:Document) {
    val colors=listOf(Color(0xFFE4EADA),Color(0xFFECE4D5),Color(0xFFDDE7E9),Color(0xFFE8E0EA))
    Surface(Modifier.size(width=52.dp,height=66.dp).clearAndSetSemantics {},shape=RoundedCornerShape(8.dp),color=colors[(doc.id.hashCode() and Int.MAX_VALUE)%colors.size]) {
        Column(Modifier.padding(9.dp),verticalArrangement=Arrangement.SpaceBetween) {
            Text(if(doc.locked) "•••" else "PDF",fontSize=9.sp,fontWeight=FontWeight.Bold,color=Ink)
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { repeat(3) { Box(Modifier.height(2.dp).fillMaxWidth(if(it==2) .6f else 1f).background(Ink.copy(alpha=.2f))) } }
        }
    }
}
