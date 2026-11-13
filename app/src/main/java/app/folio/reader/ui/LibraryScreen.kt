@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.folio.reader.ui

import app.folio.reader.ui.icons.*

import androidx.activity.compose.BackHandler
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

@Composable fun LibraryScreen(state:AppState,onOpen:(Document)->Unit,onMenu:(Document)->Unit,onStar:(Document)->Unit,onImport:()->Unit,onFolder:()->Unit,
    onBatchStar:(List<Document>,Boolean)->Unit,onBatchCollection:(List<Document>,String)->Unit,onBatchRemove:(List<Document>)->Unit,onBatchMerge:(List<Document>,String)->Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All files") }
    var sort by rememberSaveable { mutableStateOf("Recent") }
    var showSort by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    var batchDialog by remember { mutableStateOf<String?>(null) }
    var actionDocuments by remember { mutableStateOf<List<Document>>(emptyList()) }
    val keyboard=LocalSoftwareKeyboardController.current
    val query=search.trim()
    val largeText=LocalDensity.current.fontScale>=1.5f
    val documents=remember(state.documents,query,filter,sort) {
        state.documents.filter { doc -> (doc.name.contains(query,true) || doc.collection.contains(query,true)) && when(filter) { "All files" -> true; "Starred" -> doc.starred; "Recent" -> doc.opened>0; else -> doc.collection==filter } }.let { docs -> when(sort) { "Name" -> docs.sortedBy { it.name.lowercase() }; "Size" -> docs.sortedByDescending { it.bytes }; "Added" -> docs.sortedByDescending { it.added }; else -> docs.sortedByDescending { maxOf(it.opened,it.added) } } }
    }
    val selected=remember(state.documents,selectedIds) { val byId=state.documents.associateBy { it.id }; selectedIds.mapNotNull(byId::get) }
    val availableIds=state.documents.map { it.id }.toSet()
    LaunchedEffect(availableIds) { selectedIds=selectedIds.filter { it in availableIds } }
    fun endSelection() { selecting=false; selectedIds=emptyList(); batchDialog=null }
    fun toggle(doc:Document) { selectedIds=if(doc.id in selectedIds) selectedIds-doc.id else selectedIds+doc.id }
    fun dialog(action:String) { keyboard?.hide(); actionDocuments=selected; batchDialog=action }
    BackHandler(selecting && batchDialog==null && state.busy==null) { endSelection() }
    Column(Modifier.fillMaxSize()) {
    if(selecting) LibrarySelectionBar(selected,documents,selectedIds,state.busy!=null,
        onDone={ endSelection() },onSelectAll={ selectedIds=(selectedIds+documents.map { it.id }).distinct() },
        onClear={ selectedIds=emptyList() },onStar={ if(selected.isNotEmpty()) { onBatchStar(selected,!selected.all { it.starred }); endSelection() } },
        onCollection={ dialog("Collection") },onMerge={ dialog("Merge") },onRemove={ dialog("Remove") })
    LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(start=24.dp,end=24.dp,bottom=104.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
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
        if(!selecting && query.isEmpty() && filter=="All files" && recent!=null) item {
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
            if(!selecting && documents.isNotEmpty()) TextButton(onClick={ keyboard?.hide(); selecting=true },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="Select documents" }) { Text("Select") }
            Box { TextButton(onClick={ keyboard?.hide(); showSort=true },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="Sort documents"; stateDescription="Current order: $sort" }) { Text(sort); Icon(Icons.Outlined.SwapVert,null,Modifier.padding(start=5.dp).size(18.dp)) }; DropdownMenu(showSort,{ showSort=false }) { listOf("Recent","Name","Size","Added").forEach { option -> DropdownMenuItem(text={ Text(option) },onClick={ sort=option; showSort=false },modifier=Modifier.semantics { this.selected=sort==option }) } } }
        } }
        if(documents.isEmpty()) item {
            LibraryEmptyState(query,filter,state.documents.isEmpty(),onImport=onImport,onClearSearch={ search="" },onShowAll={ filter="All files" })
        }
        items(documents,key={ it.id }) { doc ->
            val isSelected=doc.id in selectedIds
            Surface(Modifier.fillMaxWidth().animateItem().semantics { if(selecting) { this.selected=isSelected; stateDescription=if(isSelected) "Selected" else "Not selected" } }.combinedClickable(onClick={ keyboard?.hide(); if(selecting) toggle(doc) else onOpen(doc) },onClickLabel=if(selecting) { if(isSelected) "Deselect ${doc.name}" else "Select ${doc.name}" } else "Open ${doc.name}",onLongClick={ keyboard?.hide(); selecting=true; if(!isSelected) selectedIds=selectedIds+doc.id },onLongClickLabel="Select document",role=if(selecting) Role.Checkbox else Role.Button),shape=RoundedCornerShape(20.dp),color=if(selecting && isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(start=14.dp,top=14.dp,bottom=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(selecting) { Checkbox(isSelected,onCheckedChange=null,modifier=Modifier.clearAndSetSemantics {}); Spacer(Modifier.width(10.dp)) }
                    if(!largeText) { DocumentCover(doc); Spacer(Modifier.width(14.dp)) }
                    Column(Modifier.weight(1f).padding(end=6.dp)) {
                        Text(doc.name,style=MaterialTheme.typography.titleMedium,maxLines=3,overflow=TextOverflow.Ellipsis)
                        Text("${if(doc.locked) "Locked PDF" else "${doc.pages} ${if(doc.pages==1) "page" else "pages"}"} · ${displaySize(doc.bytes)}",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=5.dp))
                        if(doc.collection.isNotBlank()) Text(doc.collection,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=4.dp))
                    }
                    if(!selecting) Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        if(doc.starred) IconButton(onClick={ onStar(doc) },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Star,"Remove star from ${doc.name}",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(20.dp)) }
                        IconButton(onClick={ keyboard?.hide(); onMenu(doc) },modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.MoreVert,"Options for ${doc.name}") }
                    }
                }
            }
        }
    }
    }
    when(batchDialog) {
        "Collection" -> BatchCollectionDialog(actionDocuments,state.documents.map { it.collection }.filter { it.isNotBlank() }.distinct().sorted(),onDismiss={ batchDialog=null }) { collection -> onBatchCollection(actionDocuments,collection); endSelection() }
        "Merge" -> BatchMergeDialog(actionDocuments,onDismiss={ batchDialog=null }) { ordered,name -> onBatchMerge(ordered,name); endSelection() }
        "Remove" -> AlertDialog(onDismissRequest={ batchDialog=null },title={ Text("Remove ${actionDocuments.size} local ${if(actionDocuments.size==1) "copy" else "copies"}?") },text={ Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Only the selected Folio copies, their local bookmarks and editing drafts will be removed. Imported originals and files already saved or shared elsewhere stay in their locations.")
            Text(actionDocuments.take(5).joinToString("\n") { "• ${it.name}" }+if(actionDocuments.size>5) "\n…and ${actionDocuments.size-5} more" else "",style=MaterialTheme.typography.bodyMedium)
            Text("Save any important drafts as PDF copies outside Folio before removing them.",style=MaterialTheme.typography.bodySmall)
        } },confirmButton={ TextButton(onClick={ onBatchRemove(actionDocuments); endSelection() }) { Text("Remove local copies",color=MaterialTheme.colorScheme.error) } },dismissButton={ TextButton(onClick={ batchDialog=null }) { Text("Cancel") } })
    }
}

@Composable private fun LibrarySelectionBar(selected:List<Document>,shown:List<Document>,selectedIds:List<String>,busy:Boolean,onDone:()->Unit,onSelectAll:()->Unit,onClear:()->Unit,onStar:()->Unit,onCollection:()->Unit,onMerge:()->Unit,onRemove:()->Unit) {
    val hidden=selected.count { chosen -> shown.none { it.id==chosen.id } }
    val allShown=shown.isNotEmpty() && shown.all { it.id in selectedIds }
    Surface(color=MaterialTheme.colorScheme.surfaceContainer,shadowElevation=2.dp) {
        Column(Modifier.statusBarsPadding().padding(horizontal=12.dp,vertical=6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onDone,enabled=!busy,modifier=Modifier.size(48.dp)) { Icon(Icons.Outlined.Close,"Exit selection") }
                Column(Modifier.weight(1f).padding(horizontal=4.dp)) {
                    Text("${selected.size} selected",style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                    if(hidden>0) Text("$hidden outside these results",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick=if(allShown) onClear else onSelectAll,enabled=!busy && (shown.isNotEmpty() || selected.isNotEmpty()),modifier=Modifier.heightIn(min=48.dp)) { Text(if(allShown) "Clear selection" else "Select all shown") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                TextButton(onClick=onStar,enabled=!busy && selected.isNotEmpty(),modifier=Modifier.heightIn(min=48.dp)) { Icon(Icons.Outlined.StarOutline,null,Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if(selected.isNotEmpty() && selected.all { it.starred }) "Unstar" else "Star") }
                TextButton(onClick=onCollection,enabled=!busy && selected.isNotEmpty(),modifier=Modifier.heightIn(min=48.dp)) { Icon(Icons.Outlined.FolderOpen,null,Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Collection") }
                TextButton(onClick=onMerge,enabled=!busy && selected.size>=2,modifier=Modifier.heightIn(min=48.dp)) { Icon(Icons.Outlined.Merge,null,Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Merge") }
                TextButton(onClick=onRemove,enabled=!busy && selected.isNotEmpty(),modifier=Modifier.heightIn(min=48.dp)) { Icon(Icons.Outlined.DeleteOutline,null,Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Remove") }
            }
            if(selected.isEmpty()) Text("Tap PDFs to select. Search and filters keep your selection.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp))
        }
    }
}

@Composable private fun BatchCollectionDialog(documents:List<Document>,collections:List<String>,onDismiss:()->Unit,onSave:(String)->Unit) {
    var name by remember { mutableStateOf(documents.map { it.collection }.distinct().singleOrNull().orEmpty()) }
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Collection for ${documents.size} PDFs") },text={ Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Choose an existing collection or enter a new name. Leave blank to remove these PDFs from their collections.")
        OutlinedTextField(name,{ name=it.take(160) },label={ Text("Collection name") },singleLine=true,modifier=Modifier.fillMaxWidth())
        if(collections.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { collections.forEach { collection -> SuggestionChip(onClick={ name=collection },label={ Text(collection) }) } }
    } },confirmButton={ TextButton(onClick={ onSave(name.trim()) }) { Text("Apply") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable private fun BatchMergeDialog(documents:List<Document>,onDismiss:()->Unit,onMerge:(List<Document>,String)->Unit) {
    var order by remember { mutableStateOf(documents) }
    var name by rememberSaveable { mutableStateOf("Merged documents") }
    val locked=order.any { it.locked }
    AlertDialog(onDismissRequest=onDismiss,title={ Text("Merge ${documents.size} PDFs") },text={ Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Pages are combined in this order into a new library PDF. The selected copies stay unchanged.")
        if(locked) Text("Some PDFs are password protected. Create unlocked copies using Remove password in Tools, then select those copies to merge.",color=MaterialTheme.colorScheme.error)
        if(order.size>100) Text("Select at most 100 PDFs for one merge.",color=MaterialTheme.colorScheme.error)
        OutlinedTextField(name,{ name=it.take(160) },label={ Text("New document name") },singleLine=true,modifier=Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=280.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            items(order,key={ it.id }) { doc ->
                val index=order.indexOfFirst { it.id==doc.id }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("${index+1}. ${doc.name}",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                    TextButton(onClick={ order=order.toMutableList().apply { add(index-1,removeAt(index)) } },enabled=index>0,modifier=Modifier.size(48.dp).semantics { contentDescription="Move ${doc.name} earlier" }) { Text("↑",fontSize=20.sp) }
                    TextButton(onClick={ order=order.toMutableList().apply { add(index+1,removeAt(index)) } },enabled=index<order.lastIndex,modifier=Modifier.size(48.dp).semantics { contentDescription="Move ${doc.name} later" }) { Text("↓",fontSize=20.sp) }
                }
            }
        }
    } },confirmButton={ TextButton(onClick={ onMerge(order,name.trim()) },enabled=name.isNotBlank() && order.size in 2..100 && !locked,modifier=Modifier.semantics { contentDescription="Confirm PDF merge" }) { Text("Merge") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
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
