package app.folio.reader.pdf

import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.util.Matrix
import java.io.File

/**
 * Internal, unencrypted snapshot for native rasterization/printing on Android versions that omit
 * some annotation types. The source remains editable and encrypted as supplied. This is not the
 * ordinary Save-copy operation and is never an authorization to bypass document permissions.
 */
fun PdfEngine.flattenedReadingCopy(file:File,password:String="",hideFolio:Boolean=false,forPrinting:Boolean=false):File {
    val output=output()
    try {
        load(file,password).use { doc ->
            doc.pages.forEach { page ->
                val retained=mutableListOf<PDAnnotation>()
                val annotations=page.annotations.toList()
                annotations.forEach annotationLoop@ { annotation ->
                    if(hideFolio && FolioAnnotations.isFolio(annotation)) return@annotationLoop
                    val visible=!annotation.isHidden && !annotation.isInvisible && annotation.subtype!="Popup" &&
                        if(forPrinting) annotation.isPrinted else !annotation.isNoView
                    if(!visible) { retained+=annotation; return@annotationLoop }
                    // Never replace an existing appearance. Build only when a supported object lacks one.
                    var appearance=annotation.normalAppearanceStream
                    if(appearance==null && annotation.subtype!="Link") {
                        runCatching { annotation.constructAppearances(doc) }
                        appearance=annotation.normalAppearanceStream
                    }
                    val stream=appearance
                    val rectangle=annotation.rectangle
                    val box=stream?.getBBox()
                    if(stream==null || rectangle==null || box==null || rectangle.width<=0 || rectangle.height<=0) { retained+=annotation; return@annotationLoop }
                    val matrix=stream.matrix
                    val corners=listOf(
                        matrix.transformPoint(box.lowerLeftX,box.lowerLeftY),matrix.transformPoint(box.upperRightX,box.lowerLeftY),
                        matrix.transformPoint(box.lowerLeftX,box.upperRightY),matrix.transformPoint(box.upperRightX,box.upperRightY)
                    )
                    val left=corners.minOf { it.x }; val bottom=corners.minOf { it.y }
                    val width=corners.maxOf { it.x }-left; val height=corners.maxOf { it.y }-bottom
                    if(!listOf(left,bottom,width,height).all(Float::isFinite) || width<=0 || height<=0) { retained+=annotation; return@annotationLoop }
                    val sx=rectangle.width/width; val sy=rectangle.height/height
                    if(!sx.isFinite() || !sy.isFinite()) { retained+=annotation; return@annotationLoop }
                    PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true).use { content ->
                        content.saveGraphicsState()
                        // /Rect maps the AP's matrix-transformed /BBox. drawForm applies /Matrix itself.
                        content.transform(Matrix(sx,0f,0f,sy,rectangle.lowerLeftX-left*sx,rectangle.lowerLeftY-bottom*sy))
                        content.drawForm(stream)
                        content.restoreGraphicsState()
                    }
                }
                page.annotations=retained
            }
            doc.isAllSecurityToBeRemoved=true
            doc.save(output)
        }
        return output
    } catch(error:Throwable) { output.delete(); throw error }
}
