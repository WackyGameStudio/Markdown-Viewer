package com.example.markdownviewer.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.ViewModel
import com.example.markdownviewer.model.PenRemoteInput
import com.example.markdownviewer.model.ScreenAwakeMode
import com.example.markdownviewer.model.ScreenAwakePolicy

val LocalReaderControls = staticCompositionLocalOf<ReaderControls?> { null }
val LocalScreenAwake = staticCompositionLocalOf<ScreenAwakeController?> { null }

class ReaderControls {
  var enabled = true
  var canScroll: () -> Boolean = { false }
  private var owner: Any? = null
  private var scroll: (Int) -> Unit = {}
  private val input = PenRemoteInput()

  fun attach(owner: Any, scroll: (Int) -> Unit) { this.owner = owner; this.scroll = scroll }
  fun detach(owner: Any) { if (this.owner === owner) { this.owner = null; scroll = {} } }
  fun dispatch(event: KeyEvent): Boolean = input.dispatch(
    event.device?.vendorId ?: 0, event.device?.productId ?: 0, event.deviceId,
    event.keyCode, event.action, event.repeatCount, enabled,
  ) { direction -> if (canScroll()) scroll(direction) }
  fun resetInput() = input.clear()
}

class ReaderSessionViewModel : ViewModel() {
  val screenPolicy = ScreenAwakePolicy(SystemClock.elapsedRealtime())
}

/** Intercept framework Window input without depending on AndroidX restricted dispatch methods. */
class ReaderWindowCallback(
  private val delegate: Window.Callback,
  private val controls: ReaderControls?,
  private val screen: ScreenAwakeController?,
) : Window.Callback by delegate {
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    screen?.onKey(event)
    return controls?.dispatch(event) == true || delegate.dispatchKeyEvent(event)
  }
  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    screen?.onTouch(event)
    return delegate.dispatchTouchEvent(event)
  }
  override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
    screen?.onMotion(event)
    return delegate.dispatchGenericMotionEvent(event)
  }
}

/** The single owner of screen-awake flags, combining reader idle time and active video. */
class ScreenAwakeController(private val policy: ScreenAwakePolicy) {
  private val handler = Handler(Looper.getMainLooper())
  private val windows = mutableSetOf<Window>()
  private val videoOwners = mutableSetOf<Any>()
  private var active = false
  private val refresh = Runnable { apply() }

  fun attach(window: Window) { windows.add(window); apply() }
  fun detach(window: Window) { windows.remove(window); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  fun setMode(mode: ScreenAwakeMode) { policy.setMode(mode, SystemClock.elapsedRealtime()); apply() }
  fun interact() { policy.interact(SystemClock.elapsedRealtime()); apply() }
  fun resume(resetIdle: Boolean) { active = true; if (resetIdle) interact() else apply() }
  fun pause() { active = false; apply() }
  fun video(owner: Any, playing: Boolean) { if (playing) videoOwners.add(owner) else videoOwners.remove(owner); apply() }

  fun onKey(event: KeyEvent) { if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) interact() }
  fun onTouch(event: MotionEvent) {
    if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) interact()
  }
  fun onMotion(event: MotionEvent) { if (event.actionMasked == MotionEvent.ACTION_SCROLL) interact() }

  private fun apply() {
    handler.removeCallbacks(refresh)
    val now = SystemClock.elapsedRealtime()
    val keep = policy.keepOn(now, active, videoOwners.isNotEmpty())
    windows.forEach { window ->
      val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
      if ((window.attributes.flags and flag != 0) != keep) {
        if (keep) window.addFlags(flag) else window.clearFlags(flag)
      }
    }
    val remaining = policy.remaining(now)
    if (active && remaining > 0L && videoOwners.isEmpty()) handler.postDelayed(refresh, remaining)
  }

  fun close() { pause(); windows.clear(); videoOwners.clear(); handler.removeCallbacks(refresh) }
}

/** A Dialog owns a separate Window: its input must also reset the reader's idle clock. */
@Composable
fun ReaderDialogWindowEffect() {
  val screen = LocalScreenAwake.current
  val controls = LocalReaderControls.current
  val view = LocalView.current
  val window = (view.parent as? DialogWindowProvider)?.window
  DisposableEffect(screen, controls, window) {
    val original = window?.callback
    val callback = original?.let { ReaderWindowCallback(it, controls, screen) }
    if (window != null) { screen?.attach(window); if (callback != null) window.callback = callback }
    onDispose {
      if (window != null) {
        if (window.callback === callback) window.callback = original
        screen?.detach(window)
      }
    }
  }
}
