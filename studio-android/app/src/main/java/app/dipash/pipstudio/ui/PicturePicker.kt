package app.dipash.pipstudio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.Studio

/** Choose a picture for a scene: the built-in Sci-Loops pictures, or one from the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PicturePicker(studio: Studio, projectId: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val fromPhone = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching { studio.store.importPicture(projectId, uri) }.onSuccess(onPick)
    }
    val loader = studio.pictures(projectId)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a picture") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("From your phone", Modifier.fillMaxWidth()) {
                    fromPhone.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                Text("Sci-Loops pictures", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (pic in studio.library) {
                        val bmp = remember(pic.ref) { loader.get(pic.ref, 320, 180)?.asImageBitmap() }
                        Column(Modifier.width(132.dp).clip(RoundedCornerShape(12.dp)).background(Raised).clickable { onPick(pic.ref) }.padding(4.dp)) {
                            if (bmp != null) Image(bmp, pic.label, Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop)
                            Hint(pic.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
