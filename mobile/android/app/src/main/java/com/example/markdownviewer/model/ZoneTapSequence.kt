package com.example.markdownviewer.model

import kotlin.math.hypot

data class GesturePoint(val x: Float, val y: Float) {
  fun distanceTo(other: GesturePoint): Float = hypot(x - other.x, y - other.y)
}

fun classifyTapZone(width: Float, height: Float, point: GesturePoint): GestureTrigger? {
  if (width <= 0 || height <= 0 || !point.x.isFinite() || !point.y.isFinite() ||
    point.x < 0 || point.y < 0 || point.x >= width || point.y >= height) return null
  val row = (point.y / height * 3).toInt().coerceIn(0, 2)
  return when {
    point.x < width * .25f -> listOf(GestureTrigger.DoubleTapLeftTop, GestureTrigger.DoubleTapLeftMiddle, GestureTrigger.DoubleTapLeftBottom)[row]
    point.x >= width * .75f -> listOf(GestureTrigger.DoubleTapRightTop, GestureTrigger.DoubleTapRightMiddle, GestureTrigger.DoubleTapRightBottom)[row]
    else -> null
  }
}

/** Tap history is independent of rendering. Cancellation never revives a completed burst. */
class ZoneTapSequence(val doubleTapTimeout: Long = 300, private val radius: Float = 48f) {
  val hasPendingTap: Boolean get() = count > 0
  private var mode: GestureTrigger? = null
  private var zone: GestureTrigger? = null
  private var lastPoint = GesturePoint(0f, 0f)
  private var lastUp = Long.MIN_VALUE
  private var count = 0
  private var burstPoint = GesturePoint(0f, 0f)
  private var burstUp: Long? = null

  fun cancel() { mode = null; zone = null; count = 0; lastUp = Long.MIN_VALUE }

  fun isCompletedBurst(point: GesturePoint, downAt: Long): Boolean =
    burstUp?.let { downAt >= it && downAt - it <= 460 && point.distanceTo(burstPoint) <= radius } == true

  fun isSecondTap(point: GesturePoint, downAt: Long, targetZone: GestureTrigger?, bindings: GestureBindings): Boolean =
    targetZone != null && bindings.isBound(targetZone) && count == 1 && mode == targetZone && zone == targetZone &&
      downAt >= lastUp && downAt - lastUp <= doubleTapTimeout && point.distanceTo(lastPoint) <= radius

  fun complete(point: GesturePoint, downAt: Long, upAt: Long, targetZone: GestureTrigger?, bindings: GestureBindings): GestureTrigger? {
    if (isCompletedBurst(point, downAt)) {
      burstUp = upAt
      cancel()
      return null
    }
    burstUp = null
    val nextMode = targetZone?.takeIf(bindings::isBound)
      ?: GestureTrigger.TripleTap.takeIf(bindings::isBound)
    if (nextMode == null) { cancel(); return null }
    val timeout = if (nextMode.isZoneTap) doubleTapTimeout else 460L
    val continues = count > 0 && mode == nextMode && zone == targetZone && downAt >= lastUp &&
      downAt - lastUp <= timeout && point.distanceTo(lastPoint) <= radius
    count = if (continues) count + 1 else 1
    mode = nextMode; zone = targetZone; lastPoint = point; lastUp = upAt
    if (count < if (nextMode.isZoneTap) 2 else 3) return null
    burstPoint = point; burstUp = upAt
    cancel()
    return nextMode
  }
}
