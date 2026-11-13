package app.folio.reader

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.folio.reader.core.*
import app.folio.reader.pdf.*
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

data class AppState(
    val documents: List<Document> = emptyList(), val ready: Boolean = false, val busy: String? = null,
    val message: String? = null, val error: String? = null, val active: Document? = null,
    val readingFile: File? = null, val passwordNeeded: Document? = null,
    val bookmarks: Set<Int> = emptySet(), val draft:List<Mark> = emptyList(), val savedMarks:List<Mark> = emptyList(),
    val canAnnotate:Boolean=true, val canUndo:Boolean=false, val canRedo:Boolean=false,
    val settings: ReadingSettings = ReadingSettings()
)

class AppModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    val store = LibraryStore(application)
    val engine = PdfEngine(application)
    private val drafts=DraftStore(application)
    private val draftWrites=Dispatchers.IO.limitedParallelism(1)
    private val preferences = application.getSharedPreferences("reading",0)
    private val mutable = MutableStateFlow(AppState(settings = ReadingSettings(
        preferences.getString("theme","system")!!, preferences.getString("paper","original")!!,
        preferences.getBoolean("awake",true), preferences.getBoolean("horizontal",false))))
    val state = mutable.asStateFlow()
    var password = ""; private set
    private var operation: Job? = null
    private var temporaryReadingFile: File? = null
    private val undoHistory=ArrayDeque<List<Mark>>()
    private val redoHistory=ArrayDeque<List<Mark>>()
    private var openGeneration=0
    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Stale decrypted working copies are private, excluded from backup, and removed on startup.
            listOf("work","exports","camera","prepared").forEach { folder -> File(application.cacheDir,folder).listFiles()?.forEach { if(it.isFile) it.delete() } }
            runCatching {
                if(store.all().isEmpty() && !preferences.getBoolean("seeded",false)) {
                    val sample = engine.welcome()
                    try { store.add(sample,"Welcome to Folio",6) } finally { sample.delete() }
                    preferences.edit().putBoolean("seeded",true).apply()
                }
                refresh(); mutable.update { it.copy(ready=true) }
                saved.get<String>("active")?.let { id -> store.all().find { it.id==id }?.let { open(it) } }
            }.onFailure { e -> mutable.update { it.copy(ready=true,error=friendly(e)) } }
        }
    }
    private fun friendly(e: Throwable): String = when(e) {
        is InvalidPasswordException -> "That password didn't unlock this document. Please try again."
        is java.io.FileNotFoundException -> "This file is no longer available. Try importing it again."
        is java.io.IOException -> "Couldn't process this PDF. It may be damaged, unsupported, or storage may be full."
        else -> e.message?.take(240) ?: "Something went wrong. Please try again."
    }
    private fun refresh() { mutable.update { it.copy(documents=store.all()) } }
    fun clearMessage() { mutable.update { it.copy(message=null,error=null) } }
    fun report(message: String) { mutable.update { it.copy(error=message) } }
    fun cancel() { operation?.cancel() }
    fun runTask(label: String, block: suspend () -> Unit) {
        if(state.value.busy != null) return
        mutable.update { it.copy(busy=label) }
        operation = viewModelScope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { mutable.update { it.copy(error=friendly(e)) } }
            finally { mutable.update { it.copy(busy=null) } }
        }
    }
    fun import(uris: List<Uri>, openAfter: Boolean = true) = runTask("Adding to your library…") { importFiles(uris,openAfter) }
    fun importFolder(uri:Uri) = runTask("Finding PDFs in your folder…") {
        val root=androidx.documentfile.provider.DocumentFile.fromTreeUri(getApplication(),uri)
        requireNotNull(root) { "Couldn't access this folder." }
        val found=mutableListOf<Uri>()
        fun scan(folder:androidx.documentfile.provider.DocumentFile,depth:Int) {
            require(depth<=16) { "This folder has too many nested levels. Choose a more specific folder." }
            folder.listFiles().forEach { entry ->
                if(found.size>=100) return@forEach
                if(entry.isDirectory) scan(entry,depth+1)
                else if(entry.type=="application/pdf" || entry.name.orEmpty().endsWith(".pdf",true)) found+=entry.uri
            }
        }
        scan(root,0)
        require(found.isNotEmpty()) { "No PDF files were found in that folder." }
        importFiles(found,false)
    }
    private suspend fun importFiles(uris: List<Uri>,openAfter:Boolean) {
        var last: Document? = null
        uris.take(100).forEach { uri ->
            currentCoroutineContext().ensureActive()
            val resolver = getApplication<Application>().contentResolver
            val name = resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null } ?: "Document.pdf"
            val temp = engine.output()
            try {
                copyImport(uri,temp)
                var locked=false
                val pages = try { engine.info(temp) } catch(e: InvalidPasswordException) { locked=true; 0 }
                require(locked || pages>0) { "This PDF has no readable pages." }
                last = store.add(temp,name,pages,locked)
                refresh()
            } finally { temp.delete() }
        }
        mutable.update { it.copy(message="Added ${uris.size.coerceAtMost(100)} document${if(uris.size==1) "" else "s"}") }
        if(openAfter && uris.size==1) last?.let { open(it) }
    }
    private suspend fun copyImport(uri:Uri,target:File) {
        getApplication<Application>().contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Couldn't access this file." }
            target.outputStream().use { output ->
                val buffer=ByteArray(64*1024); var total=0L
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val count=input.read(buffer); if(count<0) break
                    total+=count; require(total<=500L*1024*1024) { "Choose a PDF smaller than 500 MB." }
                    output.write(buffer,0,count)
                }
            }
        }
    }
    fun open(doc: Document, suppliedPassword: String = "") {
        val generation=++openGeneration
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = engine.info(store.file(doc),suppliedPassword)
                val storedMarks=engine.annotations(store.file(doc),suppliedPassword)
                val allowed=engine.load(store.file(doc),suppliedPassword).use { it.currentAccessPermission.canModifyAnnotations() }
                val hasAnnotations=engine.load(store.file(doc),suppliedPassword).use { it.pages.any { page -> page.annotations.isNotEmpty() } }
                val needsCopy=doc.locked || hasAnnotations
                val working = if(needsCopy) engine.flattenedReadingCopy(store.file(doc),suppliedPassword,hideFolio=true) else store.file(doc)
                if(generation!=openGeneration) { if(needsCopy) working.delete(); return@launch }
                temporaryReadingFile?.delete(); temporaryReadingFile=if(needsCopy) working else null
                password=suppliedPassword
                val updated=doc.copy(pages=count,opened=System.currentTimeMillis(),page=doc.page.coerceIn(0,count-1))
                store.reading(doc.id,updated.page,count,updated.opened); refresh(); saved["active"]=doc.id
                undoHistory.clear(); redoHistory.clear()
                mutable.update { it.copy(active=updated,readingFile=working,passwordNeeded=null,bookmarks=store.bookmarks(doc.id),savedMarks=storedMarks,draft=if(drafts.exists(doc.id)) drafts.read(doc.id) else storedMarks,canAnnotate=allowed,canUndo=false,canRedo=false) }
            } catch(e: InvalidPasswordException) {
                mutable.update { it.copy(passwordNeeded=doc,error=if(suppliedPassword.isNotEmpty()) friendly(e) else null) }
            } catch(e: Exception) { mutable.update { it.copy(error=friendly(e)) } }
        }
    }
    fun dismissPassword() { mutable.update { it.copy(passwordNeeded=null) } }
    fun closeReader() {
        openGeneration++
        saved.remove<String>("active")
        mutable.update { it.copy(active=null,readingFile=null,bookmarks=emptySet(),draft=emptyList(),savedMarks=emptyList(),canUndo=false,canRedo=false) }
        undoHistory.clear(); redoHistory.clear()
        password=""; temporaryReadingFile?.delete(); temporaryReadingFile=null
    }
    fun progress(page: Int) {
        val doc=state.value.active ?: return
        if(doc.page==page) return
        val updated=doc.copy(page=page)
        mutable.update { if(it.active?.id==doc.id) it.copy(active=updated) else it }
        viewModelScope.launch(Dispatchers.IO) { store.reading(doc.id,page); refresh() }
    }
    fun bookmark(page: Int) {
        val doc=state.value.active ?: return
        viewModelScope.launch(Dispatchers.IO) {
            store.bookmark(doc.id,page,page !in state.value.bookmarks)
            mutable.update { it.copy(bookmarks=store.bookmarks(doc.id)) }
        }
    }
    fun update(doc: Document) { viewModelScope.launch(Dispatchers.IO) { store.update(doc); refresh() } }
    fun remove(doc: Document) = runTask("Removing local copy…") { store.remove(doc); withContext(draftWrites) { drafts.delete(doc.id) }; refresh() }
    fun batchStar(documents:List<Document>,starred:Boolean) = runTask("Updating stars…") {
        try { store.updateBatch(documents.map { it.id },starred=starred) } finally { refresh() }
    }
    fun batchCollection(documents:List<Document>,collection:String) = runTask("Organizing your library…") {
        try { store.updateBatch(documents.map { it.id },collection=collection) } finally { refresh() }
    }
    fun batchRemove(documents:List<Document>) = runTask("Removing local copies…") {
        try {
            documents.distinctBy { it.id }.forEach { doc ->
                currentCoroutineContext().ensureActive()
                check(state.value.active?.id!=doc.id) { "Close this document before removing it." }
                store.remove(doc); withContext(draftWrites) { drafts.delete(doc.id) }
            }
        } finally { refresh() }
    }
    fun batchMerge(documents:List<Document>,name:String) {
        val snapshot=documents.distinctBy { it.id }
        result("Combining documents…",name) {
            require(snapshot.size>=2) { "Choose at least two PDFs." }
            require(snapshot.size<=100) { "Choose at most 100 PDFs at once." }
            require(snapshot.none { it.locked }) { "Unlock protected documents before merging." }
            engine.merge(snapshot.map(store::file))
        }
    }
    fun draft(marks:List<Mark>) {
        val id=state.value.active?.id ?: return
        if(marks==state.value.draft || !state.value.canAnnotate) return
        undoHistory.addLast(state.value.draft)
        while(undoHistory.size>80) undoHistory.removeFirst()
        redoHistory.clear()
        setDraft(id,marks)
    }
    private fun setDraft(id:String,marks:List<Mark>) {
        mutable.update { it.copy(draft=marks,canUndo=undoHistory.isNotEmpty(),canRedo=redoHistory.isNotEmpty()) }
        viewModelScope.launch(draftWrites) { runCatching { drafts.write(id,marks) }.onFailure { report("Couldn't save your editing draft. Save a PDF copy before leaving.") } }
    }
    fun undo() {
        val id=state.value.active?.id ?: return
        if(undoHistory.isEmpty()) return
        redoHistory.addLast(state.value.draft); setDraft(id,undoHistory.removeLast())
    }
    fun redo() {
        val id=state.value.active?.id ?: return
        if(redoHistory.isEmpty()) return
        undoHistory.addLast(state.value.draft); setDraft(id,redoHistory.removeLast())
    }
    fun discardDraft() {
        val id=state.value.active?.id ?: return
        undoHistory.clear(); redoHistory.clear()
        mutable.update { it.copy(draft=it.savedMarks,canUndo=false,canRedo=false) }
        viewModelScope.launch(draftWrites) { drafts.delete(id) }
    }
    fun clearSavedDraft(id:String) { viewModelScope.launch(draftWrites) { drafts.delete(id) } }
    fun settings(settings: ReadingSettings) {
        mutable.update { it.copy(settings=settings) }
        preferences.edit().putString("theme",settings.theme).putString("paper",settings.paper).putBoolean("awake",settings.keepAwake).putBoolean("horizontal",settings.horizontal).apply()
    }
    fun result(label: String, name: String, onSaved:(Document)->Unit = {}, action: () -> File) = runTask(label) {
        val output=action()
        try {
            var locked=false
            val count=try { engine.info(output) } catch(e: InvalidPasswordException) { locked=true; 0 }
            val created=store.add(output,name,count,locked); refresh()
            mutable.update { it.copy(message="Saved “$name” to your library") }
            withContext(Dispatchers.Main) { onSaved(created) }
        } finally { output.delete() }
    }
    fun export(doc: Document, target: Uri) = runTask("Saving a copy…") {
        getApplication<Application>().contentResolver.openOutputStream(target,"wt").use { output ->
            requireNotNull(output) { "Couldn't save at this location." }; store.file(doc).inputStream().use { it.copyTo(output) }
        }
        mutable.update { it.copy(message="Copy saved") }
    }
    override fun onCleared() { temporaryReadingFile?.delete(); store.close(); super.onCleared() }
}
