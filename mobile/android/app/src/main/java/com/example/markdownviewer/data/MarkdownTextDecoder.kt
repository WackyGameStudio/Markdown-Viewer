package com.example.markdownviewer.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object MarkdownTextDecoder {
  const val MAX_BYTES = 48 * 1024 * 1024
  const val MAX_CHARS = 12 * 1024 * 1024

  fun read(stream: InputStream, encoding: String = "auto"): String {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
      val count = stream.read(buffer)
      if (count < 0) break
      require(bytes.size().toLong() + count <= MAX_BYTES) { "Markdown exceeds the size limit." }
      bytes.write(buffer, 0, count)
    }
    return decode(bytes.toByteArray(), encoding)
  }

  fun decode(bytes: ByteArray, encoding: String = "auto"): String {
    fun byte(index: Int) = bytes.getOrNull(index)?.toInt()?.and(255)
    val bom = when {
      byte(0) == 239 && byte(1) == 187 && byte(2) == 191 -> "utf-8" to 3
      byte(0) == 255 && byte(1) == 254 -> "utf-16le" to 2
      byte(0) == 254 && byte(1) == 255 -> "utf-16be" to 2
      else -> null
    }
    val charsetName = if (encoding == "auto") bom?.first else encoding
    val offset = if (bom != null && bom.first == charsetName) bom.second else 0
    fun strict(name: String): String = Charset.forName(if (name == "cp949") "MS949" else name)
      .newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
      .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    val text = if (charsetName != null) strict(charsetName) else {
      val sample = bytes.take(4096)
      val pairs = sample.size / 2
      val evenZero = sample.withIndex().count { it.index % 2 == 0 && it.value == 0.toByte() }
      val oddZero = sample.withIndex().count { it.index % 2 == 1 && it.value == 0.toByte() }
      when {
        bytes.size % 2 == 0 && pairs >= 2 && oddZero > pairs * .4 && evenZero < pairs * .1 -> strict("utf-16le")
        bytes.size % 2 == 0 && pairs >= 2 && evenZero > pairs * .4 && oddZero < pairs * .1 -> strict("utf-16be")
        else -> runCatching { strict("utf-8") }.getOrElse { strict("cp949") }
      }
    }
    require(text.length <= MAX_CHARS) { "Markdown exceeds the size limit." }
    require('\u0000' !in text) { "This file is not a text document." }
    return text.removePrefix("\uFEFF")
  }
}
