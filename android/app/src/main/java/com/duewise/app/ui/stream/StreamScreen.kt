package com.duewise.app.ui.stream

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.duewise.app.data.model.StreamItemDto
import com.duewise.app.domain.relativeTime
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenFile: (String, Boolean) -> Unit,
) {
    var message by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<Uri?>(null) }
    var deleting by remember { mutableStateOf<StreamItemDto?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) attachment = uri }

    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refreshAll, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ScreenHeader(
                    title = "Stream",
                    subtitle = "Drop a thought, image, or document here and pick it up on any signed-in device.",
                    eyebrow = "Your private drop zone",
                    action = { Icon(Icons.Rounded.Radio, null, tint = DuewiseTheme.colors.brandStrong) },
                )
            }
            item {
                DuewiseCard {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.saving,
                            placeholder = { Text("Write something you want available later…") },
                            minLines = 3,
                            maxLines = 7,
                            shape = RoundedCornerShape(14.dp),
                            colors = duewiseTextFieldColors(),
                            supportingText = {
                                Text(
                                    "${message.length} / 5000",
                                    color = if (message.length > 5000) DuewiseTheme.colors.danger else DuewiseTheme.colors.muted,
                                )
                            },
                        )
                        attachment?.let { uri ->
                            val mime = androidx.compose.ui.platform.LocalContext.current.contentResolver.getType(uri).orEmpty()
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (mime.startsWith("image/")) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Selected stream attachment",
                                        modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(14.dp)).background(DuewiseTheme.colors.panel),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (mime.startsWith("image/")) Icons.Rounded.Image else Icons.Rounded.Description, null, tint = DuewiseTheme.colors.brandStrong)
                                    Text("Attachment selected", modifier = Modifier.weight(1f).padding(horizontal = 8.dp), color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.bodyMedium)
                                    IconButton(onClick = { attachment = null }, enabled = !state.saving, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.DeleteOutline, "Remove attachment") }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton("Attach", icon = Icons.Rounded.AttachFile, enabled = !state.saving, onClick = { picker.launch("*/*") })
                            Spacer(Modifier.weight(1f))
                            PrimaryButton(
                                text = if (state.uploading) "Uploading…" else "Send",
                                icon = Icons.Rounded.Send,
                                loading = state.saving && !state.uploading,
                                enabled = !state.uploading && message.length <= 5000 && (message.isNotBlank() || attachment != null),
                                onClick = {
                                    viewModel.sendStream(message, attachment) {
                                        message = ""
                                        attachment = null
                                    }
                                },
                            )
                        }
                    }
                }
            }
            if (state.stream.isEmpty()) {
                item {
                    DuewiseCard {
                        EmptyState(
                            title = "The stream is ready",
                            body = "Your first message or drop will stay here across sessions and devices.",
                            icon = Icons.Rounded.Radio,
                        )
                    }
                }
            } else {
                items(state.stream, key = { it.id }) { streamItem ->
                    StreamCard(
                        item = streamItem,
                        state = state,
                        viewModel = viewModel,
                        onOpenFile = onOpenFile,
                        onDelete = { deleting = streamItem },
                    )
                }
            }
        }
    }
    deleting?.let { item ->
        ConfirmDialog(
            title = "Delete this stream item?",
            body = "The message${item.fileName?.let { " and its attachment" }.orEmpty()} will be permanently removed.",
            busy = state.saving,
            onDismiss = { deleting = null },
            onConfirm = { viewModel.delete(com.duewise.app.data.model.ResourceKind.STREAM, item.id) { deleting = null } },
        )
    }
}

@Composable
private fun StreamCard(
    item: StreamItemDto,
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenFile: (String, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val image = item.contentType?.startsWith("image/") == true || Regex("\\.(png|jpe?g|gif|webp|avif|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(item.fileName.orEmpty())
    DuewiseCard {
        Column {
            if (image && !item.storagePath.isNullOrBlank()) {
                StoredImage(
                    storagePath = item.storagePath,
                    signedUrls = state.signedUrls,
                    onRequestUrl = viewModel::requestSignedUrl,
                    contentDescription = item.fileName ?: "Stream image",
                    modifier = Modifier.fillMaxWidth().height(240.dp).clickable { onOpenFile(item.storagePath.orEmpty(), false) },
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(relativeTime(item.createdAt), PillTone.NEUTRAL, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.weight(1f))
                    if (!item.message.isNullOrBlank()) {
                        IconButton(onClick = { clipboard.setText(AnnotatedString(item.message.orEmpty())) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy message", modifier = Modifier.size(18.dp), tint = DuewiseTheme.colors.muted)
                        }
                    }
                    IconButton(onClick = onDelete, enabled = !state.saving, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete stream item", modifier = Modifier.size(20.dp), tint = DuewiseTheme.colors.danger)
                    }
                }
                item.message?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = DuewiseTheme.colors.ink) }
                item.storagePath?.takeIf { it.isNotBlank() }?.let { path ->
                    Column(
                        Modifier.fillMaxWidth().background(DuewiseTheme.colors.panel, RoundedCornerShape(14.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Icon(if (image) Icons.Rounded.Image else Icons.Rounded.Description, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(22.dp))
                            Text(item.fileName ?: "Attachment", color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton("Open", icon = Icons.Rounded.OpenInNew, onClick = { onOpenFile(path, false) })
                            SecondaryButton("Download", icon = Icons.Rounded.Download, onClick = { onOpenFile(path, true) })
                        }
                    }
                }
            }
        }
    }
}
