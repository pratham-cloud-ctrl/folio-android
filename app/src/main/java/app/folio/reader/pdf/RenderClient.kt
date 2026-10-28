package app.folio.reader.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RenderClient private constructor(private val context: Context) : Closeable {
    private lateinit var remote: IRenderer
    private var session = 0L
    private var bound = false
    private var connection: ServiceConnection? = null
    private val cache = object : LruCache<String, Bitmap>(28 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        // Compose may still display evicted bitmaps; let GC reclaim them.
    }
    var pages = 0; private set
    suspend fun isIsolated():Boolean = withContext(Dispatchers.IO) { remote.isIsolated }
    suspend fun size(page: Int): IntArray = withContext(Dispatchers.IO) { remote.pageSize(session, page) }
    suspend fun render(page: Int, width: Int): Bitmap = withContext(Dispatchers.IO) {
        val bucket = ((width + 127) / 128 * 128).coerceIn(128, 2400)
        val key = "$page:$bucket"
        cache.get(key) ?: remote.render(session, page, bucket).use { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                requireNotNull(BitmapFactory.decodeStream(input)) { "Couldn't render this page. Reopen the document to retry." }
            }
        }.also { cache.put(key, it) }
    }
    override fun close() {
        if(session != 0L) runCatching { remote.closeDocument(session) }
        session = 0
        if(bound) runCatching { connection?.let(context::unbindService) }
        bound = false
        cache.evictAll()
    }
    companion object {
        suspend fun open(context: Context, file: File): RenderClient {
            val client = RenderClient(context.applicationContext)
            try {
                suspendCancellableCoroutine<Unit> { continuation ->
                    val connection = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                            client.remote = IRenderer.Stub.asInterface(binder)
                            if(continuation.isActive) continuation.resume(Unit)
                        }
                        override fun onServiceDisconnected(name: ComponentName) = Unit
                        override fun onNullBinding(name: ComponentName) { if(continuation.isActive) continuation.resumeWithException(IllegalStateException("PDF service unavailable")) }
                    }
                    client.connection = connection
                    client.bound = client.context.bindService(Intent(client.context, RenderService::class.java), connection, Context.BIND_AUTO_CREATE)
                    if(!client.bound && continuation.isActive) continuation.resumeWithException(IllegalStateException("Couldn't start PDF renderer"))
                    continuation.invokeOnCancellation { client.close() }
                }
                withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { client.session = client.remote.openDocument(it) }
                    client.pages = client.remote.pageCount(client.session)
                }
                return client
            } catch(e: Exception) { client.close(); throw e }
        }
    }
}
