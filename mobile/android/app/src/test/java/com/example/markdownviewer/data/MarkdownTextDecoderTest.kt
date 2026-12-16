package com.example.markdownviewer.data

import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTextDecoderTest {
  private val text = "# 한글 문서\n\nUTF test 123\n"

  @Test fun readsUtf8AndBom() {
    assertEquals(text, MarkdownTextDecoder.decode(text.toByteArray()))
    assertEquals(text, MarkdownTextDecoder.decode(byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + text.toByteArray()))
  }
  @Test fun readsUtf16BothByteOrders() {
    assertEquals(text, MarkdownTextDecoder.decode(byteArrayOf(0xff.toByte(), 0xfe.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
    assertEquals(text, MarkdownTextDecoder.decode(byteArrayOf(0xfe.toByte(), 0xff.toByte()) + text.toByteArray(Charsets.UTF_16BE)))
    assertEquals(text, MarkdownTextDecoder.decode(text.toByteArray(Charsets.UTF_16LE), "utf-16le"))
  }
  @Test fun readsKoreanLegacyDocuments() {
    assertEquals(text, MarkdownTextDecoder.decode(text.toByteArray(Charset.forName("MS949"))))
    assertEquals(text, MarkdownTextDecoder.decode(text.toByteArray(Charset.forName("MS949")), "cp949"))
  }
  @Test fun readsStreamAndEmptyFile() {
    assertEquals(text, text.byteInputStream().use { MarkdownTextDecoder.read(it) })
    assertEquals("", MarkdownTextDecoder.decode(byteArrayOf()))
  }
  @Test(expected = IllegalArgumentException::class) fun rejectsBinaryNul() {
    MarkdownTextDecoder.decode(byteArrayOf(0, 1, 2, 3, 4))
  }
}
