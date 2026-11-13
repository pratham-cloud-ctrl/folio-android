@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.folio.reader.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.folio.reader.AppModel
import app.folio.reader.core.Document
import app.folio.reader.core.PagePlan
import app.folio.reader.core.PlannedPage
import app.folio.reader.pdf.RenderClient
import app.folio.reader.pdf.flattenedReadingCopy
import app.folio.reader.pdf.organizePlan
import app.folio.reader.ui.icons.Close
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.File

private val planSaver=listSaver<PagePlan,String>(
    save={ plan -> plan.pages.map { "${it.sourcePage}:${it.rotation}:${it.id}" } },
    restore={ values -> PagePlan(values.map { value -> val parts=value.split(':',limit=3); PlannedPage(parts[0].toInt(),parts[1].toInt(),parts[2]) }) }
)

/** A visual plan over original page identities. Saving always creates a separate library document. */
@Composable fun PageOrganizerDialog(model:AppModel,doc:Document,onDismiss:()->Unit,onSaved:(Document)->Unit={}) {
    val context=LocalContext.current
    val appState by model.state.collectAsState()
    var password by remember(doc.id) { mutableStateOf(if(appState.active?.id==doc.id) model.password else "") }
    var attempt by remember { mutableIntStateOf(0) }
    var renderer by remember(doc.id) { mutableStateOf<RenderClient?>(null) }
    var sourceCount by remember(doc.id) { mutableIntStateOf(0) }
    var loadError by remember(doc.id) { mutableStateOf<String?>(null) }
    var loading by remember(doc.id) { mutableStateOf(true) }
    var plan by rememberSaveable(doc.id,stateSaver=planSaver) { mutableStateOf(PagePlan(emptyList())) }
    var selected by remember(doc.id) { mutableStateOf<Set<String>>(emptySet()) }
    var history by remember(doc.id) { mutableStateOf<List<PagePlan>>(emptyList()) }
    var name by rememberSaveable(doc.id) { mutableStateOf("${doc.name} - organized") }
    var actionError by remember(doc.id) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmedPassword by remember(doc.id) { mutableStateOf("") }
    fun update(next:PagePlan) {
        if(next==plan) return
        history=(history+plan).takeLast(30); plan=next
        selected=selected.intersect(next.pages.map { it.id }.toSet()); actionError=null
    }
    fun action(block:()->PagePlan) { try { update(block()) } catch(e:IllegalArgumentException) { actionError=e.message } }
    val changed=sourceCount>0 && plan.pages.isNotEmpty() && plan.changedFrom(sourceCount)
    fun close() { if(!saving) { if(changed) confirmClose=true else onDismiss() } }
    LaunchedEffect(doc.id,attempt) {
        var owned:RenderClient?=null
        var snapshot:File?=null
        loading=true; loadError=null; renderer=null
        try {
            val count=withContext(Dispatchers.IO) {
                model.engine.load(model.store.file(doc),password).use { pdf ->
                    check(pdf.currentAccessPermission.canAssembleDocument()) { "The document owner disabled page changes." }
                    require(pdf.numberOfPages in 1..PagePlan.MaxPages) { "Visual organization supports 1–${PagePlan.MaxPages} pages." }
                    pdf.numberOfPages
                }
            }
            sourceCount=count
            if(plan.pages.isEmpty()) plan=PagePlan.original(count) else plan.validated(count)
            withContext(Dispatchers.IO) { snapshot=model.engine.flattenedReadingCopy(model.store.file(doc),password) }
            owned=RenderClient.open(context,requireNotNull(snapshot)); renderer=owned
            confirmedPassword=password; loading=false
            awaitCancellation()
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {
            loadError=when(e) { is InvalidPasswordException -> "Enter the PDF password to load its pages."; is IllegalArgumentException,is IllegalStateException -> e.message; else -> "Couldn't load this PDF. Check that its library copy is available and try again." }
            loading=false
        } finally { owned?.close(); snapshot?.delete() }
    }
    LaunchedEffect(saving,appState.busy) {
        if(saving && model.state.value.busy==null) { saving=false; actionError=model.state.value.error ?: "Couldn't save this copy. Your page plan is still here; try again." }
    }
    Dialog(onDismissRequest=::close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start=20.dp,end=8.dp,top=8.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Organize pages",style=MaterialTheme.typography.headlineSmall)
                        Text(if(sourceCount>0) "${plan.pages.size} pages · ${selected.size} selected" else doc.name,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick=::close,enabled=!saving) { Icon(Icons.Outlined.Close,"Close page organizer") }
                }
                if(loading) Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(); Text("Preparing page previews…") }
                } else if(loadError!=null) Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(loadError!!,color=MaterialTheme.colorScheme.error)
                    if(doc.locked || loadError!!.contains("password",ignoreCase=true)) OutlinedTextField(password,{ password=it },label={ Text("PDF password") },singleLine=true,visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                    Button(onClick={ attempt++ }) { Text("Retry loading pages") }
                } else {
                    Text("Tap thumbnails to select. Move selected pages one place at a time; original page numbers stay visible.",Modifier.padding(horizontal=20.dp,vertical=6.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick={ selected=plan.pages.map { it.id }.toSet() },enabled=!saving && selected.size<plan.pages.size) { Text("Select all") }
                        TextButton(onClick={ selected=emptySet() },enabled=!saving && selected.isNotEmpty()) { Text("Clear selection") }
                        TextButton(onClick={ history.lastOrNull()?.let { plan=it; history=history.dropLast(1); selected=selected.intersect(it.pages.map { p -> p.id }.toSet()); actionError=null } },enabled=!saving && history.isNotEmpty()) { Text("Undo") }
                        TextButton(onClick={ confirmReset=true },enabled=!saving && changed) { Text("Reset") }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick={ action { plan.moveEarlier(selected) } },enabled=!saving && selected.isNotEmpty() && plan.moveEarlier(selected)!=plan) { Text("Move earlier") }
                        OutlinedButton(onClick={ action { plan.moveLater(selected) } },enabled=!saving && selected.isNotEmpty() && plan.moveLater(selected)!=plan) { Text("Move later") }
                        OutlinedButton(onClick={ action { plan.rotate(selected) } },enabled=!saving && selected.isNotEmpty()) { Text("Rotate 90°") }
                        OutlinedButton(onClick={ action { plan.duplicate(selected) } },enabled=!saving && selected.isNotEmpty() && plan.pages.size+selected.size<=PagePlan.MaxPages) { Text("Duplicate") }
                        TextButton(onClick={ action { plan.delete(selected) } },enabled=!saving && selected.isNotEmpty() && selected.size<plan.pages.size) { Text("Delete",color=MaterialTheme.colorScheme.error) }
                    }
                    val client=renderer
                    LazyVerticalGrid(columns=GridCells.Adaptive(132.dp),modifier=Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(plan.pages,key={ _,page -> page.id }) { index,page ->
                            if(client!=null) OrganizerThumbnail(client,page,index,page.id in selected,!saving) { selected=if(page.id in selected) selected-page.id else selected+page.id }
                        }
                    }
                    Surface(tonalElevation=3.dp) {
                        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            actionError?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
                            OutlinedTextField(name,{ name=it.take(160) },label={ Text("New document name") },singleLine=true,enabled=!saving,modifier=Modifier.fillMaxWidth())
                            Text("Saves a new PDF. Your source stays untouched.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick={
                                val savedPlan=plan; val savedPassword=confirmedPassword
                                actionError=null; saving=true
                                model.result("Organizing pages…",name.trim(),onSaved={ created -> saving=false; onSaved(created); onDismiss() }) { model.engine.organizePlan(model.store.file(doc),savedPassword,savedPlan) }
                            },enabled=changed && name.isNotBlank() && !saving && appState.busy==null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                                if(saving) { CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp); Spacer(Modifier.width(8.dp)) }
                                Text(if(saving) "Saving copy…" else "Save organized copy")
                            }
                        }
                    }
                }
            }
        }
    }
    if(confirmReset) AlertDialog(onDismissRequest={ confirmReset=false },title={ Text("Reset page changes?") },text={ Text("Restore the source order and rotation. Undo can restore your current plan.") },confirmButton={ TextButton(onClick={ update(PagePlan.original(sourceCount)); selected=emptySet(); confirmReset=false }) { Text("Reset pages") } },dismissButton={ TextButton(onClick={ confirmReset=false }) { Text("Keep changes") } })
    if(confirmClose) AlertDialog(onDismissRequest={ confirmClose=false },title={ Text("Leave the page organizer?") },text={ Text("Your unsaved page plan will be discarded. The source PDF has not changed.") },confirmButton={ TextButton(onClick={ confirmClose=false; onDismiss() }) { Text("Discard plan") } },dismissButton={ TextButton(onClick={ confirmClose=false }) { Text("Keep editing") } })
}

@Composable private fun OrganizerThumbnail(renderer:RenderClient,page:PlannedPage,index:Int,selected:Boolean,enabled:Boolean,onSelect:()->Unit) {
    var bitmap by remember(renderer,page.sourcePage) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(renderer,page.sourcePage) { mutableFloatStateOf(.707f) }
    var failed by remember(renderer,page.sourcePage) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(renderer,page.sourcePage,retry) {
        failed=false
        try { val size=renderer.size(page.sourcePage); aspect=size[0].toFloat()/size[1]; bitmap=renderer.render(page.sourcePage,240) }
        catch(e:CancellationException) { throw e } catch(_:Exception) { failed=true }
    }
    val rotated=page.rotation%180!=0
    Surface(shape=RoundedCornerShape(14.dp),color=if(selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border=BorderStroke(if(selected) 2.dp else 1.dp,if(selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier=Modifier.fillMaxWidth().toggleable(selected,enabled=enabled,role=Role.Checkbox,onValueChange={ onSelect() }).semantics(mergeDescendants=true) {
            contentDescription="Position ${index+1}, original page ${page.sourcePage+1}${if(page.rotation!=0) ", rotated ${page.rotation} degrees clockwise" else ""}"
            stateDescription=if(selected) "Selected" else "Not selected"
        }) {
        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("${index+1}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                Checkbox(selected,null,enabled=enabled,modifier=Modifier.size(24.dp))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surface),contentAlignment=Alignment.Center) {
                val image=bitmap
                if(image!=null) {
                    val displayAspect=if(rotated) 1/aspect else aspect
                    val availableWidth=maxWidth; val availableHeight=maxHeight
                    val w=if(availableWidth.value/availableHeight.value>displayAspect) availableHeight*displayAspect else availableWidth
                    val h=w/displayAspect
                    Image(image.asImageBitmap(),null,Modifier.requiredSize(if(rotated) h else w,if(rotated) w else h).graphicsLayer { rotationZ=page.rotation.toFloat() })
                } else if(failed) TextButton(onClick={ retry++ },modifier=Modifier.semantics { contentDescription="Retry preview of original page ${page.sourcePage+1}" }) { Text("Retry preview") }
                else CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
            }
            Text("Original ${page.sourcePage+1}",style=MaterialTheme.typography.bodySmall)
            if(page.rotation!=0) Text("+${page.rotation}° clockwise",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
        }
    }
}
