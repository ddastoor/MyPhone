package com.myphone.dialer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.search.NumberSearchMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** "Use as contact photo": choose whose photo this becomes. */
@Composable
fun ContactPhotoPickDialog(
    photo: File,
    contacts: List<PhoneContact>,
    onPick: (PhoneContact) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val bitmap by produceState<Bitmap?>(null, photo) {
        value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(photo.path) }.getOrNull() }
    }
    val matches = remember(query, contacts) {
        val q = NumberSearchMatcher.foldForTextSearch(query.trim())
        contacts
            .filter { !it.isLocalOnly }
            .filter { c ->
                q.isEmpty() ||
                    NumberSearchMatcher.foldForTextSearch(c.displayName).contains(q) ||
                    c.nicknames.any { NumberSearchMatcher.foldForTextSearch(it).contains(q) }
            }
            .sortedBy { it.displayName.lowercase() }
            .take(60)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("contact_photo_dialog"),
        title = { Text("Set as contact photo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                bitmap?.let {
                    Image(
                        it.asImageBitmap(),
                        contentDescription = "New contact photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .align(Alignment.CenterHorizontally)
                            .testTag("contact_photo_preview"),
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search contacts") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_photo_search"),
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(matches, key = { it.id }) { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { onPick(contact) }
                                .padding(vertical = 4.dp)
                                .testTag("contact_photo_pick_${contact.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContactAvatar(displayName = contact.displayName, number = contact.primaryNumber, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                contact.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("contact_photo_cancel")) { Text("Cancel") } },
    )
}
