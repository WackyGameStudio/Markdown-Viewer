package com.example.markdownviewer.web

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ApplicationInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.print.PrintManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebChromeClient
import android.widget.Toast
import android.view.ViewConfiguration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.core.net.toUri
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.DocumentNode
import com.example.markdownviewer.model.GestureTrigger
import com.example.markdownviewer.data.ViewerSettings
import com.example.markdownviewer.data.AppLanguagePreferences
import com.example.markdownviewer.data.ReaderOptions
import com.example.markdownviewer.R
import com.example.markdownviewer.ui.rememberTouchExploration
import org.json.JSONArray
import org.json.JSONObject

data class HeadingRequest(val id: String, val nonce: Long)

// WebKit 1.17 lint does not recognize the implemented onRenderProcessGone override on this
// Compose-owned anonymous client. Keep the suppression beside the recovery implementation.
@SuppressLint("SetJavaScriptEnabled", "MissingOnRenderProcessGone")
@Composable
fun DocumentWebView(
  document: DocumentNode,
  markdown: String,
  contentWidth: Int,
  headingRequest: HeadingRequest?,
  initialViewState: String?,
  settings: ViewerSettings,
  focusMode: Boolean,
  viewerControlsVisible: Boolean,
  resolveResource: (activePath: String, reference: String) -> String?,
  isAllowedUri: (String) -> Boolean,
  openResource: (String) -> java.io.InputStream?,
  resourceMimeType: (String) -> String,
  onViewStateChanged: (activePath: String, serializedState: String) -> Unit,
  onGestureTrigger: (GestureTrigger) -> Unit,
  onNavigate: (activePath: String, reference: String) -> Unit,
  onOpenExternal: (String) -> Unit,
  modifier: Modifier = Modifier,
  fragment: String? = null,
  navigationId: Long = 0,
  readerOptions: ReaderOptions = ReaderOptions(),
  readerActions: ReaderBridgeActions = ReaderBridgeActions(),
  findQuery: String = "",
) {
  val context = LocalContext.current
  val density = LocalDensity.current.density
  val touchExploration = rememberTouchExploration()
  val tapConfiguration = remember(context, density) { ViewConfiguration.get(context) }
  val currentActivity by rememberUpdatedState(context.findActivity())
  val language = AppLanguagePreferences.current(context)
  val darkTheme = isSystemInDarkTheme()
  val webViewBackground = MaterialTheme.colorScheme.background.toArgb()
  val currentResolve by rememberUpdatedState(resolveResource)
  val currentNavigate by rememberUpdatedState(onNavigate)
  val currentOpenExternal by rememberUpdatedState(onOpenExternal)
  val currentIsAllowed by rememberUpdatedState(isAllowedUri)
  val currentOpenResource by rememberUpdatedState(openResource)
  val currentMimeType by rememberUpdatedState(resourceMimeType)
  val currentViewStateChanged by rememberUpdatedState(onViewStateChanged)
  val currentGestureTrigger by rememberUpdatedState(onGestureTrigger)
  val currentReaderActions by rememberUpdatedState(readerActions)
  val currentDocument by rememberUpdatedState(document)
  var pageReady by remember { mutableStateOf(false) }
  var lastPayload by remember { mutableStateOf<String?>(null) }
  var lastHeadingNonce by remember { mutableStateOf<Long?>(null) }
  var rendererGeneration by remember { mutableIntStateOf(0) }
  val readerControls = com.example.markdownviewer.ui.LocalReaderControls.current

  val payload =
    remember(
      document.uri,
      markdown,
      contentWidth,
      darkTheme,
      initialViewState,
      settings,
      focusMode,
      viewerControlsVisible,
      language,
      fragment,
      navigationId,
      readerOptions,
      findQuery,
      touchExploration,
      density,
    ) {
      val restoredState =
        initialViewState?.let { serialized -> runCatching { JSONObject(serialized) }.getOrNull() }
      val edgeGesturesEnabled = !settings.edgeGesturesFocusOnly || focusMode
      val pinchZoom =
        when (document.kind) {
          DocumentKind.Markdown -> settings.pinchZoomMarkdown
          DocumentKind.Image -> settings.pinchZoomImage
          DocumentKind.Pdf -> settings.pinchZoomPdf
          DocumentKind.Word,
          DocumentKind.Presentation -> settings.pinchZoomOffice
          DocumentKind.Video -> settings.pinchZoomVideo
          DocumentKind.Folder,
          DocumentKind.Html,
          DocumentKind.Resource -> false
        }
      JSONObject()
        .put("language", language.languageTag)
        .put("kind", document.kind.webName)
        .put("name", document.name)
        .put("activePath", document.relativePath)
        .put("content", markdown)
        .put(
          "resourceUrl",
          if (
            document.kind == DocumentKind.Image ||
              document.kind == DocumentKind.Pdf ||
              ((document.kind == DocumentKind.Word || document.kind == DocumentKind.Presentation) &&
                !document.isLegacyOffice)
          ) {
            DocumentUrl.fromUri(document.uri)
          } else {
            ""
          },
        )
        .put("contentWidth", contentWidth)
        .put("legacyOffice", document.isLegacyOffice)
        .put("dark", darkTheme)
        .put("focusMode", focusMode)
        .put("viewerControlsVisible", viewerControlsVisible)
        .put(
          "gestures",
          JSONObject()
            .put("zoneTaps", JSONArray(GestureTrigger.entries.filter { it.isZoneTap && settings.gestureBindings.isBound(it) && !touchExploration }.map { it.bridgeValue }))
            .put("touchExploration", touchExploration)
            .put("doubleTapTimeout", ViewConfiguration.getDoubleTapTimeout())
            .put("touchSlop", tapConfiguration.scaledTouchSlop / density)
            .put("tapRadius", minOf(48f, tapConfiguration.scaledDoubleTapSlop / density))
            .put("threeFingerTap", settings.gestureBindings.isBound(GestureTrigger.ThreeFingerTap))
            .put("tripleTap", settings.gestureBindings.isBound(GestureTrigger.TripleTap))
            .put("pinchZoom", pinchZoom)
            .put("edgeLeft", settings.gestureBindings.isBound(GestureTrigger.EdgeLeftIn) && edgeGesturesEnabled)
            .put("edgeRight", settings.gestureBindings.isBound(GestureTrigger.EdgeRightIn) && edgeGesturesEnabled)
            .put("edgeTop", settings.gestureBindings.isBound(GestureTrigger.EdgeTopIn) && edgeGesturesEnabled),
        )
        .put("viewState", restoredState ?: JSONObject.NULL)
        .put("fragment", fragment ?: JSONObject.NULL)
        .put("navigationId", navigationId)
        .put("reader", readerOptions.toJson())
        .put("findQuery", findQuery)
        .toString()
    }

  key(rendererGeneration) {
    AndroidView(
      modifier = modifier,
      factory = { context ->
      val assetLoader =
        WebViewAssetLoader.Builder()
          .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
          .addPathHandler(
            "/document/",
            DocumentPathHandler(
              isAllowed = { currentIsAllowed(it) },
              openStream = { currentOpenResource(it) },
              mimeType = { currentMimeType(it) },
            ),
          )
          .build()

      WebView(context).apply {
        setBackgroundColor(webViewBackground)
        alpha = 0f
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable) WebView.setWebContentsDebuggingEnabled(true)
        this.settings.javaScriptEnabled = true
        this.settings.allowFileAccess = false
        this.settings.allowContentAccess = false
        this.settings.domStorageEnabled = false
        this.settings.setSupportMultipleWindows(false)
        this.settings.setSupportZoom(false)
        this.settings.builtInZoomControls = false
        this.settings.displayZoomControls = false
        this.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        addJavascriptInterface(
          ViewerBridge(
            onReady = { pageReady = true },
            resolveResource = { activePath, reference ->
              currentResolve(activePath, reference)?.let { uri ->
                DocumentUrl.fromUri(uri) + if ('#' in reference) "#" + reference.substringAfter('#') else ""
              }.orEmpty()
            },
            navigate = { activePath, reference -> currentNavigate(activePath, reference) },
            openExternal = { currentOpenExternal(it) },
            saveViewState = { activePath, serializedState ->
              currentViewStateChanged(activePath, serializedState)
            },
            requestTrigger = { currentGestureTrigger(it) },
            readerActions = { currentReaderActions },
            copyText = { value ->
              (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Markdown", value))
            },
            printDocument = {
              runCatching {
                val activity = checkNotNull(currentActivity)
                check(!activity.isFinishing && !activity.isDestroyed)
                val printManager = checkNotNull(activity.getSystemService(PrintManager::class.java))
                printManager.print(currentDocument.name, createPrintDocumentAdapter(currentDocument.name), null)
              }.onFailure {
                Log.w(LOG_TAG, "Could not open print dialog", it)
                Toast.makeText(context, R.string.reader_print_failed, Toast.LENGTH_LONG).show()
              }
            },
          ),
          BRIDGE_NAME,
        )
        if (debuggable) {
          webChromeClient =
            object : WebChromeClient() {
              override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d(
                  LOG_TAG,
                  "${consoleMessage.messageLevel()}: ${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})",
                )
                return true
              }
            }
        }
        webViewClient =
          object : WebViewClientCompat() {
            override fun onRenderProcessGone(
              view: WebView,
              detail: RenderProcessGoneDetail,
            ): Boolean {
              Log.e(
                LOG_TAG,
                "WebView renderer exited; recreating it (crashed=${detail.didCrash()})",
              )
              pageReady = false
              lastPayload = null
              lastHeadingNonce = null
              readerControls?.detach(view)
              view.removeJavascriptInterface(BRIDGE_NAME)
              view.destroy()
              rendererGeneration += 1
              return true
            }

            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ) = request?.url?.let(assetLoader::shouldInterceptRequest)

            override fun shouldOverrideUrlLoading(
              view: WebView,
              request: WebResourceRequest,
            ): Boolean {
              val url = request.url.toString()
              if (isViewerPage(url)) return false
              if (request.isForMainFrame && request.url.scheme?.lowercase() in setOf("http", "https", "mailto", "tel")) currentOpenExternal(url)
              return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              if (url != null && isViewerPage(url)) {
                pageReady = true
                revealDocumentWebView(view)
              }
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
              if (isViewerPage(url)) revealDocumentWebView(view)
            }
          }
        doOnLayout {
          if (url == null) loadUrl(DocumentUrl.VIEWER_URL)
        }
      }
      },
      update = { webView ->
        readerControls?.attach(webView) { direction ->
          if (pageReady && webView.isAttachedToWindow && webView.hasWindowFocus()) {
            webView.evaluateJavascript(
              "window.MarkdownViewer.scrollDocument($direction, ${JSONObject.quote(document.relativePath)}, $navigationId);", null,
            )
          }
        }
        webView.setBackgroundColor(webViewBackground)
        if (pageReady && payload != lastPayload) {
          val quoted = JSONObject.quote(payload)
          webView.evaluateJavascript("window.MarkdownViewer.setDocument(JSON.parse($quoted));", null)
          lastPayload = payload
        }
        val request = headingRequest
        if (pageReady && request != null && request.nonce != lastHeadingNonce) {
          webView.evaluateJavascript("window.MarkdownViewer.scrollToHeading(${JSONObject.quote(request.id)});", null)
          lastHeadingNonce = request.nonce
        }
      },
      onRelease = { webView ->
        readerControls?.detach(webView)
        webView.stopLoading()
        webView.removeJavascriptInterface(BRIDGE_NAME)
        webView.destroy()
      },
    )
  }
}

private fun revealDocumentWebView(view: WebView?) {
  if (view == null || view.alpha >= 0.99f) return
  view.animate().cancel()
  view.animate().alpha(1f).setDuration(WEB_VIEW_REVEAL_MILLIS).start()
}

private fun isViewerPage(url: String): Boolean =
  url.substringBefore('#').substringBefore('?') == DocumentUrl.VIEWER_URL

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> if (baseContext !== this) baseContext.findActivity() else null
  else -> null
}

private class ViewerBridge(
  private val onReady: () -> Unit,
  private val resolveResource: (String, String) -> String,
  private val navigate: (String, String) -> Unit,
  private val openExternal: (String) -> Unit,
  private val saveViewState: (String, String) -> Unit,
  private val requestTrigger: (GestureTrigger) -> Unit,
  private val readerActions: () -> ReaderBridgeActions,
  private val copyText: (String) -> Unit,
  private val printDocument: () -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())

  @JavascriptInterface
  fun ready() {
    mainHandler.post(onReady)
  }

  @JavascriptInterface
  fun resolveResource(activePath: String, reference: String): String =
    resolveResource.invoke(activePath, reference)

  @JavascriptInterface
  fun openDocument(activePath: String, reference: String) {
    mainHandler.post { navigate(activePath, reference) }
  }

  @JavascriptInterface
  fun openExternal(url: String) {
    val scheme = runCatching { url.toUri().scheme?.lowercase() }.getOrNull()
    if (scheme !in setOf("http", "https", "mailto", "tel")) return
    mainHandler.post { openExternal.invoke(url) }
  }

  @JavascriptInterface
  fun saveViewState(activePath: String, serializedState: String) {
    if (serializedState.length > 1024 || activePath.length > 8192) return
    mainHandler.post { saveViewState.invoke(activePath, serializedState) }
  }

  @JavascriptInterface
  fun reportOutline(activePath: String, serialized: String) {
    if (serialized.length > 1_000_000 || activePath.length > 8192) return
    mainHandler.post { readerActions().outline(activePath, serialized) }
  }

  @JavascriptInterface
  fun reportHeading(activePath: String, id: String) {
    if (id.length > 2000 || activePath.length > 8192) return
    mainHandler.post { readerActions().heading(activePath, id) }
  }

  @JavascriptInterface
  fun updateReaderOptions(serialized: String) {
    if (serialized.length <= 4000) mainHandler.post { readerActions().options(serialized) }
  }

  @JavascriptInterface
  fun toggleDocumentBookmark(activePath: String, fragment: String, title: String) {
    if (activePath.length > 8192 || fragment.length > 2000 || title.length > 1000) return
    mainHandler.post { readerActions().bookmark(activePath, fragment, title) }
  }

  @JavascriptInterface
  fun copyText(value: String): Boolean {
    if (value.length > 2_000_000) return false
    mainHandler.post { copyText.invoke(value) }
    return true
  }

  @JavascriptInterface
  fun printDocument() { mainHandler.post { printDocument.invoke() } }

  @JavascriptInterface
  fun exportHtml(activePath: String, html: String) {
    if (activePath.length > 8192 || html.length > 40_000_000) return
    mainHandler.post { readerActions().exportHtml(activePath, html) }
  }

  @JavascriptInterface
  fun requestTrigger(trigger: String) {
    val parsed = GestureTrigger.entries.firstOrNull { it != GestureTrigger.None && it.bridgeValue == trigger } ?: return
    mainHandler.post { requestTrigger.invoke(parsed) }
  }
}

private val DocumentKind.webName: String
  get() =
    when (this) {
      DocumentKind.Folder -> "folder"
      DocumentKind.Markdown -> "markdown"
      DocumentKind.Image -> "image"
      DocumentKind.Pdf -> "pdf"
      DocumentKind.Video -> "video"
      DocumentKind.Word -> "word"
      DocumentKind.Presentation -> "presentation"
      DocumentKind.Html -> "html"
      DocumentKind.Resource -> "resource"
    }

private const val BRIDGE_NAME = "AndroidBridge"
private const val LOG_TAG = "MarkdownViewerWeb"
private const val WEB_VIEW_REVEAL_MILLIS = 140L
