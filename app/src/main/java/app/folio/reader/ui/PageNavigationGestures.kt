package app.folio.reader.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job

/** Shared by pages so touching any page stops the preceding pan/zoom animation. */
class PageMotion {
    var job:Job?=null
    fun stop() { job?.cancel(); job=null }
}

/**
 * Navigation runs before the page's ink/tap handlers and the parent's scroll detector.
 * At fitted width, one finger is left entirely to the native list/pager (including fling).
 * A second finger takes over immediately, cancelling pending ink without committing it.
 */
internal fun Modifier.pageNavigationGestures(
    document:Any,page:Int,mode:String?,stylusOnly:Boolean,
    canPan:(PointerType)->Boolean,
    onStart:()->Unit,
    onPan:(Offset)->Unit,
    onTransform:(Offset,Float,Offset)->Unit,
    onEnd:(Velocity)->Unit
) = pointerInput(document,page,mode,stylusOnly) {
    awaitEachGesture {
        val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
        onStart()
        val tracker=VelocityTracker().apply { addPosition(down.uptimeMillis,down.position) }
        var captured=false
        var multitouch=false
        var accumulated=Offset.Zero
        do {
            val event=awaitPointerEvent(PointerEventPass.Initial)
            val count=event.changes.count { it.pressed }
            val delta=event.calculatePan()
            val firstCapture=!captured
            if(count>1) { captured=true; multitouch=true }
            else if(!captured && count==1 && canPan(down.type)) {
                accumulated+=delta
                captured=accumulated.getDistance()>viewConfiguration.touchSlop
            }
            if(!multitouch) event.changes.firstOrNull { it.id==down.id }?.let {
                tracker.addPosition(it.uptimeMillis,it.position)
            }
            if(captured) {
                if(count>1) onTransform(event.calculateCentroid(useCurrent=false),event.calculateZoom(),delta)
                else if(count==1) {
                    val movement=if(firstCapture && !multitouch) {
                        accumulated*(1f-viewConfiguration.touchSlop/accumulated.getDistance())
                    } else delta
                    onPan(movement)
                }
                event.changes.forEach { it.consume() }
            }
        } while(event.changes.any { it.pressed })
        if(captured) onEnd(if(multitouch) Velocity.Zero else tracker.calculateVelocity())
    }
}
