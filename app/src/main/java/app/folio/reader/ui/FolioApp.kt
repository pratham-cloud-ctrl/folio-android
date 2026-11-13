@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import app.folio.reader.ui.icons.*

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import app.folio.reader.*
import app.folio.reader.core.*
import app.folio.reader.pdf.OfflineTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable fun FolioApp(model:AppModel,state:AppState) {
    val context=LocalContext.current
    val view=LocalView.current
    val lightBars=MaterialTheme.colorScheme.background.luminance()>.5f
    SideEffect { (context as? android.app.Activity)?.window?.let { window -> WindowCompat.getInsetsController(window,view).apply { isAppearanceLightStatusBars=lightBars; isAppearanceLightNavigationBars=lightBars } } }
    var route by rememberSaveable { mutableStateOf("Library") }
    var menuDoc by remember { mutableStateOf<Document?>(null) }
    var edit by remember { mutableStateOf<Pair<String,Document>?>(null) }
    var tool by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    var imageUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val snack=remember { SnackbarHostState() }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if(it.isNotEmpty()) model.import(it) }
    val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(model::importFolder) }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        target?.let { uri -> state.documents.find { it.id==exporting }?.let { model.export(it,uri) } }; exporting=null
    }
    val photos=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if(it.isNotEmpty()) imageUris=it.take(100) }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if(success) cameraUri?.let { imageUris=listOf(Uri.parse(it)) }
        cameraUri=null
    }
    fun share(doc:Document) {
        model.runTask("Preparing your document…") {
            val name=doc.name.replace(Regex("[^\\p{L}\\p{N} ._-]"),"_").take(120)+".pdf"
            val file=File(File(context.cacheDir,"exports").apply { mkdirs() },name)
            model.store.file(doc).copyTo(file,overwrite=true)
            val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type="application/pdf"; putExtra(Intent.EXTRA_STREAM,uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) },"Share PDF"))
            }
        }
    }
    LaunchedEffect(state.message,state.error) {
        (state.error ?: state.message)?.let { message -> model.clearMessage(); snack.showSnackbar(message,withDismissAction=true) }
    }
    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
        if(!state.ready) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { CircularProgressIndicator() }
        else if(state.active!=null && state.readingFile!=null) {
            ReaderScreen(model,state,onShare={ share(state.active) },onExport={ exporting=state.active.id; exporter.launch("${state.active.name}.pdf") })
        } else Scaffold(
            snackbarHost={ SnackbarHost(snack) },
            bottomBar={
                NavigationBar(containerColor=MaterialTheme.colorScheme.background,tonalElevation=0.dp) {
                    listOf(Triple("Library",Icons.Outlined.AutoStories,"Your library"),Triple("Tools",Icons.Outlined.GridView,"PDF tools"),Triple("Settings",Icons.Outlined.Tune,"Settings")).forEach { (name,icon,label) ->
                        NavigationBarItem(selected=route==name,onClick={ route=name },icon={ Icon(icon,label) },label={ Text(name) })
                    }
                }
            },
            floatingActionButton={ if(route=="Library") ExtendedFloatingActionButton(onClick={ importer.launch(arrayOf("application/pdf")) },icon={ Icon(Icons.Outlined.Add,null) },text={ Text("Open PDF") },containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary) }
        ) { padding ->
            AnimatedContent(route,modifier=Modifier.padding(padding),label="navigation") { current ->
                when(current) {
                    "Library" -> LibraryScreen(state,onOpen=model::open,onMenu={ menuDoc=it },onStar={ model.update(it.copy(starred=!it.starred)) },onImport={ importer.launch(arrayOf("application/pdf")) },onFolder={ folder.launch(null) },onBatchStar=model::batchStar,onBatchCollection=model::batchCollection,onBatchRemove=model::batchRemove,onBatchMerge=model::batchMerge)
                    "Tools" -> ToolsScreen { selected ->
                        when(selected) {
                            "Image to PDF" -> photos.launch(arrayOf("image/*"))
                            "Scan document" -> {
                                val file=File.createTempFile("scan-",".jpg",File(context.cacheDir,"camera").apply { mkdirs() })
                                val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
                                cameraUri=uri.toString()
                                runCatching { camera.launch(uri) }.onFailure { model.report("No camera app is available. Use Image to PDF to import photos.") }
                            }
                            else -> tool=selected
                        }
                    }
                    else -> SettingsScreen(state.settings,model::settings)
                }
            }
        }
        if(state.active!=null) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter) { SnackbarHost(snack,Modifier.navigationBarsPadding()) }
    }
    state.passwordNeeded?.let { doc ->
        EntryDialog("Unlock PDF","Enter the password for “${doc.name}”. It is used only for this session.","Password",sensitive=true,onDismiss=model::dismissPassword,confirm="Unlock") { model.open(doc,it) }
    }
    menuDoc?.let { doc ->
        ModalBottomSheet(onDismissRequest={ menuDoc=null }) {
            Column(Modifier.padding(horizontal=24.dp).padding(bottom=30.dp)) {
                Text(doc.name,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text("${if(doc.locked) "Password protected" else "${doc.pages} pages"}  ·  ${displaySize(doc.bytes)}",color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=6.dp,bottom=16.dp))
                MenuAction(Icons.Outlined.DriveFileRenameOutline,"Rename") { menuDoc=null; edit="Rename" to doc }
                MenuAction(Icons.Outlined.FolderOpen,"Move to collection") { menuDoc=null; edit="Collection" to doc }
                MenuAction(Icons.Outlined.StarOutline,if(doc.starred) "Remove star" else "Add star") { model.update(doc.copy(starred=!doc.starred)); menuDoc=null }
                MenuAction(Icons.Outlined.Share,"Share PDF") { menuDoc=null; share(doc) }
                MenuAction(Icons.Outlined.SaveAlt,"Save to device") { menuDoc=null; exporting=doc.id; exporter.launch("${doc.name}.pdf") }
                MenuAction(Icons.Outlined.DeleteOutline,"Remove from library") { menuDoc=null; edit="Remove" to doc }
            }
        }
    }
    edit?.let { (action,doc) ->
        when(action) {
            "Remove" -> AlertDialog(onDismissRequest={ edit=null },title={ Text("Remove local copy?") },text={ Text("“${doc.name}” and its Folio bookmarks will be removed from this library. The file you imported from stays in its original location.") },confirmButton={ TextButton(onClick={ edit=null; model.remove(doc) }) { Text("Remove") } },dismissButton={ TextButton(onClick={ edit=null }) { Text("Cancel") } })
            else -> EntryDialog(if(action=="Rename") "Rename document" else "Choose a collection",if(action=="Collection") "Use a collection name to group documents. Leave blank to remove the collection." else "Change the name in your Folio library.",if(action=="Rename") "Document name" else "Collection",if(action=="Rename") doc.name else doc.collection,allowBlank=action=="Collection",onDismiss={ edit=null }) { value ->
                model.update(if(action=="Rename") doc.copy(name=value.trim().removeSuffix(".pdf")) else doc.copy(collection=value.trim())); edit=null
            }
        }
    }
    tool?.let { selected -> if(selected in OfflineTools.names) OfflineToolsDialog(selected,state.documents,model,onDismiss={ tool=null }) else ToolDialog(selected,state.documents,model,onDismiss={ tool=null }) }
    if(imageUris.isNotEmpty()) ImagePreparationDialog(imageUris,model,onDismiss={ imageUris=emptyList() })
    state.busy?.let { label ->
        AlertDialog(onDismissRequest={},title={ Text(label,style=MaterialTheme.typography.titleLarge) },text={ Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Processing on your device.",modifier=Modifier.padding(top=16.dp),color=MaterialTheme.colorScheme.onSurfaceVariant) } },confirmButton={})
    }
}

@Composable fun EntryDialog(title:String,description:String,label:String,initial:String="",sensitive:Boolean=false,allowBlank:Boolean=false,confirm:String="Save",onDismiss:()->Unit,onDone:(String)->Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest=onDismiss,title={ Text(title) },text={ Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
        if(description.isNotEmpty()) Text(description)
        OutlinedTextField(value,{ value=it.take(160) },label={ Text(label) },singleLine=true,visualTransformation=if(sensitive) PasswordVisualTransformation() else VisualTransformation.None,modifier=Modifier.fillMaxWidth())
    } },confirmButton={ TextButton(onClick={ onDone(value) },enabled=allowBlank || value.isNotBlank()) { Text(confirm) } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable fun MenuAction(icon:ImageVector,label:String,action:()->Unit) {
    ListItem(headlineContent={ Text(label) },leadingContent={ Icon(icon,null) },modifier=Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick=action),colors=ListItemDefaults.colors(containerColor=Color.Transparent))
}

@Composable fun PageHeading(eyebrow:String,title:String,subtitle:String,action:(@Composable ()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().padding(top=24.dp,bottom=18.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(eyebrow.uppercase(),fontSize=11.sp,letterSpacing=2.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)
            Text(title,style=MaterialTheme.typography.headlineLarge,modifier=Modifier.padding(top=10.dp))
            Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=6.dp))
        }
        action?.invoke()
    }
}
