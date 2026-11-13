@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import app.folio.reader.ui.icons.*

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.reader.*
import app.folio.reader.core.*
import app.folio.reader.pdf.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.io.File
import kotlin.math.roundToInt

@Composable fun ReaderScreen(model:AppModel,state:AppState,onShare:()->Unit,onExport:()->Unit) {
    val doc=requireNotNull(state.active); val file=requireNotNull(state.readingFile)
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var renderer by remember(file) { mutableStateOf<RenderClient?>(null) }
    var renderError by remember(file) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var chrome by rememberSaveable(doc.id) { mutableStateOf(true) }
    var panel by rememberSaveable(doc.id) { mutableStateOf<String?>(null) }
    var mode by rememberSaveable(doc.id) { mutableStateOf<String?>(null) }
    val (brush,setBrush)=rememberBrush(context,mode ?: "draw")
    val editorPrefs=remember { context.getSharedPreferences("editor",0) }
    var stylusOnly by remember { mutableStateOf(editorPrefs.getBoolean("stylusOnly",false)) }
    var brushOptions by remember { mutableStateOf(false) }
    var selectedId by remember(doc.id) { mutableStateOf<String?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    var clearPage by remember { mutableStateOf(false) }
    var placementKind by remember { mutableStateOf("text") }
    var brightness by rememberSaveable { mutableFloatStateOf(-1f) }
    val marks=state.draft
    val changed=marks!=state.savedMarks
    var discard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var textPlacement by remember { mutableStateOf<Pair<Int,Pair<Float,Float>>?>(null) }
    var searchMatches by remember(doc.id) { mutableStateOf<List<PdfTextMatch>>(emptyList()) }
    var searchIndex by remember(doc.id) { mutableIntStateOf(0) }
    val activeMatch=searchMatches.getOrNull(searchIndex)
    var textSelection by remember(doc.id) { mutableStateOf<ReaderSelection?>(null) }
    var textSelecting by remember(doc.id) { mutableStateOf(false) }
    var selectionJob by remember(doc.id) { mutableStateOf<Job?>(null) }
    val textCache=remember(doc.id) { LinkedHashMap<Int,PdfTextPage>() }
    var readerHeight by remember { mutableIntStateOf(0) }
    var paper by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val list=key(doc.id) { rememberLazyListState(initialFirstVisibleItemIndex=doc.page.coerceIn(0,doc.pages-1)) }
    val pager=key(doc.id) { rememberPagerState(initialPage=doc.page.coerceIn(0,doc.pages-1),pageCount={ doc.pages }) }
    val motion=remember(doc.id) { PageMotion() }
    DisposableEffect(motion) { onDispose { motion.stop() } }
    // Allow page-edge nested flings; Pager's default page connection rejects SideEffect deltas.
    val pageConnection=remember { object:NestedScrollConnection {} }
    val current by remember(state.settings.horizontal,list,pager) { derivedStateOf {
        if(state.settings.horizontal) pager.currentPage else {
            val info=list.layoutInfo
            info.visibleItemsInfo.maxByOrNull { item ->
                (minOf(item.offset+item.size,info.viewportEndOffset)-maxOf(item.offset,info.viewportStartOffset)).coerceAtLeast(0)
            }?.index ?: list.firstVisibleItemIndex
        }
    } }
    LaunchedEffect(mode) { motion.stop(); if(mode!="textselect") { selectionJob?.cancel(); textSelection=null; textSelecting=false } }
    fun jump(page:Int,match:PdfTextMatch?=null) { motion.stop(); scope.launch {
        val target=page.coerceIn(0,doc.pages-1)
        if(state.settings.horizontal) pager.scrollToPage(target) else {
            list.scrollToItem(target)
            if(match!=null) {
                val info=snapshotFlow { list.layoutInfo }.first { layout -> layout.visibleItemsInfo.any { it.index==target } }
                val item=info.visibleItemsInfo.first { it.index==target }
                val offset=((match.rects.minOfOrNull { it.top } ?: 0f)*item.size-(info.viewportEndOffset-info.viewportStartOffset)*.35f).roundToInt().coerceIn(0,(item.size-1).coerceAtLeast(0))
                list.scrollToItem(target,offset)
            }
        }
    } }
    fun showMatch(matches:List<PdfTextMatch>,index:Int) {
        if(matches.isEmpty()) return
        searchMatches=matches; searchIndex=index.mod(matches.size)
        mode=null; textSelection=null; panel=null
        jump(matches[searchIndex].page,matches[searchIndex])
    }
    fun selectText(page:Int,region:PdfTextRect?=null,word:Pair<Float,Float>?=null) {
        selectionJob?.cancel(); textSelection=null; selectedId=null; chrome=true; mode="textselect"; textSelecting=true
        val password=model.password
        selectionJob=scope.launch {
            try {
                val jobContext=currentCoroutineContext()
                val index=textCache[page] ?: runInterruptible(Dispatchers.IO) { model.engine.textIndex(model.store.file(doc),page,password) { jobContext.ensureActive() } }.also {
                    if(textCache.size>=8) textCache.remove(textCache.keys.first())
                    textCache[page]=it
                }
                val selected=if(region!=null) index.select(region) else word?.let { index.wordAt(it.first,it.second) }
                if(selected!=null && selected.text.isNotBlank() && selected.rects.isNotEmpty()) textSelection=ReaderSelection(page,selected)
                else model.report("No selectable text here. Drag across a passage, or use Pen on scanned pages.")
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { model.report(e.message ?: "Couldn't select this text.") }
            finally { textSelecting=false }
        }
    }
    fun layout(horizontal:Boolean) {
        motion.stop()
        val target=current
        model.settings(state.settings.copy(horizontal=horizontal))
        scope.launch { if(horizontal) pager.scrollToPage(target) else list.scrollToItem(target) }
    }
    fun leave() { motion.stop(); if(changed) discard=true else model.closeReader() }
    BackHandler { if(textSelection!=null) textSelection=null else if(panel!=null) panel=null else if(mode!=null) mode=null else if(!chrome) chrome=true else leave() }
    LaunchedEffect(file,retry) {
        renderError=null
        var owned:RenderClient?=null
        try {
            owned=RenderClient.open(context,file); renderer=owned
            awaitCancellation()
        } catch(e:CancellationException) { throw e } catch(e:Exception) { renderError="Couldn't display this PDF. You can retry or return to your library." }
        finally { withContext(NonCancellable+Dispatchers.IO) { owned?.close() } }
    }
    DisposableEffect(brightness) {
        val window=(context as? Activity)?.window
        val previous=window?.attributes?.screenBrightness ?: -1f
        window?.let { it.attributes=it.attributes.apply { screenBrightness=brightness } }
        onDispose { window?.let { it.attributes=it.attributes.apply { screenBrightness=previous } } }
    }
    DisposableEffect(state.settings.keepAwake) {
        val window=(context as? Activity)?.window
        if(state.settings.keepAwake) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    LaunchedEffect(current) { delay(300); model.progress(current) }
    val background=when(state.settings.paper) { "sepia" -> Color(0xFFE9DFC9); "night" -> Color(0xFF111713); else -> MaterialTheme.colorScheme.surfaceVariant }
    Scaffold(containerColor=background,
        topBar={ if(chrome) Column {
            TopAppBar(title={ Text(doc.name,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium) },navigationIcon={ IconButton(onClick={ leave() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Back to library") } },actions={
                IconButton(onClick={ panel="Find" }) { Icon(Icons.Outlined.Search,"Find in document") }
                IconButton(onClick={ model.bookmark(current) }) { Icon(if(current in state.bookmarks) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,if(current in state.bookmarks) "Remove bookmark" else "Bookmark page") }
                Box { IconButton(onClick={ more=true }) { Icon(Icons.Outlined.MoreVert,"Reader options") }; DropdownMenu(more,{ more=false }) {
                    listOf("Text view","Read aloud","Contents & bookmarks","Organize pages","Marks & notes","Links","Document info","Fill form","Share","Save to device","Print").forEach { title -> DropdownMenuItem(text={ Text(title) },onClick={
                        more=false
                        when(title) {
                            "Text view" -> panel="Text"
                            "Read aloud","Links","Document info" -> panel=title
                            "Marks & notes" -> panel="Marks"
                            "Organize pages" -> if(changed) model.report("Save your edited copy first, then organize its pages.") else panel="Organize"
                            "Contents & bookmarks" -> panel="Contents"
                            "Fill form" -> panel="Form"
                            "Share" -> if(changed) model.report("Save your edited copy first to include its changes when sharing.") else onShare()
                            "Save to device" -> if(changed) model.report("Save your edited copy to the library first, then export it.") else onExport()
                            "Print" -> if(changed) model.report("Save your edited copy first to include its changes when printing.") else model.runTask("Preparing print…") {
                                model.engine.load(model.store.file(doc),model.password).use { check(it.currentAccessPermission.canPrint()) { "The document owner disabled printing." } }
                                val printFile=File.createTempFile("print-",".pdf",File(context.cacheDir,"exports").apply { mkdirs() })
                                try {
                                    val printSource=model.engine.flattenedReadingCopy(model.store.file(doc),model.password,forPrinting=true)
                                    try { printSource.copyTo(printFile,overwrite=true) } finally { printSource.delete() }
                                    withContext(Dispatchers.Main) { printPdf(context,printFile,doc.name,onFinished={ printFile.delete() }) }
                                } catch(e:Exception) { printFile.delete(); throw e }
                            }
                        }
                    }) }
                } }
            },colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background))
            if(activeMatch!=null) Surface(color=MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={ panel="Find" }) { Icon(Icons.Outlined.Search,"Edit document search") }
                    Text("${searchIndex+1} of ${searchMatches.size} · Page ${activeMatch.page+1}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                    IconButton(onClick={ showMatch(searchMatches,searchIndex-1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft,"Previous match") }
                    IconButton(onClick={ showMatch(searchMatches,searchIndex+1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,"Next match") }
                    IconButton(onClick={ searchMatches=emptyList() }) { Icon(Icons.Outlined.Close,"Close document search") }
                }
            }
            EditorToolbar(mode,{ mode=it; selectedId=null; textSelection=null },brush,{ brushOptions=true },state.canUndo,state.canRedo,model::undo,model::redo,changed,{ saving=true },{ panel="Marks" },state.canAnnotate)
            textSelection?.let { selection -> TextSelectionBar(selection,state.canAnnotate,{ kind,color ->
                model.draft(model.state.value.draft+selection.mark(kind,color)); textSelection=null; mode=null
            },{ textSelection=null }) }
            if(textSelecting) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(mode!=null) Text(when(mode) {
                "textselect" -> "Tap a word or drag across text. Two fingers zoom and move."
                "text","note","stamp","check","cross" -> "Tap the page to place ${if(mode=="text") "text" else "a $mode"}."
                "highlight" -> "Drag over a passage. Two fingers move the page."
                "erase" -> "Touch a Folio mark to erase it. Undo restores it."
                "select" -> "Tap a Folio mark to select. Drag to move it."
                else -> if(stylusOnly) "Write with a stylus. Use a finger to scroll." else "Draw on the page. Two fingers zoom and move."
            },style=MaterialTheme.typography.bodySmall,modifier=Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal=20.dp,vertical=8.dp),color=MaterialTheme.colorScheme.onPrimaryContainer)
            if(selectedId!=null && marks.any { it.id==selectedId }) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Selected mark",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={ inspecting=true }) { Text("Edit style / text") }
                TextButton(onClick={ model.draft(marks.filterNot { it.id==selectedId }); selectedId=null }) { Text("Delete") }
            }
        } },
        bottomBar={ if(chrome) Surface(color=MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                IconButton(onClick={ panel="Pages" }) { Icon(Icons.Outlined.GridView,"Page thumbnails") }
                IconButton(onClick={ jump(current-1) },enabled=current>0) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft,"Previous page") }
                TextButton(onClick={ panel="Go to page" }) { Text("${current+1} / ${doc.pages}") }
                IconButton(onClick={ jump(current+1) },enabled=current<doc.pages-1) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,"Next page") }
                IconButton(onClick={ paper=true }) { Icon(Icons.Outlined.Contrast,"Reading appearance") }
            }
        } }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).onSizeChanged { readerHeight=it.height },contentAlignment=Alignment.TopCenter) {
            val client=renderer
            when {
                renderError!=null -> Column(Modifier.align(Alignment.Center).padding(30.dp),horizontalAlignment=Alignment.CenterHorizontally) { Text(renderError!!); TextButton(onClick={ retry++ }) { Text("Retry") }; TextButton(onClick=model::closeReader) { Text("Return to library") } }
                client==null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.settings.horizontal -> HorizontalPager(pager,Modifier.fillMaxSize(),beyondViewportPageCount=1,pageNestedScrollConnection=pageConnection) { page ->
                    val pageScroll=rememberScrollState()
                    LaunchedEffect(activeMatch?.page,activeMatch?.start) {
                        if(activeMatch?.page==page) {
                            val maximum=snapshotFlow { pageScroll.maxValue }.first { it>0 }
                            pageScroll.scrollTo(((activeMatch.rects.minOfOrNull { it.top } ?: 0f)*(maximum+readerHeight)-readerHeight*.35f).roundToInt().coerceIn(0,maximum))
                        }
                    }
                    Box(Modifier.fillMaxSize().verticalScroll(pageScroll),contentAlignment=Alignment.Center) {
                        EditablePdfPage(client,page,state.settings.paper,marks.filter { it.page==page },mode,brush,stylusOnly,selectedId,onTap={ chrome=!chrome },onMark={ model.draft(model.state.value.draft+it) },onText={ placementKind=mode ?: "text"; textPlacement=page to it },onSelect={ selectedId=it },onErase={ id -> model.draft(model.state.value.draft.filterNot { it.id==id }) },onMove={ moved -> model.draft(model.state.value.draft.map { if(it.id==moved.id) moved else it }) },motion=motion,searchMatches=searchMatches.filter { it.page==page }.flatMap { it.rects },activeMatch=activeMatch?.takeIf { it.page==page },selectedText=textSelection?.takeIf { it.page==page }?.content?.rects.orEmpty(),onSelectRegion={ selectText(page,it) },onSelectWord={ selectText(page,word=it) })
                    }
                }
                else -> LazyColumn(state=list,modifier=Modifier.widthIn(max=950.dp).fillMaxSize(),contentPadding=PaddingValues(horizontal=10.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    items(doc.pages,key={ it }) { page ->
                        EditablePdfPage(client,page,state.settings.paper,marks.filter { it.page==page },mode,brush,stylusOnly,selectedId,onTap={ chrome=!chrome },onMark={ model.draft(model.state.value.draft+it) },onText={ placementKind=mode ?: "text"; textPlacement=page to it },onSelect={ selectedId=it },onErase={ id -> model.draft(model.state.value.draft.filterNot { it.id==id }) },onMove={ moved -> model.draft(model.state.value.draft.map { if(it.id==moved.id) moved else it }) },motion=motion,searchMatches=searchMatches.filter { it.page==page }.flatMap { it.rects },activeMatch=activeMatch?.takeIf { it.page==page },selectedText=textSelection?.takeIf { it.page==page }?.content?.rects.orEmpty(),onSelectRegion={ selectText(page,it) },onSelectWord={ selectText(page,word=it) })
                    }
                }
            }
            if(!chrome) FilledTonalIconButton(onClick={ chrome=true },modifier=Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(14.dp)) { Icon(Icons.Outlined.Menu,"Show reading controls") }
        }
    }
    if(discard) AlertDialog(onDismissRequest={ discard=false },title={ Text("Keep your changes?") },text={ Text("Your draft is saved locally. Save a PDF copy, or keep your draft and return later.") },confirmButton={ TextButton(onClick={ discard=false; saving=true }) { Text("Save copy") } },dismissButton={ Row { TextButton(onClick={ discard=false; model.closeReader() }) { Text("Keep draft") }; TextButton(onClick={ discard=false; model.discardDraft(); model.closeReader() }) { Text("Discard") } } })
    if(saving) EntryDialog("Save marked copy","Folio marks remain editable in the new PDF. Your original stays untouched.","Document name","${doc.name} - marked",onDismiss={ saving=false }) { name ->
        val snapshot=marks; val key=model.password
        model.result("Saving your marks…",name,onSaved={ created -> model.clearSavedDraft(doc.id); mode=null; model.open(created,key) }) { model.engine.annotate(model.store.file(doc),snapshot,key,replaceFolio=true) }
        saving=false
        // Keep the editable in-session marks until the save has succeeded.
    }
    textPlacement?.let { (page,point) -> MarkTextDialog(placementKind,onDismiss={ textPlacement=null }) { text ->
        model.draft(marks+brush.mark(page,placementKind,listOf(point),text))
        textPlacement=null
    } }
    if(brushOptions) BrushSheet(brush,setBrush,mode ?: "draw",stylusOnly,{ stylusOnly=it; editorPrefs.edit().putBoolean("stylusOnly",it).apply() },{ brushOptions=false })
    if(inspecting) marks.find { it.id==selectedId }?.let { selected -> MarkInspector(selected,{ updated -> model.draft(marks.map { if(it.id==updated.id) updated else it }) },{ model.draft(marks.filterNot { it.id==selected.id }); selectedId=null; inspecting=false },{ inspecting=false }) }
    if(clearPage) AlertDialog(onDismissRequest={ clearPage=false },title={ Text("Clear Folio marks on page ${current+1}?") },text={ Text("Removes only editable Folio marks from this page in your draft. Undo can restore them.") },confirmButton={ TextButton(onClick={ model.draft(marks.filterNot { it.page==current }); clearPage=false }) { Text("Clear page") } },dismissButton={ TextButton(onClick={ clearPage=false }) { Text("Cancel") } })
    if(paper) ModalBottomSheet(onDismissRequest={ paper=false }) {
        Column(Modifier.padding(horizontal=24.dp).padding(bottom=30.dp)) {
            Text("Settle into the page.",style=MaterialTheme.typography.headlineMedium)
            Row(Modifier.padding(vertical=18.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("original" to "Original","sepia" to "Warm","night" to "Night").forEach { (value,label) -> FilterChip(state.settings.paper==value,{ model.settings(state.settings.copy(paper=value)) },label={ Text(label) }) }
            }
            Row(verticalAlignment=Alignment.CenterVertically) { Text("Horizontal page turns",Modifier.weight(1f)); Switch(state.settings.horizontal,{ layout(it) },modifier=Modifier.semantics { contentDescription="Horizontal page turns" }) }
            Row(verticalAlignment=Alignment.CenterVertically) { Text("Use device brightness",Modifier.weight(1f)); Switch(brightness<0,{ brightness=if(it) -1f else .65f }) }
            if(brightness>=0) Slider(brightness,{ brightness=it },valueRange=.1f..1f)
            TextButton(onClick={ chrome=false; paper=false }) { Text("Enter focus mode") }
        }
    }
    when(panel) {
        "Go to page" -> PageJumpDialog(doc.pages,current,onDismiss={ panel=null }) { jump(it); panel=null }
        "Pages" -> renderer?.let { PageGrid(it,doc.pages,current,{ panel=null }) { jump(it); panel=null } }
        "Contents" -> ContentsDialog(model,doc,state.bookmarks,onDismiss={ panel=null }) { jump(it); panel=null }
        "Form" -> FormDialog(model,doc,onDismiss={ panel=null })
        "Text","Read aloud","Links","Document info" -> ReaderAssistDialog(panel!!,model,doc,current,{ panel=null },{ jump(it) })
        "Marks" -> ModalBottomSheet(onDismissRequest={ panel=null },sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).padding(horizontal=24.dp)) {
                Text("Marks & notes",style=MaterialTheme.typography.headlineMedium)
                Text("${marks.size} editable Folio marks",modifier=Modifier.padding(vertical=12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(marks.isEmpty()) Text("Use Pen, Text, Note or Shapes to make your first mark.")
                if(state.canAnnotate) TextButton(onClick={ panel=null; clearPage=true },enabled=marks.any { it.page==current }) { Text("Clear marks on page ${current+1}") }
                LazyColumn { items(marks,key={ it.id }) { mark -> ListItem(headlineContent={ Text(mark.text.ifEmpty { mark.kind.replaceFirstChar(Char::uppercaseChar)+" · "+mark.style },maxLines=2,overflow=TextOverflow.Ellipsis) },supportingContent={ Text("Page ${mark.page+1}") },leadingContent={ Box(Modifier.size(18.dp).background(Color(mark.color),androidx.compose.foundation.shape.CircleShape)) },modifier=Modifier.clickable { jump(mark.page); selectedId=mark.id; mode="select"; panel=null; inspecting=true }) } }
            }
        }
        "Find" -> DocumentSearchSheet(model,doc,{ panel=null },::showMatch)
        "Organize" -> PageOrganizerDialog(model,doc,{ panel=null },{ created -> panel=null; model.open(created,model.password) })
    }
}

