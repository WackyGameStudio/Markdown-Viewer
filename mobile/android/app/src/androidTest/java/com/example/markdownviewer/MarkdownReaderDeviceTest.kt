package com.example.markdownviewer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.ClipboardManager
import androidx.core.content.FileProvider
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.markdownviewer.data.*
import com.example.markdownviewer.model.flatten
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.io.File

@RunWith(AndroidJUnit4::class)
class MarkdownReaderDeviceTest {
  @Test fun incomingSharedDocumentSupportsClipboardAutoRefreshAndPrintDialog() = runBlocking<Unit> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val folder = File(app.cacheDir, "reader-imports").apply { mkdirs() }
    val file = File.createTempFile("reader-test-", ".md", folder)
    val longText = (1..100).joinToString("\n\n") { "Print paragraph $it. This is printable Markdown content." }
    file.writeText("# Shared document\n\n```txt\nclipboard verification\n```\n\n$longText")
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
    val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
      .setDataAndType(uri, "text/markdown").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
      ActivityScenario.launch<MainActivity>(intent).use { scenario ->
        lateinit var model: MarkdownViewerViewModel
        scenario.onActivity { model = ViewModelProvider(it)[MarkdownViewerViewModel::class.java] }
        await { model.state.value.toc.any { it.text == "Shared document" } }
        js(scenario, "document.querySelector('.code-copy').click(); return ({ok:true})")
        await {
          val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "clipboard verification"
        }
        scenario.onActivity { model.updateReaderOptions(ReaderOptions(autoRefresh = true).toJson().toString()) }
        model.checkLocalDocumentChange()
        file.writeText("# Updated document\n\n$longText")
        model.checkLocalDocumentChange()
        await { model.state.value.toc.any { it.text == "Updated document" } }
        js(scenario, "window.AndroidBridge.printDocument(); return ({ok:true})")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        await { automation.rootInActiveWindow?.packageName?.toString() == "com.android.printspooler" }
        assertTrue("Print dialog must offer a destination", automation.rootInActiveWindow != null)
        automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        scenario.onActivity { model.updateReaderOptions(ReaderOptions().toJson().toString()) }
      }
    } finally { file.delete() }
  }

  @Test fun actualWebViewSupportsOutlineFragmentsHistoryRefreshSearchAndPersistence() = runBlocking<Unit> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repository = OfflineRepository(app)
    val record = repository.store.create("Markdown reader verification", OfflineSource("test-${UUID.randomUUID()}", "test", "test", "", "reader"), false)
    val filler = (1..45).joinToString("\n\n") { "Paragraph $it. Scroll verification content." }
    val files = linkedMapOf(
      "readme.md" to "Setext title\n=====\n\n> ## Quoted title\n\n[Manual](#s02) [Next](other.md#dest)\n\n\$x^2\$\n\n$filler\n\n<a id=\"s02\"></a>\n\n## Destination\n\nsearch-needle\n\n```txt\nclipboard verification\n```",
      "other.md" to "# Other document\n\n$filler\n\n<a id=\"dest\"></a>\n\n## Other destination\n\nsearch-needle",
      "legacy.md" to "# 한글 문서\n\n인코딩 검증",
    ).mapValues { (path, value) -> if (path == "legacy.md") value.toByteArray(Charset.forName("MS949")) else value.toByteArray() }
    val remote = object : OfflineRemoteSession {
      override fun list(checkCancelled: () -> Unit) = files.map { (path, bytes) -> OfflineRemoteFile(path, bytes.size.toLong(), 1000, requireNotNull(SafDocumentRepository.documentKind(path))) }
      override fun stat(file: OfflineRemoteFile) = file
      override fun open(file: OfflineRemoteFile) = ByteArrayInputStream(files.getValue(file.path))
      override fun close() = Unit
    }
    repository.store.sync(record, remote)
    var scenario: ActivityScenario<MainActivity>? = null
    val recreatedStore = ViewModelStore()
    try {
      scenario = ActivityScenario.launch(MainActivity::class.java)
      lateinit var model: MarkdownViewerViewModel
      scenario.onActivity { activity -> model = ViewModelProvider(activity)[MarkdownViewerViewModel::class.java]; model.openOfflineFolder(record.id) }
      await { model.state.value.rootFolder?.uri == OfflineFolderUri.build(record.id) && !model.state.value.isTreeLoading }
      val readme = model.state.value.root!!.flatten().first { it.relativePath == "readme.md" }
      scenario.onActivity { model.selectDocument(readme) }
      await { model.state.value.toc.map { it.text }.containsAll(listOf("Setext title", "Quoted title", "Destination")) }
      assertEquals(listOf("mdv-setext-title", "mdv-quoted-title", "mdv-destination"), model.state.value.toc.map { it.id })
      assertTrue(js(scenario, "return ({math:!!document.querySelector('.katex')})").getBoolean("math"))
      js(scenario, "document.querySelector('a[href=\"#mdv-s02\"]').click(); return ({ok:true})")
      await { js(scenario, "return ({focus:document.activeElement?.id,top:document.querySelector('.markdown-scroll')?.scrollTop})").optString("focus") == "mdv-s02" }
      val originalTop = js(scenario, "return ({top:document.querySelector('.markdown-scroll').scrollTop})").getDouble("top")
      assertTrue(originalTop > 100)
      js(scenario, "document.querySelector('a[href=\"other.md#dest\"]').click(); return ({ok:true})")
      await { model.state.value.activeDocument?.relativePath == "other.md" && model.state.value.toc.isNotEmpty() }
      await { js(scenario, "return ({focus:document.activeElement?.id})").optString("focus") == "mdv-dest" }
      scenario.onActivity { model.goBack() }
      await { model.state.value.activeDocument?.relativePath == "readme.md" && model.state.value.toc.isNotEmpty() }
      await { kotlin.math.abs(js(scenario, "return ({top:document.querySelector('.markdown-scroll')?.scrollTop})").optDouble("top") - originalTop) < 3 }
      scenario.onActivity { model.refreshFolder() }
      await { !model.state.value.isTreeLoading && !model.state.value.isDocumentLoading && model.state.value.toc.isNotEmpty() }
      assertEquals("readme.md", model.state.value.activeDocument?.relativePath)
      await { kotlin.math.abs(js(scenario, "return ({top:document.querySelector('.markdown-scroll')?.scrollTop})").optDouble("top") - originalTop) < 3 }
      scenario.onActivity { model.searchFolder("search-needle") }
      await { !model.state.value.searchRunning }
      assertEquals(setOf("readme.md", "other.md"), model.state.value.searchResults.map { it.document.relativePath }.toSet())
      scenario.onActivity { model.toggleReadingBookmark("readme.md", "mdv-destination", "Destination") }
      assertTrue(ReaderPreferences(app).bookmarks().any { it.path == "readme.md" && it.fragment == "mdv-destination" })
      val legacy = model.state.value.root!!.flatten().first { it.relativePath == "legacy.md" }
      scenario.onActivity { model.selectDocument(legacy) }
      await { model.state.value.markdown.contains("한글 문서") }
      scenario.onActivity { model.goBack() }
      await { model.state.value.activeDocument?.relativePath == "readme.md" && model.state.value.toc.isNotEmpty() }
      await { ReaderPreferences(app).viewStates()[readme.uri]?.let { JSONObject(it).optDouble("scrollTop") > 100 } == true }
      lateinit var recreated: MarkdownViewerViewModel
      InstrumentationRegistry.getInstrumentation().runOnMainSync { recreated = MarkdownViewerViewModel(app); recreatedStore.put("reader", recreated) }
      await { recreated.state.value.activeDocument?.relativePath == "readme.md" && !recreated.state.value.isDocumentLoading }
      assertTrue(JSONObject(requireNotNull(recreated.state.value.viewState)).getDouble("scrollTop") > 100)
    } finally {
      InstrumentationRegistry.getInstrumentation().runOnMainSync { recreatedStore.clear() }
      scenario?.close()
      repository.store.remove(record.id)
      FolderPreferences(app).removeFolder(OfflineFolderUri.build(record.id))
      ReaderPreferences(app).bookmarks().filter { it.folderUri == OfflineFolderUri.build(record.id) }.forEach { ReaderPreferences(app).toggleBookmark(it) }
    }
  }

  private suspend fun await(condition: () -> Boolean) = withTimeout(45_000) { while (!condition()) delay(100) }

  private fun js(scenario: ActivityScenario<MainActivity>, script: String): JSONObject {
    val latch = CountDownLatch(1)
    var result = "null"
    scenario.onActivity { activity ->
      val webView = findWebView(activity.window.decorView)
      if (webView == null) latch.countDown() else webView.evaluateJavascript("(()=>{$script})()") { value -> result = value; latch.countDown() }
    }
    check(latch.await(8, TimeUnit.SECONDS)) { "WebView callback timed out" }
    return runCatching { JSONObject(result) }.getOrElse { JSONObject() }
  }

  private fun findWebView(view: View): WebView? {
    if (view is WebView) return view
    if (view is ViewGroup) for (index in 0 until view.childCount) findWebView(view.getChildAt(index))?.let { return it }
    return null
  }
}
