package app.folio.reader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.folio.reader.ui.*

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private var incoming by mutableStateOf<Uri?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        if(savedInstanceState==null) receive(intent)
        else incoming=savedInstanceState.getString("pendingPdf")?.let(Uri::parse)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            // A Share/Open With intent can arrive while another operation is finishing.
            // Keep it pending rather than dropping it when runTask is busy.
            LaunchedEffect(incoming,state.ready,state.busy) { if(state.ready && state.busy==null) incoming?.let { model.import(listOf(it)); incoming=null } }
            FolioTheme(state.settings.theme) { FolioApp(model,state) }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); receive(intent) }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putString("pendingPdf",incoming?.toString())
        super.onSaveInstanceState(outState)
    }
    @Suppress("DEPRECATION")
    private fun receive(intent: Intent?) {
        incoming=when(intent?.action) { Intent.ACTION_VIEW -> intent.data; Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM); else -> null }
    }
}
