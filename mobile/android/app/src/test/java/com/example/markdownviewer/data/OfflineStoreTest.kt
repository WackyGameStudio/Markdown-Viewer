package com.example.markdownviewer.data

import com.example.markdownviewer.model.DocumentKind
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineStoreTest {
  @get:Rule val temp = TemporaryFolder()
  private fun store(space: () -> Long = { Long.MAX_VALUE }): OfflineStore =
    OfflineStore(File(temp.root, "index"), File(temp.root, "content"), space)
  private val source = OfflineSource("server-a", "location-a", "share", "notes", "identity-a")
  private fun collection(store: OfflineStore, videos: Boolean = false) = store.create("Notes", source, videos)
  private fun remote(vararg paths: String) = FakeRemote(paths.associateWith { it.toByteArray() }.toMutableMap())
  private fun text(store: OfflineStore, id: String, path: String) =
    store.contentFile(id, store.entries(id).first { it.remote.path == path }).readText()

  @Test fun syncIncludesNestedResourcesAndSkipsVideoByDefault() {
    val store = store()
    val record = collection(store)
    val remote = remote("readme.md", "images/pic.png", "site/style.css", "site/font.woff2", "clip.mp4")
    val result = store.sync(record, remote)
    assertEquals(4, result.fileCount)
    assertEquals("images/pic.png", text(store, record.id, "images/pic.png"))
    assertFalse(remote.opens.contains("clip.mp4"))
    assertEquals(OfflineStatus.Ready, store.find(record.id)!!.status)
  }

  @Test fun incrementalSyncDownloadsOnlyChangedAndNewAndKeepsRemoteDeletedFiles() {
    val store = store()
    val record = collection(store)
    val remote = remote("same.md", "change.md", "deleted.md")
    val first = store.sync(record, remote)
    remote.opens.clear()
    remote.data.remove("deleted.md")
    remote.data["change.md"] = "new content".toByteArray()
    remote.data["new.md"] = "new".toByteArray()
    val second = store.sync(first, remote)
    assertEquals(listOf("change.md", "new.md"), remote.opens)
    assertEquals(4, second.fileCount)
    assertEquals("new content", text(store, record.id, "change.md"))
    assertEquals("deleted.md", text(store, record.id, "deleted.md"))
  }

  @Test fun cancellationKeepsOldSnapshotAndRetryReusesCompletedNewFilesAcrossRestart() {
    val store = store()
    val record = collection(store)
    val remote = remote("a.md", "b.md")
    val first = store.sync(record, remote)
    remote.data["a.md"] = "new a".toByteArray()
    remote.data["b.md"] = "new b".toByteArray()
    var cancel = false
    assertThrows(CancellationException::class.java) {
      store.sync(first, remote, checkCancelled = { if (cancel) throw CancellationException() },
        onProgress = { if (it.completedFiles == 1) cancel = true })
    }
    assertEquals("a.md", text(store, record.id, "a.md"))
    assertEquals(OfflineStatus.Interrupted, store.find(record.id)!!.status)
    val restarted = store()
    restarted.recover()
    remote.opens.clear()
    restarted.sync(restarted.find(record.id)!!, remote)
    assertEquals(listOf("b.md"), remote.opens)
    assertEquals("new a", text(restarted, record.id, "a.md"))
    assertEquals("new b", text(restarted, record.id, "b.md"))
  }

  @Test fun networkFailureDoesNotPublishPartialFileAndRetryIsPossible() {
    val store = store()
    val record = collection(store)
    val remote = remote("readme.md")
    val first = store.sync(record, remote)
    remote.data["readme.md"] = "updated content".toByteArray()
    remote.failRead = true
    assertThrows(IOException::class.java) { store.sync(first, remote) }
    assertEquals("readme.md", text(store, record.id, "readme.md"))
    assertFalse(File(temp.root, "content").walkTopDown().any { it.name.endsWith(".part") })
    remote.failRead = false
    store.sync(store.find(record.id)!!, remote)
    assertEquals("updated content", text(store, record.id, "readme.md"))
  }

  @Test fun remoteChangingDuringReadIsNotPublished() {
    val store = store()
    val record = collection(store)
    val remote = remote("note.md")
    remote.changeAfterRead = true
    assertThrows(OfflineSourceChangedException::class.java) { store.sync(record, remote) }
    assertTrue(store.entries(record.id).isEmpty())
    assertEquals(OfflineStatus.Failed, store.find(record.id)!!.status)
  }

  @Test fun forceRedownloadAndMissingLocalBlobAreHandled() {
    val store = store()
    val record = collection(store)
    val remote = remote("a.md", "b.md")
    val first = store.sync(record, remote)
    remote.opens.clear()
    store.sync(first, remote)
    assertTrue(remote.opens.isEmpty())
    store.contentFile(record.id, store.entries(record.id).first()).delete()
    store.sync(first, remote)
    assertEquals(1, remote.opens.size)
    remote.opens.clear()
    store.sync(first, remote, force = true)
    assertEquals(2, remote.opens.size)
  }

  @Test fun noStorageFailsBeforeReadingAndPreservesSnapshot() {
    var space = Long.MAX_VALUE
    val store = store { space }
    val remote = remote("a.md")
    val first = store.sync(collection(store), remote)
    space = 1
    remote.data["a.md"] = "changed".toByteArray()
    remote.opens.clear()
    assertThrows(OfflineStorageFullException::class.java) { store.sync(first, remote) }
    assertTrue(remote.opens.isEmpty())
    assertEquals("a.md", text(store, first.id, "a.md"))
  }

  @Test fun sameNamesOnDifferentSourcesStaySeparateAndRemoveIsBounded() {
    val store = store()
    val a = collection(store)
    val b = store.create("Notes", source.copy(profileId = "server-b"), false)
    val c = store.create("Notes", source.copy(identity = "different-folder"), false)
    assertNotEquals(a.id, b.id)
    assertNotEquals(a.id, c.id)
    assertEquals(a.id, collection(store).id)
    store.sync(a, remote("a.md")); store.sync(b, remote("b.md"))
    store.remove(a.id)
    assertNull(store.find(a.id))
    assertEquals("b.md", text(store, b.id, "b.md"))
    assertThrows(IllegalArgumentException::class.java) { store.remove("..") }
  }

  @Test fun traversalAmbiguityAndFileFolderCollisionsAreRejected() {
    listOf("../outside.md", "/absolute.md", "a/../../b.md", "a\\b.md", "a//b.md", "./b.md", "C:/b.md", "a/ b.md").forEach { path ->
      assertThrows(IllegalArgumentException::class.java) { OfflineStore.validatePath(path) }
    }
    val store = store()
    assertThrows(IllegalArgumentException::class.java) { store.sync(collection(store), remote("A.md", "a.md")) }
    assertThrows(IllegalArgumentException::class.java) { store.sync(collection(store), remote("a.md", "a.md/b.md")) }
  }

  @Test fun videoOptInAndNonAsciiPathsSurvivePersistenceWithoutNetwork() {
    val store = store()
    val result = store.sync(collection(store, videos = true), remote("한글 문서/설명.md", "영상.mp4"))
    val restarted = store()
    restarted.recover()
    assertEquals(2, restarted.entries(result.id).size)
    assertEquals("한글 문서/설명.md", text(restarted, result.id, "한글 문서/설명.md"))
    assertTrue(restarted.find(result.id)!!.includeVideos)
  }

  @Test fun exactCopyRejectsShortAndOversizedStreams() {
    listOf(2L, 4L).forEach { expected ->
      assertThrows(OfflineSourceChangedException::class.java) {
        OfflineStore.copyExactly(ByteArrayInputStream(byteArrayOf(1, 2, 3)), java.io.ByteArrayOutputStream(), expected, {}, {})
      }
    }
  }

  private class FakeRemote(val data: MutableMap<String, ByteArray>) : OfflineRemoteSession {
    val opens = mutableListOf<String>()
    var failRead = false
    var changeAfterRead = false
    override fun list(checkCancelled: () -> Unit) = data.keys.map { path ->
      checkCancelled()
      OfflineRemoteFile(path, data[path]!!.size.toLong(), 1000,
        when (path.substringAfterLast('.')) {
          "md" -> DocumentKind.Markdown
          "png" -> DocumentKind.Image
          "mp4" -> DocumentKind.Video
          else -> DocumentKind.Resource
        })
    }
    override fun stat(file: OfflineRemoteFile) = file.copy(size = data[file.path]!!.size.toLong())
    override fun open(file: OfflineRemoteFile): java.io.InputStream {
      opens += file.path
      if (failRead) return object : java.io.InputStream() { override fun read(): Int = throw IOException("Network lost") }
      val bytes = data[file.path]!!
      if (changeAfterRead) data[file.path] = bytes + 0.toByte()
      return ByteArrayInputStream(bytes)
    }
    override fun close() = Unit
  }
}
