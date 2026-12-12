package com.myphone.dialer.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.myphone.dialer.data.PhotoNotesStore
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.system.BackgroundWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Photos on a call note: take one with the camera app or pick one from the gallery (no camera or
 * storage permission needed). Kept on the phone only.
 */
@Composable
fun CallPhotoNotesSection(
    number: String,
    callTimestampMillis: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var pendingCapturePath by rememberSaveable { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<File?>(null) }
    val photos by produceState(emptyList<File>(), number, callTimestampMillis, version) {
        value = withContext(BackgroundWork.io) { PhotoNotesStore.photosFor(context, number, callTimestampMillis) }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val file = pendingCapturePath?.let(::File)
        pendingCapturePath = null
        if (file != null) {
            scope.launch {
                withContext(Dispatchers.IO) { if (saved) PhotoNotesStore.finishCapture(file) else file.delete() }
                version++
            }
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val added = withContext(Dispatchers.IO) { PhotoNotesStore.importFrom(context, uri, number, callTimestampMillis) }
                if (added == null) Toast.makeText(context, "Couldn't add that photo", Toast.LENGTH_SHORT).show()
                version++
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth().testTag("call_photo_notes"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (photos.isEmpty()) "Photos" else "Photos (${photos.size})",
            style = SectionOverlineStyle,
            color = MaterialTheme.colorScheme.primary,
        )
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("call_photo_notes_strip")) {
                items(photos, key = { it.name }) { file ->
                    PhotoThumb(file = file, onClick = { viewing = file })
                }
            }
        }
        // Wraps to two lines at large font sizes rather than squeezing "Gallery".
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    val file = PhotoNotesStore.newPhotoFile(context, number, callTimestampMillis)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    pendingCapturePath = file.path
                    try {
                        takePicture.launch(uri)
                    } catch (_: ActivityNotFoundException) {
                        pendingCapturePath = null
                        Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.heightIn(min = 40.dp).testTag("call_photo_take"),
            ) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Camera", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
            }
            FilledTonalButton(
                onClick = {
                    runCatchingLogged {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                },
                modifier = Modifier.heightIn(min = 40.dp).testTag("call_photo_pick"),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Gallery", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
            }
        }
    }

    viewing?.let { file ->
        PhotoNoteViewer(
            file = file,
            onShare = {
                runCatchingLogged {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Share photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onDelete = {
                PhotoNotesStore.delete(file)
                viewing = null
                version++
            },
            onDismiss = { viewing = null },
        )
    }
}

@Composable
private fun PhotoThumb(file: File, onClick: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, file) {
        // BackgroundWork.io: IO on phones, inline in tests (screenshots then always show the photos).
        value = withContext(BackgroundWork.io) { PhotoNotesStore.thumbnail(file) }
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Open photo" }
            .testTag("call_photo_${file.nameWithoutExtension}"),
    ) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PhotoNoteViewer(file: File, onShare: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { PhotoNotesStore.thumbnail(file, PhotoNotesStore.MAX_EDGE_PX) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize().testTag("call_photo_viewer")) {
            Box {
                bitmap?.let {
                    Image(
                        it.asImageBitmap(),
                        contentDescription = "Photo on this call",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp).align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("call_photo_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                    Box(Modifier.weight(1f))
                    IconButton(onClick = onShare, modifier = Modifier.testTag("call_photo_share")) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share photo", tint = Color.White)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("call_photo_delete")) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete photo", tint = Color.White)
                    }
                }
            }
        }
    }
}
