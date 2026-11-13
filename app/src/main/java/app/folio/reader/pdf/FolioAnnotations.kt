package app.folio.reader.pdf

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*
import com.tom_roush.pdfbox.util.Matrix
import org.json.JSONObject
import org.json.JSONArray
import java.util.Calendar
import kotlin.math.*

/** Genuine PDF annotation objects plus portable normal appearance streams. Original page content is untouched. */
object FolioAnnotations {
    const val METADATA="FolioMark"
    private const val PREFIX="folio:"

    fun read(annotation:PDAnnotation,page:Int?=null):Mark? = runCatching {
        val name=annotation.annotationName ?: return null
        if(!name.startsWith(PREFIX)) return null
        val encoded=annotation.cosObject.getString(METADATA) ?: return null
        require(encoded.length<=8_000_000)
        val metadata=JSONObject(encoded)
        val mark=MarkJson.decode(metadata)
        if(mark.textBounds.isNotEmpty()) require(annotation.subtype==when(mark.kind) {
            "underline" -> PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE
            "strikeout" -> PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT
            else -> PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT
        })
        require(name==PREFIX+mark.id)
        // If another editor changed a standard object while retaining our private extension,
        // keep its actual appearance instead of hiding it behind stale Folio overlay coordinates.
        metadata.optJSONArray("pdfBounds")?.let { bounds ->
            val rect=annotation.rectangle ?: error("Missing annotation rectangle")
            val actual=listOf(rect.lowerLeftX,rect.lowerLeftY,rect.upperRightX,rect.upperRightY)
            require(bounds.length()==4 && actual.indices.all { abs(actual[it]-bounds.getDouble(it))<.02 })
        }
        metadata.optJSONArray("pdfQuadPoints")?.let { encoded ->
            require(annotation is PDAnnotationTextMarkup)
            val actual=annotation.quadPoints ?: floatArrayOf()
            require(actual.size==encoded.length() && actual.indices.all { abs(actual[it]-encoded.getDouble(it))<.02 })
        }
        require(annotation.contents.orEmpty()==mark.text)
        if(annotation is PDAnnotationMarkup) require(abs(annotation.constantOpacity-mark.opacity)<.001f)
        val actualColor=annotation.color?.components ?: error("Missing annotation color")
        val expectedColor=floatArrayOf(((mark.color shr 16) and 255)/255f,((mark.color shr 8) and 255)/255f,(mark.color and 255)/255f)
        require(actualColor.size==3 && actualColor.indices.all { abs(actualColor[it]-expectedColor[it])<.002f })
        if(page==null) mark else mark.copy(page=page)
    }.getOrNull()

    fun isFolio(annotation:PDAnnotation):Boolean = read(annotation)!=null

    /** Use when a page's coordinate system changes and normalized editing metadata is no longer valid. */
    fun detachEditingMetadata(annotation:PDAnnotation) {
        if(isFolio(annotation)) {
            annotation.cosObject.removeItem(COSName.getPDFName(METADATA))
            annotation.annotationName=null
        }
    }

    /** Duplicated pages must not share an editable mark identity with their source page. */
    fun renewEditingIdentity(annotation:PDAnnotation) {
        if(read(annotation)==null) return
        val metadata=JSONObject(annotation.cosObject.getString(METADATA))
        val identity=java.util.UUID.randomUUID().toString()
        metadata.put("id",identity)
        annotation.cosObject.setString(METADATA,metadata.toString())
        annotation.annotationName=PREFIX+identity
    }

    fun add(doc:PDDocument,mark:Mark) {
        mark.validated()
        require(mark.page<doc.numberOfPages) { "An annotation refers to a missing page." }
        val page=doc.getPage(mark.page)
        val space=PageSpace(page)
        val segments=StrokeGeometry.segments(mark)
        val font=font(mark.font)
        val lines=mark.text.split('\n')
        val textWidth=if(mark.kind in listOf("text","stamp")) lines.maxOfOrNull { font.getStringWidth(it)/1000*mark.textSize } ?: 0f else 0f
        val textHeight=mark.textSize*1.25f*lines.size
        val top=mark.points.first()
        val textCorners=if(mark.kind in listOf("text","stamp","note")) {
            val w=if(mark.kind=="note") 22f else textWidth.coerceAtLeast(4f)
            val h=if(mark.kind=="note") 22f else textHeight
            listOf(top,(top.first+w/space.width) to top.second,top.first to (top.second+h/space.height),(top.first+w/space.width) to (top.second+h/space.height))
        } else emptyList()
        val regions=mark.textBounds.flatMap { bounds -> listOf(bounds.left to bounds.top,bounds.right to bounds.top,bounds.left to bounds.bottom,bounds.right to bounds.bottom) }
        val nativePoints=(segments.flatMap { listOf(it.start,it.end) }+textCorners+mark.points+regions).map(space::position)
        val pad=maxOf(segments.maxOfOrNull { it.width } ?: .002f,if(mark.textBounds.isNotEmpty() && mark.kind!="highlight") mark.width else .002f)*space.width/2+2f
        val x=nativePoints.minOf { it.first }-pad; val y=nativePoints.minOf { it.second }-pad
        val rect=PDRectangle(x,y,(nativePoints.maxOf { it.first }-x+pad).coerceAtLeast(1f),(nativePoints.maxOf { it.second }-y+pad).coerceAtLeast(1f))
        val annotation:PDAnnotationMarkup=when(mark.kind) {
            "line","arrow" -> PDAnnotationLine().apply {
                val a=space.position(mark.points.first()); val b=space.position(mark.points.last())
                line=floatArrayOf(a.first,a.second,b.first,b.second)
                if(mark.kind=="arrow") { endPointEndingStyle=PDAnnotationLine.LE_OPEN_ARROW; intent=PDAnnotationLine.IT_LINE_ARROW }
            }
            "rectangle","ellipse" -> PDAnnotationSquareCircle(if(mark.kind=="rectangle") PDAnnotationSquareCircle.SUB_TYPE_SQUARE else PDAnnotationSquareCircle.SUB_TYPE_CIRCLE)
            "highlight","underline","strikeout" -> PDAnnotationTextMarkup(when(mark.kind) {
                "underline" -> PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE
                "strikeout" -> PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT
                else -> PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT
            }).apply {
                // QuadPoints are standard metadata; the explicit appearance preserves freehand highlighter paths.
                quadPoints=if(mark.textBounds.isEmpty()) floatArrayOf(rect.lowerLeftX,rect.upperRightY,rect.upperRightX,rect.upperRightY,rect.lowerLeftX,rect.lowerLeftY,rect.upperRightX,rect.lowerLeftY)
                    else regions.flatMap { point -> space.position(point).let { listOf(it.first,it.second) } }.toFloatArray()
            }
            "note" -> PDAnnotationText().apply { name=PDAnnotationText.NAME_NOTE; open=false }
            "text","stamp" -> PDAnnotationMarkup().apply {
                cosObject.setName(COSName.SUBTYPE,PDAnnotationMarkup.SUB_TYPE_FREETEXT)
                defaultAppearance="/FolioFont ${mark.textSize} Tf ${((mark.color shr 16) and 255)/255f} ${((mark.color shr 8) and 255)/255f} ${(mark.color and 255)/255f} rg"
                intent=PDAnnotationMarkup.IT_FREE_TEXT_TYPE_WRITER
            }
            else -> PDAnnotationMarkup().apply {
                cosObject.setName(COSName.SUBTYPE,PDAnnotationMarkup.SUB_TYPE_INK)
                val paths=if(mark.kind in listOf("check","cross")) segments.map { segment -> listOf(segment.start,segment.end) } else listOf(mark.points)
                inkList=paths.map { path -> path.flatMap { point -> val p=space.position(point); listOf(p.first,p.second) }.toFloatArray() }.toTypedArray()
            }
        }
        val red=((mark.color shr 16) and 255)/255f; val green=((mark.color shr 8) and 255)/255f; val blue=(mark.color and 255)/255f
        annotation.rectangle=rect
        annotation.annotationName=PREFIX+mark.id
        annotation.titlePopup="Folio"
        annotation.subject=when(mark.kind) { "text" -> "Text"; "note" -> "Note"; else -> mark.kind.replaceFirstChar(Char::uppercase) }
        annotation.contents=mark.text
        annotation.setModifiedDate(Calendar.getInstance())
        annotation.creationDate=Calendar.getInstance()
        annotation.color=PDColor(floatArrayOf(red,green,blue),PDDeviceRGB.INSTANCE)
        annotation.constantOpacity=StrokeGeometry.opacity(mark)
        annotation.borderStyle=PDBorderStyleDictionary().apply { width=mark.width*space.width }
        annotation.isPrinted=true
        annotation.setPage(page)
        val metadata=MarkJson.encode(mark).put("pdfBounds",JSONArray().put(rect.lowerLeftX).put(rect.lowerLeftY).put(rect.upperRightX).put(rect.upperRightY))
        if(mark.textBounds.isNotEmpty() && annotation is PDAnnotationTextMarkup) metadata.put("pdfQuadPoints",JSONArray().apply { annotation.quadPoints.forEach { put(it) } })
        annotation.cosObject.setString(METADATA,metadata.toString())
        val appearance=PDAppearanceStream(doc).apply {
            resources=PDResources().apply { put(COSName.getPDFName("FolioFont"),font) }
            setBBox(PDRectangle(rect.width,rect.height))
        }
        fun local(p:Pair<Float,Float>):Pair<Float,Float> = space.position(p).let { (it.first-rect.lowerLeftX) to (it.second-rect.lowerLeftY) }
        PDPageContentStream(doc,appearance).use { stream ->
            stream.setStrokingColor(red,green,blue); stream.setNonStrokingColor(red,green,blue)
            stream.setGraphicsStateParameters(PDExtendedGraphicsState().apply { strokingAlphaConstant=StrokeGeometry.opacity(mark); nonStrokingAlphaConstant=StrokeGeometry.opacity(mark) })
            stream.setLineCapStyle(if(mark.style=="marker") 2 else 1); stream.setLineJoinStyle(1)
            if(mark.textBounds.isNotEmpty()) {
                mark.textBounds.forEach { bounds ->
                    if(mark.kind=="highlight") {
                        val corners=listOf(bounds.left to bounds.top,bounds.right to bounds.top,bounds.right to bounds.bottom,bounds.left to bounds.bottom).map(::local)
                        stream.moveTo(corners.first().first,corners.first().second)
                        corners.drop(1).forEach { stream.lineTo(it.first,it.second) }
                        stream.closePath(); stream.fill()
                    } else {
                        val y=if(mark.kind=="underline") bounds.bottom else (bounds.top+bounds.bottom)/2
                        val a=local(bounds.left to y); val b=local(bounds.right to y)
                        stream.setLineWidth(mark.width*space.width)
                        stream.moveTo(a.first,a.second); stream.lineTo(b.first,b.second); stream.stroke()
                    }
                }
            } else
            when(mark.kind) {
                "text","stamp" -> {
                    val ascent=font.fontDescriptor.ascent/1000*mark.textSize
                    lines.forEachIndexed { i,line ->
                        val baseline=local(top.first to (top.second+(ascent+i*mark.textSize*1.25f)/space.height))
                        stream.beginText(); stream.setFont(font,mark.textSize)
                        stream.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(space.rotation.toDouble()),baseline.first,baseline.second))
                        stream.showText(line); stream.endText()
                    }
                    if(mark.kind=="stamp") {
                        val corners=textCorners.map(::local)
                        stream.setLineWidth(1.2f)
                        stream.moveTo(corners[0].first,corners[0].second); stream.lineTo(corners[1].first,corners[1].second)
                        stream.lineTo(corners[3].first,corners[3].second); stream.lineTo(corners[2].first,corners[2].second); stream.closeAndStroke()
                    }
                }
                "note" -> {
                    val corners=textCorners.map(::local)
                    stream.setLineWidth(1f)
                    stream.moveTo(corners[0].first,corners[0].second); stream.lineTo(corners[1].first,corners[1].second)
                    stream.lineTo(corners[3].first,corners[3].second); stream.lineTo(corners[2].first,corners[2].second); stream.closeAndStroke()
                    for(row in 1..3) {
                        val a=local((top.first+4/space.width) to (top.second+(4+row*4)/space.height))
                        val b=local((top.first+18/space.width) to (top.second+(4+row*4)/space.height))
                        stream.moveTo(a.first,a.second); stream.lineTo(b.first,b.second); stream.stroke()
                    }
                }
                else -> {
                    val constantWidth=segments.map { it.width }.distinct().size<=1
                    if(constantWidth && mark.kind in listOf("draw","highlight")) {
                        val first=local(segments.first().start)
                        stream.setLineWidth((segments.firstOrNull()?.width ?: mark.width)*space.width)
                        stream.moveTo(first.first,first.second)
                        segments.forEach { val point=local(it.end); stream.lineTo(point.first,point.second) }
                        if(segments.size==1 && segments[0].start==segments[0].end) stream.lineTo(first.first+.001f,first.second)
                        stream.stroke()
                    } else segments.forEach { segment ->
                        val a=local(segment.start); val b=local(segment.end)
                        stream.setLineWidth(segment.width*space.width)
                        stream.moveTo(a.first,a.second); stream.lineTo(b.first,b.second); stream.stroke()
                    }
                }
            }
        }
        annotation.appearance=PDAppearanceDictionary().apply { setNormalAppearance(appearance) }
        page.annotations.add(annotation)
    }

    fun font(name:String):PDType1Font = when(name) {
        "sans-bold" -> PDType1Font.HELVETICA_BOLD
        "sans-italic" -> PDType1Font.HELVETICA_OBLIQUE
        "serif" -> PDType1Font.TIMES_ROMAN
        "serif-bold" -> PDType1Font.TIMES_BOLD
        "mono" -> PDType1Font.COURIER
        else -> PDType1Font.HELVETICA
    }

    /** Coordinates remain correct for nonzero CropBox origins and all standard /Rotate values. */
    class PageSpace(page:PDPage) {
        private val box=page.cropBox
        val rotation=(page.rotation%360+360)%360
        val width=if(rotation%180==0) box.width else box.height
        val height=if(rotation%180==0) box.height else box.width
        fun position(point:Pair<Float,Float>):Pair<Float,Float> {
            val (u,v)=point
            val relative=when(rotation) {
                90 -> v*box.width to u*box.height
                180 -> (1-u)*box.width to v*box.height
                270 -> (1-v)*box.width to (1-u)*box.height
                else -> u*box.width to (1-v)*box.height
            }
            return relative.first+box.lowerLeftX to relative.second+box.lowerLeftY
        }
    }
}
