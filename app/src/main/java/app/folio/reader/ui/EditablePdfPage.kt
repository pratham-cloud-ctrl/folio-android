package app.folio.reader.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import app.folio.reader.pdf.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.*

private fun tone(paper:String):ColorFilter? = when(paper) {
    "sepia" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(.85f,.10f,.05f,0f,5f, .05f,.83f,.04f,0f,3f, .02f,.08f,.70f,0f,2f, 0f,0f,0f,1f,0f)))
    "night" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-.85f,0f,0f,0f,240f, 0f,-.85f,0f,0f,242f, 0f,0f,-.85f,0f,238f, 0f,0f,0f,1f,0f)))
    else -> null
}

object MarkHitTest {
    fun distance(point:Pair<Float,Float>,start:Pair<Float,Float>,end:Pair<Float,Float>,aspect:Float):Float {
        val x=point.first; val y=point.second*aspect
        val ax=start.first; val ay=start.second*aspect; val bx=end.first; val by=end.second*aspect
        val dx=bx-ax; val dy=by-ay
        val t=if(dx*dx+dy*dy<.0000001f) 0f else (((x-ax)*dx+(y-ay)*dy)/(dx*dx+dy*dy)).coerceIn(0f,1f)
        return hypot(x-(ax+t*dx),y-(ay+t*dy))
    }
    fun hit(marks:List<Mark>,point:Pair<Float,Float>,aspect:Float):Mark? = marks.asReversed().firstOrNull { mark ->
        if(mark.kind in listOf("text","note","stamp")) {
            val anchor=mark.points.firstOrNull() ?: return@firstOrNull false
            val w=if(mark.kind=="note") 22f/595f else ((mark.text.lineSequence().maxOfOrNull { it.length } ?: 1)*mark.textSize/595f*.62f).coerceIn(.035f,.8f)
            val h=if(mark.kind=="note") (22f/595f)/aspect else (mark.text.lines().size*mark.textSize/595f*1.3f+.025f)/aspect
            point.first in (anchor.first-.015f)..(anchor.first+w+.015f) && point.second in (anchor.second-.015f)..(anchor.second+h+.025f)
        } else StrokeGeometry.segments(mark).any { distance(point,it.start,it.end,aspect)<maxOf(.018f,it.width/2+.008f) }
    }
}

@Composable fun EditablePdfPage(renderer:RenderClient,page:Int,paper:String,marks:List<Mark>,mode:String?,brush:Brush,stylusOnly:Boolean,selectedId:String?,
    onTap:()->Unit,onMark:(Mark)->Unit,onText:(Pair<Float,Float>)->Unit,onSelect:(String?)->Unit,onErase:(String)->Unit,onMove:(Mark)->Unit,onNavigate:(Offset)->Unit = {}) {
    var pageSize by remember(renderer,page) { mutableStateOf(intArrayOf(595,842)) }
    var width by remember { mutableIntStateOf(0) }
    var bitmap by remember(renderer,page) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failure by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var scale by remember(renderer,page) { mutableFloatStateOf(1f) }
    var pan by remember(renderer,page) { mutableStateOf(Offset.Zero) }
    val stroke=remember { mutableStateListOf<Pair<Float,Float>>() }
    val pressures=remember { mutableStateListOf<Float>() }
    val pendingErasure=remember { mutableStateListOf<String>() }
    var moving by remember { mutableStateOf<Mark?>(null) }
    val latestMarks by rememberUpdatedState(marks)
    val latestMark by rememberUpdatedState(onMark)
    val latestErase by rememberUpdatedState(onErase)
    val latestMove by rememberUpdatedState(onMove)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestText by rememberUpdatedState(onText)
    val latestNavigation by rememberUpdatedState(onNavigate)
    fun transform(factor:Float,offset:Offset) {
        scale=(scale*factor).coerceIn(1f,5f)
        val maxX=width*(scale-1)/2; val maxY=width.toFloat()*pageSize[1]/pageSize[0]*(scale-1)/2
        pan=Offset((pan.x+offset.x).coerceIn(-maxX,maxX),(pan.y+offset.y).coerceIn(-maxY,maxY))
    }
    val zoom=rememberTransformableState { factor,offset,_ -> transform(factor,offset) }
    LaunchedEffect(renderer,page) { try { pageSize=renderer.size(page) } catch(e:CancellationException) { throw e } catch(_:Exception) { failure=true } }
    val renderWidth=(width*scale.coerceAtMost(2.5f)).roundToInt().coerceAtMost(2400)
    LaunchedEffect(renderer,page,renderWidth,retry) {
        if(renderWidth>0) {
            if(bitmap!=null) delay(160)
            try { bitmap=renderer.render(page,renderWidth); failure=false } catch(e:CancellationException) { throw e } catch(_:Exception) { failure=true }
        }
    }
    val aspect=pageSize[1].toFloat()/pageSize[0]
    Box(Modifier.fillMaxWidth().aspectRatio(1/aspect).onSizeChanged { width=it.width }.clipToBounds().background(if(paper=="night") Color(0xFF151B18) else Color.White),contentAlignment=Alignment.Center) {
        val gestures=if(mode==null) Modifier.transformable(zoom,canPan={ scale>1f }).pointerInput(renderer,page) { detectTapGestures(onTap={ onTap() },onDoubleTap={ scale=if(scale>1.1f) 1f else 2.5f; pan=Offset.Zero }) }
        else Modifier.pointerInput(renderer,page,mode,brush,stylusOnly,aspect) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                fun pressure(change:PointerInputChange)=if(change.type==PointerType.Stylus || change.type==PointerType.Eraser) change.pressure.coerceIn(.1f,2f) else 1f
                if(stylusOnly && down.type!=PointerType.Stylus && down.type!=PointerType.Eraser && mode !in listOf("select","text","note","stamp","check","cross")) return@awaitEachGesture
                fun normalize(offset:Offset)=(offset.x/size.width).coerceIn(0f,1f) to (offset.y/size.height).coerceIn(0f,1f)
                val start=normalize(down.position)
                val effective=if(down.type==PointerType.Eraser) "erase" else mode
                down.consume()
                var last=start; var moved=false; var multitouch=false
                var selected=if(effective=="select") MarkHitTest.hit(latestMarks,start,aspect) else null
                if(effective=="select") latestSelect(selected?.id)
                stroke.clear(); pressures.clear(); pendingErasure.clear()
                fun eraseAt(point:Pair<Float,Float>) {
                    MarkHitTest.hit(latestMarks.filterNot { it.id in pendingErasure },point,aspect)?.let { pendingErasure.add(it.id) }
                }
                if(effective=="erase") eraseAt(start)
                if(effective !in listOf("erase","select","text","note","stamp","check","cross")) { stroke.add(start); pressures.add(pressure(down)) }
                try {
                do {
                    val event=awaitPointerEvent()
                    if(event.changes.count { it.pressed }>1) {
                        multitouch=true; stroke.clear(); pressures.clear(); pendingErasure.clear(); moving=null
                        val factor=event.calculateZoom(); val movement=event.calculatePan()
                        if(scale<=1.01f && kotlin.math.abs(factor-1f)<.01f) latestNavigation(movement) else transform(factor,movement)
                        event.changes.forEach { it.consume() }
                    } else {
                        val change=event.changes.firstOrNull { it.id==down.id } ?: break
                        if(change.pressed) {
                            last=normalize(change.position)
                            moved=moved || hypot((last.first-start.first)*size.width,(last.second-start.second)*size.height)>viewConfiguration.touchSlop
                            if(!multitouch) when(effective) {
                                "erase" -> eraseAt(last)
                                "select" -> selected?.let { original ->
                                    val dx=last.first-start.first; val dy=last.second-start.second
                                    val shiftX=dx.coerceIn(-original.points.minOf { it.first },1-original.points.maxOf { it.first })
                                    val shiftY=dy.coerceIn(-original.points.minOf { it.second },1-original.points.maxOf { it.second })
                                    moving=original.copy(points=original.points.map { it.first+shiftX to it.second+shiftY })
                                }
                                "text","note","stamp","check","cross" -> Unit
                                else -> {
                                    if(stroke.size<3500 && (stroke.lastOrNull()?.let { hypot((last.first-it.first)*size.width,(last.second-it.second)*size.height) } ?: 100f)>.65f) {
                                        stroke.add(last); pressures.add(pressure(change))
                                    }
                                }
                            }
                            change.consume()
                        }
                    }
                } while(event.changes.any { it.pressed })
                if(!multitouch) when(effective) {
                    "text","note","stamp" -> if(!moved) latestText(start)
                    "check","cross" -> if(!moved) latestMark(brush.mark(page,effective,listOf(start)))
                    "select" -> if(moved) moving?.let(latestMove)
                    "erase" -> pendingErasure.toList().forEach { latestErase(it) }
                    else -> if(stroke.isNotEmpty()) {
                        val points=if(effective in listOf("line","arrow","rectangle","ellipse","underline","strikeout")) listOf(start,last) else stroke.toList()
                        if(effective in listOf("draw","sign","highlight") || points.size==1 || moved) latestMark(brush.mark(page,effective!!,points,pressures=if(points.size==stroke.size) pressures.toList() else emptyList()))
                    }
                }
                } finally {
                    stroke.clear(); pressures.clear(); pendingErasure.clear(); moving=null
                }
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX=scale; scaleY=scale; translationX=pan.x; translationY=pan.y }.then(gestures)) {
            bitmap?.let { Image(it.asImageBitmap(),"Page ${page+1}",Modifier.fillMaxSize(),colorFilter=tone(paper)) }
            Canvas(Modifier.fillMaxSize()) {
                val activeStroke=if(stroke.isNotEmpty()) listOf(brush.mark(page,mode ?: "draw",if(mode in listOf("line","arrow","rectangle","ellipse","underline","strikeout")) listOf(stroke.first(),stroke.last()) else stroke.toList(),pressures=if(mode in listOf("draw","sign","highlight")) pressures.toList() else emptyList())) else emptyList()
                val visible=marks.filterNot { it.id in pendingErasure }.map { if(it.id==moving?.id) moving!! else it }+activeStroke
                visible.forEach { mark ->
                    val color=Color(mark.color).copy(alpha=StrokeGeometry.opacity(mark))
                    val segments=StrokeGeometry.segments(mark)
                    val cap=if(mark.style=="marker") StrokeCap.Square else StrokeCap.Round
                    if(segments.isNotEmpty() && mark.kind in listOf("draw","highlight") && segments.all { it.width==segments.first().width }) {
                        val first=segments.first(); val strokeWidth=(first.width*size.width).coerceAtLeast(.5f)
                        if(segments.size==1 && first.start==first.end) drawCircle(color,strokeWidth/2,Offset(first.start.first*size.width,first.start.second*size.height))
                        else {
                            val path=Path().apply { moveTo(first.start.first*size.width,first.start.second*size.height); segments.forEach { lineTo(it.end.first*size.width,it.end.second*size.height) } }
                            drawPath(path,color,style=androidx.compose.ui.graphics.drawscope.Stroke(strokeWidth,cap=cap,join=StrokeJoin.Round))
                        }
                    } else segments.forEach { segment ->
                        drawLine(color,Offset(segment.start.first*size.width,segment.start.second*size.height),Offset(segment.end.first*size.width,segment.end.second*size.height),strokeWidth=(segment.width*size.width).coerceAtLeast(.5f),cap=cap)
                    }
                    if(mark.kind in listOf("text","note","stamp")) {
                        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            this.color=mark.color; alpha=(mark.opacity*255).roundToInt(); textSize=mark.textSize*size.width/pageSize[0]
                            typeface=Typeface.create(when { mark.font.startsWith("serif") -> Typeface.SERIF; mark.font=="mono" -> Typeface.MONOSPACE; else -> Typeface.SANS_SERIF },when { mark.font.endsWith("bold") -> Typeface.BOLD; mark.font.endsWith("italic") -> Typeface.ITALIC; else -> Typeface.NORMAL })
                        }
                        val anchor=mark.points.first(); val x=anchor.first*size.width; val y=anchor.second*size.height
                        val lines=mark.text.lines()
                        if(mark.kind=="note") {
                            val unit=size.width/pageSize[0]
                            drawRect(color,Offset(x,y),androidx.compose.ui.geometry.Size(22*unit,22*unit),style=androidx.compose.ui.graphics.drawscope.Stroke(width=unit))
                            for(row in 1..3) drawLine(color,Offset(x+4*unit,y+(4+row*4)*unit),Offset(x+18*unit,y+(4+row*4)*unit),strokeWidth=unit)
                        } else drawContext.canvas.nativeCanvas.apply { lines.forEachIndexed { index,line -> drawText(line,x,y-paint.fontMetrics.ascent+index*paint.textSize*1.25f,paint) } }
                        if(mark.kind=="stamp") {
                            val w=lines.maxOfOrNull(paint::measureText) ?: 0f
                            drawRect(color,Offset(x-4,y-3),androidx.compose.ui.geometry.Size(w+8,lines.size*paint.textSize*1.25f+6),style=androidx.compose.ui.graphics.drawscope.Stroke(width=1.5f))
                        }
                    }
                    if(mark.id==selectedId) {
                        val minX=mark.points.minOf { it.first }*size.width; val minY=mark.points.minOf { it.second }*size.height
                        val maxX=mark.points.maxOf { it.first }*size.width; val maxY=mark.points.maxOf { it.second }*size.height
                        drawRect(Color(0xFF488EDD),Offset(minX-7,minY-7),androidx.compose.ui.geometry.Size((maxX-minX+14).coerceAtLeast(24f),(maxY-minY+14).coerceAtLeast(24f)),style=androidx.compose.ui.graphics.drawscope.Stroke(width=2f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(8f,5f))))
                    }
                }
            }
        }
        if(bitmap==null && !failure) CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
        if(failure) TextButton(onClick={ retry++ }) { Text("Retry page ${page+1}") }
    }
}
