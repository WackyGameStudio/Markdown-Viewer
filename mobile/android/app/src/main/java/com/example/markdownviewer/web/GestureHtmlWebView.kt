package com.example.markdownviewer.web

import android.content.Context
import android.annotation.SuppressLint
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import androidx.compose.ui.geometry.Offset
import com.example.markdownviewer.data.ViewerSettings
import com.example.markdownviewer.model.GesturePoint
import com.example.markdownviewer.model.GestureTrigger
import com.example.markdownviewer.model.ZoneTapSequence
import com.example.markdownviewer.model.classifyTapZone
import com.example.markdownviewer.ui.classifyNativeEdgeSwipe

/** Native HTML remains script-free. Only the second eligible tap is held from WebView. */
internal class GestureHtmlWebView(context: Context) : WebView(context) {
  var viewerSettings = ViewerSettings()
    set(value) { if (field.gestureBindings != value.gestureBindings) sequence.cancel(); field = value }
  var focusMode = false
  var touchExploration = false
  var onGesture: (GestureTrigger) -> Unit = {}
  private val configuration = ViewConfiguration.get(context)
  private val sequence = ZoneTapSequence(ViewConfiguration.getDoubleTapTimeout().toLong(), minOf(48f * resources.displayMetrics.density, configuration.scaledDoubleTapSlop.toFloat()))
  private var start = GesturePoint(0f, 0f)
  private var startZone: GestureTrigger? = null
  private var startedAt = 0L
  private var maxPointers = 0
  private var moved = false
  private var eligible = false
  private var selectionActive = false
  private var heldDown: MotionEvent? = null
  private val releaseHeld = Runnable { sequence.cancel(); moved = true; flushHeld() }

  private fun flushHeld() {
    removeCallbacks(releaseHeld)
    heldDown?.let { super.onTouchEvent(it); it.recycle() }
    heldDown = null
  }

  private fun discardHeld() {
    removeCallbacks(releaseHeld)
    heldDown?.recycle()
    heldDown = null
  }

  private fun canTap() = !selectionActive && hitTestResult.type == HitTestResult.UNKNOWN_TYPE

  fun scrollFromPen(direction: Int) {
    if (!selectionActive && !onCheckIsTextEditor() && isAttachedToWindow && hasWindowFocus()) {
      scrollBy(0, (height * 0.5f * direction).toInt())
    }
  }

  // Single clicks and accessibility actions belong to WebView's virtual DOM. These
  // additional multi-tap shortcuts are disabled during accessibility touch exploration.
  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (touchExploration || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) {
      sequence.cancel(); flushHeld(); return super.onTouchEvent(event)
    }
    val point = GesturePoint(event.x, event.y)
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        flushHeld()
        start = point; startedAt = event.eventTime; maxPointers = 1; moved = false
        startZone = classifyTapZone(width.toFloat(), height.toFloat(), point)
        if (canTap() && (sequence.isSecondTap(point, event.eventTime, startZone, viewerSettings.gestureBindings) || sequence.isCompletedBurst(point, event.eventTime))) {
          heldDown = MotionEvent.obtain(event)
          eligible = true
          postDelayed(releaseHeld, 320)
          return true
        }
        val handled = super.onTouchEvent(event)
        eligible = canTap()
        if (!eligible) sequence.cancel()
        return handled
      }
      MotionEvent.ACTION_POINTER_DOWN -> {
        maxPointers = maxOf(maxPointers, event.pointerCount)
        sequence.cancel(); flushHeld()
      }
      MotionEvent.ACTION_MOVE -> {
        if (point.distanceTo(start) > configuration.scaledTouchSlop || event.pointerCount > 1) {
          moved = true; sequence.cancel(); flushHeld()
        }
      }
      MotionEvent.ACTION_CANCEL -> { sequence.cancel(); discardHeld(); moved = true }
      MotionEvent.ACTION_UP -> {
        val zone = classifyTapZone(width.toFloat(), height.toFloat(), point)
        val validTap = eligible && canTap() && !moved && maxPointers == 1 && point.distanceTo(start) <= configuration.scaledTouchSlop && event.eventTime - startedAt <= 320 && zone == startZone
        val suppressBurst = validTap && sequence.isCompletedBurst(point, startedAt)
        val density = resources.displayMetrics.density
        val edge = if (maxPointers == 1 && !selectionActive && hitTestResult.type != HitTestResult.EDIT_TEXT_TYPE) classifyNativeEdgeSwipe(width.toFloat(), Offset(start.x, start.y), Offset(point.x, point.y), 32 * density, 72 * density, viewerSettings, !viewerSettings.edgeGesturesFocusOnly || focusMode) else null
        val trigger = when {
          edge != null -> { sequence.cancel(); edge }
          validTap ->
            sequence.complete(point, startedAt, event.eventTime, zone, viewerSettings.gestureBindings)
          eligible && !moved && maxPointers == 3 && event.eventTime - startedAt <= 650 && viewerSettings.gestureBindings.isBound(GestureTrigger.ThreeFingerTap) -> GestureTrigger.ThreeFingerTap
          else -> { sequence.cancel(); null }
        }
        if (trigger != null || suppressBurst) {
          discardHeld()
          val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
          super.onTouchEvent(cancel); cancel.recycle()
          trigger?.let(onGesture)
          return true
        }
        flushHeld()
      }
    }
    return super.onTouchEvent(event)
  }

  override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? {
    selectionActive = true
    sequence.cancel(); flushHeld()
    val mode = super.startActionMode(object : ActionMode.Callback {
      override fun onCreateActionMode(mode: ActionMode, menu: android.view.Menu) = callback.onCreateActionMode(mode, menu)
      override fun onPrepareActionMode(mode: ActionMode, menu: android.view.Menu) = callback.onPrepareActionMode(mode, menu)
      override fun onActionItemClicked(mode: ActionMode, item: android.view.MenuItem) = callback.onActionItemClicked(mode, item)
      override fun onDestroyActionMode(mode: ActionMode) { selectionActive = false; callback.onDestroyActionMode(mode) }
    }, type)
    if (mode == null) selectionActive = false
    return mode
  }

  override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
    super.onScrollChanged(l, t, oldl, oldt)
    sequence.cancel(); moved = true
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    sequence.cancel(); discardHeld(); moved = true
  }

  override fun onDetachedFromWindow() { discardHeld(); sequence.cancel(); super.onDetachedFromWindow() }
}
