package com.example.markdownviewer.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.markdownviewer.R
import com.example.markdownviewer.data.OfflineCollection
import com.example.markdownviewer.data.OfflineRemoteFile
import com.example.markdownviewer.data.OfflineStatus
import com.example.markdownviewer.data.OfflineTransferState
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.DocumentNode
import com.example.markdownviewer.ui.OfflineFolderRequest
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException

@Composable
fun OfflineFolderDialog(
  request: OfflineFolderRequest,
  inspect: suspend (OfflineFolderRequest) -> List<OfflineRemoteFile>,
  onSave: (Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var files by remember(request) { mutableStateOf<List<OfflineRemoteFile>?>(null) }
  var failed by remember(request) { mutableStateOf(false) }
  var attempt by remember { mutableStateOf(0) }
  var includeVideos by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(request, attempt) {
    failed = false
    try { files = inspect(request) } catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { failed = true }
  }
  val context = LocalContext.current
  val selected = files?.filter { includeVideos || it.kind != DocumentKind.Video }.orEmpty()
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.offline_keep)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(request.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.offline_keep_help))
        when {
          failed -> {
            Text(stringResource(R.string.offline_scan_failed))
            TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.offline_retry)) }
          }
          files == null -> {
            CircularProgressIndicator()
            Text(stringResource(R.string.offline_scanning))
          }
          else -> {
            Text(stringResource(R.string.offline_estimate, selected.size,
              Formatter.formatFileSize(context, selected.sumOf { it.size })))
            if (files.orEmpty().any { it.kind == DocumentKind.Video }) {
              Row(Modifier.fillMaxWidth().clickable { includeVideos = !includeVideos }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeVideos, onCheckedChange = { includeVideos = it })
                Text(stringResource(R.string.offline_include_videos))
              }
            }
          }
        }
        Text(stringResource(R.string.offline_storage_notice), style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      TextButton(onClick = { onSave(includeVideos) }, enabled = files != null && !failed && selected.isNotEmpty()) {
        Text(stringResource(R.string.offline_save))
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.offline_cancel)) } },
  )
}

@Composable
fun DownloadFileDialog(document: DocumentNode, onSave: () -> Unit, onKeepFolder: () -> Unit, onDismiss: () -> Unit) {
  val dependent = document.kind == DocumentKind.Markdown || document.kind == DocumentKind.Html
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.offline_download)) },
    text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(document.name)
      Text(stringResource(if (dependent) R.string.offline_single_dependencies else R.string.offline_download_help))
      if (dependent) TextButton(onClick = onKeepFolder) { Text(stringResource(R.string.offline_keep_parent)) }
    } },
    confirmButton = { TextButton(onClick = onSave) { Text(stringResource(R.string.offline_choose_destination)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.offline_cancel)) } },
  )
}

@Composable
fun OfflineLibraryDialog(
  state: OfflineTransferState,
  onOpen: (OfflineCollection) -> Unit,
  onSync: (OfflineCollection, Boolean) -> Unit,
  onRemove: (OfflineCollection) -> Unit,
  onCancel: () -> Unit,
  onDismiss: () -> Unit,
) {
  var remove by remember { mutableStateOf<OfflineCollection?>(null) }
  var force by remember { mutableStateOf<OfflineCollection?>(null) }
  val context = LocalContext.current
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(Modifier.padding(16.dp).widthIn(max = 760.dp).fillMaxWidth().heightIn(max = 720.dp),
      shape = MaterialTheme.shapes.extraLarge) {
      Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(R.string.offline_library), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
          IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.offline_close)) }
        }
        Text(stringResource(R.string.offline_library_help), style = MaterialTheme.typography.bodySmall)
        if (state.busy) OfflineTransferProgress(state, onCancel, Modifier.padding(vertical = 12.dp))
        state.message?.let { Text(it, Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary) }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (state.collections.isEmpty()) item { Text(stringResource(R.string.offline_library_empty), Modifier.padding(vertical = 20.dp)) }
          items(state.collections, key = { it.id }) { record ->
            var menu by remember { mutableStateOf(false) }
            OutlinedCard(Modifier.fillMaxWidth()) {
              Column(Modifier.padding(12.dp)) {
                Text(record.name, style = MaterialTheme.typography.titleMedium)
                Text(listOf(record.source.share, record.source.path).filter(String::isNotEmpty).joinToString(" / "),
                  maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.offline_estimate, record.fileCount, Formatter.formatFileSize(context, record.sizeBytes)))
                Text(if (record.lastSync > 0) stringResource(R.string.offline_last_sync, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(record.lastSync)))
                  else stringResource(R.string.offline_not_saved_yet), style = MaterialTheme.typography.bodySmall)
                if (record.status == OfflineStatus.Interrupted || record.status == OfflineStatus.Failed) {
                  Text(stringResource(R.string.offline_retry_help), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  TextButton(onClick = { onOpen(record) }, enabled = record.lastSync > 0) { Text(stringResource(R.string.offline_open)) }
                  TextButton(onClick = { onSync(record, false) }, enabled = !state.busy) {
                    Text(stringResource(if (record.status == OfflineStatus.Interrupted || record.status == OfflineStatus.Failed) R.string.offline_retry else R.string.offline_sync_now))
                  }
                  Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    IconButton(onClick = { menu = true }, enabled = !state.busy) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.offline_more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                      DropdownMenuItem(text = { Text(stringResource(R.string.offline_force_sync)) }, onClick = { menu = false; force = record })
                      DropdownMenuItem(text = { Text(stringResource(R.string.offline_remove)) }, onClick = { menu = false; remove = record })
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
  remove?.let { record ->
    AlertDialog(onDismissRequest = { remove = null }, title = { Text(stringResource(R.string.offline_remove)) },
      text = { Text(stringResource(R.string.offline_remove_help, record.name)) },
      confirmButton = { TextButton(onClick = { onRemove(record); remove = null }) { Text(stringResource(R.string.offline_remove)) } },
      dismissButton = { TextButton(onClick = { remove = null }) { Text(stringResource(R.string.offline_cancel)) } })
  }
  force?.let { record ->
    AlertDialog(onDismissRequest = { force = null }, title = { Text(stringResource(R.string.offline_force_sync)) },
      text = { Text(stringResource(R.string.offline_force_help)) },
      confirmButton = { TextButton(onClick = { onSync(record, true); force = null }) { Text(stringResource(R.string.offline_sync_now)) } },
      dismissButton = { TextButton(onClick = { force = null }) { Text(stringResource(R.string.offline_cancel)) } })
  }
}

@Composable
fun OfflineTransferProgress(state: OfflineTransferState, onCancel: () -> Unit, modifier: Modifier = Modifier) {
  val progress = state.progress
  val context = LocalContext.current
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        Text(when {
          state.cancelling -> stringResource(R.string.offline_cancelling)
          progress.scanning -> stringResource(R.string.offline_scanning)
          else -> "${progress.completedFiles} / ${progress.totalFiles} · ${Formatter.formatFileSize(context, progress.transferredBytes)} / ${Formatter.formatFileSize(context, progress.totalBytes)}"
        }, style = MaterialTheme.typography.bodySmall)
      }
      TextButton(onClick = onCancel, enabled = !state.cancelling) { Text(stringResource(R.string.offline_cancel)) }
    }
    if (progress.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = {
      if (progress.totalBytes > 0) (progress.transferredBytes.toDouble() / progress.totalBytes).toFloat().coerceIn(0f, 1f)
      else if (progress.totalFiles > 0) progress.completedFiles.toFloat() / progress.totalFiles else 0f
    }, modifier = Modifier.fillMaxWidth())
  }
}
