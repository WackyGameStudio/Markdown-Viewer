package com.example.markdownviewer

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.markdownviewer.data.ViewerSettingsRepository
import com.example.markdownviewer.data.ViewerSettingKey
import com.example.markdownviewer.model.ScreenAwakeMode
import com.example.markdownviewer.model.ScreenAwakePolicy
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import com.example.markdownviewer.ui.ScreenAwakeController
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PenRemoteDeviceTest {
  @Test fun penDeviceKeysScrollBothWaysWithoutRepeatsAndSurviveRecreation() = runBlocking<Unit> {
    val deviceId = InputDevice.getDeviceIds().firstOrNull {
      val device = InputDevice.getDevice(it)
      device?.vendorId == 0x17ef && device.productId == 0x61a1
    }
    assumeTrue("Connect Lenovo Tab Pen Pro for this device-specific test", deviceId != null)
    val app = ApplicationProvider.getApplicationContext<Application>()
    val settings = ViewerSettingsRepository(app)
    val old = settings.settings.first()
    val folder = File(app.cacheDir, "reader-imports").apply { mkdirs() }
    val file = File.createTempFile("pen-test-", ".md", folder)
    file.writeText("# Pen scroll verification\n\n" + (1..100).joinToString("\n\n") { "Paragraph $it. Remote reading in both directions." })
    try {
      settings.set(ViewerSettingKey.PenRemoteScrolling, true)
      settings.setScreenAwakeMode(ScreenAwakeMode.Always)
      val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
      val intent = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(uri, "text/markdown")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      ActivityScenario.launch<MainActivity>(intent).use { scenario ->
        lateinit var model: MarkdownViewerViewModel
        scenario.onActivity { model = ViewModelProvider(it)[MarkdownViewerViewModel::class.java] }
        await { model.state.value.toc.any { it.text == "Pen scroll verification" } }
        delay(400)
        fun key(code: Int, repeated: Boolean = false) {
          scenario.onActivity { activity ->
            val at = SystemClock.uptimeMillis()
            assertTrue(activity.window.callback.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, code, 0, 0, deviceId!!, 240, 0, InputDevice.SOURCE_KEYBOARD)))
            if (repeated) assertTrue(activity.window.callback.dispatchKeyEvent(KeyEvent(at, at + 10, KeyEvent.ACTION_DOWN, code, 1, 0, deviceId, 240, 0, InputDevice.SOURCE_KEYBOARD)))
            assertTrue(activity.window.callback.dispatchKeyEvent(KeyEvent(at, at + 20, KeyEvent.ACTION_UP, code, 0, 0, deviceId, 240, 0, InputDevice.SOURCE_KEYBOARD)))
          }
        }
        val height = js(scenario, "return {height:document.querySelector('.markdown-scroll').clientHeight}").getDouble("height")
        fun position() = js(scenario, "return {top:document.querySelector('.markdown-scroll').scrollTop}").getDouble("top")
        val start = position()
        key(612, repeated = true); delay(350)
        assertEquals(start + height * 0.5, position(), 3.0)
        key(613); delay(350)
        assertEquals(start, position(), 3.0)
        key(612); key(612); delay(350)
        assertEquals(start + height, position(), 3.0)
        js(scenario, "const i=document.createElement('input'); document.body.append(i); i.focus(); return {ok:true}")
        val beforeInput = position(); key(612); delay(350)
        assertEquals(beforeInput, position(), 3.0)
        js(scenario, "document.body.lastElementChild.remove(); return {ok:true}")
        scenario.recreate()
        delay(900)
        val afterRecreation = position()
        key(612); delay(350)
        assertTrue("The new WebView must receive pen input", position() > afterRecreation)
        key(613); delay(350)
        assertEquals(afterRecreation, position(), 3.0)
        scenario.onActivity { activity ->
          assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        }
        settings.setScreenAwakeMode(ScreenAwakeMode.System)
        await { model.state.value.settings.screenAwakeMode == ScreenAwakeMode.System }
        delay(200)
        scenario.onActivity { activity ->
          assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        settings.set(ViewerSettingKey.PenRemoteScrolling, false)
        await { !model.state.value.settings.penRemoteScrolling }
        delay(200)
        val disabledTop = position()
        scenario.onActivity { activity ->
          val at = SystemClock.uptimeMillis()
          activity.window.callback.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, 612, 0, 0, deviceId!!, 240, 0, InputDevice.SOURCE_KEYBOARD))
          activity.window.callback.dispatchKeyEvent(KeyEvent(at, at + 20, KeyEvent.ACTION_UP, 612, 0, 0, deviceId, 240, 0, InputDevice.SOURCE_KEYBOARD))
        }
        delay(350); assertEquals(disabledTop, position(), 3.0)
      }
    } finally {
      settings.set(ViewerSettingKey.PenRemoteScrolling, old.penRemoteScrolling)
      settings.setScreenAwakeMode(old.screenAwakeMode)
      file.delete()
    }
  }

  @Test fun idleDeadlineReleasesWindowFlagAndVideoOwnersDoNotClobberAlwaysOn() = runBlocking<Unit> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val settings = ViewerSettingsRepository(app)
    val old = settings.settings.first().screenAwakeMode
    settings.setScreenAwakeMode(ScreenAwakeMode.System)
    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        delay(500)
        lateinit var controller: ScreenAwakeController
        scenario.onActivity { activity ->
          val now = SystemClock.elapsedRealtime()
          val policy = ScreenAwakePolicy(now)
          policy.setMode(ScreenAwakeMode.OneMinute, now)
          policy.interact(now - 59_800)
          controller = ScreenAwakeController(policy)
          controller.attach(activity.window); controller.resume(false)
          assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        }
        try {
          delay(500)
          scenario.onActivity { activity ->
            assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.setMode(ScreenAwakeMode.Always)
            val video = Any(); controller.video(video, true); controller.video(video, false)
            assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
            controller.pause()
            assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          }
        } finally { scenario.onActivity { controller.close() } }
      }
    } finally { settings.setScreenAwakeMode(old) }
  }

  private suspend fun await(condition: () -> Boolean) = withTimeout(25_000) { while (!condition()) delay(100) }
  private fun js(scenario: ActivityScenario<MainActivity>, script: String): JSONObject {
    val latch = CountDownLatch(1); var result = "null"
    scenario.onActivity { activity ->
      requireNotNull(findWeb(activity.window.decorView)).evaluateJavascript("(()=>{$script})()") { result = it; latch.countDown() }
    }
    check(latch.await(8, TimeUnit.SECONDS)); return JSONObject(result)
  }
  private fun findWeb(view: View): WebView? {
    if (view is WebView) return view
    if (view is ViewGroup) for (i in 0 until view.childCount) findWeb(view.getChildAt(i))?.let { return it }
    return null
  }
}
