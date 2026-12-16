package com.example.markdownviewer.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.example.markdownviewer.R
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OfflineTransferState(
  val collections: List<OfflineCollection> = emptyList(),
  val busy: Boolean = false,
  val title: String = "",
  val collectionId: String? = null,
  val progress: OfflineProgress = OfflineProgress(),
  val message: String? = null,
  val cancelling: Boolean = false,
)

/** Process-scoped ownership keeps a transfer alive across rotation and activity recreation. */
class OfflineTransfers private constructor(private val context: Context) {
  val repository = OfflineRepository(context)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mutableState = MutableStateFlow(OfflineTransferState())
  val state = mutableState.asStateFlow()
  private val occupied = AtomicBoolean(false)
  private val cancelled = AtomicBoolean(false)
  private val downloadPreferences = context.getSharedPreferences("offline_download", Context.MODE_PRIVATE)
  @Volatile private var pending: TransferRequest? = null
  private val initialized = scope.launch {
    runCatching {
      repository.store.recover()
      cleanupExport()
      reload()
    }.onFailure { mutableState.update { it.copy(message = text(R.string.offline_open_failed)) } }
  }

  private data class TransferRequest(
    val token: String = UUID.randomUUID().toString(),
    val config: SmbConnectionConfig,
    val collection: OfflineCollection? = null,
    val file: OfflineRemoteFile? = null,
    val destination: Uri? = null,
    val force: Boolean = false,
  )

  fun startSync(config: SmbConnectionConfig, record: OfflineCollection, force: Boolean = false) =
    start(TransferRequest(config = config, collection = record, force = force))

  fun startDownload(config: SmbConnectionConfig, file: OfflineRemoteFile, destination: Uri) =
    start(TransferRequest(config = config, file = file, destination = destination))

  private fun start(request: TransferRequest) {
    check(occupied.compareAndSet(false, true)) { text(R.string.offline_busy) }
    cancelled.set(false)
    pending = request
    mutableState.update { it.copy(
      busy = true, title = request.collection?.name ?: request.file!!.path.substringAfterLast('/'),
      collectionId = request.collection?.id, progress = OfflineProgress(), message = null, cancelling = false,
    ) }
    try {
      ContextCompat.startForegroundService(context, Intent(context, OfflineTransferService::class.java)
        .putExtra(OfflineTransferService.TOKEN, request.token))
    } catch (failure: Exception) {
      pending = null
      occupied.set(false)
      mutableState.update { it.copy(busy = false, message = text(R.string.offline_start_failed)) }
      throw failure
    }
  }

  fun cancel(token: String? = null) {
    if (token != null && token != pending?.token) return
    if (!occupied.get()) return
    cancelled.set(true)
    mutableState.update { it.copy(cancelling = true) }
  }

  fun owns(token: String?): Boolean = token != null && token == pending?.token

  suspend fun run(token: String, notify: (OfflineTransferState) -> Unit) = withContext(Dispatchers.IO) {
    val request = pending?.takeIf { it.token == token } ?: return@withContext
    var lastNotification = 0L
    var lastUiProgress = 0L
    val checkCancelled = { if (cancelled.get()) throw CancellationException("Transfer cancelled") }
    val progress: (OfflineProgress) -> Unit = { value ->
      val now = android.os.SystemClock.elapsedRealtime()
      if (now - lastUiProgress >= 150 || value.completedFiles != mutableState.value.progress.completedFiles || value.scanning) {
        lastUiProgress = now
        mutableState.update { it.copy(progress = value) }
      }
      if (now - lastNotification >= 1000) {
        lastNotification = now
        runCatching { notify(mutableState.value) }
      }
    }
    try {
      initialized.join()
      request.destination?.let {
        check(downloadPreferences.edit().putString("destination", it.toString()).commit())
      }
      checkCancelled()
      request.collection?.let { repository.store.markStatus(it.id, OfflineStatus.Running); reload() }
      SmbDocumentRepository(context).openOfflineSession(request.config).use { remote ->
        if (request.collection != null) {
          repository.store.sync(request.collection, remote, request.force, checkCancelled, progress)
        } else {
          download(request, remote, checkCancelled, progress)
        }
      }
      mutableState.update { it.copy(message = text(if (request.collection != null) R.string.offline_sync_done else R.string.offline_download_done)) }
    } catch (failure: Exception) {
      request.collection?.let {
        runCatching { repository.store.markStatus(it.id,
          if (failure is CancellationException) OfflineStatus.Interrupted else OfflineStatus.Failed) }
      }
      val message = when (failure) {
        is CancellationException -> R.string.offline_cancelled
        is OfflineStorageFullException -> R.string.offline_storage_full
        is OfflineSourceChangedException -> R.string.offline_source_changed
        else -> R.string.offline_failed
      }
      mutableState.update { it.copy(message = text(message)) }
    } finally {
      if (request.destination != null) cleanupExport()
      reload()
    }
  }

  /** Release ownership on the main thread only after the old service has stopped foreground work. */
  fun finish(token: String) {
    if (!owns(token)) return
    pending = null // Drop ephemeral passwords as soon as the operation ends.
    occupied.set(false)
    mutableState.update { it.copy(busy = false, cancelling = false) }
  }

  fun failToStart(token: String) {
    if (!owns(token)) return
    pending?.destination?.let { uri -> scope.launch {
      runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
      releaseDownloadPermission(uri)
    } }
    mutableState.update { it.copy(message = text(R.string.offline_start_failed)) }
    finish(token)
  }

  private fun download(
    request: TransferRequest, remote: OfflineRemoteSession,
    checkCancelled: () -> Unit, progress: (OfflineProgress) -> Unit,
  ) {
    val destination = requireNotNull(request.destination)
    val file = remote.stat(requireNotNull(request.file))
    val temp = File(context.filesDir, "offline-export.part")
    if (file.size > context.filesDir.usableSpace - 16L * 1024 * 1024) throw OfflineStorageFullException()
    val initial = OfflineProgress(file.path, 0, 1, 0, file.size, false)
    remote.open(file).use { input ->
      FileOutputStream(temp).use { output ->
        OfflineStore.copyExactly(input, output, file.size, checkCancelled) { progress(initial.copy(transferredBytes = it)) }
        output.fd.sync()
      }
    }
    if (remote.stat(file) != file) throw OfflineSourceChangedException()
    checkCancelled()
    // Only a fully downloaded file is exported. The URI was freshly created by ACTION_CREATE_DOCUMENT.
    temp.inputStream().use { input ->
      requireNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { output ->
        OfflineStore.copyExactly(input, output, file.size, checkCancelled) { }
      }
    }
    check(downloadPreferences.edit().remove("destination").commit())
    progress(initial.copy(completedFiles = 1, transferredBytes = file.size))
    releaseDownloadPermission(destination)
  }

  private fun cleanupExport() {
    downloadPreferences.getString("destination", null)?.let { value ->
      val uri = Uri.parse(value)
      runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
      releaseDownloadPermission(uri)
      downloadPreferences.edit().remove("destination").commit()
    }
    File(context.filesDir, "offline-export.part").delete()
  }

  private fun releaseDownloadPermission(uri: Uri) {
    runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
  }

  suspend fun create(name: String, source: OfflineSource, includeVideos: Boolean): OfflineCollection = withContext(Dispatchers.IO) {
    initialized.join()
    check(!occupied.get()) { text(R.string.offline_busy) }
    repository.store.create(name, source, includeVideos).also { reload() }
  }

  suspend fun remove(id: String) = withContext(Dispatchers.IO) {
    initialized.join()
    check(occupied.compareAndSet(false, true)) { text(R.string.offline_busy) }
    try { repository.store.remove(id); reload() } finally { occupied.set(false) }
  }

  fun clearMessage() = mutableState.update { it.copy(message = null) }
  private fun reload() = mutableState.update { it.copy(collections = repository.store.collections()) }
  private fun text(id: Int) = AppLanguagePreferences.localizedContext(context).getString(id)

  companion object {
    // The singleton holds applicationContext only, never an Activity or its localized wrapper.
    @SuppressLint("StaticFieldLeak")
    @Volatile private var instance: OfflineTransfers? = null
    fun get(context: Context): OfflineTransfers = instance ?: synchronized(this) {
      instance ?: OfflineTransfers(context.applicationContext).also { instance = it }
    }
  }
}
