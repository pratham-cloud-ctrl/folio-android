package app.folio.reader.pdf

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.*

/** A display-space segment; width is relative to the displayed page width. */
data class StrokeSegment(val start:Pair<Float,Float>,val end:Pair<Float,Float>,val width:Float)

object StrokeGeometry {
    fun opacity(mark:Mark):Float = mark.opacity.coerceIn(0f,1f)

    /** The same deterministic geometry is consumed by the Compose preview and saved PDF appearance. */
    fun segments(mark:Mark):List<StrokeSegment> {
        if(mark.textBounds.isNotEmpty()) return emptyList()
        if(mark.points.isEmpty() || mark.kind in listOf("text","note","stamp")) return emptyList()
        val first=mark.points.first(); val last=mark.points.last()
        val width=mark.width
        fun segment(a:Pair<Float,Float>,b:Pair<Float,Float>,w:Float=width)=StrokeSegment(a,b,w)
        fun polyline(points:List<Pair<Float,Float>>):List<StrokeSegment> = points.zipWithNext { a,b -> segment(a,b) }
        val left=min(first.first,last.first); val right=max(first.first,last.first)
        val top=min(first.second,last.second); val bottom=max(first.second,last.second)
        return when(mark.kind) {
            "line","underline","strikeout" -> listOf(segment(first,last))
            "arrow" -> {
                val dx=last.first-first.first; val dy=last.second-first.second
                val angle=atan2(dy,dx); val length=hypot(dx,dy)
                val head=min(.035f,max(width*4f,length*.22f)).coerceAtLeast(width*1.5f)
                listOf(segment(first,last),segment(last,(last.first-head*cos(angle-.48f)) to (last.second-head*sin(angle-.48f))),segment(last,(last.first-head*cos(angle+.48f)) to (last.second-head*sin(angle+.48f))))
            }
            "rectangle" -> polyline(listOf(left to top,right to top,right to bottom,left to bottom,left to top))
            "ellipse" -> {
                val cx=(left+right)/2; val cy=(top+bottom)/2
                polyline((0..64).map { i -> val t=i*2*PI/64; (cx+(right-left)/2*cos(t)).toFloat() to (cy+(bottom-top)/2*sin(t)).toFloat() })
            }
            "check","cross" -> {
                val r=if(mark.points.size>1) right else (left+.045f).coerceAtMost(1f)
                val b=if(mark.points.size>1) bottom else (top+.035f).coerceAtMost(1f)
                if(mark.kind=="check") polyline(listOf(left to (top+(b-top)*.5f),(left+(r-left)*.34f) to b,r to top))
                else listOf(segment(left to top,r to b),segment(r to top,left to b))
            }
            else -> {
                if(mark.points.size==1) return listOf(segment(first,first))
                val samples=smoothSamples(mark)
                samples.zipWithNext().mapIndexed { index,(start,end) ->
                    val a=start.first; val b=end.first
                    val pressure=((start.second+end.second)/2).coerceIn(.1f,1f)
                    val styleFactor=when(mark.style) {
                        "pencil" -> .6f+.15f*sin(index*1.7f)
                        "marker" -> 1.5f
                        "calligraphy" -> .35f+.9f*abs(sin(atan2(b.second-a.second,b.first-a.first)-PI.toFloat()/4))
                        else -> 1f
                    }
                    segment(a,b,width*styleFactor*pressure)
                }
            }
        }
    }

    /** Midpoint quadratic interpolation: two bounded samples per input point, no UI/PDF divergence. */
    private fun smoothSamples(mark:Mark):List<Pair<Pair<Float,Float>,Float>> {
        val raw=mark.points.mapIndexed { i,p -> p to if(mark.pressures.size==mark.points.size) mark.pressures[i] else 1f }
        if(raw.size<3 || mark.kind=="highlight" || mark.style=="marker") return raw
        val result=ArrayList<Pair<Pair<Float,Float>,Float>>(raw.size*2+1)
        result+=raw.first()
        var start=raw.first()
        raw.forEachIndexed { i,control ->
            val next=if(i==raw.lastIndex) control else {
                val b=raw[i+1]
                ((control.first.first+b.first.first)/2 to (control.first.second+b.first.second)/2) to ((control.second+b.second)/2)
            }
            for(t in listOf(.5f,1f)) {
                val a=(1-t)*(1-t); val b=2*(1-t)*t; val c=t*t
                result+=((a*start.first.first+b*control.first.first+c*next.first.first) to (a*start.first.second+b*control.first.second+c*next.first.second)) to (a*start.second+b*control.second+c*next.second)
            }
            start=next
        }
        return result
    }
}

fun Mark.validated():Mark {
    require(page>=0) { "A mark must belong to a valid page." }
    require(kind in setOf("draw","highlight","text","note","line","arrow","rectangle","ellipse","underline","strikeout","check","cross","stamp")) { "Unsupported annotation type." }
    require(style in setOf("pen","pencil","marker","calligraphy")) { "Unsupported pen style." }
    require(font in setOf("sans","sans-bold","sans-italic","serif","serif-bold","mono")) { "Unsupported annotation font." }
    require(points.size in 1..100_000 && points.all { it.first.isFinite() && it.second.isFinite() && it.first in 0f..1f && it.second in 0f..1f }) { "Annotation points must be on the page." }
    require(width.isFinite() && width in .0001f..0.15f) { "Choose a valid stroke width." }
    require(opacity.isFinite() && opacity in 0f..1f) { "Choose a valid opacity." }
    require(textSize.isFinite() && textSize in 4f..144f) { "Choose a text size between 4 and 144 pt." }
    require(pressures.isEmpty() || pressures.size==points.size && pressures.all { it.isFinite() && it in 0f..2f }) { "Invalid pen pressure data." }
    require(id.isNotBlank() && id.length<=128 && id.none { it.isISOControl() }) { "Invalid annotation identity." }
    require(text.length<=4000) { "Keep annotation text under 4,000 characters." }
    require(textBounds.isEmpty() || kind in setOf("highlight","underline","strikeout")) { "Text regions require a text markup tool." }
    require(textBounds.size<=500 && textBounds.all { rect ->
        listOf(rect.left,rect.top,rect.right,rect.bottom).all { it.isFinite() && it in 0f..1f } && rect.right>rect.left && rect.bottom>rect.top
    }) { "Invalid text markup regions." }
    if(kind in listOf("text","stamp")) require(text.isNotBlank() && text.all { it=='\n' || it.code in 32..126 }) { "Text labels currently support basic Latin characters." }
    return this
}

/** Shared by drafts and PDF extension metadata. Optional fields preserve old draft compatibility. */
object MarkJson {
    fun encode(mark:Mark):JSONObject = JSONObject().put("page",mark.page).put("kind",mark.kind).put("text",mark.text)
        .put("color",mark.color).put("width",mark.width).put("opacity",mark.opacity).put("style",mark.style)
        .put("textSize",mark.textSize).put("font",mark.font).put("id",mark.id)
        .put("points",JSONArray().apply { mark.points.forEach { put(JSONArray().put(it.first).put(it.second)) } })
        .put("pressures",JSONArray().apply { mark.pressures.forEach { put(it) } })
        .put("textBounds",JSONArray().apply { mark.textBounds.forEach { put(JSONArray().put(it.left).put(it.top).put(it.right).put(it.bottom)) } })

    fun decode(obj:JSONObject,legacyId:String=obj.toString()):Mark {
        val points=obj.getJSONArray("points")
        require(points.length() in 1..100_000)
        val pressure=obj.optJSONArray("pressures")
        val bounds=obj.optJSONArray("textBounds")
        require(bounds==null || bounds.length()<=500)
        return Mark(
            obj.getInt("page"),obj.getString("kind"),
            (0 until points.length()).map { val p=points.getJSONArray(it); p.getDouble(0).toFloat() to p.getDouble(1).toFloat() },
            obj.optString("text"),obj.optInt("color",0xFF264F3D.toInt()),obj.optDouble("width",.004).toFloat(),
            obj.optDouble("opacity",if(obj.optString("kind")=="highlight") .3 else 1.0).toFloat(),obj.optString("style","pen"),
            obj.optDouble("textSize",14.0).toFloat(),obj.optString("font","sans"),
            obj.optString("id").ifEmpty { UUID.nameUUIDFromBytes(legacyId.toByteArray(Charsets.UTF_8)).toString() },
            if(pressure==null) emptyList() else (0 until pressure.length()).map { pressure.getDouble(it).toFloat() },
            if(bounds==null) emptyList() else (0 until bounds.length()).map { index ->
                val rect=bounds.getJSONArray(index)
                require(rect.length()==4)
                PdfTextRect(rect.getDouble(0).toFloat(),rect.getDouble(1).toFloat(),rect.getDouble(2).toFloat(),rect.getDouble(3).toFloat())
            }
        ).validated()
    }
}
