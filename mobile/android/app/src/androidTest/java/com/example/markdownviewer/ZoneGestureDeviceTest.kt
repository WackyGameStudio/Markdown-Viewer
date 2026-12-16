package com.example.markdownviewer

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelProvider
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.example.markdownviewer.ui.nativeDocumentGestures
import java.util.concurrent.atomic.AtomicInteger
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.markdownviewer.data.*
import com.example.markdownviewer.model.*
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import com.example.markdownviewer.web.GestureHtmlWebView
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoneGestureDeviceTest {
  @Test fun nativeVideoSurfaceSeparatesSingleDoubleTripleTapsAndControls() = runBlocking<Unit> {
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      val triggers=CopyOnWriteArrayList<GestureTrigger>()
      val singles=AtomicInteger(); val buttons=AtomicInteger()
      var bounds=androidx.compose.ui.geometry.Rect.Zero
      scenario.onActivity { activity -> activity.setContent { MaterialTheme {
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().onGloballyPositioned { bounds=it.boundsInWindow() }
            .nativeDocumentGestures(ViewerSettings(),false,{ triggers.add(it) },"test-video",{ singles.incrementAndGet() }))
          Button(onClick={ buttons.incrementAndGet() },modifier=Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)) { Text("Playback controls") }
        }
      } } }
      await { bounds.width>0 }
      delay(500)
      fun nativeTap(x:Float,y:Float,count:Int) {
        val px=bounds.left+bounds.width*x; val py=bounds.top+bounds.height*y
        repeat(count) { val at=SystemClock.uptimeMillis(); send(at,MotionEvent.ACTION_DOWN,px,py); SystemClock.sleep(30); send(at,MotionEvent.ACTION_UP,px,py); SystemClock.sleep(90) }
      }
      nativeTap(.1f,.15f,1); await { singles.get()==1 }
      delay(650)
      nativeTap(.1f,.15f,4); delay(650)
      assertEquals(listOf(GestureTrigger.DoubleTapLeftTop),triggers.toList())
      assertEquals("A double tap must not also toggle video controls",1,singles.get())
      nativeTap(.5f,.5f,3); await { triggers.size==2 }
      assertEquals(GestureTrigger.TripleTap,triggers.last())
      delay(650)
      nativeTap(.9f,.95f,2); delay(650)
      assertEquals(2,buttons.get())
      assertEquals(2,triggers.size)
      assertEquals(1,singles.get())
    }
  }
  @Test fun nativeTouchesNavigateHistoryKeepTripleTapAndRespectReassignment() = runBlocking<Unit> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val settings = ViewerSettingsRepository(app)
    val oldBindings = settings.settings.first().gestureBindings
    settings.resetGestureBindings()
    val repository = OfflineRepository(app)
    val record = repository.store.create("Zone gesture verification", OfflineSource("test-${UUID.randomUUID()}","test","test","","gestures"),false)
    val filler=(1..70).joinToString("\n\n") { "Paragraph $it. The reading surface must scroll normally." }
    val files=mapOf("a.md" to "# Gesture A\n\n$filler", "b.md" to "# Gesture B\n\n$filler", "c.html" to "<meta name='viewport' content='width=device-width, initial-scale=1'><body style='margin:0;height:4000px;background:#eee'><h1>Gesture HTML</h1></body>")
    repository.store.sync(record,object:OfflineRemoteSession {
      override fun list(checkCancelled:()->Unit)=files.map { (path,text) -> OfflineRemoteFile(path,text.toByteArray().size.toLong(),1000,requireNotNull(SafDocumentRepository.documentKind(path))) }
      override fun stat(file:OfflineRemoteFile)=file
      override fun open(file:OfflineRemoteFile)=ByteArrayInputStream(files.getValue(file.path).toByteArray())
      override fun close()=Unit
    })
    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        lateinit var model:MarkdownViewerViewModel
        scenario.onActivity { model=ViewModelProvider(it)[MarkdownViewerViewModel::class.java]; model.openOfflineFolder(record.id) }
        await { model.state.value.rootFolder?.uri==OfflineFolderUri.build(record.id) && !model.state.value.isTreeLoading }
        val docs=model.state.value.root!!.flatten().associateBy { it.relativePath }
        suspend fun open(path:String,title:String) {
          scenario.onActivity { model.selectDocument(docs.getValue(path)) }
          await { model.state.value.toc.any { it.text==title } }
          delay(650)
        }
        open("a.md","Gesture A"); open("b.md","Gesture B")
        tap(scenario,.1f,.2f,2)
        await { model.state.value.activeDocument?.relativePath=="a.md" && model.state.value.toc.any { it.text=="Gesture A" } }
        delay(650)
        tap(scenario,.9f,.2f,2)
        await { model.state.value.activeDocument?.relativePath=="b.md" && model.state.value.toc.any { it.text=="Gesture B" } }
        delay(650)
        tap(scenario,.1f,.2f,4)
        await { model.state.value.activeDocument?.relativePath=="a.md" }
        delay(650)
        assertFalse("Four rapid taps must not toggle focus", model.state.value.isFocusMode)
        tap(scenario,.5f,.5f,3)
        await { model.state.value.isFocusMode }
        scenario.onActivity { model.exitFocusMode() }
        delay(650)
        settings.bindGesture(ViewerAction.GoBack,GestureTrigger.DoubleTapRightBottom)
        await { model.state.value.settings.gestureBindings.goBack==GestureTrigger.DoubleTapRightBottom }
        open("b.md","Gesture B")
        tap(scenario,.1f,.2f,2)
        delay(650)
        assertEquals("b.md",model.state.value.activeDocument?.relativePath)
        tap(scenario,.9f,.85f,2)
        await { model.state.value.activeDocument?.relativePath=="a.md" }
        settings.resetGestureBindings()
        scenario.onActivity { model.selectDocument(docs.getValue("c.html")) }
        await { model.state.value.activeDocument?.relativePath=="c.html" && !model.state.value.isDocumentLoading }
        delay(1500)
        tap(scenario,.1f,.2f,2,nativeHtml=true)
        await { model.state.value.activeDocument?.relativePath=="a.md" }
        assertFalse(model.state.value.isFocusMode)
      }
    } finally {
      ViewerAction.entries.forEach { settings.bindGesture(it,oldBindings[it]) }
      repository.store.remove(record.id)
      FolderPreferences(app).removeFolder(OfflineFolderUri.build(record.id))
    }
  }

  @Test fun settingsMigrationPreservesDisabledBindingsAndPersistsNewAssignments() = runBlocking<Unit> {
    val app=ApplicationProvider.getApplicationContext<Application>()
    val repo=ViewerSettingsRepository(app)
    val old=repo.settings.first().gestureBindings
    val migrated=repo.readBindings(mutablePreferencesOf(booleanPreferencesKey("gesture_triple_tap_focus") to false, booleanPreferencesKey("edge_explorer") to false))
    assertEquals(GestureTrigger.None,migrated.toggleFocus)
    assertEquals(GestureTrigger.None,migrated.toggleExplorer)
    assertEquals(GestureTrigger.DoubleTapLeftTop,migrated.goBack)
    assertEquals(GestureTrigger.DoubleTapRightTop,migrated.goForward)
    val disabled=repo.readBindings(mutablePreferencesOf(stringPreferencesKey("binding_go_back") to "none",stringPreferencesKey("binding_go_forward") to "double_tap_right_bottom"))
    assertEquals(GestureTrigger.None,disabled.goBack)
    assertEquals(GestureTrigger.DoubleTapRightBottom,disabled.goForward)
    try {
      repo.bindGesture(ViewerAction.GoBack,GestureTrigger.DoubleTapLeftMiddle)
      repo.bindGesture(ViewerAction.GoForward,GestureTrigger.None)
      val reloaded=ViewerSettingsRepository(app).settings.first().gestureBindings
      assertEquals(GestureTrigger.DoubleTapLeftMiddle,reloaded.goBack)
      assertEquals(GestureTrigger.None,reloaded.goForward)
      repo.resetGestureBindings()
      assertEquals(GestureBindings.Default,repo.settings.first().gestureBindings)
    } finally { ViewerAction.entries.forEach { repo.bindGesture(it,old[it]) } }
  }

  @Test fun scriptFreeHtmlDoubleTapsCancelZoomAndIgnoreLinksAndTextInputs() = runBlocking<Unit> {
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      val triggers=CopyOnWriteArrayList<GestureTrigger>()
      lateinit var web:GestureHtmlWebView
      scenario.onActivity { activity ->
        web=GestureHtmlWebView(activity).apply {
          settings.javaScriptEnabled=false
          settings.setSupportZoom(true); settings.builtInZoomControls=true; settings.displayZoomControls=false
          onGesture={ triggers.add(it) }
          loadDataWithBaseURL("https://example.invalid/", "<meta name='viewport' content='width=device-width,initial-scale=1'><body style='margin:0;height:2000px'><a href='#same' style='position:fixed;left:2%;top:40%;width:20%;height:15%;display:block'>Link</a><input style='position:fixed;left:78%;top:40%;width:18%;height:15%'></body>","text/html","UTF-8",null)
        }
        activity.setContentView(web)
      }
      delay(1800)
      tap(scenario,.1f,.15f,4,nativeHtml=true)
      await { triggers.size==1 }
      assertEquals(GestureTrigger.DoubleTapLeftTop,triggers.single())
      delay(650)
      scenario.onActivity { web.viewerSettings=ViewerSettings(gestureBindings=GestureBindings.Default.rebind(ViewerAction.GoBack,GestureTrigger.DoubleTapLeftMiddle).rebind(ViewerAction.GoForward,GestureTrigger.DoubleTapRightMiddle)) }
      tap(scenario,.1f,.45f,2,nativeHtml=true)
      delay(650)
      assertEquals("Link must not fire a navigation gesture",1,triggers.size)
      tap(scenario,.85f,.45f,2,nativeHtml=true)
      delay(650)
      assertEquals("Text input must not fire a navigation gesture",1,triggers.size)
      scenario.onActivity { assertFalse(web.settings.javaScriptEnabled); web.destroy() }
    }
  }

  private suspend fun await(condition:()->Boolean)=withTimeout(35_000) { while(!condition()) delay(100) }
  private fun tap(scenario:ActivityScenario<MainActivity>,x:Float,y:Float,count:Int,nativeHtml:Boolean=false) {
    val bounds=if(nativeHtml) null else js(scenario,"const r=document.querySelector('.markdown-scroll').getBoundingClientRect();return {left:r.left,top:r.top,width:r.width,height:r.height,viewport:innerWidth}")
    var px=0f; var py=0f
    scenario.onActivity { activity ->
      val view=requireNotNull(findWeb(activity.window.decorView)); val location=IntArray(2); view.getLocationOnScreen(location)
      if(bounds==null) { px=location[0]+view.width*x; py=location[1]+view.height*y }
      else { val scale=view.width/bounds.getDouble("viewport").toFloat(); px=location[0]+(bounds.getDouble("left").toFloat()+bounds.getDouble("width").toFloat()*x)*scale; py=location[1]+(bounds.getDouble("top").toFloat()+bounds.getDouble("height").toFloat()*y)*scale }
    }
    repeat(count) {
      val at=SystemClock.uptimeMillis()
      send(at,MotionEvent.ACTION_DOWN,px,py); SystemClock.sleep(30); send(at,MotionEvent.ACTION_UP,px,py); SystemClock.sleep(90)
    }
  }
  private fun send(down:Long,action:Int,x:Float,y:Float) {
    val props=arrayOf(MotionEvent.PointerProperties().apply { id=0; toolType=MotionEvent.TOOL_TYPE_FINGER })
    val coords=arrayOf(MotionEvent.PointerCoords().apply { this.x=x; this.y=y; pressure=1f; size=1f })
    val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,props,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
    check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event,true))
    event.recycle()
  }
  private fun js(scenario:ActivityScenario<MainActivity>,script:String):JSONObject {
    val latch=CountDownLatch(1); var result="null"
    scenario.onActivity { activity -> requireNotNull(findWeb(activity.window.decorView)).evaluateJavascript("(()=>{$script})()") { result=it; latch.countDown() } }
    check(latch.await(8,TimeUnit.SECONDS)); return JSONObject(result)
  }
  private fun findWeb(view:View):WebView? {
    if(view is WebView) return view
    if(view is ViewGroup) for(i in 0 until view.childCount) findWeb(view.getChildAt(i))?.let { return it }
    return null
  }
}
