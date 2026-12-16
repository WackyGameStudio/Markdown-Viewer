package com.example.markdownviewer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertTextContains
import androidx.lifecycle.ViewModelProvider
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import com.example.markdownviewer.model.GestureTrigger
import org.junit.Rule
import org.junit.Test

class MarkdownViewerLaunchTest {
  @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun appShowsExplorerAndOpenFolderAction() {
    composeRule.onNodeWithText("탐색기").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("문서 폴더 열기").assertIsDisplayed()
    settingsAction().assertIsDisplayed()
  }

  @Test
  fun settingsDialogShowsGestureSections() {
    settingsAction().performClick()
    composeRule.onNodeWithText("제스처 바인딩").assertIsDisplayed()
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasText("집중 모드 토글"))
    composeRule.onNodeWithText("집중 모드 토글").assertIsDisplayed()
    composeRule.onNodeWithText("빠른 3회 탭").assertIsDisplayed()
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasText("핀치 확대"))
    composeRule.onNodeWithText("핀치 확대").assertIsDisplayed()
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasText("외부 앱으로 열기 버튼 표시"))
    composeRule.onNodeWithText("외부 앱으로 열기 버튼 표시").assertIsDisplayed()
  }

  @Test
  fun existingSettingsOfferAllSixZonesAndSaveTheSelection() {
    settingsAction().performClick()
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("gesture-binding-GoBack"))
    composeRule.onNodeWithTag("gesture-binding-GoBack").performClick()
    GestureTrigger.entries.filter { it.isZoneTap }.forEach {
      composeRule.onNodeWithTag("gesture-option-${it.name}").performScrollTo().assertIsDisplayed()
    }
    composeRule.onNodeWithTag("gesture-option-DoubleTapRightBottom").performClick()
    composeRule.waitUntil(5000) { ViewModelProvider(composeRule.activity)[MarkdownViewerViewModel::class.java].state.value.settings.gestureBindings.goBack == GestureTrigger.DoubleTapRightBottom }
    composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.settings_close)).performClick()
    settingsAction().performClick()
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("gesture-binding-GoBack"))
    composeRule.onNodeWithTag("gesture-binding-GoBack").assertTextContains("오른쪽 하단 두 번 탭")
    composeRule.onNodeWithTag("settings-list").performScrollToNode(hasText(composeRule.activity.getString(R.string.settings_restore_defaults)))
    composeRule.onNodeWithText(composeRule.activity.getString(R.string.settings_restore_defaults)).performClick()
    composeRule.waitUntil(5000) { ViewModelProvider(composeRule.activity)[MarkdownViewerViewModel::class.java].state.value.settings.gestureBindings.goBack == GestureTrigger.DoubleTapLeftTop }
  }

  @Test
  fun offlineLibraryCanBeOpenedWithoutSelectingAServer() {
    composeRule.onNodeWithContentDescription("오프라인 보관함").performClick()
    composeRule.onNodeWithText("오프라인 보관함").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("닫기").performClick()
    composeRule.onNodeWithText("탐색기").assertIsDisplayed()
  }

  private fun settingsAction(): SemanticsNodeInteraction {
    if (composeRule.onAllNodesWithContentDescription("설정").fetchSemanticsNodes().isNotEmpty()) {
      return composeRule.onNodeWithContentDescription("설정")
    }
    composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.offline_more)).performClick()
    composeRule.onNodeWithText("파일 열기").assertIsDisplayed()
    composeRule.onNodeWithText("문서 북마크").assertIsDisplayed()
    return composeRule.onNodeWithText("설정")
  }
}
