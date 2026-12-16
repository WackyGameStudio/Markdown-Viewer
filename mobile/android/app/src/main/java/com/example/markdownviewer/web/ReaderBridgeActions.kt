package com.example.markdownviewer.web

data class ReaderBridgeActions(
  val outline: (String, String) -> Unit = { _, _ -> },
  val heading: (String, String) -> Unit = { _, _ -> },
  val options: (String) -> Unit = {},
  val bookmark: (String, String, String) -> Unit = { _, _, _ -> },
  val exportHtml: (String, String) -> Unit = { _, _ -> },
)
