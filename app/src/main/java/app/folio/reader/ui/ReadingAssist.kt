@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.folio.reader.AppModel
import app.folio.reader.core.Document
import app.folio.reader.core.displaySize
import app.folio.reader.pdf.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Lifecycle-owned speech controller. A voice must explicitly work without a network. */
private class OfflineSpeech(context:Context) {
    private val main=Handler(Looper.getMainLooper())
    private var tts:TextToSpeech?=null
    private var closed=false
    private var generation=0
    private var pageText:List<String> = emptyList()
    private var chunks:List<String> = emptyList()
    private var chunk=0
    var voices by mutableStateOf<List<Voice>>(emptyList()); private set
    var chosen by mutableStateOf<String?>(null); private set
    var ready by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var page by mutableIntStateOf(0); private set
    var speed by mutableFloatStateOf(1f); private set
    var continuePages by mutableStateOf(false)
    var message by mutableStateOf("Checking installed offline voices…"); private set
    init {
        tts=TextToSpeech(context.applicationContext) { status -> main.post {
            if(closed) return@post
            if(status!=TextToSpeech.SUCCESS) { message="Speech isn't available on this device."; return@post }
            val available=tts?.voices.orEmpty().filter { !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
                .sortedWith(compareBy<Voice> { if(it.locale.language==Locale.getDefault().language) 0 else 1 }.thenBy { it.locale.displayName }.thenBy { it.name })
            voices=available
            if(available.isEmpty()) { message="No installed offline voice was found. Install a voice in Android's text-to-speech settings, then reopen this tool."; return@post }
            val voice=available.first()
            if(tts?.setVoice(voice)!=TextToSpeech.SUCCESS) { message="Couldn't activate an offline voice."; return@post }
            chosen=voice.name; ready=true; message="Ready · uses an installed offline voice."
            tts?.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
                override fun onStart(utteranceId:String?) = Unit
                override fun onDone(utteranceId:String?) { main.post {
                    if(closed || !playing || utteranceId!="$generation:$page:$chunk") return@post
                    chunk++
                    if(chunk<chunks.size) speakChunk()
                    else if(continuePages && page<pageText.lastIndex) {
                        var next=page+1
                        while(next<pageText.size && pageText[next].isBlank()) next++
                        if(next<pageText.size) { preparePage(next); speakChunk() }
                        else finishReading()
                    } else finishReading()
                } }
                @Deprecated("Deprecated in Java") override fun onError(utteranceId:String?) { main.post { if(!closed && utteranceId=="$generation:$page:$chunk") { playing=false; message="The offline voice couldn't read this passage. Try another installed voice." } } }
                override fun onError(utteranceId:String?,errorCode:Int) { onError(utteranceId) }
            })
        } }
    }
    fun setText(pages:List<String>,initialPage:Int) { pageText=pages; preparePage(initialPage.coerceIn(0,pages.lastIndex.coerceAtLeast(0))) }
    private fun preparePage(value:Int) {
        page=value; chunk=0
        chunks=speechChunks(pageText.getOrElse(page) { "" },(TextToSpeech.getMaxSpeechInputLength()-100).coerceIn(32,3000))
    }
    fun choosePage(value:Int) { stop(); preparePage(value.coerceIn(0,pageText.lastIndex.coerceAtLeast(0))) }
    fun chooseVoice(name:String) {
        val voice=voices.find { it.name==name } ?: return
        stop()
        if(tts?.setVoice(voice)==TextToSpeech.SUCCESS) { chosen=name; ready=true; message="Ready · uses an installed offline voice." }
        else { ready=false; message="Couldn't activate this offline voice." }
    }
    fun rate(value:Float) { if(playing) pause(); speed=value; tts?.setSpeechRate(value) }
    fun play() {
        if(!ready || pageText.isEmpty()) return
        if(chunks.isEmpty()) { message="No readable text on page ${page+1}. Choose another page or use OCR for a scanned page."; return }
        if(chunk>=chunks.size) chunk=0
        // Recheck each start, since the installed engine can change its current voice.
        val voice=voices.find { it.name==chosen }
        if(voice==null || voice.isNetworkConnectionRequired || "notInstalled" in voice.features.orEmpty()) { ready=false; message="An installed offline voice is required."; return }
        if(tts?.setVoice(voice)!=TextToSpeech.SUCCESS) { message="The offline voice is unavailable."; return }
        tts?.setSpeechRate(speed); playing=true; generation++; speakChunk()
    }
    private fun speakChunk() {
        val voice=tts?.voice
        if(voice==null || voice.isNetworkConnectionRequired || "notInstalled" in voice.features.orEmpty()) { pause(); message="Speech stopped: the engine did not retain an offline voice."; return }
        message="Reading page ${page+1} · passage ${chunk+1} of ${chunks.size}"
        val result=tts?.speak(chunks[chunk],TextToSpeech.QUEUE_FLUSH,null,"$generation:$page:$chunk")
        if(result!=TextToSpeech.SUCCESS) { playing=false; message="Couldn't start the installed voice." }
    }
    fun pause() { playing=false; generation++; tts?.stop(); message="Paused · resume repeats the current passage." }
    fun stop() { playing=false; generation++; tts?.stop(); chunk=0; if(ready) message="Stopped · ready from the start of this page." }
    private fun finishReading() { playing=false; chunk=0; message="Finished page ${page+1}." }
    fun close() { closed=true; generation++; tts?.stop(); tts?.shutdown(); tts=null }
}

@Composable fun ReaderAssistDialog(kind:String,model:AppModel,doc:Document,currentPage:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    when(kind) {
        "Read aloud" -> SpeechSheet(model,doc,currentPage,onDismiss,onJump)
        "Text" -> ReflowSheet(model,doc,currentPage,onDismiss,onJump)
        "Links" -> LinksSheet(model,doc,currentPage,onDismiss,onJump)
        "Document info" -> DetailsSheet(model,doc,onDismiss)
    }
}

@Composable private fun extractedPages(model:AppModel,doc:Document):Pair<List<String>?,String?> {
    var pages by remember(doc.id) { mutableStateOf<List<String>?>(null) }
    var error by remember(doc.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(doc.id) {
        try { pages=withContext(Dispatchers.IO) { model.engine.extract(model.store.file(doc),model.password) } }
        catch(e:CancellationException) { throw e }
        catch(e:Exception) { error=e.message ?: "Couldn't extract document text." }
    }
    return pages to error
}

@Composable private fun ReflowSheet(model:AppModel,doc:Document,currentPage:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    val (pages,error)=extractedPages(model,doc)
    var fontSize by rememberSaveable(doc.id) { mutableFloatStateOf(19f) }
    var spacing by rememberSaveable(doc.id) { mutableFloatStateOf(1.6f) }
    var serif by rememberSaveable(doc.id) { mutableStateOf(false) }
    var page by rememberSaveable(doc.id) { mutableIntStateOf(currentPage) }
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal=24.dp)) {
            Text("Just the words.",style=MaterialTheme.typography.headlineMedium)
            Text("Selectable text · press and hold to copy",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=8.dp,bottom=12.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Size",Modifier.width(56.dp)); Slider(fontSize,{ fontSize=it },valueRange=14f..32f,steps=8,modifier=Modifier.weight(1f)); Text("${fontSize.toInt()}",Modifier.width(28.dp))
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Spacing",Modifier.width(56.dp)); Slider(spacing,{ spacing=it },valueRange=1.2f..2f,steps=3,modifier=Modifier.weight(1f)); FilterChip(serif,{ serif=!serif },label={ Text("Serif") })
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton(enabled=page>0,onClick={ page-- }) { Text("Previous") }
                TextButton(onClick={ onJump(page); onDismiss() }) { Text("Page ${page+1} / ${doc.pages}") }
                TextButton(enabled=page<doc.pages-1,onClick={ page++ }) { Text("Next") }
            }
            HorizontalDivider()
            if(pages==null && error==null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=16.dp))
            error?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(vertical=16.dp)) }
            val text=pages?.getOrElse(page) { "" }
            if(text!=null) {
                if(text.isBlank()) Text("No selectable text on this page. Scans need OCR before text can be copied or read aloud.",modifier=Modifier.padding(vertical=20.dp))
                else key(page) { SelectionContainer(modifier=Modifier.weight(1f)) { Text(text,fontSize=fontSize.sp,lineHeight=(fontSize*spacing).sp,fontFamily=if(serif) FontFamily.Serif else FontFamily.SansSerif,modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top=20.dp,bottom=32.dp)) } }
            }
        }
    }
}

@Composable private fun SpeechSheet(model:AppModel,doc:Document,currentPage:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val speech=remember(doc.id) { OfflineSpeech(context) }
    val (pages,error)=extractedPages(model,doc)
    var voiceMenu by remember { mutableStateOf(false) }
    DisposableEffect(speech,lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP) speech.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); speech.close() }
    }
    LaunchedEffect(pages) { pages?.let { speech.setText(it,currentPage) } }
    ModalBottomSheet(onDismissRequest=onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max=700.dp).verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=32.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("Read aloud.",style=MaterialTheme.typography.headlineMedium)
            Text("Uses an installed voice that explicitly supports offline speech. Nothing is sent to a cloud reading service.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(pages==null && error==null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            Text(speech.message,style=MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton(enabled=speech.page>0 && pages!=null,onClick={ speech.choosePage(speech.page-1) }) { Text("Previous") }
                TextButton(onClick={ onJump(speech.page) }) { Text("Page ${speech.page+1}") }
                TextButton(enabled=pages!=null && speech.page<pages.lastIndex,onClick={ speech.choosePage(speech.page+1) }) { Text("Next") }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Button(enabled=speech.ready && pages!=null && error==null,onClick={ if(speech.playing) speech.pause() else speech.play() }) { Text(if(speech.playing) "Pause" else "Play / resume") }
                OutlinedButton(enabled=speech.ready,onClick=speech::stop) { Text("Stop") }
            }
            Text("Speed · %.2f×".format(speech.speed))
            Slider(speech.speed,speech::rate,valueRange=.5f..2f,steps=5,enabled=speech.ready)
            Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(speech.continuePages,{ speech.continuePages=it }); Text("Continue through following pages") }
            Box {
                OutlinedButton(onClick={ voiceMenu=true },enabled=speech.voices.isNotEmpty()) { Text(speech.voices.find { it.name==speech.chosen }?.let { "${it.locale.displayName} · ${it.name}" } ?: "No offline voice") }
                DropdownMenu(voiceMenu,{ voiceMenu=false }) { speech.voices.forEach { voice -> DropdownMenuItem(text={ Text("${voice.locale.displayName} · ${voice.name}") },onClick={ speech.chooseVoice(voice.name); voiceMenu=false }) } }
            }
            Text("Speech stops when this sheet closes or the app leaves the foreground. Resume repeats the interrupted passage. Recognition quality depends on the PDF's text and the installed voice.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun DetailsSheet(model:AppModel,doc:Document,onDismiss:()->Unit) {
    var details by remember(doc.id) { mutableStateOf<DocumentDetails?>(null) }
    var error by remember(doc.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(doc.id) {
        try { details=withContext(Dispatchers.IO) { model.engine.documentDetails(model.store.file(doc),model.password) } }
        catch(e:CancellationException) { throw e }
        catch(e:Exception) { error=e.message ?: "Couldn't inspect this document." }
    }
    ModalBottomSheet(onDismissRequest=onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max=650.dp).verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=32.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Document details.",style=MaterialTheme.typography.headlineMedium)
            SelectionContainer { Text(doc.name,style=MaterialTheme.typography.titleMedium) }
            Text("${displaySize(doc.bytes)} · ${doc.pages} pages")
            if(details==null && error==null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            details?.let { info ->
                listOf("Title" to info.title,"Author" to info.author,"Subject" to info.subject,"Producer" to info.producer,"First page" to info.pageSize,"Security" to if(info.encrypted) "Password protected" else "Not encrypted","Fillable fields" to info.formFields.toString(),"Allowed operations" to info.permissions.joinToString()).forEach { (title,value) ->
                    if(value.isNotBlank()) { Text(title,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary); SelectionContainer { Text(value) } }
                }
            }
        }
    }
}

@Composable private fun LinksSheet(model:AppModel,doc:Document,currentPage:Int,onDismiss:()->Unit,onJump:(Int)->Unit) {
    val context=LocalContext.current
    var links by remember(doc.id) { mutableStateOf<List<DocumentLink>?>(null) }
    var error by remember(doc.id) { mutableStateOf<String?>(null) }
    var onlyCurrent by rememberSaveable(doc.id) { mutableStateOf(true) }
    var opening by remember { mutableStateOf<DocumentLink?>(null) }
    LaunchedEffect(doc.id) {
        try { links=withContext(Dispatchers.IO) { model.engine.documentLinks(model.store.file(doc),model.password) } }
        catch(e:CancellationException) { throw e }
        catch(e:Exception) { error=e.message ?: "Couldn't inspect links." }
    }
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).padding(horizontal=24.dp)) {
            Text("Follow a reference.",style=MaterialTheme.typography.headlineMedium)
            Text("Document links are inspected locally. External links open only when you choose to leave Folio.",color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=12.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { FilterChip(onlyCurrent,{ onlyCurrent=true },label={ Text("This page") }); FilterChip(!onlyCurrent,{ onlyCurrent=false },label={ Text("All pages") }) }
            if(links==null && error==null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=16.dp))
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            val visible=links.orEmpty().filter { !onlyCurrent || it.sourcePage==currentPage }
            if(links!=null && visible.isEmpty()) Text("No supported links were found ${if(onlyCurrent) "on this page" else "in this PDF"}.",modifier=Modifier.padding(vertical=16.dp))
            LazyColumn(contentPadding=PaddingValues(bottom=32.dp)) { items(visible) { link ->
                ListItem(headlineContent={ Text(link.label) },supportingContent={ Text("From page ${link.sourcePage+1}"+if(link.uri!=null) " · opens another app" else "") },modifier=Modifier.clickable {
                    link.targetPage?.let { onJump(it); onDismiss() } ?: run { opening=link }
                })
            } }
        }
    }
    opening?.let { link -> AlertDialog(onDismissRequest={ opening=null },title={ Text("Open external link?") },text={ SelectionContainer { Text(link.uri.orEmpty()) } },confirmButton={ TextButton(onClick={
        val url=link.uri.orEmpty()
        if(isSupportedDocumentUrl(url)) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { model.report("No app is available to open this link.") }
        opening=null
    }) { Text("Open") } },dismissButton={ TextButton(onClick={ opening=null }) { Text("Cancel") } }) }
}
