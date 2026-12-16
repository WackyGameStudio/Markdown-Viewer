package com.example.markdownviewer.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import com.example.markdownviewer.model.TocItem

class MarkdownTocTest {
  @Test
  fun preservesRenderedHeadingIdsAndValidatesBridgeData() {
    val toc = MarkdownViewerViewModel.validatedOutline(listOf(
      TocItem("Setext", 1, "mdv-setext"), TocItem("인용 제목", 2, "mdv-인용-제목"),
      TocItem("Repeated", 2, "mdv-repeated"), TocItem("Repeated", 2, "mdv-repeated-1"),
      TocItem("duplicate id", 2, "mdv-repeated"), TocItem("invalid", 7, "bad"), TocItem("empty id", 1, ""),
    ))
    assertEquals(listOf("mdv-setext", "mdv-인용-제목", "mdv-repeated", "mdv-repeated-1"), toc.map { it.id })
    assertEquals(listOf(1, 2, 2, 2), toc.map { it.level })
  }
}
