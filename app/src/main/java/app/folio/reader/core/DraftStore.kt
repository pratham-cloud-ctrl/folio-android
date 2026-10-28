package app.folio.reader.core

import android.content.Context
import android.util.AtomicFile
import app.folio.reader.pdf.Mark
import app.folio.reader.pdf.MarkJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Private atomic drafts survive rotation and process death without bundling large state. */
class DraftStore(context:Context) {
    private val directory=File(context.filesDir,"drafts").apply { mkdirs() }
    private fun file(id:String)=AtomicFile(File(directory,"$id.json"))
    @Synchronized fun exists(id:String):Boolean = file(id).baseFile.exists()
    @Synchronized fun read(id:String):List<Mark> = runCatching {
        val array=JSONArray(file(id).openRead().bufferedReader().use { it.readText() })
        (0 until array.length()).map { index ->
            MarkJson.decode(array.getJSONObject(index),"$id:$index")
        }
    }.getOrDefault(emptyList())
    @Synchronized fun write(id:String,marks:List<Mark>) {
        val target=file(id)
        val json=JSONArray()
        marks.forEach { mark -> json.put(MarkJson.encode(mark)) }
        val stream=target.startWrite()
        try { stream.write(json.toString().toByteArray(Charsets.UTF_8)); target.finishWrite(stream) } catch(e:Exception) { target.failWrite(stream); throw e }
    }
    @Synchronized fun delete(id:String) { file(id).delete() }
}
