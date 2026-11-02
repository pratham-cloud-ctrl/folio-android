package app.folio.reader.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** A center-origin graphics-layer transform, expressed in unscaled page-box pixels. */
data class PageViewport(val scale:Float=1f,val pan:Offset=Offset.Zero) {
    /** Reapply bounds after measuring or resizing the page, without changing its zoom. */
    fun normalized(size:Size):PageViewport {
        val boundedScale=if(scale.isFinite()) scale.coerceIn(MinScale,MaxScale) else MinScale
        return PageViewport(boundedScale,boundedPan(size,boundedScale,pan.finite().x.toDouble(),pan.finite().y.toDouble()))
    }

    /**
     * Keep the page point beneath [centroid] stationary while zooming, then apply [panDelta].
     * Both gesture coordinates belong to the fixed, untransformed page box, not its graphics layer.
     */
    fun transform(size:Size,centroid:Offset,zoomFactor:Float=1f,panDelta:Offset=Offset.Zero):PageViewport {
        val current=normalized(size)
        if(!size.usable()) return current
        val factor=if(zoomFactor.isFinite() && zoomFactor>0f) zoomFactor else 1f
        val nextScale=(current.scale.toDouble()*factor).coerceIn(MinScale.toDouble(),MaxScale.toDouble()).toFloat()
        val ratio=nextScale.toDouble()/current.scale
        val centerX=size.width.toDouble()/2; val centerY=size.height.toDouble()/2
        val focalX=if(centroid.x.isFinite()) centroid.x.toDouble() else centerX
        val focalY=if(centroid.y.isFinite()) centroid.y.toDouble() else centerY
        val delta=panDelta.finite()
        val x=focalX-centerX-(focalX-centerX-current.pan.x)*ratio+delta.x
        val y=focalY-centerY-(focalY-centerY-current.pan.y)*ratio+delta.y
        return PageViewport(nextScale,boundedPan(size,nextScale,x,y))
    }

    /** Pan as far as the page allows; return the rest for a parent scroll container. */
    fun applyPan(size:Size,delta:Offset):PagePanResult {
        val current=normalized(size)
        val requested=delta.finite()
        val next=current.copy(pan=boundedPan(size,current.scale,current.pan.x.toDouble()+requested.x,current.pan.y.toDouble()+requested.y))
        val consumed=next.pan-current.pan
        return PagePanResult(next,requested-consumed)
    }

    /** Convert a fixed-box pointer position into untransformed page pixels, before normalization. */
    fun mapToPage(position:Offset,size:Size):Offset {
        if(!size.usable()) return Offset.Zero
        val current=normalized(size)
        val center=Offset(size.width/2,size.height/2)
        val point=Offset(if(position.x.isFinite()) position.x else center.x,if(position.y.isFinite()) position.y else center.y)
        return center+(point-center-current.pan)/current.scale
    }

    /** Zoom into the tapped page point, or reset an already zoomed page to its fitted state. */
    fun doubleTap(size:Size,position:Offset,targetScale:Float=2.5f):PageViewport {
        val current=normalized(size)
        if(current.scale>MinScale+.01f) return PageViewport()
        val target=if(targetScale.isFinite()) targetScale.coerceIn(MinScale,MaxScale) else 2.5f
        return current.transform(size,position,target/current.scale)
    }

    companion object {
        const val MinScale=1f
        const val MaxScale=5f
    }
}

data class PagePanResult(val viewport:PageViewport,val remaining:Offset)

private fun Offset.finite()=Offset(if(x.isFinite()) x else 0f,if(y.isFinite()) y else 0f)

private fun Size.usable()=this!=Size.Unspecified && width.isFinite() && height.isFinite() && width>0f && height>0f

private fun boundedPan(size:Size,scale:Float,x:Double,y:Double):Offset {
    if(!size.usable() || scale<=PageViewport.MinScale) return Offset.Zero
    val maxX=(size.width.toDouble()*(scale-1)/2).coerceAtMost(Float.MAX_VALUE.toDouble())
    val maxY=(size.height.toDouble()*(scale-1)/2).coerceAtMost(Float.MAX_VALUE.toDouble())
    return Offset(x.coerceIn(-maxX,maxX).toFloat(),y.coerceIn(-maxY,maxY).toFloat())
}
