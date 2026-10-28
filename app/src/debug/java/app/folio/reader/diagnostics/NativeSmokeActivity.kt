package app.folio.reader.diagnostics

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import app.folio.reader.MainActivity
import app.folio.reader.pdf.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File

/** Debug source set only. Processes a generated public guide, never a library document. */
class NativeSmokeActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text="Checking Folio's native PDF engine…"; textSize=20f; setPadding(48,96,48,48) })
        lifecycleScope.launch {
            val folder=File(filesDir,"diagnostics").apply { mkdirs() }
            val result=JSONObject().put("androidApi",android.os.Build.VERSION.SDK_INT).put("scope","generated public guide only")
            try {
                val source=withContext(Dispatchers.IO) {
                    val temp=PdfEngine(this@NativeSmokeActivity).welcome()
                    try { File(folder,"Folio runtime guide.pdf").also { temp.copyTo(it,overwrite=true) } } finally { temp.delete() }
                }
                val client=RenderClient.open(this@NativeSmokeActivity,source)
                try {
                    check(client.pages==6) { "Unexpected page count" }
                    check(client.isIsolated()) { "Renderer did not run in an isolated process" }
                    val bitmap=client.render(0,768)
                    val nonWhite=withContext(Dispatchers.Default) { (0 until bitmap.width step 8).sumOf { x -> (0 until bitmap.height step 8).count { y -> bitmap.getPixel(x,y)!=android.graphics.Color.WHITE } } }
                    check(nonWhite>100) { "Renderer produced an empty page" }
                    withContext(Dispatchers.IO) { File(folder,"native-render.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
                    result.put("status","pass").put("pages",client.pages).put("isolated",true).put("renderWidth",bitmap.width).put("renderHeight",bitmap.height).put("nonWhiteSampledPixels",nonWhite)
                } finally { withContext(Dispatchers.IO) { client.close() } }
                withContext(Dispatchers.IO) {
                    val engine=PdfEngine(this@NativeSmokeActivity)
                    val before=java.security.MessageDigest.getInstance("SHA-256").digest(source.readBytes()).toList()
                    val temporary=mutableListOf<File>()
                    try {
                        val selected=engine.select(source,listOf(5,0,2)).also(temporary::add)
                        check(engine.info(selected)==3 && engine.extract(selected)[0].contains("Ready when you are."))
                        val merged=engine.merge(listOf(selected,selected)).also(temporary::add)
                        check(engine.info(merged)==6)
                        result.put("pageOperations",true)
                        val protected=engine.protect(source,"Folio check only").also(temporary::add)
                        check(engine.info(protected,"Folio check only")==6)
                        var rejectedWrongPassword=false
                        try { engine.info(protected,"wrong") } catch(e:com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) { rejectedWrongPassword=true }
                        check(rejectedWrongPassword)
                        val unlocked=engine.removePassword(protected,"Folio check only").also(temporary::add)
                        check(engine.info(unlocked)==6)
                        result.put("aes256RoundTrip",true)
                        val marked=engine.annotate(source,listOf(Mark(0,"text",listOf(.12f to .8f),"Folio runtime check"))).also(temporary::add)
                        check(engine.annotations(marked).any { it.text=="Folio runtime check" })
                        result.put("savedText",true)
                        val imagePdf=engine.images(listOf(android.net.Uri.fromFile(File(folder,"native-render.png")))).also(temporary::add)
                        check(engine.info(imagePdf)==1)
                        result.put("imageToPdf",true)
                        check(before==java.security.MessageDigest.getInstance("SHA-256").digest(source.readBytes()).toList())
                        result.put("sourceUnchanged",true)
                    } finally { temporary.forEach { it.delete() } }
                }
                withContext(Dispatchers.IO) { File(folder,"native-smoke.json").writeText(result.toString(2)) }
                val studio=withContext(Dispatchers.IO) {
                    val engine=PdfEngine(this@NativeSmokeActivity)
                    val base=engine.output()
                    try {
                        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
                            val page=com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4); doc.addPage(page)
                            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc,page).use { stream ->
                                stream.beginText(); stream.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD,28f); stream.newLineAtOffset(48f,770f); stream.showText("Folio / Ink studio"); stream.endText()
                            }; doc.save(base)
                        }
                        val rows=listOf("pen" to 0xFFD63C42.toInt(),"pencil" to 0xFF264F3D.toInt(),"marker" to 0xFF285EDD.toInt(),"calligraphy" to 0xFF8353CB.toInt())
                        val marks=rows.mapIndexed { row,(style,color) ->
                            Mark(0,"draw",(0..100).map { i -> val x=i/100f; (.08f+x*.82f) to (.22f+row*.12f+kotlin.math.sin(x*18)*.025f) },color=color,width=if(style=="calligraphy") .012f else if(style=="marker") .02f else .005f,opacity=if(style=="marker") .4f else 1f,style=style)
                        }+listOf(Mark(0,"text",listOf(.08f to .67f),"Color. Weight. Opacity. Your choice.",textSize=16f,font="serif"),Mark(0,"note",listOf(.08f to .76f),"Saved as an editable PDF note."),Mark(0,"arrow",listOf(.25f to .77f,.45f to .83f),color=0xFF148C88.toInt()),Mark(0,"stamp",listOf(.55f to .77f),"REVIEWED",color=0xFF8353CB.toInt(),font="sans-bold"))
                        val annotated=engine.annotate(base,marks)
                        try { File(folder,"Folio ink studio.pdf").also { annotated.copyTo(it,overwrite=true) } } finally { annotated.delete() }
                    } finally { base.delete() }
                }
                val flattened=withContext(Dispatchers.IO) { PdfEngine(this@NativeSmokeActivity).flattenedReadingCopy(studio) }
                try {
                    val client=RenderClient.open(this@NativeSmokeActivity,flattened)
                    try {
                        val bitmap=client.render(0,900)
                        val colored=withContext(Dispatchers.Default) { (0 until bitmap.width step 3).sumOf { x -> (0 until bitmap.height step 3).count { y -> val pixel=bitmap.getPixel(x,y); kotlin.math.abs(android.graphics.Color.red(pixel)-android.graphics.Color.blue(pixel))>35 } } }
                        check(colored>100) { "Annotation appearances did not rasterize" }
                        withContext(Dispatchers.IO) { File(folder,"ink-studio-render.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
                        result.put("editableInkAppearances",true).put("coloredInkSampledPixels",colored)
                    } finally { client.close() }
                } finally { flattened.delete() }
                withContext(Dispatchers.IO) { File(folder,"native-smoke.json").writeText(result.toString(2)) }
                val uri=FileProvider.getUriForFile(this@NativeSmokeActivity,"$packageName.files",studio)
                startActivity(Intent(this@NativeSmokeActivity,MainActivity::class.java).apply { action=Intent.ACTION_VIEW; setDataAndType(uri,"application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                finish()
            } catch(e:Exception) {
                result.put("status","fail").put("error",e.javaClass.simpleName+": "+e.message)
                withContext(Dispatchers.IO) { File(folder,"native-smoke.json").writeText(result.toString(2)) }
                setContentView(TextView(this@NativeSmokeActivity).apply { text=result.toString(2); textSize=16f; setPadding(32,64,32,32) })
            }
        }
    }
}
