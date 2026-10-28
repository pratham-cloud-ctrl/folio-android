package app.folio.reader.pdf

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Native PDF parsing runs without app file access or network permissions. */
class RenderService : Service() {
    private val lock = Any()
    private val documents = mutableMapOf<Long, PdfRenderer>()
    private var nextId = 0L
    private val worker = Executors.newSingleThreadExecutor()
    private val binder = object : IRenderer.Stub() {
        override fun isIsolated() = android.os.Process.isIsolated()
        override fun openDocument(descriptor: ParcelFileDescriptor): Long = synchronized(lock) {
            check(documents.size < 8) { "Too many documents open" }
            val renderer = try { PdfRenderer(descriptor) } catch(e: Exception) { descriptor.close(); throw e }
            (++nextId).also { documents[it] = renderer }
        }
        override fun pageCount(session: Long) = synchronized(lock) { requireNotNull(documents[session]).pageCount }
        override fun pageSize(session: Long, page: Int) = synchronized(lock) {
            requireNotNull(documents[session]).openPage(page).use { intArrayOf(it.width, it.height) }
        }
        override fun render(session: Long, page: Int, requestedWidth: Int): ParcelFileDescriptor {
            val pipe = ParcelFileDescriptor.createReliablePipe()
            worker.execute {
                try {
                    val bitmap = synchronized(lock) {
                        requireNotNull(documents[session]).openPage(page).use { source ->
                            val ratio = source.height.toFloat() / source.width
                            val width = requestedWidth.coerceIn(64, 2400).coerceAtMost(kotlin.math.sqrt(6_000_000.0 / ratio).toInt())
                            Bitmap.createBitmap(width, (width * ratio).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                                it.eraseColor(Color.WHITE)
                                source.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                    try { ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    finally { bitmap.recycle() }
                } catch(e: Exception) { runCatching { pipe[1].closeWithError(e.message ?: "Rendering failed") } }
            }
            return pipe[0]
        }
        override fun closeDocument(session: Long) { synchronized(lock) { documents.remove(session)?.close() } }
    }
    override fun onBind(intent: Intent): IBinder = binder
    override fun onDestroy() {
        worker.shutdownNow()
        synchronized(lock) { documents.values.forEach { runCatching { it.close() } }; documents.clear() }
        super.onDestroy()
    }
}
