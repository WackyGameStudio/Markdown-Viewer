package com.example.markdownviewer.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.DocumentNode
import java.io.File

class OfflineRepository(private val context: Context) {
  val store = OfflineStore(File(context.filesDir, "offline-index"), File(context.filesDir, "offline-content"))

  fun loadTree(id: String): DocumentNode {
    val record = requireNotNull(store.find(id))
    val entries = store.entries(id)
    val children = entries.groupBy { it.remote.path.substringBeforeLast('/', "") }
    val folders = linkedSetOf("")
    entries.forEach { entry ->
      var path = entry.remote.path.substringBeforeLast('/', "")
      while (path.isNotEmpty()) {
        folders += path
        path = path.substringBeforeLast('/', "")
      }
    }
    val subfolders = folders.filter { it.isNotEmpty() }.groupBy { it.substringBeforeLast('/', "") }
    fun folder(path: String): DocumentNode {
      val files = children[path].orEmpty().mapNotNull { entry ->
        val file = store.contentFile(id, entry)
        if (!file.isFile || file.length() != entry.remote.size) return@mapNotNull null
        DocumentNode(
          uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file,
            entry.remote.path.substringAfterLast('/')).toString(),
          name = entry.remote.path.substringAfterLast('/'), relativePath = entry.remote.path,
          kind = entry.remote.kind, sizeBytes = entry.remote.size, lastModified = entry.remote.modified,
        )
      }
      return DocumentNode(
        uri = OfflineFolderUri.build(id, path), name = if (path.isEmpty()) record.name else path.substringAfterLast('/'),
        relativePath = path, kind = DocumentKind.Folder,
        children = (subfolders[path].orEmpty().map(::folder) + files)
          .sortedWith(compareBy<DocumentNode> { !it.isFolder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
      )
    }
    return folder("")
  }
}

object OfflineFolderUri {
  fun build(id: String, path: String = ""): String =
    Uri.Builder().scheme("offline-folder").authority(id).path(path).build().toString()

  fun id(value: String): String? = runCatching {
    Uri.parse(value).takeIf { it.scheme == "offline-folder" }?.authority?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
  }.getOrNull()
}
