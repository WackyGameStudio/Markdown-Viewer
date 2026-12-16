package com.example.markdownviewer.model

import org.junit.Assert.*
import org.junit.Test

class ZoneTapSequenceTest {
  private val bindings = GestureBindings.Default
  @Test fun regionsUseVisibleViewportAndLeaveTheCenterAlone() {
    val zones = listOf(GestureTrigger.DoubleTapLeftTop, GestureTrigger.DoubleTapLeftMiddle, GestureTrigger.DoubleTapLeftBottom, GestureTrigger.DoubleTapRightTop, GestureTrigger.DoubleTapRightMiddle, GestureTrigger.DoubleTapRightBottom)
    listOf(0f, 75f).forEachIndexed { col, x -> listOf(0f,100f,299f).forEachIndexed { row,y -> assertEquals(zones[col*3+row], classifyTapZone(100f,300f,GesturePoint(x,y))) } }
    listOf(GesturePoint(25f,0f),GesturePoint(74f,299f),GesturePoint(100f,0f),GesturePoint(0f,300f),GesturePoint(-1f,0f),GesturePoint(Float.NaN,0f)).forEach { assertNull(classifyTapZone(100f,300f,it)) }
  }
  @Test fun doubleTapTakesPriorityAndOnlyOneActionRunsPerBurst() {
    val sequence = ZoneTapSequence()
    fun tap(at:Long) = sequence.complete(GesturePoint(10f,10f),at,at+30,GestureTrigger.DoubleTapLeftTop,bindings)
    assertNull(tap(0)); assertEquals(GestureTrigger.DoubleTapLeftTop,tap(130))
    sequence.cancel(); assertNull(tap(260)); assertNull(tap(390)); assertNull(tap(520))
    assertNull(tap(1100)); assertEquals(GestureTrigger.DoubleTapLeftTop,tap(1230))
  }
  @Test fun unassignedRegionsAndCenterRetainTripleTap() {
    listOf(null,GestureTrigger.DoubleTapLeftMiddle).forEach { zone ->
      val sequence = ZoneTapSequence()
      fun tap(at:Long) = sequence.complete(GesturePoint(10f,10f),at,at+30,zone,bindings)
      assertNull(tap(0)); assertNull(tap(130)); assertEquals(GestureTrigger.TripleTap,tap(260))
    }
  }
  @Test fun interruptedOrDistantTapsNeverCompleteTheOldSequence() {
    val sequence = ZoneTapSequence()
    fun tap(at:Long,x:Float=10f,zone:GestureTrigger=GestureTrigger.DoubleTapLeftTop) = sequence.complete(GesturePoint(x,10f),at,at+30,zone,bindings)
    assertNull(tap(0)); assertNull(tap(400)); assertNull(tap(500,10f,GestureTrigger.DoubleTapRightTop)); assertNull(tap(600,80f,GestureTrigger.DoubleTapRightTop))
    sequence.cancel(); assertNull(tap(700,80f,GestureTrigger.DoubleTapRightTop)); assertEquals(GestureTrigger.DoubleTapRightTop,tap(800,80f,GestureTrigger.DoubleTapRightTop))
  }
  @Test fun reassigningNavigationKeepsOneOwnerAndAllowsDisablingDefaults() {
    val changed=bindings.rebind(ViewerAction.GoForward,GestureTrigger.DoubleTapLeftTop).rebind(ViewerAction.ToggleFocus,GestureTrigger.DoubleTapRightBottom)
    assertEquals(GestureTrigger.None,changed.goBack)
    assertEquals(ViewerAction.GoForward,changed.actionFor(GestureTrigger.DoubleTapLeftTop))
    assertEquals(ViewerAction.ToggleFocus,changed.actionFor(GestureTrigger.DoubleTapRightBottom))
    assertEquals(GestureTrigger.None,changed.rebind(ViewerAction.GoForward,GestureTrigger.None).goForward)
    assertEquals(GestureTrigger.DoubleTapRightTop,GestureBindings.Default.goForward)
  }
}
