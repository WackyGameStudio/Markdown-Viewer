package com.example.markdownviewer.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

data class ReaderOptions(
  val theme: String = "system", val fontSize: Int = 16, val lineHeight: Double = 1.72,
  val extended: Boolean = false, val wrapCode: Boolean = false,
  val autoRefresh: Boolean = false, val encoding: String = "auto",
) {
  fun toJson(): JSONObject = JSONObject().put("theme", theme).put("fontSize", fontSize)
    .put("lineHeight", lineHeight).put("extended", extended).put("wrapCode", wrapCode)
    .put("autoRefresh", autoRefresh).put("encoding", encoding)

  companion object {
    fun parse(raw: String?): ReaderOptions = runCatching {
      val json = JSONObject(raw ?: "{}")
      ReaderOptions(
        theme = json.optString("theme").takeIf { it in setOf("system", "light", "dark") } ?: "system",
        fontSize = json.optInt("fontSize", 16).coerceIn(12, 28),
        lineHeight = json.optDouble("lineHeight", 1.72).takeIf { it.isFinite() }?.coerceIn(1.3, 2.4) ?: 1.72,
        extended = json.optBoolean("extended"), wrapCode = json.optBoolean("wrapCode"),
        autoRefresh = json.optBoolean("autoRefresh"),
        encoding = json.optString("encoding").takeIf { it in setOf("auto", "utf-8", "utf-16le", "utf-16be", "cp949") } ?: "auto",
      )
    }.getOrDefault(ReaderOptions())
  }
}

data class ReadingBookmark(val folderUri: String, val path: String, val fragment: String, val title: String)
data class ReadingSession(val folderUri: String, val path: String)

class ReaderPreferences(context: Context) {
  private val prefs = context.getSharedPreferences("markdown_reader", Context.MODE_PRIVATE)
  fun options() = ReaderOptions.parse(prefs.getString("options", null))
  fun saveOptions(options: ReaderOptions) { prefs.edit { putString("options", options.toJson().toString()) } }
  fun viewStates(): Map<String, String> = runCatching {
    val json = JSONObject(prefs.getString("positions", "{}") ?: "{}")
    json.keys().asSequence().take(100).associateWith { json.getString(it) }
  }.getOrDefault(emptyMap())
  fun saveViewStates(states: Map<String, String>) {
    val json = JSONObject(); states.entries.toList().takeLast(100).forEach { json.put(it.key, it.value) }
    prefs.edit { putString("positions", json.toString()) }
  }
  fun saveSession(folderUri: String, path: String) {
    prefs.edit { putString("folder", folderUri); putString("path", path) }
  }
  fun session(): ReadingSession? {
    val folder = prefs.getString("folder", null) ?: return null
    return ReadingSession(folder, prefs.getString("path", "").orEmpty())
  }
  fun bookmarks(): List<ReadingBookmark> = runCatching {
    val array = JSONArray(prefs.getString("bookmarks", "[]"))
    (0 until array.length().coerceAtMost(200)).map { index ->
      val item = array.getJSONObject(index)
      ReadingBookmark(item.getString("folder"), item.getString("path"), item.optString("fragment"), item.getString("title"))
    }
  }.getOrDefault(emptyList())
  fun toggleBookmark(bookmark: ReadingBookmark): List<ReadingBookmark> {
    val current = bookmarks()
    val existing = current.any { it.folderUri == bookmark.folderUri && it.path == bookmark.path && it.fragment == bookmark.fragment }
    val next = if (existing) current.filterNot { it.folderUri == bookmark.folderUri && it.path == bookmark.path && it.fragment == bookmark.fragment }
      else (current + bookmark).takeLast(200)
    val array = JSONArray()
    next.forEach { array.put(JSONObject().put("folder", it.folderUri).put("path", it.path).put("fragment", it.fragment).put("title", it.title)) }
    prefs.edit { putString("bookmarks", array.toString()) }
    return next
  }
}
