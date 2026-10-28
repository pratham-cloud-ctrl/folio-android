@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.folio.reader.AppModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class ImagePageEdits(
    val rotation:Int=0,val left:Float=0f,val top:Float=0f,val right:Float=0f,val bottom:Float=0f,
    val filter:String="original"
)
data class ImagePixelCrop(val left:Int,val top:Int,val width:Int,val height:Int)

/** Crop is applied after clockwise page rotation, so sliders match the displayed preview. */
fun imagePixelCrop(width:Int,height:Int,edits:ImagePageEdits):ImagePixelCrop {
    require(width>0 && height>0)
    val margins=listOf(edits.left,edits.top,edits.right,edits.bottom)
    require(margins.all { it.isFinite() && it>=0f } && edits.left+edits.right<.8f && edits.top+edits.bottom<.8f) { "Keep at least 20% of the image in each direction." }
    val left=(width*edits.left).roundToInt().coerceIn(0,width-1)
    val top=(height*edits.top).roundToInt().coerceIn(0,height-1)
    val right=(width*(1-edits.right)).roundToInt().coerceIn(left+1,width)
    val bottom=(height*(1-edits.bottom)).roundToInt().coerceIn(top+1,height)
    return ImagePixelCrop(left,top,right-left,bottom-top)
}

/** Reads source bytes, creates a separate prepared bitmap, and never changes the URI's contents. */
fun prepareImagePage(context:Context,uri:Uri,edits:ImagePageEdits,maxDimension:Int=2400):Bitmap {
    require(maxDimension in 64..2400)
    require(edits.rotation in listOf(0,90,180,270))
    require(edits.filter in listOf("original","grayscale","contrast"))
    var image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
        val scale=minOf(1f,maxDimension.toFloat()/maxOf(info.size.width,info.size.height))
        decoder.setTargetSize((info.size.width*scale).roundToInt().coerceAtLeast(1),(info.size.height*scale).roundToInt().coerceAtLeast(1))
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
    }
    fun replace(next:Bitmap) { if(next!==image) { image.recycle(); image=next } }
    try {
        if(edits.rotation!=0) replace(Bitmap.createBitmap(image,0,0,image.width,image.height,Matrix().apply { postRotate(edits.rotation.toFloat()) },true))
        val crop=imagePixelCrop(image.width,image.height,edits)
        if(crop.left!=0 || crop.top!=0 || crop.width!=image.width || crop.height!=image.height) replace(Bitmap.createBitmap(image,crop.left,crop.top,crop.width,crop.height))
        if(edits.filter!="original") {
            val matrix=ColorMatrix().apply { setSaturation(0f) }
            if(edits.filter=="contrast") matrix.postConcat(ColorMatrix(floatArrayOf(
                1.8f,0f,0f,0f,-70f, 0f,1.8f,0f,0f,-70f, 0f,0f,1.8f,0f,-70f, 0f,0f,0f,1f,0f
            )))
            val result=Bitmap.createBitmap(image.width,image.height,Bitmap.Config.ARGB_8888)
            try {
                Canvas(result).drawBitmap(image,0f,0f,Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter=ColorMatrixColorFilter(matrix) })
                replace(result)
            } catch(e:Exception) { result.recycle(); throw e }
        }
        return image
    } catch(e:Exception) { image.recycle(); throw e }
}

/** JPEG has no alpha channel. Composite transparent image pixels onto the PDF's white paper. */
fun imageOnWhitePaper(source:Bitmap):Bitmap {
    val flattened=Bitmap.createBitmap(source.width,source.height,Bitmap.Config.ARGB_8888)
    try {
        val canvas=Canvas(flattened)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source,0f,0f,Paint(Paint.ANTI_ALIAS_FLAG))
        flattened.setHasAlpha(false)
        return flattened
    } catch(e:Exception) { flattened.recycle(); throw e }
}

@Composable fun ImagePreparationDialog(uris:List<Uri>,model:AppModel,onDismiss:()->Unit) {
    val context=LocalContext.current
    var order by remember(uris) { mutableStateOf(uris.distinct().take(100)) }
    var edits by remember(uris) { mutableStateOf(uris.associateWith { ImagePageEdits() }) }
    var selected by remember(uris) { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("New document") }
    val uri=order.getOrNull(selected)
    val edit=edits[uri] ?: ImagePageEdits()
    var preview by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var error by remember(uri) { mutableStateOf<String?>(null) }
    var previewBusy by remember { mutableStateOf(false) }
    val addImages=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { additions ->
        val combined=(order+additions).distinct().take(100)
        edits=combined.associateWith { edits[it] ?: ImagePageEdits() }
        order=combined
    }
    fun update(value:ImagePageEdits) { uri?.let { edits=edits+(it to value) } }
    LaunchedEffect(uri,edit) {
        if(uri==null) return@LaunchedEffect
        previewBusy=true; error=null
        var candidate:Bitmap?=null
        try {
            delay(140)
            // Preserve ownership across withContext's cancellation boundary. A decoded bitmap
            // must be reclaimed if cancellation discards the result before UI publication.
            withContext(Dispatchers.IO) { candidate=prepareImagePage(context,uri,edit,1000) }
            preview=candidate; candidate=null
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { error="Couldn't preview this image. It may be unsupported or no longer accessible."; preview=null }
        finally { candidate?.recycle(); previewBusy=false }
    }
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("Prepare your pages.",style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick=onDismiss) { Text("Cancel") }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Rotate, crop and improve each image before creating your PDF. Originals stay untouched.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                        TextButton(enabled=selected>0,onClick={ selected-- }) { Text("Previous") }
                        Text("Page ${selected+1} / ${order.size}")
                        TextButton(enabled=selected<order.lastIndex,onClick={ selected++ }) { Text("Next") }
                    }
                    Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.fillMaxWidth().height(280.dp),contentAlignment=Alignment.Center) {
                            preview?.let { Image(it.asImageBitmap(),"Preview of image page ${selected+1}",Modifier.fillMaxSize().padding(10.dp),contentScale=ContentScale.Fit) }
                            if(previewBusy) CircularProgressIndicator(Modifier.size(28.dp),strokeWidth=2.dp)
                            error?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(20.dp)) }
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick={ update(edit.copy(rotation=(edit.rotation+90)%360,left=0f,top=0f,right=0f,bottom=0f)) },modifier=Modifier.weight(1f)) { Text("Rotate 90°") }
                        OutlinedButton(onClick={ update(ImagePageEdits()) },modifier=Modifier.weight(1f)) { Text("Reset page") }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf("original" to "Original","grayscale" to "Gray","contrast" to "High contrast").forEach { (value,label) -> FilterChip(edit.filter==value,{ update(edit.copy(filter=value)) },label={ Text(label) }) }
                    }
                    Text("Crop margins",style=MaterialTheme.typography.titleMedium)
                    ImageCropSlider("Left",edit.left,(.79f-edit.right).coerceAtMost(.6f)) { update(edit.copy(left=it)) }
                    ImageCropSlider("Right",edit.right,(.79f-edit.left).coerceAtMost(.6f)) { update(edit.copy(right=it)) }
                    ImageCropSlider("Top",edit.top,(.79f-edit.bottom).coerceAtMost(.6f)) { update(edit.copy(top=it)) }
                    ImageCropSlider("Bottom",edit.bottom,(.79f-edit.top).coerceAtMost(.6f)) { update(edit.copy(bottom=it)) }
                    Text("Crop sliders follow the rotated page. Rotating resets that page's crop.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        TextButton(enabled=selected>0,onClick={
                            order=order.toMutableList().apply { add(selected-1,removeAt(selected)) }; selected--
                        }) { Text("Move earlier") }
                        TextButton(enabled=selected<order.lastIndex,onClick={
                            order=order.toMutableList().apply { add(selected+1,removeAt(selected)) }; selected++
                        }) { Text("Move later") }
                        TextButton(enabled=order.size>1,onClick={
                            order=order.filterIndexed { index,_ -> index!=selected }; selected=selected.coerceAtMost(order.lastIndex)
                        }) { Text("Remove") }
                    }
                    OutlinedButton(enabled=order.size<100,onClick={ addImages.launch(arrayOf("image/*")) },modifier=Modifier.fillMaxWidth()) { Text("Add more images") }
                    OutlinedTextField(name,{ name=it.take(160) },label={ Text("Document name") },singleLine=true,modifier=Modifier.fillMaxWidth().padding(bottom=20.dp))
                }
                Surface(shadowElevation=4.dp) {
                    Button(enabled=name.isNotBlank() && order.isNotEmpty(),onClick={
                        val plan=order.map { it to (edits[it] ?: ImagePageEdits()) }
                        val title=name.trim()
                        val appContext=context.applicationContext
                        model.result("Preparing ${plan.size} image pages…",title) {
                            val folder=File(appContext.cacheDir,"prepared").apply { mkdirs() }
                            val prepared=mutableListOf<File>()
                            try {
                                plan.forEach { (source,changes) ->
                                    val target=File.createTempFile("page-",".jpg",folder).also(prepared::add)
                                    val bitmap=prepareImagePage(appContext,source,changes)
                                    try {
                                        val jpegBitmap=if(bitmap.hasAlpha()) imageOnWhitePaper(bitmap) else bitmap
                                        try { target.outputStream().use { check(jpegBitmap.compress(Bitmap.CompressFormat.JPEG,96,it)) { "Couldn't encode a prepared image." } } }
                                        finally { if(jpegBitmap!==bitmap) jpegBitmap.recycle() }
                                    }
                                    finally { bitmap.recycle() }
                                }
                                model.engine.images(prepared.map(Uri::fromFile))
                            } finally { prepared.forEach { it.delete() } }
                        }
                        onDismiss()
                    },modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=14.dp)) { Text("Create PDF · ${order.size} page${if(order.size==1) "" else "s"}") }
                }
            }
        }
    }
}

@Composable private fun ImageCropSlider(label:String,value:Float,maximum:Float,onValue:(Float)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.width(62.dp),style=MaterialTheme.typography.bodyMedium)
        Slider(value,onValue,valueRange=0f..maximum.coerceAtLeast(.01f),modifier=Modifier.weight(1f))
        Text("${(value*100).roundToInt()}%",Modifier.width(42.dp),style=MaterialTheme.typography.bodySmall)
    }
}
