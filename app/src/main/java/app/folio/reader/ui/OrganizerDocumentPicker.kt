@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.folio.reader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folio.reader.AppModel
import app.folio.reader.core.Document

@Composable fun OrganizerDocumentPicker(documents:List<Document>,model:AppModel,onDismiss:()->Unit) {
    var selected by remember { mutableStateOf<Document?>(null) }
    if(selected!=null) {
        PageOrganizerDialog(model,selected!!,onDismiss,{ onDismiss() })
        return
    }
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).padding(horizontal=24.dp)) {
            Text("Organize pages",style=MaterialTheme.typography.headlineMedium)
            Text("Choose a document. Arrange thumbnails and save a new copy.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=16.dp))
            if(documents.isEmpty()) Text("Add PDFs to your library first.")
            LazyColumn(contentPadding=PaddingValues(bottom=28.dp)) {
                items(documents,key={ it.id }) { doc -> ListItem(headlineContent={ Text(doc.name,maxLines=2,overflow=TextOverflow.Ellipsis) },supportingContent={ Text(if(doc.locked) "Password protected" else "${doc.pages} pages") },modifier=Modifier.clickable { selected=doc }) }
            }
        }
    }
}
