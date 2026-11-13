package app.folio.reader.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.InterruptedIOException
import java.io.StringWriter
import java.text.Normalizer
import java.util.regex.Pattern
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Rectangle in the displayed CropBox, after /Rotate, with a top-left origin and values 0..1. */
data class PdfTextRect(val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val width:Float get()=right-left
    val height:Float get()=bottom-top
    fun union(other:PdfTextRect)=PdfTextRect(min(left,other.left),min(top,other.top),max(right,other.right),max(bottom,other.bottom))
    fun contains(x:Float,y:Float)=x in left..right && y in top..bottom
    internal fun clipped():PdfTextRect? {
        if(!listOf(left,top,right,bottom).all(Float::isFinite)) return null
        val result=PdfTextRect(min(left,right).coerceIn(0f,1f),min(top,bottom).coerceIn(0f,1f),max(left,right).coerceIn(0f,1f),max(top,bottom).coerceIn(0f,1f))
        return result.takeIf { it.width>0f && it.height>0f }
    }
}

/** UTF-16 offsets into [PdfTextPage.text]. A glyph can represent a ligature or normalized word. */
data class PdfTextGlyph(val text:String,val start:Int,val end:Int,val bounds:PdfTextRect,val line:Int,val precise:Boolean=true)
data class PdfTextLine(val text:String,val start:Int,val end:Int,val bounds:PdfTextRect)
data class PdfTextWord(val text:String,val start:Int,val end:Int,val bounds:PdfTextRect)
data class PdfTextMatch(val page:Int,val start:Int,val end:Int,val text:String,val snippet:String,val rects:List<PdfTextRect>)
data class PdfTextSelection(val text:String,val rects:List<PdfTextRect>)

/** Immutable, page-local index. No document, font, password or bitmap is retained. */
data class PdfTextPage(val page:Int,val text:String,val glyphs:List<PdfTextGlyph>,val lines:List<PdfTextLine>,val words:List<PdfTextWord>,val displayWidth:Float,val displayHeight:Float) {
    fun rectsForRange(start:Int,end:Int):List<PdfTextRect> {
        if(end<=start) return emptyList()
        var low=0; var high=glyphs.size
        while(low<high) { val middle=(low+high)/2; if(glyphs[middle].end<=start) low=middle+1 else high=middle }
        val selected=mutableListOf<PdfTextGlyph>()
        while(low<glyphs.size && glyphs[low].start<end) { selected+=glyphs[low]; low++ }
        return lineRects(selected)
    }

    /** Hit-test an actual extracted word; whitespace and the outside of the page return null. */
    fun wordAt(x:Float,y:Float):PdfTextSelection? {
        if(!x.isFinite() || !y.isFinite() || x !in 0f..1f || y !in 0f..1f) return null
        val word=words.filter { it.bounds.contains(x,y) }.minByOrNull { it.bounds.width*it.bounds.height } ?: return null
        return PdfTextSelection(word.text,rectsForRange(word.start,word.end))
    }

    /** Literal search; whitespace may span extracted line breaks. Results are individual occurrences. */
    fun find(query:String,caseSensitive:Boolean=false,wholeWord:Boolean=false,maxMatches:Int=500):List<PdfTextMatch> {
        require(maxMatches in 1..5000) { "Choose between 1 and 5,000 search results." }
        val clean=query.trim()
        if(clean.isEmpty()) return emptyList()
        require(clean.length<=256) { "Keep the search under 257 characters." }
        val expression=clean.split(Regex("\\s+")).joinToString("\\s+") { Pattern.quote(it) }
        val flags=if(caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        val matcher=Pattern.compile(expression,flags).matcher(text)
        val matches=mutableListOf<PdfTextMatch>()
        while(matches.size<maxMatches && matcher.find()) {
            val start=matcher.start(); val end=matcher.end()
            if(wholeWord && (wordBefore(text,start) || wordAfter(text,end))) continue
            val rects=rectsForRange(start,end)
            if(rects.isNotEmpty()) matches+=PdfTextMatch(page,start,end,text.substring(start,end),snippet(text,start,end),rects)
        }
        return matches
    }

    /** Select glyph centers inside a rectangle; the result contains extracted PDF text, not OCR. */
    fun select(rect:PdfTextRect):PdfTextSelection {
        val area=rect.clipped() ?: return PdfTextSelection("",emptyList())
        val selected=glyphs.filter { glyph ->
            val box=glyph.bounds
            area.contains((box.left+box.right)/2,(box.top+box.bottom)/2)
        }
        if(selected.isEmpty()) return PdfTextSelection("",emptyList())
        val result=StringBuilder()
        var previous:PdfTextGlyph?=null
        selected.forEach { glyph ->
            val before=previous
            if(before!=null) {
                if(before.line!=glyph.line) result.append('\n')
                else if(before.end<glyph.start) {
                    val gap=text.substring(before.end,glyph.start)
                    result.append(if(gap.all(Char::isWhitespace)) gap else " ")
                }
            }
            result.append(glyph.text)
            previous=glyph
        }
        return PdfTextSelection(result.toString().trim(),lineRects(selected))
    }
}

/**
 * Extract one page on a worker thread. [checkCancelled] can call a captured coroutine context's
 * ensureActive(); it is invoked throughout extraction, not only between pages.
 */
fun PdfEngine.textIndex(file:File,page:Int,password:String="",checkCancelled:()->Unit={}):PdfTextPage = load(file,password).use { document ->
    requireExtraction(document)
    require(page in 0 until document.numberOfPages) { "This page is outside the document." }
    indexPage(document,page,checkCancelled)
}

/** Opens the protected source once and keeps at most one page index plus the bounded matches. */
fun PdfEngine.searchText(file:File,query:String,password:String="",caseSensitive:Boolean=false,wholeWord:Boolean=false,maxMatches:Int=500,checkCancelled:()->Unit={}):List<PdfTextMatch> {
    require(maxMatches in 1..5000) { "Choose between 1 and 5,000 search results." }
    require(query.trim().length<=256) { "Keep the search under 257 characters." }
    if(query.isBlank()) return emptyList()
    return load(file,password).use { document ->
        requireExtraction(document)
        require(document.numberOfPages<=2500) { "Text search supports documents up to 2,500 pages." }
        val matches=mutableListOf<PdfTextMatch>()
        var characters=0L
        for(page in 0 until document.numberOfPages) {
            ensureTextActive(checkCancelled)
            val index=indexPage(document,page,checkCancelled)
            characters+=index.text.length
            require(characters<=8_000_000) { "This document is too large for text search." }
            matches+=index.find(query,caseSensitive,wholeWord,maxMatches-matches.size)
            if(matches.size>=maxMatches) break
        }
        matches
    }
}

private fun requireExtraction(document:PDDocument) {
    check(document.currentAccessPermission.canExtractContent()) { "The document owner disabled text extraction." }
}

private fun indexPage(document:PDDocument,page:Int,checkCancelled:()->Unit):PdfTextPage {
    ensureTextActive(checkCancelled)
    val stripper=PositionStripper(document.getPage(page),checkCancelled).apply { startPage=page+1; endPage=page+1 }
    stripper.writeText(document,StringWriter())
    return stripper.result(page)
}

private fun ensureTextActive(checkCancelled:()->Unit) {
    checkCancelled()
    if(Thread.currentThread().isInterrupted) throw InterruptedIOException("Text extraction was interrupted.")
}

/** PDFBox supplies crop-relative unrotated matrices; direction-adjusted X/Y discard /Rotate. */
private class PositionStripper(page:PDPage,private val checkCancelled:()->Unit):PDFTextStripper() {
    private val cropWidth=page.cropBox.width
    private val cropHeight=page.cropBox.height
    private val rotation=(page.rotation%360+360)%360
    private val content=StringBuilder()
    private val glyphs=mutableListOf<PdfTextGlyph>()
    private var line=0
    private var seen=0
    private var rawCharacters=0L

    init {
        require(cropWidth.isFinite() && cropHeight.isFinite() && cropWidth>0f && cropHeight>0f) { "This page has invalid dimensions." }
        require(rotation in listOf(0,90,180,270)) { "Text selection requires a standard page rotation." }
        sortByPosition=true
        setShouldSeparateByBeads(false)
        wordSeparator=" "
        lineSeparator="\n"
        paragraphStart=""; paragraphEnd=""; pageStart=""; pageEnd=""; articleStart=""; articleEnd=""
    }

    override fun processTextPosition(position:TextPosition) {
        seen++; rawCharacters+=position.unicode.orEmpty().length
        if(seen%128==0) ensureTextActive(checkCancelled)
        require(seen<=50_000 && rawCharacters<=100_000) { "This page is too complex for text selection (50,000 glyphs / 100,000 characters)." }
        if(glyphBounds(position)!=null) super.processTextPosition(position)
    }

    override fun writeString(text:String,positions:MutableList<TextPosition>) {
        ensureTextActive(checkCancelled)
        if(text.isEmpty()) return
        require(content.length+text.length<=100_000) { "This page has too much text to select." }
        val pieces=positions.mapNotNull { position ->
            glyphBounds(position)?.let { box -> Normalizer.normalize(position.unicode.orEmpty(),Normalizer.Form.NFKC) to box }
        }
        if(pieces.isEmpty()) return
        val start=content.length
        content.append(text)
        if(pieces.joinToString("") { it.first }==text) {
            var offset=start
            pieces.forEach { (value,box) ->
                if(value.isNotEmpty()) glyphs+=PdfTextGlyph(value,offset,offset+value.length,box,line)
                offset+=value.length
            }
        } else {
            // Bidirectional reordering or unusual Unicode mappings can change character order.
            // Preserve the stripper's actual word and mark its entire box instead of guessing.
            glyphs+=PdfTextGlyph(text,start,content.length,pieces.map { it.second }.reduce(PdfTextRect::union),line,precise=false)
        }
    }

    override fun writeWordSeparator() { separator(' ') }
    override fun writeLineSeparator() { separator('\n') }
    override fun writeParagraphSeparator() { separator('\n') }
    override fun writeParagraphStart() = Unit
    override fun writeParagraphEnd() = Unit

    private fun separator(value:Char) {
        if(value=='\n') line++
        if(content.isNotEmpty() && content.last()!=value && (value=='\n' || !content.last().isWhitespace())) {
            require(content.length<100_000) { "This page has too much text to select." }
            content.append(value)
        }
    }

    fun result(page:Int):PdfTextPage {
        val text=content.toString().trimEnd()
        val finalGlyphs=glyphs.mapNotNull { glyph ->
            if(glyph.start>=text.length) null
            else if(glyph.end>text.length) glyph.copy(text=text.substring(glyph.start),end=text.length)
            else glyph
        }
        val lines=finalGlyphs.groupBy { it.line }.values.map { group ->
            val start=group.first().start; val end=group.last().end
            PdfTextLine(text.substring(start,end),start,end,group.map { it.bounds }.reduce(PdfTextRect::union))
        }
        var glyphIndex=0
        val words=Regex("\\S+").findAll(text).mapNotNull { match ->
            val start=match.range.first; val end=match.range.last+1
            while(glyphIndex<finalGlyphs.size && finalGlyphs[glyphIndex].end<=start) glyphIndex++
            var next=glyphIndex
            val boxes=mutableListOf<PdfTextRect>()
            while(next<finalGlyphs.size && finalGlyphs[next].start<end) { boxes+=finalGlyphs[next].bounds; next++ }
            if(boxes.isEmpty()) null else PdfTextWord(match.value,start,end,boxes.reduce(PdfTextRect::union))
        }.toList()
        return PdfTextPage(page,text,finalGlyphs,lines,words,if(rotation%180==0) cropWidth else cropHeight,if(rotation%180==0) cropHeight else cropWidth)
    }

    private fun glyphBounds(position:TextPosition):PdfTextRect? {
        val matrix=position.textMatrix
        val x=matrix.translateX; val y=matrix.translateY
        val endX=position.endX; val endY=position.endY
        val upX=matrix.shearX; val upY=matrix.scaleY
        val magnitude=hypot(upX,upY)
        val height=position.heightDir
        if(!listOf(x,y,endX,endY,upX,upY,magnitude,height).all(Float::isFinite) || magnitude<=0f || height<=0f) return null
        // TextPosition's maximum height is an extraction metric, not an exact font outline.
        // Include a modest descender allowance while retaining the real baseline/advance.
        val dx=upX/magnitude*height; val dy=upY/magnitude*height
        val corners=listOf(
            displayed(x-dx*.2f,y-dy*.2f),displayed(endX-dx*.2f,endY-dy*.2f),
            displayed(x+dx,y+dy),displayed(endX+dx,endY+dy)
        )
        val raw=PdfTextRect(corners.minOf { it.first },corners.minOf { it.second },corners.maxOf { it.first },corners.maxOf { it.second })
        // Off-crop text is not selectable; partially visible glyphs are clipped to the page.
        if(raw.right<=0f || raw.bottom<=0f || raw.left>=1f || raw.top>=1f) return null
        return raw.clipped()
    }

    private fun displayed(x:Float,y:Float):Pair<Float,Float> = when(rotation) {
        90 -> y/cropHeight to x/cropWidth
        180 -> 1-x/cropWidth to y/cropHeight
        270 -> 1-y/cropHeight to 1-x/cropWidth
        else -> x/cropWidth to 1-y/cropHeight
    }
}

private fun lineRects(glyphs:List<PdfTextGlyph>):List<PdfTextRect> = glyphs.groupBy { it.line }.values.map { group -> group.map { it.bounds }.reduce(PdfTextRect::union) }

private fun wordBefore(text:String,index:Int)=index>0 && isWordCodePoint(text.codePointBefore(index))
private fun wordAfter(text:String,index:Int)=index<text.length && isWordCodePoint(text.codePointAt(index))
private fun isWordCodePoint(code:Int):Boolean = Character.isLetterOrDigit(code) || Character.getType(code) in listOf(
    Character.NON_SPACING_MARK.toInt(),Character.COMBINING_SPACING_MARK.toInt(),Character.ENCLOSING_MARK.toInt(),Character.CONNECTOR_PUNCTUATION.toInt()
)

private fun snippet(text:String,start:Int,end:Int):String {
    var from=(start-55).coerceAtLeast(0)
    var to=(end+75).coerceAtMost(text.length)
    if(from>0 && Character.isLowSurrogate(text[from])) from--
    if(to<text.length && to>0 && Character.isHighSurrogate(text[to-1])) to++
    return (if(from>0) "…" else "")+text.substring(from,to).replace(Regex("\\s+")," ").trim()+(if(to<text.length) "…" else "")
}
