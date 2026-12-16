package com.example.markdownviewer

import android.content.Context
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.markdownviewer.data.*
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.flatten
import java.io.ByteArrayInputStream
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineRepositoryDeviceTest {
  @Test fun localSnapshotReopensWithRelativeMarkdownHtmlAndExternalUrisWithoutSmb() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = OfflineRepository(context)
    val record = repository.store.create("Offline verification",
      OfflineSource("test-${UUID.randomUUID()}", "test", "test", "", "isolated"), false)
    val files = linkedMapOf(
      "notes/readme.md" to "# Offline\n![image](../images/icon.svg)\n[HTML](../site/index.html)",
      "images/icon.svg" to "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"16\" height=\"16\"><rect width=\"16\" height=\"16\" fill=\"green\"/></svg>",
      "site/index.html" to "<link rel=\"stylesheet\" href=\"style.css\"><h1>Offline HTML</h1>",
      "site/style.css" to "h1 { color: green; }",
      "test.pdf" to "%PDF-1.4\n%%EOF",
    )
    try {
      val remote = object : OfflineRemoteSession {
        override fun list(checkCancelled: () -> Unit) = files.map { (path, value) ->
          OfflineRemoteFile(path, value.toByteArray().size.toLong(), 1000, requireNotNull(SafDocumentRepository.documentKind(path)))
        }
        override fun stat(file: OfflineRemoteFile) = file
        override fun open(file: OfflineRemoteFile) = ByteArrayInputStream(files.getValue(file.path).toByteArray())
        override fun close() = Unit
      }
      repository.store.sync(record, remote)
      remote.close()
      // New repository, no remote adapter: local opens must be fully independent of the server.
      val reopened = OfflineRepository(context)
      val tree = reopened.loadTree(record.id)
      val nodes = tree.flatten().associateBy { it.relativePath }
      val markdown = SafDocumentRepository(context).readMarkdown(nodes.getValue("notes/readme.md").uri)
      assertTrue(markdown.contains("# Offline"))
      val imagePath = SafDocumentRepository.normalizeReference("notes/readme.md", "../images/icon.svg")
      assertEquals("images/icon.svg", imagePath)
      context.contentResolver.openInputStream(nodes.getValue(imagePath!!).uri.toUri())!!.bufferedReader().use {
        assertTrue(it.readText().contains("<svg"))
      }
      val stylePath = SafDocumentRepository.normalizeReference("site/index.html", "style.css")
      assertEquals(DocumentKind.Resource, nodes.getValue(stylePath!!).kind)
      assertTrue(nodes.values.filterNot { it.isFolder }.all { it.uri.startsWith("content://") })
      val pdf = nodes.getValue("test.pdf")
      SafDocumentRepository(context).openStream(pdf.uri, 1024, true)!!.use { stream ->
        assertEquals("%PDF-", String(ByteArray(5).also { assertEquals(5, stream.read(it)) }))
      }
    } finally { repository.store.remove(record.id) }
  }

  @Test fun realSmbFilesCanBeDownloadedAndReadBackOffline() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val config = SmbConnectionPreferences(context).connections().firstOrNull()
    assumeNotNull(config)
    val repository = OfflineRepository(context)
    val record = repository.store.create("SMB offline verification",
      OfflineSource("test-${UUID.randomUUID()}", "test", "test", "", "real-smb"), false)
    try {
      SmbDocumentRepository(context).openOfflineSession(requireNotNull(config)).use { session ->
        val selected = session.list {}.filter { it.size in 1..(2 * 1024 * 1024) && it.kind != DocumentKind.Video }.take(3)
        assertTrue("No small supported files were found on the saved SMB location", selected.isNotEmpty())
        val limited = object : OfflineRemoteSession by session {
          override fun list(checkCancelled: () -> Unit) = selected
        }
        val result = repository.store.sync(record, limited)
        assertEquals(selected.size, result.fileCount)
      }
      val local = OfflineRepository(context).loadTree(record.id).flatten().filterNot { it.isFolder }.toList()
      assertTrue(local.isNotEmpty())
      local.forEach { document ->
        context.contentResolver.openInputStream(document.uri.toUri())!!.use { assertTrue(it.read() >= 0) }
      }
    } finally { repository.store.remove(record.id) }
  }
}
