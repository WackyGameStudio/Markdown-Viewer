package com.example.markdownviewer.model

/** Observed on TB710FU / ZUI 17.5: Vendor_17ef_Product_61a1.kl maps these HID usages. */
class PenRemoteInput {
  private val pressed = mutableSetOf<Pair<Int, Int>>()

  fun dispatch(vendorId: Int, productId: Int, deviceId: Int, keyCode: Int,
    action: Int, repeatCount: Int, enabled: Boolean, scroll: (Int) -> Unit): Boolean {
    if (vendorId != 0x17ef || productId != 0x61a1 || keyCode !in 612..613) return false
    val key = deviceId to keyCode
    if (action == 1) return pressed.remove(key) || enabled
    if (action != 0) return false
    if (!enabled && key !in pressed) return false
    // Consume the whole press, including repeats/up, to prevent Lenovo media-key fallback.
    if (pressed.add(key) && repeatCount == 0 && enabled) scroll(if (keyCode == 612) 1 else -1)
    return true
  }

  fun clear() = pressed.clear()
}

enum class ScreenAwakeMode(val storageValue: String, val minutes: Int) {
  System("system", 0), Always("always", -1),
  OneMinute("1m", 1), FiveMinutes("5m", 5), TenMinutes("10m", 10),
  ThirtyMinutes("30m", 30), OneHour("60m", 60);

  companion object {
    fun fromStorageValue(value: String?) = entries.firstOrNull { it.storageValue == value } ?: System
  }
}

/** Monotonic activity clock, retained across Activity recreation; contains no Android references. */
class ScreenAwakePolicy(now: Long) {
  var mode = ScreenAwakeMode.System
    private set
  var lastInteraction = now
    private set

  fun interact(now: Long) { lastInteraction = now }
  fun setMode(value: ScreenAwakeMode, now: Long) {
    if (mode != value) { mode = value; interact(now) }
  }
  fun remaining(now: Long): Long =
    if (mode.minutes > 0) (lastInteraction + mode.minutes * 60_000L - now).coerceAtLeast(0L) else 0L

  fun keepOn(now: Long, active: Boolean, videoPlaying: Boolean): Boolean =
    active && (videoPlaying || mode == ScreenAwakeMode.Always || remaining(now) > 0L)
}
