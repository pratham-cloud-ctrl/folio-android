package app.folio.reader.ui

import android.content.Context
import android.os.*
import android.print.*
import java.io.File
import java.util.concurrent.Executors

fun printPdf(context:Context,file:File,name:String,onFinished:()->Unit = {}) {
    val manager=context.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print(name,object:PrintDocumentAdapter() {
        val worker=Executors.newSingleThreadExecutor()
        val main=Handler(Looper.getMainLooper())
        override fun onLayout(oldAttributes:PrintAttributes?,newAttributes:PrintAttributes?,cancellationSignal:CancellationSignal,callback:LayoutResultCallback,extras:Bundle?) {
            if(cancellationSignal.isCanceled) callback.onLayoutCancelled()
            else callback.onLayoutFinished(PrintDocumentInfo.Builder("$name.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(),oldAttributes!=newAttributes)
        }
        override fun onWrite(pages:Array<out PageRange>,destination:ParcelFileDescriptor,cancellationSignal:CancellationSignal,callback:WriteResultCallback) {
            worker.execute {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out -> file.inputStream().use { input ->
                        val buffer=ByteArray(65536)
                        while(true) { if(cancellationSignal.isCanceled) break; val count=input.read(buffer); if(count<0) break; out.write(buffer,0,count) }
                    } }
                    main.post { if(cancellationSignal.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                } catch(e:Exception) { main.post { callback.onWriteFailed("Couldn't prepare this PDF for printing.") } }
            }
        }
        override fun onFinish() { worker.shutdown(); onFinished(); super.onFinish() }
    },null)
}
