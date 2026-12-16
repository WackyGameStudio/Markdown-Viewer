package com.example.markdownviewer.model

import org.junit.Assert.*
import org.junit.Test

class ReaderRemoteTest {
  @Test fun bothDirectionsConsumeReleaseAndIgnoreHeldKeyRepeats() {
    val input = PenRemoteInput()
    val scrolls = mutableListOf<Int>()
    fun send(code: Int, action: Int, repeat: Int = 0, enabled: Boolean = true) =
      input.dispatch(0x17ef, 0x61a1, 10, code, action, repeat, enabled) { scrolls.add(it) }
    assertTrue(send(612, 0))
    assertTrue(send(612, 0, 1))
    assertTrue(send(612, 0))
    assertTrue(send(612, 1))
    assertTrue(send(613, 0))
    assertTrue(send(613, 1, enabled = false))
    assertEquals(listOf(1, -1), scrolls)
    assertFalse(send(612, 0, enabled = false))
    assertFalse(send(612, 1, enabled = false))
    send(612, 0); send(612, 1)
    assertEquals(listOf(1, -1, 1), scrolls)
  }

  @Test fun unrelatedKeyboardsAndPenButtonsAreNeverRemapped() {
    val input = PenRemoteInput()
    val unexpected: (Int) -> Unit = { fail("Unexpected scrolling") }
    assertFalse(input.dispatch(0, 0, 10, 612, 0, 0, true, unexpected))
    assertFalse(input.dispatch(0x17ef, 123, 10, 613, 0, 0, true, unexpected))
    assertFalse(input.dispatch(0x17ef, 0x61a1, 10, 601, 0, 0, true, unexpected))
    assertFalse(input.dispatch(0x17ef, 0x61a1, 10, 24, 0, 0, true, unexpected))
  }

  @Test fun timeoutRestartsOnInputButNotOnRecompositionOrRotation() {
    val policy = ScreenAwakePolicy(1000)
    policy.setMode(ScreenAwakeMode.OneMinute, 1000)
    assertTrue(policy.keepOn(60_999, true, false))
    assertFalse(policy.keepOn(61_000, true, false))
    policy.interact(40_000)
    policy.setMode(ScreenAwakeMode.OneMinute, 50_000)
    assertEquals(40_000, policy.lastInteraction)
    assertTrue(policy.keepOn(99_999, true, false))
    assertFalse(policy.keepOn(100_000, true, false))
  }

  @Test fun backgroundReleasesEvenAlwaysAndVideoDoesNotDisableReaderMode() {
    val policy = ScreenAwakePolicy(0)
    assertFalse(policy.keepOn(0, true, false))
    assertTrue(policy.keepOn(0, true, true))
    policy.setMode(ScreenAwakeMode.Always, 0)
    assertTrue(policy.keepOn(Long.MAX_VALUE, true, false))
    assertFalse(policy.keepOn(10, false, true))
    policy.setMode(ScreenAwakeMode.OneMinute, 0)
    assertTrue(policy.keepOn(70_000, true, true))
    assertFalse(policy.keepOn(70_000, true, false))
    assertEquals(ScreenAwakeMode.System, ScreenAwakeMode.fromStorageValue("unknown"))
  }
}
