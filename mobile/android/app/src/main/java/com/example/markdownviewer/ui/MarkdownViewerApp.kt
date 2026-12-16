package com.example.markdownviewer.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import com.example.markdownviewer.R
import com.example.markdownviewer.data.AppLanguagePreferences
import com.example.markdownviewer.data.RandomAccessDocument
import com.example.markdownviewer.data.SmbDocumentUri
import com.example.markdownviewer.data.ViewerSettings
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.DocumentNode
import com.example.markdownviewer.model.FolderReference
import com.example.markdownviewer.model.GestureTrigger
import com.example.markdownviewer.model.TocItem
import com.example.markdownviewer.model.ViewerAction
import com.example.markdownviewer.ui.components.DocumentPane
import com.example.markdownviewer.ui.components.DocumentTreePanel
import com.example.markdownviewer.ui.components.SmbConnectionsDialog
import com.example.markdownviewer.ui.components.TocPanel
import com.example.markdownviewer.ui.components.ViewerSettingsDialog
import com.example.markdownviewer.ui.components.OfflineFolderDialog
import com.example.markdownviewer.ui.components.OfflineLibraryDialog
import com.example.markdownviewer.ui.components.OfflineTransferProgress
import com.example.markdownviewer.ui.components.DownloadFileDialog
import com.example.markdownviewer.web.HeadingRequest
import com.example.markdownviewer.web.ReaderBridgeActions
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class EdgePanel {
  Explorer,
  Details,
  Controls,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkdownViewerApp(viewModel: MarkdownViewerViewModel = viewModel()) {
  val uiState by viewModel.state.collectAsStateWithLifecycle()
  val offlineState by viewModel.offlineTransfers.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val appLanguage = AppLanguagePreferences.current(context)
  val smbPreparingExternalMessage = stringResource(R.string.message_preparing_smb_external)
  val prepareExternalErrorMessage = stringResource(R.string.error_prepare_external)
  val noLinkAppMessage = stringResource(R.string.error_no_link_app)
  val settingsSaveErrorMessage = stringResource(R.string.error_settings_save)
  val localNetworkPermissionDeniedMessage =
    stringResource(R.string.smb_local_network_permission_denied)
  val snackbarHostState = remember { SnackbarHostState() }
  var showReadingBookmarks by rememberSaveable { mutableStateOf(false) }
  var showFolderSearch by rememberSaveable { mutableStateOf(false) }
  var folderQuery by rememberSaveable { mutableStateOf("") }
  var showRecent by rememberSaveable { mutableStateOf(false) }
  var showBookmarks by rememberSaveable { mutableStateOf(false) }
  var showTocSheet by rememberSaveable { mutableStateOf(false) }
  var showWidthDialog by rememberSaveable { mutableStateOf(false) }
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var showSmbConnections by rememberSaveable { mutableStateOf(false) }
  var showOffline by rememberSaveable { mutableStateOf(false) }
  var offlineRequest by remember { mutableStateOf<OfflineFolderRequest?>(null) }
  var downloadRequest by remember { mutableStateOf<DocumentNode?>(null) }
  var pendingDownload by rememberSaveable { mutableStateOf<Bundle?>(null) }
  var pendingSmbFolder by remember { mutableStateOf<FolderReference?>(null) }
  var edgePanel by remember { mutableStateOf<EdgePanel?>(null) }
  var headingRequest by remember { mutableStateOf<HeadingRequest?>(null) }
  val readerControls = LocalReaderControls.current
  val screenAwake = LocalScreenAwake.current
  androidx.compose.runtime.SideEffect {
    readerControls?.enabled = uiState.settings.penRemoteScrolling
    readerControls?.canScroll = {
      val current = viewModel.state.value
      current.activeDocument != null && !current.isDocumentLoading && !current.isTreeLoading &&
        edgePanel == null && !showSettings && !showTocSheet && !showFolderSearch &&
        !showReadingBookmarks && !showRecent && !showBookmarks && !showWidthDialog &&
        !showSmbConnections && !showOffline && offlineRequest == null &&
        downloadRequest == null && pendingDownload == null && pendingSmbFolder == null
    }
    screenAwake?.setMode(uiState.settings.screenAwakeMode)
  }
  DisposableEffect(readerControls) {
    onDispose { readerControls?.canScroll = { false } }
  }
  val hapticFeedback = LocalHapticFeedback.current
  val coroutineScope = rememberCoroutineScope()
  val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
  val requestTransferNotifications = {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      notificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
  }
  val saveDocument = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val document = pendingDownload?.let { saved -> runCatching {
      DocumentNode(requireNotNull(saved.getString("uri")), requireNotNull(saved.getString("name")),
        requireNotNull(saved.getString("path")), DocumentKind.valueOf(requireNotNull(saved.getString("kind"))),
        saved.getLong("size"), lastModified = saved.getLong("modified"))
    }.getOrNull() }
    pendingDownload = null
    if (result.resultCode == Activity.RESULT_OK && document != null) result.data?.data?.let { uri ->
      runCatching { context.contentResolver.takePersistableUriPermission(uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        .onFailure { runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
      requestTransferNotifications()
      viewModel.downloadDocument(document, uri)
    }
  }
  val saveReaderHtml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri -> viewModel.saveHtmlExport(uri) }
  LaunchedEffect(uiState.htmlExport?.file?.absolutePath) { uiState.htmlExport?.let { saveReaderHtml.launch(it.name) } }
  val readerActions = ReaderBridgeActions(
    outline = viewModel::receiveOutline, heading = viewModel::receiveHeading,
    options = viewModel::updateReaderOptions, bookmark = viewModel::toggleReadingBookmark,
    exportHtml = viewModel::prepareHtmlExport,
  )
  val openSingle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.openSingleDocument(uri)
  }
  val openSingleFile = { openSingle.launch(arrayOf("text/*", "image/*", "application/pdf", "application/octet-stream", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.presentationml.presentation")) }
  val lifecycleOwner = LocalLifecycleOwner.current
  LaunchedEffect(lifecycleOwner, viewModel) {
    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) { delay(2500); viewModel.checkLocalDocumentChange() }
    }
  }
  val openFolder =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) viewModel.openFolder(uri)
    }
  val localNetworkPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        val pendingFolder = pendingSmbFolder
        pendingSmbFolder = null
        if (pendingFolder != null) {
          viewModel.openSavedFolder(pendingFolder)
        } else {
          showSmbConnections = true
        }
      } else {
        Toast.makeText(
            context,
            localNetworkPermissionDeniedMessage,
            Toast.LENGTH_LONG,
          )
          .show()
      }
    }
  val openSmbConnections = {
    pendingSmbFolder = null
    if (
      Build.VERSION.SDK_INT >= 37 &&
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      localNetworkPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
    } else {
      showSmbConnections = true
    }
  }

  LaunchedEffect(uiState.errorMessage) {
    val message = uiState.errorMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(message)
    viewModel.clearError()
  }
  LaunchedEffect(offlineState.message, offlineState.busy) {
    if (!offlineState.busy) offlineState.message?.let { message ->
      snackbarHostState.showSnackbar(message)
      viewModel.offlineTransfers.clearMessage()
    }
  }

  LaunchedEffect(uiState.activeDocument?.uri) {
    headingRequest = null
    showTocSheet = false
    edgePanel = null
  }

  ImmersiveSystemBarsEffect(uiState.isFocusMode && uiState.settings.immersiveSystemBars)
  val edgeGesturesEnabled =
    uiState.activeDocument != null &&
      (!uiState.settings.edgeGesturesFocusOnly || uiState.isFocusMode)
  SystemGestureExclusionEffect(
    excludeLeft = edgeGesturesEnabled && uiState.settings.gestureBindings.isBound(GestureTrigger.EdgeLeftIn),
    excludeRight = edgeGesturesEnabled && uiState.settings.gestureBindings.isBound(GestureTrigger.EdgeRightIn),
  )

  BoxWithConstraints(Modifier.fillMaxSize()) {
    val layout = classifyWindow(maxWidth.value.roundToInt(), maxHeight.value.roundToInt())
    val compactDocumentOpen = layout == WindowLayout.Compact && uiState.activeDocument != null
    val openDocumentExternally: (DocumentNode) -> Unit = { document ->
      if (SmbDocumentUri.isSmb(document.uri)) {
        Toast.makeText(context, smbPreparingExternalMessage, Toast.LENGTH_SHORT).show()
      }
      coroutineScope.launch {
        runCatching { viewModel.externalDocumentUri(document) }
          .onSuccess { uri ->
            openExternalDocument(
              context = context,
              document = document,
              uri = uri,
              mimeType = viewModel.resourceMimeType(document.uri),
            )
          }
          .onFailure { failure ->
            Toast.makeText(
                context,
                failure.message ?: prepareExternalErrorMessage,
                Toast.LENGTH_LONG,
              )
              .show()
          }
      }
    }
    val zoneGestureCooldown = remember { longArrayOf(0L) }
    val handleGestureTrigger: (GestureTrigger) -> Unit = gesture@{ trigger ->
      val current = viewModel.state.value
      val action = current.settings.gestureBindings.actionFor(trigger) ?: return@gesture
      if (current.activeDocument == null || current.isDocumentLoading || current.isTreeLoading) return@gesture
      if (trigger.isZoneTap) {
        if (edgePanel != null || showSettings || showTocSheet || showFolderSearch || showReadingBookmarks) return@gesture
        val now = android.os.SystemClock.uptimeMillis()
        if (now - zoneGestureCooldown[0] < 460L) return@gesture
        zoneGestureCooldown[0] = now
      }
      if (action == ViewerAction.GoBack && !current.canGoBack || action == ViewerAction.GoForward && !current.canGoForward) return@gesture
      if (current.settings.hapticFeedback) {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
      }
      when (action) {
        ViewerAction.ToggleFocus -> {
          edgePanel = null
          viewModel.toggleFocusMode()
        }
        ViewerAction.ToggleExplorer ->
          edgePanel = if (edgePanel == EdgePanel.Explorer) null else EdgePanel.Explorer
        ViewerAction.ToggleDetails ->
          edgePanel = if (edgePanel == EdgePanel.Details) null else EdgePanel.Details
        ViewerAction.ToggleControls ->
          edgePanel = if (edgePanel == EdgePanel.Controls) null else EdgePanel.Controls
        ViewerAction.OpenExternalApp -> openDocumentExternally(current.activeDocument)
        ViewerAction.GoBack -> viewModel.goBack()
        ViewerAction.GoForward -> viewModel.goForward()
      }
    }

    BackHandler(enabled = edgePanel != null || uiState.isFocusMode || compactDocumentOpen) {
      when {
        edgePanel != null -> edgePanel = null
        uiState.isFocusMode -> viewModel.exitFocusMode()
        else -> viewModel.closeCompactDocument()
      }
    }

    Scaffold(
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        if (offlineState.busy && !uiState.isFocusMode) Surface {
          OfflineTransferProgress(offlineState, { viewModel.offlineTransfers.cancel() },
            Modifier.navigationBarsPadding().clickable { showOffline = true }.padding(horizontal = 16.dp, vertical = 4.dp))
        }
      },
      topBar = {
        if (!uiState.isFocusMode) TopAppBar(
          title = {
            Text(
              text =
                if (compactDocumentOpen) {
                  uiState.activeDocument?.name.orEmpty()
                } else {
                  stringResource(R.string.app_name)
                },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          navigationIcon = {
            if (compactDocumentOpen) {
              IconButton(onClick = viewModel::closeCompactDocument) {
                Icon(
                  Icons.AutoMirrored.Outlined.ArrowBack,
                  contentDescription = stringResource(R.string.nav_back_to_explorer),
                )
              }
            }
          },
          actions = {
            if (layout == WindowLayout.Compact) {
              CompactFileActions(
                uiState = uiState,
                onLocal = { openFolder.launch(null) }, onSmb = openSmbConnections,
                onFile = openSingleFile, onDocumentBookmarks = { showReadingBookmarks = true },
                onOffline = { showOffline = true }, onSettings = { showSettings = true },
                onFocus = viewModel::toggleFocusMode, onWidth = { showWidthDialog = true },
                onSaved = { folder ->
                  if (SmbDocumentUri.isSmb(folder.uri) && Build.VERSION.SDK_INT >= 37 && ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                    pendingSmbFolder = folder
                    localNetworkPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
                  } else viewModel.openSavedFolder(folder)
                },
              )
            } else {
            if (uiState.activeDocument?.kind == DocumentKind.Markdown && layout != WindowLayout.Large) {
              IconButton(onClick = { showTocSheet = true }) {
                Icon(
                  Icons.AutoMirrored.Outlined.MenuBook,
                  contentDescription = stringResource(R.string.nav_toc),
                )
              }
            }
            if (uiState.activeDocument?.kind == DocumentKind.Markdown) {
              IconButton(onClick = { showWidthDialog = true }) {
                Icon(
                  Icons.Outlined.Tune,
                  contentDescription = stringResource(R.string.nav_content_width),
                )
              }
            }
            if (uiState.activeDocument != null) {
              IconButton(onClick = viewModel::toggleFocusMode) {
                Icon(
                  Icons.Outlined.CenterFocusStrong,
                  contentDescription = stringResource(R.string.nav_focus_mode),
                )
              }
            }
            if (
              uiState.activeDocument != null &&
                uiState.settings.showExternalOpenButton &&
                layout != WindowLayout.Compact
            ) {
              IconButton(onClick = { uiState.activeDocument?.let(openDocumentExternally) }) {
                Icon(
                  Icons.AutoMirrored.Outlined.OpenInNew,
                  contentDescription = stringResource(R.string.nav_open_external),
                )
              }
            }
            IconButton(onClick = openSingleFile) { Icon(Icons.Outlined.Description, stringResource(R.string.reader_open_file)) }
            IconButton(onClick = { showReadingBookmarks = true }) { Icon(Icons.Outlined.Bookmarks, stringResource(R.string.reader_document_bookmarks)) }
            SavedFoldersMenu(
              expanded = showRecent,
              folders = uiState.recentFolders,
              icon = Icons.Outlined.History,
              contentDescription = stringResource(R.string.nav_recent_folders),
              emptyMessage = stringResource(R.string.nav_recent_folders_empty),
              onExpandedChange = {
                showRecent = it
                if (it) showBookmarks = false
              },
              onSelect = {
                showRecent = false
                if (
                  SmbDocumentUri.isSmb(it.uri) &&
                    Build.VERSION.SDK_INT >= 37 &&
                    ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
                      PackageManager.PERMISSION_GRANTED
                ) {
                  pendingSmbFolder = it
                  localNetworkPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
                } else {
                  viewModel.openSavedFolder(it)
                }
              },
            )
            SavedFoldersMenu(
              expanded = showBookmarks,
              folders = uiState.bookmarks,
              icon = Icons.Outlined.Bookmarks,
              contentDescription = stringResource(R.string.nav_bookmarks),
              emptyMessage = stringResource(R.string.nav_bookmarks_empty),
              onExpandedChange = {
                showBookmarks = it
                if (it) showRecent = false
              },
              onSelect = {
                showBookmarks = false
                if (
                  SmbDocumentUri.isSmb(it.uri) &&
                    Build.VERSION.SDK_INT >= 37 &&
                    ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
                      PackageManager.PERMISSION_GRANTED
                ) {
                  pendingSmbFolder = it
                  localNetworkPermissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
                } else {
                  viewModel.openSavedFolder(it)
                }
              },
            )
            IconButton(
              onClick = {
                val initialUri =
                  uiState.rootFolder?.uri?.toUri()?.takeIf { it.scheme == "content" }
                openFolder.launch(initialUri)
              }
            ) {
              Icon(
                Icons.Outlined.FolderOpen,
                contentDescription = stringResource(R.string.nav_open_document_folder),
              )
            }
            IconButton(onClick = openSmbConnections) {
              Icon(
                Icons.Outlined.Storage,
                contentDescription = stringResource(R.string.nav_smb_folder),
              )
            }
            IconButton(onClick = { showOffline = true }) {
              Icon(Icons.Outlined.OfflinePin, stringResource(R.string.offline_library))
            }
            IconButton(onClick = { showSettings = true }) {
              Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
            }
            }
          },
        )
      },
    ) { innerPadding ->
      AdaptiveWorkspace(
        layout = layout,
        uiState = uiState,
        headingRequest = headingRequest,
        readerActions = readerActions,
        onSelectHeading = { item ->
          headingRequest = HeadingRequest(item.id, System.nanoTime())
          showTocSheet = false
        },
        onSelectDocument = viewModel::selectDocument,
        onRefresh = viewModel::refreshFolder,
        onSearchFolder = { showFolderSearch = true },
        onToggleBookmark = viewModel::toggleBookmark,
        onGoBack = viewModel::goBack,
        onGoForward = viewModel::goForward,
        onShowToc = { showTocSheet = true },
        resolveResource = viewModel::resolveResourceUri,
        isAllowedUri = viewModel::isAllowedUri,
        openResource = viewModel::openResource,
        openRandomAccessDocument = viewModel::openRandomAccessDocument,
        resourceMimeType = viewModel::resourceMimeType,
        onViewStateChanged = viewModel::saveDocumentViewState,
        onNavigate = viewModel::navigateToReference,
        onOpenExternal = { url ->
          runCatching {
              context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            }
            .onFailure {
              Toast.makeText(context, noLinkAppMessage, Toast.LENGTH_SHORT).show()
            }
        },
        onOpenDocumentExternal = openDocumentExternally,
        onDownloadDocument = { if (!offlineState.busy) downloadRequest = it else showOffline = true },
        onKeepOffline = { if (!offlineState.busy) offlineRequest = viewModel.offlineRequest(it) else showOffline = true },
        edgePanel = edgePanel,
        onDismissEdgePanel = { edgePanel = null },
        onToggleFocus = {
          edgePanel = null
          viewModel.toggleFocusMode()
        },
        onShowSettings = {
          edgePanel = null
          showSettings = true
        },
        onShowExplorer = { edgePanel = EdgePanel.Explorer },
        onShowDetails = { edgePanel = EdgePanel.Details },
        onGestureTrigger = handleGestureTrigger,
        modifier = Modifier.fillMaxSize().padding(innerPadding),
      )
    }

    if (showTocSheet && layout != WindowLayout.Large) {
      ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
        TocPanel(
          items = uiState.toc,
          currentId = uiState.currentHeading,
          onSelect = { item ->
            headingRequest = HeadingRequest(item.id, System.nanoTime())
            showTocSheet = false
          },
          modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 620.dp),
        )
      }
    }

    if (showWidthDialog) {
      ContentWidthDialog(
        currentWidth = uiState.contentWidth,
        onDismiss = { showWidthDialog = false },
        onWidthChanged = viewModel::setContentWidth,
      )
    }

    if (showReadingBookmarks) {
      ModalBottomSheet(onDismissRequest = { showReadingBookmarks = false }) {
        Text(stringResource(R.string.reader_document_bookmarks), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 500.dp)) {
          items(uiState.readingBookmarks) { bookmark ->
            Column(Modifier.fillMaxWidth().clickable { showReadingBookmarks = false; viewModel.openReadingBookmark(bookmark) }.padding(16.dp)) {
              Text(bookmark.title, style = MaterialTheme.typography.bodyLarge)
              Text(bookmark.path, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
          }
          if (uiState.readingBookmarks.isEmpty()) item { Text(stringResource(R.string.nav_bookmarks_empty), Modifier.padding(16.dp)) }
        }
      }
    }
    if (showFolderSearch) {
      ModalBottomSheet(onDismissRequest = { showFolderSearch = false; viewModel.cancelFolderSearch() }) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
          Text(stringResource(R.string.reader_search_contents), style = MaterialTheme.typography.titleMedium)
          Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(folderQuery, { folderQuery = it.take(200) }, Modifier.weight(1f), singleLine = true,
              label = { Text(stringResource(R.string.reader_search_hint)) })
            TextButton(onClick = { viewModel.searchFolder(folderQuery) }, enabled = folderQuery.isNotBlank() && !uiState.searchRunning) {
              Text(stringResource(R.string.reader_search_contents))
            }
          }
          if (uiState.searchRunning) CircularProgressIndicator(Modifier.padding(12.dp))
          else Text(stringResource(R.string.reader_search_results, uiState.searchResults.size, uiState.searchSkipped), Modifier.padding(vertical = 8.dp))
          if (uiState.searchLimited) Text(stringResource(R.string.reader_search_limited))
          if (!uiState.searchRunning && uiState.searchResults.isEmpty()) Text(stringResource(R.string.reader_no_results))
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 450.dp)) {
            items(uiState.searchResults) { result ->
              Column(Modifier.fillMaxWidth().clickable { showFolderSearch = false; viewModel.openSearchResult(result, uiState.searchQuery) }.padding(vertical = 10.dp)) {
                Text("${result.document.relativePath}:${result.line}", color = MaterialTheme.colorScheme.primary)
                Text(result.preview, maxLines = 3, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
    }

    if (showSettings) {
      ViewerSettingsDialog(
        language = appLanguage,
        settings = uiState.settings,
        onLanguageChanged = { language ->
          if (AppLanguagePreferences.set(context, language)) {
            context.findActivity()?.recreate()
          } else {
            Toast.makeText(context, settingsSaveErrorMessage, Toast.LENGTH_SHORT).show()
          }
        },
        onSettingChanged = viewModel::updateSetting,
        onScreenAwakeModeChanged = viewModel::updateScreenAwakeMode,
        onGestureBindingChanged = viewModel::bindGesture,
        onResetGestureBindings = viewModel::resetGestureBindings,
        onDismiss = { showSettings = false },
      )
    }

    if (showSmbConnections) {
      SmbConnectionsDialog(
        profiles = uiState.smbProfiles,
        locations = uiState.smbLocations,
        isConnecting = uiState.isTreeLoading,
        lastOpenedLocationId = uiState.lastOpenedSmbLocationId,
        openGeneration = uiState.smbOpenGeneration,
        onOpenLocation = { locationId -> viewModel.openSmbLocation(locationId) },
        onSaveAndOpen = { profile, location -> viewModel.openSmbLocation(profile, location) },
        onSaveProfile = viewModel::saveSmbProfile,
        onDeleteProfile = viewModel::deleteSmbProfile,
        onDeleteLocation = viewModel::deleteSmbLocation,
        onKeepOffline = { locationId ->
          showSmbConnections = false
          if (!offlineState.busy) offlineRequest = viewModel.offlineRequest(locationId) else showOffline = true
        },
        onForgetPassword = viewModel::forgetSmbPassword,
        onListShares = viewModel::listSmbShares,
        onListDirectories = viewModel::listSmbDirectories,
        onDismiss = { showSmbConnections = false },
      )
    }
    offlineRequest?.let { request ->
      OfflineFolderDialog(request, viewModel::inspectOfflineFolder,
        onSave = { includeVideos ->
          requestTransferNotifications()
          viewModel.keepOffline(request, includeVideos)
          offlineRequest = null
          showOffline = true
        }, onDismiss = { offlineRequest = null })
    }
    downloadRequest?.let { document ->
      DownloadFileDialog(document,
        onSave = {
          pendingDownload = Bundle().apply {
            putString("uri", document.uri); putString("name", document.name)
            putString("path", document.relativePath); putString("kind", document.kind.name)
            putLong("size", document.sizeBytes); putLong("modified", document.lastModified)
          }
          downloadRequest = null
          saveDocument.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(viewModel.resourceMimeType(document.uri)).putExtra(Intent.EXTRA_TITLE, document.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
        },
        onKeepFolder = {
          // Keep the opened root, so ../images and sibling HTML assets stay inside the snapshot.
          downloadRequest = null
          uiState.root?.let { offlineRequest = viewModel.offlineRequest(it) }
        }, onDismiss = { downloadRequest = null })
    }
    if (showOffline) {
      OfflineLibraryDialog(offlineState,
        onOpen = { viewModel.openOfflineFolder(it.id); showOffline = false },
        onSync = { record, force -> requestTransferNotifications(); viewModel.syncOffline(record, force) },
        onRemove = viewModel::removeOffline, onCancel = { viewModel.offlineTransfers.cancel() },
        onDismiss = { showOffline = false })
    }
  }
}

@Composable
private fun CompactFileActions(
  uiState: ViewerUiState,
  onFile: () -> Unit, onDocumentBookmarks: () -> Unit,
  onLocal: () -> Unit, onSmb: () -> Unit, onOffline: () -> Unit, onSettings: () -> Unit,
  onFocus: () -> Unit, onWidth: () -> Unit, onSaved: (FolderReference) -> Unit,
) {
  var menu by remember { mutableStateOf(false) }
  IconButton(onClick = onLocal) { Icon(Icons.Outlined.FolderOpen, stringResource(R.string.nav_open_document_folder)) }
  IconButton(onClick = onSmb) { Icon(Icons.Outlined.Storage, stringResource(R.string.nav_smb_folder)) }
  IconButton(onClick = onOffline) { Icon(Icons.Outlined.OfflinePin, stringResource(R.string.offline_library)) }
  Box {
    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.offline_more)) }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
      DropdownMenuItem(text = { Text(stringResource(R.string.reader_open_file)) }, onClick = { menu = false; onFile() })
      DropdownMenuItem(text = { Text(stringResource(R.string.reader_document_bookmarks)) }, onClick = { menu = false; onDocumentBookmarks() })
      DropdownMenuItem(text = { Text(stringResource(R.string.settings_title)) }, onClick = { menu = false; onSettings() })
      if (uiState.activeDocument != null) {
        DropdownMenuItem(text = { Text(stringResource(R.string.nav_focus_mode)) }, onClick = { menu = false; onFocus() })
      }
      if (uiState.activeDocument?.kind == DocumentKind.Markdown) {
        DropdownMenuItem(text = { Text(stringResource(R.string.nav_content_width)) }, onClick = { menu = false; onWidth() })
      }
      if (uiState.bookmarks.isNotEmpty()) {
        HorizontalDivider()
        Text(stringResource(R.string.nav_bookmarks), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelSmall)
        uiState.bookmarks.forEach { folder ->
          DropdownMenuItem(text = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick = { menu = false; onSaved(folder) })
        }
      }
      if (uiState.recentFolders.isNotEmpty()) {
        HorizontalDivider()
        Text(stringResource(R.string.nav_recent_folders), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelSmall)
        uiState.recentFolders.forEach { folder ->
          DropdownMenuItem(text = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick = { menu = false; onSaved(folder) })
        }
      }
    }
  }
}

@Composable
private fun AdaptiveWorkspace(
  layout: WindowLayout,
  uiState: ViewerUiState,
  headingRequest: HeadingRequest?,
  readerActions: ReaderBridgeActions,
  onSelectHeading: (TocItem) -> Unit,
  onSelectDocument: (DocumentNode) -> Unit,
  onRefresh: () -> Unit,
  onSearchFolder: () -> Unit,
  onToggleBookmark: () -> Unit,
  onGoBack: () -> Unit,
  onGoForward: () -> Unit,
  onShowToc: () -> Unit,
  resolveResource: (String, String) -> String?,
  isAllowedUri: (String) -> Boolean,
  openResource: (String) -> java.io.InputStream?,
  openRandomAccessDocument: (String) -> RandomAccessDocument?,
  resourceMimeType: (String) -> String,
  onViewStateChanged: (String, String) -> Unit,
  onNavigate: (String, String) -> Unit,
  onOpenExternal: (String) -> Unit,
  onOpenDocumentExternal: (DocumentNode) -> Unit,
  onDownloadDocument: (DocumentNode) -> Unit,
  onKeepOffline: (DocumentNode) -> Unit,
  edgePanel: EdgePanel?,
  onDismissEdgePanel: () -> Unit,
  onToggleFocus: () -> Unit,
  onShowSettings: () -> Unit,
  onShowExplorer: () -> Unit,
  onShowDetails: () -> Unit,
  onGestureTrigger: (GestureTrigger) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bookmarked = uiState.rootFolder?.uri?.let { uri -> uiState.bookmarks.any { it.uri == uri } } == true

  val explorer: @Composable (Modifier) -> Unit = { panelModifier ->
    DocumentTreePanel(
      root = uiState.root,
      activeDocument = uiState.activeDocument,
      expandedFolders = uiState.expandedFolders,
      isLoading = uiState.isTreeLoading,
      isBookmarked = bookmarked,
      onSelect = onSelectDocument,
      onRefresh = onRefresh,
      onSearchFolder = onSearchFolder,
      onToggleBookmark = onToggleBookmark,
      onKeepOffline = onKeepOffline,
      modifier = panelModifier,
    )
  }
  val document: @Composable (Modifier, Boolean) -> Unit = { panelModifier, showTocAction ->
    DocumentPane(
      document = uiState.activeDocument,
      markdown = uiState.markdown,
      isLoading = uiState.isDocumentLoading,
      documentErrorMessage = uiState.documentErrorMessage,
      contentWidth = uiState.contentWidth,
      canGoBack = uiState.canGoBack,
      canGoForward = uiState.canGoForward,
      showTocAction = showTocAction,
      headingRequest = headingRequest,
      fragment = uiState.fragment, navigationId = uiState.navigationId,
      readerOptions = uiState.readerOptions, readerActions = readerActions, findQuery = uiState.findQuery,
      initialViewState = uiState.viewState,
      settings = uiState.settings,
      focusMode = uiState.isFocusMode,
      viewerControlsVisible = !uiState.isFocusMode || edgePanel == EdgePanel.Controls,
      showDocumentHeader = !uiState.isFocusMode,
      showDocumentExternalButton = layout == WindowLayout.Compact,
      onGoBack = onGoBack,
      onGoForward = onGoForward,
      onShowToc = onShowToc,
      resolveResource = resolveResource,
      isAllowedUri = isAllowedUri,
      openResource = openResource,
      openRandomAccessDocument = openRandomAccessDocument,
      resourceMimeType = resourceMimeType,
      onViewStateChanged = onViewStateChanged,
      onGestureTrigger = onGestureTrigger,
      onNavigate = onNavigate,
      onOpenExternal = onOpenExternal,
      onOpenDocumentExternal = onOpenDocumentExternal,
      onDownloadDocument = onDownloadDocument,
      modifier = panelModifier,
    )
  }

  Box(modifier) {
    if (uiState.isFocusMode) {
      document(Modifier.fillMaxSize(), false)
    } else {
      when (layout) {
        WindowLayout.Compact -> {
          if (uiState.activeDocument == null) {
            explorer(Modifier.fillMaxSize())
          } else {
            document(Modifier.fillMaxSize(), false)
          }
        }
        WindowLayout.Medium, WindowLayout.Expanded -> {
          val explorerWidth = if (layout == WindowLayout.Medium) 260.dp else 300.dp
          Row(Modifier.fillMaxSize()) {
            explorer(Modifier.width(explorerWidth).fillMaxHeight())
            VerticalDivider()
            document(Modifier.weight(1f).fillMaxHeight(), true)
          }
        }
        WindowLayout.Large -> {
          Row(Modifier.fillMaxSize()) {
            explorer(Modifier.width(320.dp).fillMaxHeight())
            VerticalDivider()
            document(Modifier.weight(1f).fillMaxHeight(), false)
            if (uiState.activeDocument?.kind == DocumentKind.Markdown) {
              VerticalDivider()
              TocPanel(
                items = uiState.toc,
          currentId = uiState.currentHeading,
                onSelect = onSelectHeading,
                modifier = Modifier.width(280.dp).fillMaxHeight(),
              )
            }
          }
        }
      }
    }

    if (edgePanel != null) {
      Box(
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.34f))
          .clickable(onClick = onDismissEdgePanel),
      )
    }

    AnimatedVisibility(
      visible = edgePanel == EdgePanel.Explorer,
      modifier = Modifier.align(Alignment.CenterStart),
      enter = slideInHorizontally { -it } + fadeIn(),
      exit = slideOutHorizontally { -it } + fadeOut(),
    ) {
      Surface(
        modifier =
          Modifier.widthIn(max = 380.dp)
            .fillMaxWidth()
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .dismissOnHorizontalSwipe(
              dismissOnPositive = false,
              onDismiss = onDismissEdgePanel,
            )
            .shadow(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
      ) {
        DocumentTreePanel(
          root = uiState.root,
          activeDocument = uiState.activeDocument,
          expandedFolders = uiState.expandedFolders,
          isLoading = uiState.isTreeLoading,
          isBookmarked = bookmarked,
          onSelect = { node ->
            onSelectDocument(node)
            if (!node.isFolder) onDismissEdgePanel()
          },
          onRefresh = onRefresh,
      onSearchFolder = onSearchFolder,
          onToggleBookmark = onToggleBookmark,
          onKeepOffline = onKeepOffline,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    AnimatedVisibility(
      visible = edgePanel == EdgePanel.Details,
      modifier = Modifier.align(Alignment.CenterEnd),
      enter = slideInHorizontally { it } + fadeIn(),
      exit = slideOutHorizontally { it } + fadeOut(),
    ) {
      Surface(
        modifier =
          Modifier.widthIn(max = 380.dp)
            .fillMaxWidth()
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .dismissOnHorizontalSwipe(
              dismissOnPositive = true,
              onDismiss = onDismissEdgePanel,
            )
            .shadow(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
      ) {
        if (uiState.activeDocument?.kind == DocumentKind.Markdown) {
          TocPanel(
            items = uiState.toc,
          currentId = uiState.currentHeading,
            onSelect = { item ->
              onSelectHeading(item)
              onDismissEdgePanel()
            },
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          DocumentInfoPanel(uiState.activeDocument, Modifier.fillMaxSize())
        }
      }
    }

    AnimatedVisibility(
      visible = edgePanel == EdgePanel.Controls,
      modifier = Modifier.align(Alignment.TopCenter),
      enter = slideInVertically { -it } + fadeIn(),
      exit = slideOutVertically { -it } + fadeOut(),
    ) {
      FocusControlsPanel(
        document = uiState.activeDocument,
        canGoBack = uiState.canGoBack,
        canGoForward = uiState.canGoForward,
        focusMode = uiState.isFocusMode,
        onGoBack = onGoBack,
        onGoForward = onGoForward,
        onShowExplorer = onShowExplorer,
        onShowDetails = onShowDetails,
        onToggleFocus = onToggleFocus,
        onShowSettings = onShowSettings,
        showExternalOpen = uiState.settings.showExternalOpenButton,
        onOpenExternal = { uiState.activeDocument?.let(onOpenDocumentExternal) },
        onDismiss = onDismissEdgePanel,
        modifier = Modifier.align(Alignment.TopCenter),
      )
    }
  }
}

@Composable
private fun FocusControlsPanel(
  document: DocumentNode?,
  canGoBack: Boolean,
  canGoForward: Boolean,
  focusMode: Boolean,
  onGoBack: () -> Unit,
  onGoForward: () -> Unit,
  onShowExplorer: () -> Unit,
  onShowDetails: () -> Unit,
  onToggleFocus: () -> Unit,
  onShowSettings: () -> Unit,
  showExternalOpen: Boolean,
  onOpenExternal: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier =
      modifier.fillMaxWidth()
        .statusBarsPadding()
        .dismissOnVerticalSwipe(dismissOnPositive = false, onDismiss = onDismiss)
        .shadow(12.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 4.dp,
  ) {
    Column {
      Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          document?.name ?: stringResource(R.string.nav_document_tools),
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelLarge,
        )
        IconButton(onClick = onDismiss) {
          Icon(
            Icons.Outlined.Close,
            contentDescription = stringResource(R.string.nav_close_document_tools),
          )
        }
      }
      HorizontalDivider()
      Row(
        modifier = Modifier.fillMaxWidth().height(56.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onGoBack, enabled = canGoBack) {
          Icon(
            Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.nav_previous_document),
          )
        }
        IconButton(onClick = onGoForward, enabled = canGoForward) {
          Icon(
            Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = stringResource(R.string.nav_next_document),
          )
        }
        IconButton(onClick = onShowExplorer) {
          Icon(Icons.Outlined.FolderOpen, contentDescription = stringResource(R.string.nav_explorer))
        }
        IconButton(onClick = onShowDetails, enabled = document != null) {
          Icon(
            if (document?.kind == DocumentKind.Markdown) {
              Icons.AutoMirrored.Outlined.MenuBook
            } else {
              Icons.Outlined.Info
            },
            contentDescription =
              if (document?.kind == DocumentKind.Markdown) {
                stringResource(R.string.nav_toc)
              } else {
                stringResource(R.string.nav_document_info)
              },
          )
        }
        IconButton(onClick = onToggleFocus, enabled = document != null) {
          Icon(
            if (focusMode) Icons.Outlined.FullscreenExit else Icons.Outlined.CenterFocusStrong,
            contentDescription =
              if (focusMode) {
                stringResource(R.string.nav_exit_focus_mode)
              } else {
                stringResource(R.string.nav_focus_mode)
              },
          )
        }
        if (showExternalOpen && document != null) {
          IconButton(onClick = onOpenExternal) {
            Icon(
              Icons.AutoMirrored.Outlined.OpenInNew,
              contentDescription = stringResource(R.string.nav_open_external),
            )
          }
        }
        IconButton(onClick = onShowSettings) {
          Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
        }
      }
    }
  }
}

@Composable
private fun DocumentInfoPanel(document: DocumentNode?, modifier: Modifier = Modifier) {
  Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
    Row(
      modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.Outlined.Info,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.primary,
      )
      Spacer(Modifier.width(10.dp))
      Text(stringResource(R.string.document_info_title), style = MaterialTheme.typography.labelLarge)
    }
    HorizontalDivider()
    if (document == null) {
      Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
          stringResource(R.string.document_none_selected),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        InfoRow(stringResource(R.string.document_info_name), document.name)
        InfoRow(stringResource(R.string.document_info_type), documentKindDisplayName(document.kind))
        InfoRow(stringResource(R.string.document_info_size), formatFileSize(document.sizeBytes))
        InfoRow(
          stringResource(R.string.document_info_path),
          document.relativePath.ifBlank { document.name },
        )
      }
    }
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
    Text(value, style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun documentKindDisplayName(kind: DocumentKind): String =
  when (kind) {
    DocumentKind.Folder -> stringResource(R.string.document_kind_folder)
    DocumentKind.Markdown -> stringResource(R.string.document_kind_markdown)
    DocumentKind.Image -> stringResource(R.string.document_kind_image)
    DocumentKind.Pdf -> stringResource(R.string.document_kind_pdf)
    DocumentKind.Video -> stringResource(R.string.document_kind_video)
    DocumentKind.Word -> stringResource(R.string.document_kind_word)
    DocumentKind.Presentation -> stringResource(R.string.document_kind_presentation)
    DocumentKind.Html -> stringResource(R.string.document_kind_html)
    DocumentKind.Resource -> stringResource(R.string.document_kind_html_resource)
  }

private fun openExternalDocument(
  context: Context,
  document: DocumentNode,
  uri: android.net.Uri,
  mimeType: String,
) {
  val target =
    Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType)
      clipData = ClipData.newRawUri(document.name, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  runCatching {
      context.startActivity(Intent.createChooser(target, context.getString(R.string.external_chooser_title)))
    }
    .onFailure {
      Toast.makeText(context, context.getString(R.string.error_no_document_app), Toast.LENGTH_SHORT).show()
    }
}

private fun formatFileSize(bytes: Long): String {
  if (bytes < 1_024) return "$bytes B"
  val units = listOf("KB", "MB", "GB")
  var value = bytes.toDouble()
  var unitIndex = -1
  while (value >= 1_024 && unitIndex < units.lastIndex) {
    value /= 1_024
    unitIndex += 1
  }
  return String.format(Locale.ROOT, "%.1f %s", value, units[unitIndex])
}

private fun Modifier.dismissOnHorizontalSwipe(
  dismissOnPositive: Boolean,
  onDismiss: () -> Unit,
): Modifier =
  pointerInput(dismissOnPositive, onDismiss) {
    var distance = 0f
    val threshold = 72.dp.toPx()
    detectHorizontalDragGestures(
      onDragStart = { distance = 0f },
      onDragCancel = { distance = 0f },
      onDragEnd = {
        if ((dismissOnPositive && distance >= threshold) || (!dismissOnPositive && distance <= -threshold)) {
          onDismiss()
        }
        distance = 0f
      },
    ) { change, amount ->
      distance += amount
      if (distance.absoluteValue > 8.dp.toPx()) change.consume()
    }
  }

private fun Modifier.dismissOnVerticalSwipe(
  dismissOnPositive: Boolean,
  onDismiss: () -> Unit,
): Modifier =
  pointerInput(dismissOnPositive, onDismiss) {
    var distance = 0f
    val threshold = 64.dp.toPx()
    detectVerticalDragGestures(
      onDragStart = { distance = 0f },
      onDragCancel = { distance = 0f },
      onDragEnd = {
        if ((dismissOnPositive && distance >= threshold) || (!dismissOnPositive && distance <= -threshold)) {
          onDismiss()
        }
        distance = 0f
      },
    ) { change, amount ->
      distance += amount
      if (distance.absoluteValue > 8.dp.toPx()) change.consume()
    }
  }

@Composable
private fun ImmersiveSystemBarsEffect(enabled: Boolean) {
  val context = LocalContext.current
  val view = LocalView.current
  DisposableEffect(context, view, enabled) {
    val activity = context.findActivity()
    val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
    if (enabled) {
      controller?.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller?.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      controller?.show(WindowInsetsCompat.Type.systemBars())
    }
    onDispose {
      if (enabled) controller?.show(WindowInsetsCompat.Type.systemBars())
    }
  }
}

@Composable
private fun SystemGestureExclusionEffect(excludeLeft: Boolean, excludeRight: Boolean) {
  val view = LocalView.current
  DisposableEffect(view, excludeLeft, excludeRight) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@DisposableEffect onDispose {}

    fun updateExclusions() {
      if (view.width <= 0 || view.height <= 0) return
      val density = view.resources.displayMetrics.density
      val edgeWidth = (24f * density).roundToInt().coerceAtLeast(1)
      val segmentHeight = (200f * density).roundToInt().coerceAtMost(view.height)
      val top = (view.height - segmentHeight) / 2
      val bottom = top + segmentHeight
      view.systemGestureExclusionRects =
        buildList {
          if (excludeLeft) add(Rect(0, top, edgeWidth, bottom))
          if (excludeRight) add(Rect(view.width - edgeWidth, top, view.width, bottom))
        }
    }

    val layoutListener =
      View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateExclusions() }
    view.addOnLayoutChangeListener(layoutListener)
    updateExclusions()
    onDispose {
      view.removeOnLayoutChangeListener(layoutListener)
      view.systemGestureExclusionRects = emptyList()
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
private fun SavedFoldersMenu(
  expanded: Boolean,
  folders: List<FolderReference>,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  emptyMessage: String,
  onExpandedChange: (Boolean) -> Unit,
  onSelect: (FolderReference) -> Unit,
) {
  Box {
    IconButton(onClick = { onExpandedChange(!expanded) }) {
      Icon(icon, contentDescription = contentDescription)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
      if (folders.isEmpty()) {
        DropdownMenuItem(text = { Text(emptyMessage) }, onClick = { onExpandedChange(false) }, enabled = false)
      } else {
        folders.forEach { folder ->
          DropdownMenuItem(
            text = {
              androidx.compose.foundation.layout.Column {
                Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  folder.uri,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            },
            onClick = { onSelect(folder) },
          )
        }
      }
    }
  }
}

@Composable
private fun ContentWidthDialog(
  currentWidth: Int,
  onDismiss: () -> Unit,
  onWidthChanged: (Int) -> Unit,
) {
  var width by remember(currentWidth) { mutableFloatStateOf(currentWidth.toFloat()) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.content_width_title)) },
    text = {
      androidx.compose.foundation.layout.Column {
        Text("${width.roundToInt()} dp", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
          value = width,
          onValueChange = { width = it },
          valueRange = 560f..1600f,
          onValueChangeFinished = { onWidthChanged(width.roundToInt()) },
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onWidthChanged(width.roundToInt())
          onDismiss()
        }
      ) {
        Text(stringResource(R.string.common_done))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
    },
  )
}
