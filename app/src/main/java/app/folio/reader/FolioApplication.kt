package app.folio.reader

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class FolioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The isolated rendering process cannot access application files.
        if (!getProcessName().contains("isolated")) PDFBoxResourceLoader.init(this)
    }
}
