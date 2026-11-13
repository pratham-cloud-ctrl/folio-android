@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.folio.reader.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.reader.pdf.Mark
import app.folio.reader.ui.icons.*
import kotlin.math.roundToInt

data class Brush(val color:Int=0xFF264F3D.toInt(),val width:Float=.004f,val opacity:Float=1f,val style:String="pen",val textSize:Float=14f,val font:String="sans") {
    fun mark(page:Int,kind:String,points:List<Pair<Float,Float>>,text:String="",pressures:List<Float> = emptyList()) = Mark(page,if(kind=="sign") "draw" else kind,points,text,color,width,opacity,style,textSize,font,pressures=pressures)
}

@Composable fun rememberBrush(context:Context,tool:String):Pair<Brush,(Brush)->Unit> {
    val group=when(tool) { "highlight","text","note","stamp" -> tool; "sign" -> "draw"; else -> "draw" }
    val prefs=remember { context.getSharedPreferences("editor",0) }
    var brush by remember(group) { mutableStateOf(Brush(
        prefs.getInt("$group.color",if(group=="highlight") 0xFFE5BB31.toInt() else 0xFF264F3D.toInt()),
        prefs.getFloat("$group.width",if(group=="highlight") .028f else .004f),
        prefs.getFloat("$group.opacity",if(group=="highlight") .3f else 1f),
        prefs.getString("$group.style","pen")!!,prefs.getFloat("$group.text",14f),prefs.getString("$group.font","sans")!!)) }
    return brush to { next ->
        brush=next
        prefs.edit().putInt("$group.color",next.color).putFloat("$group.width",next.width).putFloat("$group.opacity",next.opacity).putString("$group.style",next.style).putFloat("$group.text",next.textSize).putString("$group.font",next.font).apply()
    }
}

val editingTools=listOf("draw" to "Pen","highlight" to "Highlight","text" to "Text","note" to "Note","sign" to "Sign","line" to "Line","arrow" to "Arrow","rectangle" to "Box","ellipse" to "Ellipse","underline" to "Underline","strikeout" to "Strikeout","stamp" to "Stamp","check" to "Check","cross" to "Cross","erase" to "Eraser","select" to "Select")

@Composable fun EditorToolbar(mode:String?,onMode:(String?)->Unit,brush:Brush,onOptions:()->Unit,canUndo:Boolean,canRedo:Boolean,undo:()->Unit,redo:()->Unit,changed:Boolean,onSave:()->Unit,onAnnotations:()->Unit,enabled:Boolean) {
    var allTools by remember { mutableStateOf(false) }
    Surface(color=MaterialTheme.colorScheme.background) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                FilterChip(selected=mode==null,onClick={ onMode(null) },label={ Text("Read",maxLines=1) },modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="Read mode" })
                VerticalDivider(Modifier.height(24.dp))
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
                    val visibleTools=if(mode==null) listOf("draw" to "Pen","textselect" to "Select text","highlight" to "Highlight") else listOf("textselect" to "Select text")+editingTools
                    visibleTools.forEach { (value,title) -> FilterChip(selected=mode==value,onClick={ onMode(if(mode==value) null else value) },label={ Text(title,maxLines=1) },enabled=enabled || value=="textselect",modifier=Modifier.heightIn(min=48.dp)) }
                }
                if(mode==null || mode=="textselect") IconButton(onClick={ allTools=true }) { Icon(Icons.Outlined.MoreVert,"All annotation tools") }
                else if(mode !in listOf("erase","select")) FilledTonalIconButton(onClick=onOptions,modifier=Modifier.size(48.dp).semantics { contentDescription="Writing style options" }) {
                    Box(Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Tune,null,Modifier.align(Alignment.Center))
                        Box(Modifier.align(Alignment.BottomEnd).size(11.dp).clip(CircleShape).background(Color(brush.color)).border(1.dp,MaterialTheme.colorScheme.outline,CircleShape))
                    }
                }
            }
            if(mode!=null && mode!="textselect" || changed || canUndo || canRedo) FlowRow(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                IconButton(onClick=undo,enabled=canUndo,modifier=Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.Undo,"Undo edit") }
                TextButton(onClick=redo,enabled=canRedo,modifier=Modifier.heightIn(min=48.dp).widthIn(min=56.dp).semantics { contentDescription="Redo edit" }) { Text("Redo") }
                TextButton(onClick=onAnnotations,modifier=Modifier.heightIn(min=48.dp).widthIn(min=56.dp).semantics { contentDescription="View document marks" }) { Text("Marks") }
                FilledTonalButton(onClick=onSave,enabled=changed,modifier=Modifier.heightIn(min=48.dp).widthIn(min=112.dp)) { Text("Save copy",maxLines=1) }
            }
        }
    }
    if(allTools) ModalBottomSheet(onDismissRequest={ allTools=false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=30.dp)) {
            Text("Make your mark",style=MaterialTheme.typography.headlineMedium)
            Text("Choose a tool. Two fingers always move the page.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=12.dp))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                editingTools.forEach { (value,title) -> FilterChip(selected=mode==value,onClick={ onMode(value); allTools=false },label={ Text(title) },enabled=enabled,modifier=Modifier.heightIn(min=48.dp)) }
            }
            TextButton(onClick={ onAnnotations(); allTools=false }) { Text("View marks & notes") }
        }
    }
}

private val palette=listOf("Ink" to 0xFF18232D.toInt(),"Red" to 0xFFD63C42.toInt(),"Orange" to 0xFFE77824.toInt(),"Gold" to 0xFFE5BB31.toInt(),"Forest" to 0xFF264F3D.toInt(),"Teal" to 0xFF148C88.toInt(),"Blue" to 0xFF285EDD.toInt(),"Violet" to 0xFF8353CB.toInt(),"Pink" to 0xFFE361A5.toInt(),"White" to 0xFFFFFFFF.toInt())

@Composable private fun BrushPreview(brush:Brush,mode:String) {
    val ink=Color(brush.color).copy(alpha=brush.opacity)
    val paper=if(Color(brush.color).luminance()>.65f) Color(0xFF26332D) else Color(0xFFF6F3E8)
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text("Live sample",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape=RoundedCornerShape(14.dp),color=paper,modifier=Modifier.fillMaxWidth().semantics { contentDescription="Live preview of the selected ${if(mode in listOf("text","stamp","note")) mode else "stroke"} style" }) {
            if(mode in listOf("text","stamp")) Box(Modifier.fillMaxWidth().heightIn(min=84.dp).padding(16.dp),contentAlignment=Alignment.Center) {
                Text(if(mode=="stamp") "REVIEWED" else "Folio Aa 123",color=ink,fontSize=brush.textSize.sp,
                    fontFamily=when { brush.font.startsWith("serif") -> FontFamily.Serif; brush.font=="mono" -> FontFamily.Monospace; else -> FontFamily.SansSerif },
                    fontWeight=if(brush.font.endsWith("bold")) FontWeight.Bold else FontWeight.Normal,
                    fontStyle=if(brush.font.endsWith("italic")) FontStyle.Italic else FontStyle.Normal,
                    modifier=if(mode=="stamp") Modifier.border(1.dp,ink,RoundedCornerShape(2.dp)).padding(horizontal=10.dp,vertical=5.dp) else Modifier)
            } else Canvas(Modifier.fillMaxWidth().height(84.dp).padding(horizontal=22.dp,vertical=16.dp)) {
                if(mode=="note") {
                    val edge=28.dp.toPx(); val left=(size.width-edge)/2; val top=(size.height-edge)/2
                    drawRect(ink,Offset(left,top),androidx.compose.ui.geometry.Size(edge,edge),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                    (1..3).forEach { row -> drawLine(ink,Offset(left+edge*.2f,top+edge*row/4),Offset(left+edge*.8f,top+edge*row/4),1.5.dp.toPx(),StrokeCap.Round) }
                } else {
                    val points=when(mode) {
                        "line","arrow","underline","strikeout" -> listOf(.1f to .5f,.9f to .5f)
                        "rectangle","ellipse","check","cross" -> listOf(.3f to .1f,.7f to .9f)
                        else -> (0..60).map { i -> val x=i/60f; x to (.5f+kotlin.math.sin(x*12)*.2f) }
                    }
                    val mark=brush.mark(0,mode,points)
                    val segments=app.folio.reader.pdf.StrokeGeometry.segments(mark)
                    val cap=if(brush.style=="marker") StrokeCap.Square else StrokeCap.Round
                    if(mark.kind in listOf("draw","highlight") && segments.isNotEmpty() && segments.all { it.width==segments.first().width }) {
                        val path=Path().apply { moveTo(segments.first().start.first*size.width,segments.first().start.second*size.height); segments.forEach { lineTo(it.end.first*size.width,it.end.second*size.height) } }
                        drawPath(path,ink,style=androidx.compose.ui.graphics.drawscope.Stroke((segments.first().width*size.width).coerceAtLeast(.5f),cap=cap,join=StrokeJoin.Round))
                    } else segments.forEach { segment -> drawLine(ink,Offset(segment.start.first*size.width,segment.start.second*size.height),Offset(segment.end.first*size.width,segment.end.second*size.height),strokeWidth=(segment.width*size.width).coerceAtLeast(.5f),cap=cap) }
                }
            }
        }
    }
}

@Composable fun BrushControls(brush:Brush,onBrush:(Brush)->Unit,mode:String) {
    var custom by remember(brush.color) { mutableStateOf("%06X".format(brush.color and 0xFFFFFF)) }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(mode in listOf("draw","sign")) {
            Text("Writing style",style=MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("pen","pencil","marker","calligraphy").forEach { style -> FilterChip(brush.style==style,onClick={ onBrush(brush.copy(style=style,width=when(style) { "marker" -> .012f; "calligraphy" -> .009f; "pencil" -> .003f; else -> .004f },opacity=when(style) { "marker" -> .5f; "pencil" -> .65f; else -> 1f })) },label={ Text(style.replaceFirstChar(Char::uppercaseChar),maxLines=1) },modifier=Modifier.heightIn(min=48.dp)) }
            }
        }
        BrushPreview(brush,mode)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Color",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            Text("#%06X".format(brush.color and 0xFFFFFF),style=MaterialTheme.typography.labelMedium,fontFamily=FontFamily.Monospace,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
            palette.forEach { (label,color) ->
                Box(Modifier.size(48.dp).selectable(brush.color==color,onClick={ onBrush(brush.copy(color=color)) },role=Role.RadioButton).semantics { contentDescription="$label ink" },contentAlignment=Alignment.Center) {
                    Box(Modifier.size(if(brush.color==color) 33.dp else 27.dp).clip(CircleShape).background(Color(color)).border(if(brush.color==color) 3.dp else 1.dp,if(brush.color==color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,CircleShape),contentAlignment=Alignment.Center) {
                        if(brush.color==color) Canvas(Modifier.size(17.dp)) {
                            val check=if(Color(color).luminance()>.45f) Color(0xFF18232D) else Color.White
                            drawLine(check,Offset(size.width*.1f,size.height*.5f),Offset(size.width*.4f,size.height*.8f),2.dp.toPx(),StrokeCap.Round)
                            drawLine(check,Offset(size.width*.4f,size.height*.8f),Offset(size.width*.9f,size.height*.2f),2.dp.toPx(),StrokeCap.Round)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(custom,{ custom=it.filter { c -> c in '0'..'9' || c.uppercaseChar() in 'A'..'F' }.take(6).uppercase() },label={ Text("Custom HEX") },prefix={ Text("#") },singleLine=true,modifier=Modifier.weight(1f),isError=custom.length!=6,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Ascii),textStyle=LocalTextStyle.current.copy(fontFamily=FontFamily.Monospace))
            TextButton(onClick={ onBrush(brush.copy(color=(0xFF000000L or custom.toLong(16)).toInt())) },enabled=custom.length==6,modifier=Modifier.heightIn(min=48.dp).semantics { contentDescription="Apply custom ink color" }) { Text("Apply") }
        }
        if(mode in listOf("text","note","stamp")) {
            Text("Text size · ${brush.textSize.roundToInt()} pt")
            Slider(brush.textSize,{ onBrush(brush.copy(textSize=it)) },valueRange=8f..48f,modifier=Modifier.semantics { contentDescription="Text size"; stateDescription="${brush.textSize.roundToInt()} points" })
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("sans" to "Sans","sans-bold" to "Bold","sans-italic" to "Italic","serif" to "Serif","serif-bold" to "Serif bold","mono" to "Mono").forEach { (key,label) -> FilterChip(brush.font==key,{ onBrush(brush.copy(font=key)) },label={ Text(label,maxLines=1) },modifier=Modifier.heightIn(min=48.dp)) }
            }
        } else {
            Text("Thickness · ${"%.1f".format(brush.width*595)} pt")
            Slider(brush.width,{ onBrush(brush.copy(width=it)) },valueRange=.0008f.. .04f,modifier=Modifier.semantics { contentDescription="Stroke thickness"; stateDescription="${"%.1f".format(brush.width*595)} points" })
        }
        Text("Opacity · ${(brush.opacity*100).roundToInt()}%")
        Slider(brush.opacity,{ onBrush(brush.copy(opacity=it)) },valueRange=.1f..1f,modifier=Modifier.semantics { contentDescription="Ink opacity"; stateDescription="${(brush.opacity*100).roundToInt()} percent" })
    }
}

@Composable fun BrushSheet(brush:Brush,onBrush:(Brush)->Unit,mode:String,stylusOnly:Boolean,onStylus:(Boolean)->Unit,onDismiss:()->Unit) {
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=26.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Text("Make your mark.",style=MaterialTheme.typography.headlineMedium)
            BrushControls(brush,onBrush,mode)
            if(mode !in listOf("text","note","stamp")) Row(Modifier.fillMaxWidth().heightIn(min=56.dp).toggleable(value=stylusOnly,role=Role.Switch,onValueChange=onStylus),verticalAlignment=Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end=12.dp)) { Text("Stylus only"); Text("Use a finger to scroll; write with a pen.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(stylusOnly,null) }
            Text("Styles, color and opacity are saved for your next session.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick=onDismiss,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Done") }
        }
    }
}

@Composable fun MarkTextDialog(kind:String,initial:String="",onDismiss:()->Unit,onDone:(String)->Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val valid=text.isNotBlank() && text.all { it=='\n' || if(kind=="note") !it.isISOControl() else it.code in 32..126 }
    AlertDialog(onDismissRequest=onDismiss,title={ Text(if(kind=="note") "Add a note" else if(kind=="stamp") "Place a stamp" else "Add text") },text={ Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(kind=="stamp") Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf("APPROVED","DRAFT","REVIEWED","CONFIDENTIAL").forEach { value -> SuggestionChip(onClick={ text=value },label={ Text(value,maxLines=1) },modifier=Modifier.heightIn(min=48.dp)) } }
        OutlinedTextField(text,{ text=it.take(2000) },label={ Text(if(kind=="note") "Note" else "Text") },minLines=2,maxLines=8,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Sentences),isError=text.isNotEmpty() && !valid,supportingText={ Text(if(kind=="note") "Notes support Unicode and are stored as PDF comments." else "Basic Latin characters and line breaks. Font, size and color are in Style.") })
    } },confirmButton={ TextButton(onClick={ onDone(text) },enabled=valid) { Text("Place") } },dismissButton={ TextButton(onClick=onDismiss) { Text("Cancel") } })
}

@Composable fun MarkInspector(mark:Mark,onChange:(Mark)->Unit,onDelete:()->Unit,onDismiss:()->Unit) {
    var value by remember(mark.id) { mutableStateOf(mark) }
    val valid=if(value.kind in listOf("text","stamp")) value.text.isNotBlank() && value.text.all { it=='\n' || it.code in 32..126 } else true
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=30.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("Edit ${editingTools.firstOrNull { it.first==mark.kind }?.second?.lowercase() ?: mark.kind}.",style=MaterialTheme.typography.headlineMedium)
            if(mark.kind in listOf("text","note","stamp")) OutlinedTextField(value.text,{ value=value.copy(text=it.take(2000)) },label={ Text("Text") },minLines=2,maxLines=6,modifier=Modifier.fillMaxWidth(),isError=!valid,supportingText={ if(!valid) Text(if(value.text.isBlank()) "Enter text, or delete this mark." else "Use basic Latin characters and line breaks.") })
            BrushControls(Brush(value.color,value.width,value.opacity,value.style,value.textSize,value.font),{ brush -> value=value.copy(color=brush.color,width=brush.width,opacity=brush.opacity,style=brush.style,textSize=brush.textSize,font=brush.font) },if(mark.kind=="draw") "draw" else mark.kind)
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                TextButton(onClick=onDelete,modifier=Modifier.heightIn(min=48.dp)) { Text("Delete mark",color=MaterialTheme.colorScheme.error) }
                Button(onClick={ onChange(value); onDismiss() },enabled=valid,modifier=Modifier.heightIn(min=48.dp)) { Text("Apply changes") }
            }
        }
    }
}
