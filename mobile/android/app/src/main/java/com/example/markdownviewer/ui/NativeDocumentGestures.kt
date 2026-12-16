package com.example.markdownviewer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.markdownviewer.data.ViewerSettings
import com.example.markdownviewer.model.GesturePoint
import com.example.markdownviewer.model.GestureTrigger
import com.example.markdownviewer.model.ZoneTapSequence
import com.example.markdownviewer.model.classifyTapZone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class PointerTrack(val start: Offset, val startedAt: Long, val zone: GestureTrigger?)

@Composable
fun Modifier.nativeDocumentGestures(
  settings: ViewerSettings,
  focusMode: Boolean,
  onTrigger: (GestureTrigger) -> Unit,
  documentKey: String,
  onSingleTap: (() -> Unit)? = null,
): Modifier {
  val currentTrigger = rememberUpdatedState(onTrigger)
  val currentSingleTap = rememberUpdatedState(onSingleTap)
  val scope = rememberCoroutineScope()
  val touchExploration = rememberTouchExploration()
  val configuration = LocalViewConfiguration.current
  val density = LocalDensity.current
  val context = LocalContext.current
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  val sequence = remember(density, configuration, context) {
    val radius = minOf(with(density) { 48.dp.toPx() }, android.view.ViewConfiguration.get(context).scaledDoubleTapSlop.toFloat())
    ZoneTapSequence(configuration.doubleTapTimeoutMillis, radius)
  }
  return onSizeChanged { viewport = it }.pointerInput(settings.gestureBindings, settings.edgeGesturesFocusOnly, focusMode, documentKey, touchExploration, viewport, sequence, configuration) {
    sequence.cancel()
    if (touchExploration) return@pointerInput
    val active = mutableMapOf<Long, PointerTrack>()
    var maxCount = 0
    var groupStartedAt = 0L
    var moved = false
    var pendingSingle: Job? = null
    val bindings = settings.gestureBindings
    fun cancel() { sequence.cancel(); pendingSingle?.cancel(); pendingSingle = null; moved = true }
    try {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Final)
          event.changes.forEach { change ->
            if (change.type != PointerType.Touch || change.isConsumed) {
              cancel(); active.remove(change.id.value); return@forEach
            }
            val point = GesturePoint(change.position.x, change.position.y)
            val zone = classifyTapZone(size.width.toFloat(), size.height.toFloat(), point)
            when {
              change.changedToDownIgnoreConsumed() -> {
                pendingSingle?.cancel(); pendingSingle = null
                if (active.isEmpty()) { maxCount = 0; groupStartedAt = change.uptimeMillis; moved = false }
                active[change.id.value] = PointerTrack(change.position, change.uptimeMillis, zone)
                maxCount = maxOf(maxCount, active.size)
                if (maxCount > 1) sequence.cancel()
                if (maxCount > 3) moved = true
              }
              change.changedToUpIgnoreConsumed() -> {
                val track = active.remove(change.id.value) ?: return@forEach
                if ((change.position - track.start).getDistance() > configuration.touchSlop) moved = true
                if (maxCount == 1) {
                  val edge = classifyNativeEdgeSwipe(size.width.toFloat(), track.start, change.position, 32.dp.toPx(), 72.dp.toPx(), settings, !settings.edgeGesturesFocusOnly || focusMode)
                  if (edge != null) { cancel(); currentTrigger.value(edge) }
                  else if (!moved && change.uptimeMillis - track.startedAt <= 320 && zone == track.zone) {
                    val trigger = sequence.complete(point, track.startedAt, change.uptimeMillis, zone, bindings)
                    if (trigger != null) currentTrigger.value(trigger)
                    else if (sequence.hasPendingTap || (zone?.let(bindings::isBound) != true && !bindings.isBound(GestureTrigger.TripleTap))) {
                      pendingSingle = scope.launch {
                        delay(if (bindings.isBound(GestureTrigger.TripleTap)) 460 else configuration.doubleTapTimeoutMillis)
                        currentSingleTap.value?.invoke()
                      }
                    }
                  } else cancel()
                }
                if (active.isEmpty() && maxCount == 3 && !moved && change.uptimeMillis - groupStartedAt <= 650 && bindings.isBound(GestureTrigger.ThreeFingerTap)) {
                  sequence.cancel(); currentTrigger.value(GestureTrigger.ThreeFingerTap)
                }
              }
              change.pressed -> {
                val track = active[change.id.value] ?: return@forEach
                if ((change.position - track.start).getDistance() > configuration.touchSlop) cancel()
              }
            }
          }
        }
      }
    } finally { cancel() }
  }
}

internal fun classifyNativeEdgeSwipe(
  width: Float,
  start: Offset,
  end: Offset,
  edgeWidth: Float,
  threshold: Float,
  settings: ViewerSettings,
  enabled: Boolean,
): GestureTrigger? {
  if (!enabled) return null
  val dx = end.x - start.x
  val dy = end.y - start.y
  if (
    settings.gestureBindings.isBound(GestureTrigger.EdgeLeftIn) &&
      start.x <= edgeWidth &&
      dx >= threshold &&
      kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f
  ) {
    return GestureTrigger.EdgeLeftIn
  }
  if (
    settings.gestureBindings.isBound(GestureTrigger.EdgeRightIn) &&
      start.x >= width - edgeWidth &&
      dx <= -threshold &&
      kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f
  ) {
    return GestureTrigger.EdgeRightIn
  }
  if (
    settings.gestureBindings.isBound(GestureTrigger.EdgeTopIn) &&
      start.y <= edgeWidth &&
      dy >= threshold &&
      kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.25f
  ) {
    return GestureTrigger.EdgeTopIn
  }
  return null
}
