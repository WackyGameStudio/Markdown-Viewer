package com.example.markdownviewer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.markdownviewer.data.ReaderPreferences
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MermaidDeviceTest {
  @Test fun actualWebViewPreservesMermaidLabelsAcrossThemes() = runBlocking<Unit> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val preferences = ReaderPreferences(app)
    val originalOptions = preferences.options()
    val folder = File(app.cacheDir, "reader-imports").apply { mkdirs() }
    val file = File.createTempFile("mermaid-verification-", ".md", folder)
    file.writeText("""
      # Mermaid 한글 검증

      ```mermaid
      flowchart TD
        A[문서 열기] --> B{파일이 있나요?}
        B -->|아니오| C[오류 안내]
        B -->|예| D[Markdown 렌더링]
        D --> E{수정되었나요?}
        E -->|예| F[새로고침]
        E -->|아니오| G[현재 문서 유지]
      ```

      ```mermaid
      flowchart LR
        H["흰색<br/>노드"]
        classDef readerWhite fill:#fff,color:#111,stroke:#333;
        class H readerWhite;
      ```
    """.trimIndent())
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
    val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
      .setDataAndType(uri, "text/markdown")
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    preferences.saveOptions(originalOptions.copy(theme = "dark"))
    try {
      ActivityScenario.launch<MainActivity>(intent).use { scenario ->
        lateinit var model: MarkdownViewerViewModel
        scenario.onActivity { model = ViewModelProvider(it)[MarkdownViewerViewModel::class.java] }
        var previousSvgId = ""
        for (theme in listOf("dark", "light")) {
          scenario.onActivity { model.updateReaderOptions(originalOptions.copy(theme = theme).toJson().toString()) }
          await {
            val result = inspect(scenario)
            result.optInt("diagrams") == 2 && result.optString("theme") == theme && result.optString("svgId") != previousSvgId
          }
          val result = inspect(scenario)
          previousSvgId = result.getString("svgId")
          Log.i("MermaidVerification", "$theme: $result")
          val labels = result.getJSONArray("labels")
          assertEquals("Every flowchart node must retain its label: $result", 8, labels.length())
          assertEquals(if (theme == "dark") "rgb(204, 204, 204)" else "rgb(51, 51, 51)", labels.getJSONObject(0).getString("color"))
          val text = (0 until labels.length()).map { labels.getJSONObject(it).getString("text") }
          assertTrue(text.containsAll(listOf("문서 열기", "파일이 있나요?", "오류 안내", "Markdown 렌더링", "수정되었나요?", "새로고침", "현재 문서 유지")))
          for (index in 0 until labels.length()) assertTrue("Label must have a rendered text box: $result", labels.getJSONObject(index).getBoolean("visible"))
          assertTrue(result.getString("edges").contains("아니오"))
          assertTrue(result.getString("edges").contains("예"))
          assertTrue("HTML line break must survive", result.getInt("lineBreaks") > 0)
          assertEquals("rgb(255, 255, 255)", result.getString("customFill"))
          assertEquals("rgb(17, 17, 17)", result.getString("customText"))
          val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
          assertTrue("Device screenshot must be available", screenshot != null)
          screenshot?.let { bitmap ->
            File(app.getExternalFilesDir(null), "mermaid-$theme.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
          }
        }
      }
    } finally {
      file.delete()
      preferences.saveOptions(originalOptions)
    }
  }

  private suspend fun await(condition: () -> Boolean) = withTimeout(45_000) { while (!condition()) delay(100) }

  private fun inspect(scenario: ActivityScenario<MainActivity>): JSONObject {
    val script = """
      (() => {
        const diagrams = [...document.querySelectorAll('.mermaid-render svg')];
        const custom = document.querySelector('.mermaid-render .node.readerWhite');
        const color = node => node ? getComputedStyle(node).color : '';
        return {
          diagrams: diagrams.length, theme: document.documentElement.dataset.theme,
          svgId: diagrams[0]?.id || '',
          labels: [...document.querySelectorAll('.mermaid-render .nodeLabel')].map(node => {
            const range = document.createRange(); range.selectNodeContents(node);
            const rect = range.getBoundingClientRect(), style = getComputedStyle(node);
            return {text: node.textContent.trim(), color: style.color, visible: rect.width > 0 && rect.height > 0 && style.display !== 'none' && style.visibility !== 'hidden'};
          }),
          edges: [...document.querySelectorAll('.mermaid-render .edgeLabel')].map(node => node.textContent).join(' '),
          lineBreaks: document.querySelectorAll('.mermaid-render br').length,
          customFill: custom?.querySelector('rect') ? getComputedStyle(custom.querySelector('rect')).fill : '',
          customText: color(custom?.querySelector('.nodeLabel'))
        };
      })()
    """.trimIndent()
    val latch = CountDownLatch(1)
    var result = "null"
    scenario.onActivity { activity ->
      val webView = findWebView(activity.window.decorView)
      if (webView == null) latch.countDown()
      else webView.evaluateJavascript(script) { value -> result = value; latch.countDown() }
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
