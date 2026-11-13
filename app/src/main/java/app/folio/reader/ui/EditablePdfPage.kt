package app.folio.reader.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.*
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.folio.reader.pdf.*
import kotlinx.coroutines.*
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
        if(mark.textBounds.isNotEmpty()) mark.textBounds.any { it.contains(point.first,point.second) }
        else if(mark.kind in listOf("text","note","stamp")) {
            val anchor=mark.points.firstOrNull() ?: return@firstOrNull false
            val w=if(mark.kind=="note") 22f/595f else ((mark.text.lineSequence().maxOfOrNull { it.length } ?: 1)*mark.textSize/595f*.62f).coerceIn(.035f,.8f)
            val h=if(mark.kind=="note") (22f/595f)/aspect else (mark.text.lines().size*mark.textSize/595f*1.3f+.025f)/aspect
            point.first in (anchor.first-.015f)..(anchor.first+w+.015f) && point.second in (anchor.second-.015f)..(anchor.second+h+.025f)
        } else StrokeGeometry.segments(mark).any { distance(point,it.start,it.end,aspect)<maxOf(.018f,it.width/2+.008f) }
    }
}

@Composable fun EditablePdfPage(renderer:RenderClient,page:Int,paper:String,marks:List<Mark>,mode:String?,brush:Brush,stylusOnly:Boolean,selectedId:String?,
    onTap:()->Unit,onMark:(Mark)->Unit,onText:(Pair<Float,Float>)->Unit,onSelect:(String?)->Unit,onErase:(String)->Unit,onMove:(Mark)->Unit,motion:PageMotion,
    searchMatches:List<PdfTextRect> = emptyList(),activeMatch:PdfTextMatch?=null,selectedText:List<PdfTextRect> = emptyList(),
    onSelectRegion:(PdfTextRect)->Unit={},onSelectWord:(Pair<Float,Float>)->Unit={}) {
    var pageSize by remember(renderer,page) { mutableStateOf(intArrayOf(595,842)) }
    var measured by remember { mutableStateOf(Size.Zero) }
    val width=measured.width.roundToInt()
    var bitmap by remember(renderer,page) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failure by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var viewport by remember(renderer,page) { mutableStateOf(PageViewport()) }
    val scale=viewport.scale
    val dispatcher=remember { NestedScrollDispatcher() }
    val connection=remember { object:NestedScrollConnection {} }
    val scope=rememberCoroutineScope()
    val decay=rememberSplineBasedDecay<Offset>()
    val stroke=remember { mutableStateListOf<Pair<Float,Float>>() }
    val pressures=remember { mutableStateListOf<Float>() }
    val pendingErasure=remember { mutableStateListOf<String>() }
    var moving by remember { mutableStateOf<Mark?>(null) }
    var selectionDrag by remember { mutableStateOf<PdfTextRect?>(null) }
    val latestMarks by rememberUpdatedState(marks)
    val latestMark by rememberUpdatedState(onMark)
    val latestErase by rememberUpdatedState(onErase)
    val latestMove by rememberUpdatedState(onMove)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestText by rememberUpdatedState(onText)
    val latestTap by rememberUpdatedState(onTap)
    val latestRegion by rememberUpdatedState(onSelectRegion)
    val latestWord by rememberUpdatedState(onSelectWord)
    fun normalizedPoint(position:Offset):Pair<Float,Float> {
        if(measured.width<=0f || measured.height<=0f) return 0f to 0f
        val point=viewport.mapToPage(position,measured)
        return (point.x/measured.width).coerceIn(0f,1f) to (point.y/measured.height).coerceIn(0f,1f)
    }
    LaunchedEffect(activeMatch?.page,activeMatch?.start) { if(activeMatch!=null) { motion.stop(); viewport=PageViewport() } }
    fun panBy(delta:Offset,source:NestedScrollSource):Offset {
        val result=viewport.applyPan(measured,delta)
        viewport=result.viewport
        val consumed=delta-result.remaining
        return consumed+dispatcher.dispatchPostScroll(consumed,result.remaining,source)
    }
    fun animateViewport(target:PageViewport) {
        motion.stop()
        val start=viewport
        motion.job=scope.launch {
            animate(0f,1f,animationSpec=tween(200)) { fraction,_ ->
                viewport=PageViewport(start.scale+(target.scale-start.scale)*fraction,start.pan+(target.pan-start.pan)*fraction).normalized(measured)
            }
        }
    }
    fun fling(velocity:Velocity) {
        motion.stop()
        // The nested-scroll parent's scope survives lazy disposal long enough to finish/snap.
        motion.job=dispatcher.coroutineScope.launch {
            val initial=Offset(velocity.x.coerceIn(-10000f,10000f),velocity.y.coerceIn(-10000f,10000f))
            if(initial.getDistance()>50f) {
                var previous=Offset.Zero
                AnimationState(typeConverter=Offset.VectorConverter,initialValue=Offset.Zero,initialVelocityVector=AnimationVector2D(initial.x,initial.y)).animateDecay(decay) {
                    val delta=value-previous; previous=value
                    val consumed=panBy(delta,NestedScrollSource.SideEffect)
                    if(delta.getDistance()>.5f && consumed.getDistance()<.1f) cancelAnimation()
                }
            }
            dispatcher.dispatchPostFling(velocity,Velocity.Zero)
        }
    }
    LaunchedEffect(renderer,page) { try { pageSize=renderer.size(page) } catch(e:CancellationException) { throw e } catch(_:Exception) { failure=true } }
    val renderWidth=(width*scale.coerceAtMost(2.5f)).roundToInt().coerceAtMost(2400)
    LaunchedEffect(renderer,page,renderWidth,retry) {
        if(renderWidth>0) {
            if(bitmap!=null) delay(160)
            try { bitmap=renderer.render(page,renderWidth); failure=false } catch(e:CancellationException) { throw e } catch(_:Exception) { failure=true }
        }
    }
    val aspect=pageSize[1].toFloat()/pageSize[0]
    val navigation=Modifier.nestedScroll(connection,dispatcher).pageNavigationGestures(renderer,page,mode,stylusOnly,
        canPan={ type -> (mode==null && viewport.scale>1f) || (mode!=null && stylusOnly && type!=PointerType.Stylus && type!=PointerType.Eraser && mode !in listOf("textselect","select","text","note","stamp","check","cross")) },
        onStart=motion::stop,
        onPan={ panBy(it,NestedScrollSource.UserInput) },
        onTransform={ centroid,factor,delta ->
            viewport=viewport.transform(measured,centroid,factor)
            panBy(delta,NestedScrollSource.UserInput)
        },onEnd=::fling)
    val gestures=if(mode==null) Modifier.pointerInput(renderer,page) {
        detectTapGestures(onTap={ latestTap() },onDoubleTap={ animateViewport(viewport.doubleTap(measured,it)) },onLongPress={ latestWord(normalizedPoint(it)) })
    }
        else if(mode=="textselect") Modifier.pointerInput(renderer,page,mode) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                down.consume()
                val start=normalizedPoint(down.position)
                var last=start; var moved=false; var cancelled=false
                try {
                    do {
                        val event=awaitPointerEvent()
                        if(event.changes.any { it.isConsumed } || event.changes.count { it.pressed }>1) { cancelled=true; break }
                        val change=event.changes.firstOrNull { it.id==down.id } ?: break
                        if(change.pressed) {
                            last=normalizedPoint(change.position)
                            moved=moved || (change.position-down.position).getDistance()>viewConfiguration.touchSlop
                            selectionDrag=PdfTextRect(min(start.first,last.first),min(start.second,last.second),max(start.first,last.first),max(start.second,last.second))
                            change.consume()
                        }
                    } while(event.changes.any { it.pressed })
                    if(!cancelled) {
                        if(moved) selectionDrag?.let(latestRegion) else latestWord(start)
                    }
                } finally { selectionDrag=null }
            }
        }
        else Modifier.pointerInput(renderer,page,mode,brush,stylusOnly,aspect) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                fun pressure(change:PointerInputChange)=if(change.type==PointerType.Stylus || change.type==PointerType.Eraser) change.pressure.coerceIn(.1f,2f) else 1f
                if(stylusOnly && down.type!=PointerType.Stylus && down.type!=PointerType.Eraser && mode !in listOf("select","text","note","stamp","check","cross")) return@awaitEachGesture
                fun normalize(offset:Offset):Pair<Float,Float> {
                    val point=viewport.mapToPage(offset,measured)
                    return (point.x/size.width).coerceIn(0f,1f) to (point.y/size.height).coerceIn(0f,1f)
                }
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
                    if(event.changes.any { it.isConsumed } || event.changes.count { it.pressed }>1) {
                        multitouch=true
                        break
                    } else {
                        val change=event.changes.firstOrNull { it.id==down.id } ?: break
                        if(change.pressed) {
                            last=normalize(change.position)
                            moved=moved || (change.position-down.position).getDistance()>viewConfiguration.touchSlop
                            if(!multitouch) when(effective) {
                                "erase" -> eraseAt(last)
                                "select" -> selected?.let { original ->
                                    val dx=last.first-start.first; val dy=last.second-start.second
                                    val shiftX=dx.coerceIn(-original.points.minOf { it.first },1-original.points.maxOf { it.first })
                                    val shiftY=dy.coerceIn(-original.points.minOf { it.second },1-original.points.maxOf { it.second })
                                    moving=original.copy(points=original.points.map { it.first+shiftX to it.second+shiftY },textBounds=original.textBounds.map { PdfTextRect(it.left+shiftX,it.top+shiftY,it.right+shiftX,it.bottom+shiftY) })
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
    Box(Modifier.fillMaxWidth().aspectRatio(1/aspect).onSizeChanged {
        measured=Size(it.width.toFloat(),it.height.toFloat()); viewport=viewport.normalized(measured)
    }.clipToBounds().background(if(paper=="night") Color(0xFF151B18) else Color.White).testTag("pdf-page-$page").semantics {
        pageScale=viewport.scale; pagePanX=viewport.pan.x; pagePanY=viewport.pan.y
        pageWidth=measured.width; pageHeight=measured.height
        stateDescription="${(viewport.scale*100).roundToInt()}% zoom"
        customActions=listOf(
            CustomAccessibilityAction("Zoom in") { animateViewport(viewport.transform(measured,measured.center,1.5f)); true },
            CustomAccessibilityAction("Zoom out") { animateViewport(viewport.transform(measured,measured.center,1f/1.5f)); true },
            CustomAccessibilityAction("Fit page width") { animateViewport(PageViewport()); true }
        )
    }.then(navigation).then(gestures),contentAlignment=Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX=viewport.scale; scaleY=viewport.scale; translationX=viewport.pan.x; translationY=viewport.pan.y }) {
            bitmap?.let { Image(it.asImageBitmap(),"Page ${page+1}",Modifier.fillMaxSize(),colorFilter=tone(paper)) }
            Canvas(Modifier.fillMaxSize()) {
                fun region(rect:PdfTextRect,color:Color,border:Boolean=false) {
                    val origin=Offset(rect.left*size.width,rect.top*size.height)
                    val regionSize=Size(rect.width*size.width,rect.height*size.height)
                    drawRect(color,origin,regionSize)
                    if(border) drawRect(color.copy(alpha=.9f),origin,regionSize,style=androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
                searchMatches.forEach { region(it,Color(0xFFFFD65A).copy(alpha=.35f)) }
                activeMatch?.rects?.forEach { region(it,Color(0xFFF39B31).copy(alpha=.38f),true) }
                selectedText.forEach { region(it,Color(0xFF4C8FE5).copy(alpha=.28f)) }
                selectionDrag?.let { region(it,Color(0xFF4C8FE5).copy(alpha=.15f),true) }
                val activeStroke=if(stroke.isNotEmpty()) listOf(brush.mark(page,mode ?: "draw",if(mode in listOf("line","arrow","rectangle","ellipse","underline","strikeout")) listOf(stroke.first(),stroke.last()) else stroke.toList(),pressures=if(mode in listOf("draw","sign","highlight")) pressures.toList() else emptyList())) else emptyList()
                val visible=marks.filterNot { it.id in pendingErasure }.map { if(it.id==moving?.id) moving!! else it }+activeStroke
                visible.forEach { mark ->
                    val color=Color(mark.color).copy(alpha=StrokeGeometry.opacity(mark))
                    mark.textBounds.forEach { rect ->
                        if(mark.kind=="highlight") region(rect,color)
                        else {
                            val y=(if(mark.kind=="underline") rect.bottom else (rect.top+rect.bottom)/2)*size.height
                            drawLine(color,Offset(rect.left*size.width,y),Offset(rect.right*size.width,y),strokeWidth=(mark.width*size.width).coerceAtLeast(.7f))
                        }
                    }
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
        if(scale>1.01f) Surface(onClick={ animateViewport(PageViewport()) },modifier=Modifier.align(Alignment.TopEnd).padding(12.dp),shape=MaterialTheme.shapes.large,tonalElevation=3.dp) {
            Text("${(scale*100).roundToInt()}% · Reset",Modifier.padding(horizontal=14.dp,vertical=12.dp),style=MaterialTheme.typography.labelLarge)
        }
    }
}
