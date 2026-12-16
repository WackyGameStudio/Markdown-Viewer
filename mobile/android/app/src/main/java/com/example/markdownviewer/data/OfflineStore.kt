package com.example.markdownviewer.data

import com.example.markdownviewer.model.DocumentKind
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException

/** No credentials or SMB sockets are persisted in this store. */
data class OfflineSource(
  val profileId: String,
  val locationId: String,
  val share: String,
  val path: String,
  val identity: String,
)

enum class OfflineStatus { Ready, Running, Interrupted, Failed }

data class OfflineCollection(
  val id: String,
  val name: String,
  val source: OfflineSource,
  val includeVideos: Boolean = false,
  val lastSync: Long = 0,
  val fileCount: Int = 0,
  val sizeBytes: Long = 0,
  val status: OfflineStatus = OfflineStatus.Ready,
)

data class OfflineRemoteFile(
  val path: String,
  val size: Long,
  val modified: Long,
  val kind: DocumentKind,
)

data class OfflineEntry(val remote: OfflineRemoteFile, val blob: String)

interface OfflineRemoteSession : Closeable {
  fun list(checkCancelled: () -> Unit): List<OfflineRemoteFile>
  fun stat(file: OfflineRemoteFile): OfflineRemoteFile
  fun open(file: OfflineRemoteFile): InputStream
}

data class OfflineProgress(
  val fileName: String = "",
  val completedFiles: Int = 0,
  val totalFiles: Int = 0,
  val transferredBytes: Long = 0,
  val totalBytes: Long = 0,
  val scanning: Boolean = true,
)

class OfflineSourceChangedException : IOException("The source changed during transfer")
class OfflineStorageFullException : IOException("Not enough device storage")

/**
 * Immutable content objects + an atomic manifest swap keep the last complete snapshot readable.
 * A separate checkpoint retains completed downloads across cancellation/process death. Partial
 * files are never published. One writer is enforced by OfflineTransfers, not by a long-held lock,
 * so readers can continue using the previous snapshot while a network read is blocked.
 */
class OfflineStore(
  private val indexRoot: File,
  private val contentRoot: File,
  private val availableSpace: () -> Long = { contentRoot.usableSpace },
) {
  init {
    check(indexRoot.mkdirs() || indexRoot.isDirectory)
    check(contentRoot.mkdirs() || contentRoot.isDirectory)
  }

  fun collections(): List<OfflineCollection> =
    indexRoot.listFiles().orEmpty().filter { it.isDirectory && ID.matches(it.name) }
      .mapNotNull { directory ->
        runCatching { readCollection(File(directory, "record")) }.getOrNull()
          ?.takeIf { it.id == directory.name }
      }.sortedWith(compareByDescending<OfflineCollection> { it.lastSync }.thenBy { it.name })

  fun find(id: String): OfflineCollection? =
    if (!ID.matches(id)) null else runCatching { readCollection(File(directory(id), "record")) }.getOrNull()

  fun create(name: String, source: OfflineSource, includeVideos: Boolean): OfflineCollection {
    val id = digest(source.profileId + "\u0000" + source.identity)
    val existing = find(id)
    val record = existing?.copy(includeVideos = includeVideos)
      ?: OfflineCollection(id, name, source, includeVideos)
    save(record)
    return record
  }

  fun entries(id: String): List<OfflineEntry> = readEntries(File(directory(id), "snapshot"))

  fun markStatus(id: String, status: OfflineStatus) { find(id)?.let { save(it.copy(status = status)) } }

  fun contentFile(id: String, entry: OfflineEntry): File {
    require(ID.matches(id) && BLOB.matches(entry.blob))
    return File(File(contentRoot, id), entry.blob)
  }

  /** Called once, before any reader or transfer is created in a new app process. */
  fun recover() {
    collections().forEach { record ->
      if (record.status == OfflineStatus.Running) save(record.copy(status = OfflineStatus.Interrupted))
      // Do not collect on an unreadable manifest: preserve potentially recoverable user data.
      val referenced = runCatching {
        (entries(record.id) + readEntries(File(directory(record.id), "pending"))).map { it.blob }.toSet()
      }.getOrNull() ?: return@forEach
      File(contentRoot, record.id).listFiles().orEmpty().forEach { file ->
        if (file.isFile && (BLOB.matches(file.name) || file.name.endsWith(".part")) && file.name !in referenced) {
          file.delete()
        }
      }
    }
  }

  fun sync(
    collection: OfflineCollection,
    remote: OfflineRemoteSession,
    force: Boolean = false,
    checkCancelled: () -> Unit = {},
    onProgress: (OfflineProgress) -> Unit = {},
  ): OfflineCollection {
    save(collection.copy(status = OfflineStatus.Running))
    var checkpoint: Map<String, OfflineEntry>? = null
    try {
      checkCancelled()
      onProgress(OfflineProgress())
      val files = remote.list(checkCancelled).filter { collection.includeVideos || it.kind != DocumentKind.Video }
      validateFiles(files)
      val current = entries(collection.id).associateBy { it.remote.path }
      val pending = readEntries(File(directory(collection.id), "pending")).associateBy { it.remote.path }
      // Remote deletion is intentionally NOT propagated. Old local documents remain available.
      val next = current.toMutableMap()
      checkpoint = next
      validateFiles((current.mapValues { it.value.remote } + files.associateBy { it.path }).values.toList())
      fun reusable(entry: OfflineEntry?, file: OfflineRemoteFile): Boolean =
        !force && file.modified > 0 && entry?.remote == file &&
          contentFile(collection.id, entry).let { it.isFile && it.length() == file.size }
      val downloads = files.filter { !reusable(pending[it.path], it) && !reusable(current[it.path], it) }
      val totalBytes = downloads.fold(0L) { sum, file -> Math.addExact(sum, file.size) }
      if (totalBytes > availableSpace() - STORAGE_RESERVE) throw OfflineStorageFullException()
      var transferred = 0L
      files.forEachIndexed { index, file ->
        checkCancelled()
        val cached = pending[file.path]?.takeIf { reusable(it, file) }
          ?: current[file.path]?.takeIf { reusable(it, file) }
        val progress = OfflineProgress(file.path, index, files.size, transferred, totalBytes, false)
        onProgress(progress)
        val entry = cached ?: run {
          if (remote.stat(file) != file) throw OfflineSourceChangedException()
          val extension = file.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it.matches(Regex("[a-z0-9]{1,12}")) }?.let { ".$it" }.orEmpty()
          val blob = UUID.randomUUID().toString() + extension
          val entry = OfflineEntry(file, blob)
          val target = contentFile(collection.id, entry)
          check(target.parentFile!!.mkdirs() || target.parentFile!!.isDirectory)
          val part = File(target.parentFile, "$blob.part")
          try {
            remote.open(file).use { input ->
              FileOutputStream(part).use { output ->
                copyExactly(input, output, file.size, checkCancelled) { count ->
                  if (availableSpace() < STORAGE_RESERVE) throw OfflineStorageFullException()
                  onProgress(progress.copy(transferredBytes = transferred + count))
                }
                output.fd.sync()
              }
            }
            if (remote.stat(file) != file) throw OfflineSourceChangedException()
            checkCancelled()
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
          } finally {
            part.delete()
          }
          transferred += file.size
          entry
        }
        next[file.path] = entry
        // Bound manifest IO for large folders; cancellation also flushes the latest checkpoint.
        if (index % 16 == 0 || index == files.lastIndex) {
          writeEntries(File(directory(collection.id), "pending"), next.values.toList())
        }
        onProgress(progress.copy(completedFiles = index + 1, transferredBytes = transferred))
      }
      checkCancelled()
      // Include checkpoints only after revalidating them against this run's listing.
      writeEntries(File(directory(collection.id), "snapshot"), next.values.toList())
      val completed = collection.copy(
        lastSync = System.currentTimeMillis(), fileCount = next.size,
        sizeBytes = next.values.sumOf { it.remote.size }, status = OfflineStatus.Ready,
      )
      save(completed)
      File(directory(collection.id), "pending").delete()
      return completed
    } catch (failure: Exception) {
      checkpoint?.let { runCatching { writeEntries(File(directory(collection.id), "pending"), it.values.toList()) } }
      runCatching {
        save(collection.copy(status = if (failure is CancellationException) OfflineStatus.Interrupted else OfflineStatus.Failed))
      }
      throw failure
    }
  }

  /** Exact collection IDs only; this never touches SAF destinations or the remote server. */
  fun remove(id: String) {
    require(ID.matches(id))
    val metadata = directory(id).canonicalFile
    val contents = File(contentRoot, id).canonicalFile
    require(metadata.parentFile == indexRoot.canonicalFile && contents.parentFile == contentRoot.canonicalFile)
    check(!contents.exists() || contents.deleteRecursively())
    check(!metadata.exists() || metadata.deleteRecursively())
  }

  private fun directory(id: String): File {
    require(ID.matches(id))
    return File(indexRoot, id)
  }

  private fun save(record: OfflineCollection) = atomicWrite(File(directory(record.id), "record")) { out ->
    out.writeInt(VERSION)
    with(record) {
      out.writeUTF(id); out.writeUTF(name)
      with(source) {
        out.writeUTF(profileId); out.writeUTF(locationId); out.writeUTF(share)
        out.writeUTF(path); out.writeUTF(identity)
      }
      out.writeBoolean(includeVideos); out.writeLong(lastSync); out.writeInt(fileCount)
      out.writeLong(sizeBytes); out.writeUTF(status.name)
    }
  }

  private fun readCollection(file: File): OfflineCollection = DataInputStream(file.inputStream().buffered()).use { input ->
    require(input.readInt() == VERSION)
    OfflineCollection(
      input.readUTF(), input.readUTF(),
      OfflineSource(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF()),
      input.readBoolean(), input.readLong(), input.readInt(), input.readLong(),
      OfflineStatus.valueOf(input.readUTF()),
    )
  }

  private fun writeEntries(file: File, entries: List<OfflineEntry>) = atomicWrite(file) { out ->
    out.writeInt(VERSION); out.writeInt(entries.size)
    entries.forEach { entry ->
      with(entry.remote) {
        out.writeUTF(path); out.writeLong(size); out.writeLong(modified); out.writeUTF(kind.name)
      }
      out.writeUTF(entry.blob)
    }
  }

  private fun readEntries(file: File): List<OfflineEntry> {
    if (!file.exists()) return emptyList()
    return DataInputStream(file.inputStream().buffered()).use { input ->
      require(input.readInt() == VERSION)
      val count = input.readInt()
      require(count in 0..MAX_FILES)
      List(count) {
        val remote = OfflineRemoteFile(input.readUTF(), input.readLong(), input.readLong(), DocumentKind.valueOf(input.readUTF()))
        validatePath(remote.path)
        val blob = input.readUTF().also { require(BLOB.matches(it)) }
        OfflineEntry(remote, blob)
      }
    }
  }

  private fun atomicWrite(file: File, writer: (DataOutputStream) -> Unit) {
    check(file.parentFile!!.mkdirs() || file.parentFile!!.isDirectory)
    val temp = File(file.parentFile, file.name + ".tmp")
    try {
      FileOutputStream(temp).use { stream ->
        val output = DataOutputStream(stream.buffered())
        writer(output)
        output.flush()
        stream.fd.sync()
      }
      Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
      temp.delete()
    }
  }

  companion object {
    private const val VERSION = 1
    private const val MAX_FILES = 50_000
    private const val STORAGE_RESERVE = 16L * 1024 * 1024
    private val ID = Regex("[a-f0-9]{64}")
    private val BLOB = Regex("[a-f0-9-]{36}(\\.[a-z0-9]{1,12})?")

    fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
      .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun validatePath(path: String) {
      require(path.isNotEmpty() && path.length <= 4096 && '\\' !in path && ':' !in path)
      require(path.none { it.isISOControl() })
      require(path.split('/').all { it.isNotEmpty() && it != "." && it != ".." && it == it.trim() })
    }

    private fun validateFiles(files: List<OfflineRemoteFile>) {
      require(files.size <= MAX_FILES)
      val paths = mutableSetOf<String>()
      files.forEach {
        validatePath(it.path)
        require(it.size >= 0 && it.kind != DocumentKind.Folder)
        // Viewer path lookup is case-insensitive. Refuse ambiguous files instead of mixing them.
        require(paths.add(it.path.lowercase(Locale.ROOT))) { "Ambiguous file names" }
      }
      files.forEach { file ->
        var parent = file.path.substringBeforeLast('/', "")
        while (parent.isNotEmpty()) {
          require(parent.lowercase(Locale.ROOT) !in paths) { "File/folder collision" }
          parent = parent.substringBeforeLast('/', "")
        }
      }
    }

    fun copyExactly(
      input: InputStream, output: java.io.OutputStream, expectedSize: Long,
      checkCancelled: () -> Unit, onBytes: (Long) -> Unit,
    ) {
      require(expectedSize >= 0)
      val buffer = ByteArray(256 * 1024)
      var count = 0L
      while (true) {
        checkCancelled()
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        if (read > expectedSize - count) throw OfflineSourceChangedException()
        output.write(buffer, 0, read)
        count += read
        onBytes(count)
      }
      if (count != expectedSize) throw OfflineSourceChangedException()
      checkCancelled()
    }
  }
}
