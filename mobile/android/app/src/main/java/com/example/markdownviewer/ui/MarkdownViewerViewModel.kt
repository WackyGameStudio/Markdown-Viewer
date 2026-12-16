package com.example.markdownviewer.ui

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.markdownviewer.R
import com.example.markdownviewer.data.AppLanguagePreferences
import com.example.markdownviewer.data.FolderPreferences
import com.example.markdownviewer.data.OfflineCollection
import com.example.markdownviewer.data.OfflineFolderUri
import com.example.markdownviewer.data.OfflineRemoteFile
import com.example.markdownviewer.data.OfflineSource
import com.example.markdownviewer.data.OfflineStore
import com.example.markdownviewer.data.OfflineTransfers
import com.example.markdownviewer.data.SmbCredentialState
import com.example.markdownviewer.data.RandomAccessDocument
import com.example.markdownviewer.data.SafDocumentRepository
import com.example.markdownviewer.data.SmbConnectionConfig
import com.example.markdownviewer.data.SmbConnectionPreferences
import com.example.markdownviewer.data.SmbDirectoryEntry
import com.example.markdownviewer.data.SmbDocumentRepository
import com.example.markdownviewer.data.SmbDocumentUri
import com.example.markdownviewer.data.SmbFolderLocation
import com.example.markdownviewer.data.SmbSavedState
import com.example.markdownviewer.data.SmbServerProfile
import com.example.markdownviewer.data.SmbShareInfo
import com.example.markdownviewer.data.ViewerSettingKey
import com.example.markdownviewer.data.ViewerSettings
import com.example.markdownviewer.data.ViewerSettingsRepository
import com.example.markdownviewer.data.ReaderPreferences
import com.example.markdownviewer.data.ReaderOptions
import com.example.markdownviewer.data.ReadingBookmark
import com.example.markdownviewer.model.DocumentKind
import com.example.markdownviewer.model.DocumentNode
import com.example.markdownviewer.model.FolderReference
import com.example.markdownviewer.model.GestureTrigger
import com.example.markdownviewer.model.TocItem
import com.example.markdownviewer.model.ViewerAction
import com.example.markdownviewer.model.flatten
import java.util.Locale
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

data class OfflineFolderRequest(val name: String, val config: SmbConnectionConfig, val source: OfflineSource)
data class HtmlExportRequest(val file: java.io.File, val name: String)
data class MarkdownSearchResult(val document: DocumentNode, val line: Int, val preview: String)

data class ViewerUiState(
  val root: DocumentNode? = null,
  val rootFolder: FolderReference? = null,
  val activeDocument: DocumentNode? = null,
  val markdown: String = "",
  val toc: List<TocItem> = emptyList(),
  val currentHeading: String = "",
  val fragment: String? = null,
  val navigationId: Long = 0,
  val readerOptions: ReaderOptions = ReaderOptions(),
  val readingBookmarks: List<ReadingBookmark> = emptyList(),
  val htmlExport: HtmlExportRequest? = null,
  val searchResults: List<MarkdownSearchResult> = emptyList(),
  val searchRunning: Boolean = false,
  val searchSkipped: Int = 0,
  val searchLimited: Boolean = false,
  val searchQuery: String = "",
  val findQuery: String = "",
  val expandedFolders: Set<String> = emptySet(),
  val recentFolders: List<FolderReference> = emptyList(),
  val bookmarks: List<FolderReference> = emptyList(),
  val smbProfiles: List<SmbServerProfile> = emptyList(),
  val smbLocations: List<SmbFolderLocation> = emptyList(),
  val contentWidth: Int = 900,
  val settings: ViewerSettings = ViewerSettings(),
  val isFocusMode: Boolean = false,
  val viewState: String? = null,
  val isTreeLoading: Boolean = false,
  val lastOpenedSmbLocationId: String? = null,
  val smbOpenGeneration: Long = 0L,
  val isDocumentLoading: Boolean = false,
  val documentErrorMessage: String? = null,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val errorMessage: String? = null,
)

class MarkdownViewerViewModel(application: Application) : AndroidViewModel(application) {
  private val repository = SafDocumentRepository(application)
  private val smbRepository = SmbDocumentRepository(application)
  val offlineTransfers = OfflineTransfers.get(application)
  private val preferences = FolderPreferences(application)
  private val smbPreferences = SmbConnectionPreferences(application)
  private val initialSmbState = smbPreferences.snapshot()
  private val settingsRepository = ViewerSettingsRepository(application)
  private val readerPreferences = ReaderPreferences(application)
  private val mutableState =
    MutableStateFlow(
      ViewerUiState(
        recentFolders = preferences.recentFolders(),
        bookmarks = preferences.bookmarks(),
        smbProfiles = initialSmbState.profiles,
        smbLocations = initialSmbState.locations,
        contentWidth = preferences.contentWidth(),
        readerOptions = readerPreferences.options(),
        readingBookmarks = readerPreferences.bookmarks(),
      )
    )

  val state: StateFlow<ViewerUiState> = mutableState.asStateFlow()

  @Volatile private var nodesByPath: Map<String, DocumentNode> = emptyMap()
  @Volatile private var nodesByUri: Map<String, DocumentNode> = emptyMap()
  @Volatile private var smbProfilesById: Map<String, SmbServerProfile> =
    initialSmbState.profiles.associateBy(SmbServerProfile::id)
  @Volatile private var smbLocationsById: Map<String, SmbFolderLocation> =
    initialSmbState.locations.associateBy(SmbFolderLocation::id)
  private data class NavigationEntry(val node: DocumentNode, val fragment: String? = null, val viewState: String? = null)
  private var history: List<NavigationEntry> = emptyList()
  private var historyIndex = -1
  private var documentLoadId = 0L
  private var folderLoadId = 0L
  private val documentViewStates = readerPreferences.viewStates().toMutableMap()
  private var savePositionsJob: Job? = null
  private var pendingBookmark: ReadingBookmark? = null
  private var observedLocalStamp: Pair<String, Pair<Long, Long>?>? = null
  private var searchJob: Job? = null
  private var htmlExportJob: Job? = null
  private var searchGeneration = 0L
  private val validatedOfficeUris = ConcurrentHashMap.newKeySet<String>()

  init {
    viewModelScope.launch {
      settingsRepository.settings.collect { settings ->
        mutableState.update { it.copy(settings = settings) }
      }
    }
    val latest = mutableState.value.recentFolders.firstOrNull()
    if (latest != null) {
      val smbConfig = smbConfigForUri(latest.uri)
      when {
        OfflineFolderUri.id(latest.uri) != null -> openOfflineFolder(requireNotNull(OfflineFolderUri.id(latest.uri)))
        smbConfig != null && hasLocalNetworkPermission() -> loadSmbConnection(smbConfig)
        repository.hasPersistedPermission(latest.uri.toUri()) ->
          openFolder(latest.uri.toUri(), persistPermission = false)
      }
    }
  }

  fun openFolder(uri: Uri, persistPermission: Boolean = true) {
    cancelFolderSearch()
    if (!android.provider.DocumentsContract.isTreeUri(uri)) { openSingleDocument(uri, persistPermission); return }
    val folderRequestId = ++folderLoadId
    if (persistPermission) {
      runCatching { repository.persistReadPermission(uri) }
        .onFailure { failure ->
          showError(failure.message ?: text(R.string.error_folder_permission_save))
          return
        }
    }

    viewModelScope.launch {
      documentLoadId += 1
      validatedOfficeUris.clear()
      mutableState.update {
        it.copy(
          root = null,
          rootFolder = null,
          activeDocument = null,
          markdown = "",
          toc = emptyList(),
          viewState = null,
          isFocusMode = false,
          expandedFolders = emptySet(),
          isTreeLoading = true,
          isDocumentLoading = false,
          documentErrorMessage = null,
          errorMessage = null,
        )
      }
      runCatching { repository.loadTree(uri) }
        .onSuccess { root ->
          if (folderRequestId != folderLoadId) return@onSuccess
          val folder = FolderReference(uri = uri.toString(), name = root.name)
          val allNodes = root.flatten().toList()
          val recentFolders = preferences.addRecent(folder)
          val bookmarks = mutableState.value.bookmarks
          repository.releasePermissionsExcept(
            (recentFolders.map { it.uri } + bookmarks.map { it.uri } + folder.uri).toSet()
          )
          nodesByPath = allNodes.associateBy { pathKey(it.relativePath) }
          nodesByUri = allNodes.associateBy(DocumentNode::uri)

          history = emptyList()
          historyIndex = -1
          mutableState.update {
            it.copy(
              root = root,
              rootFolder = folder,
              activeDocument = null,
              markdown = "",
              toc = emptyList(),
              viewState = null,
              expandedFolders = setOf(root.uri),
              recentFolders = recentFolders,
              isTreeLoading = false,
              canGoBack = false,
              canGoForward = false,
              errorMessage = null,
            )
          }
          restoreSession(folder)
        }
        .onFailure { failure ->
          if (folderRequestId != folderLoadId) return@onFailure
          nodesByPath = emptyMap()
          nodesByUri = emptyMap()
          mutableState.update {
            it.copy(
              isTreeLoading = false,
              errorMessage = failure.message ?: text(R.string.error_folder_load),
            )
          }
        }
    }
  }

  fun refreshFolder() {
    val folder = mutableState.value.rootFolder ?: return
    if (mutableState.value.activeDocument?.uri == folder.uri) {
      mutableState.value.activeDocument?.let { showDocument(it) }
      return
    }
    val requestId = ++folderLoadId
    mutableState.update { it.copy(isTreeLoading = true, errorMessage = null) }
    viewModelScope.launch {
      runCatching {
        val offlineId = OfflineFolderUri.id(folder.uri)
        val config = smbConfigForUri(folder.uri)
        when {
          offlineId != null -> withContext(Dispatchers.IO) { offlineTransfers.repository.loadTree(offlineId) }
          config != null -> smbRepository.loadTree(config)
          else -> repository.loadTree(folder.uri.toUri())
        }
      }.onSuccess { root ->
        if (requestId != folderLoadId || mutableState.value.rootFolder?.uri != folder.uri) return@onSuccess
        val active = mutableState.value.activeDocument
        val nodes = root.flatten().toList()
        nodesByPath = nodes.associateBy { pathKey(it.relativePath) }
        nodesByUri = nodes.associateBy(DocumentNode::uri)
        val priorEntry = history.getOrNull(historyIndex)
        history = history.mapNotNull { entry -> nodesByPath[pathKey(entry.node.relativePath)]?.let { entry.copy(node = it) } }
        historyIndex = priorEntry?.let { prior -> history.indexOfFirst { it.node.relativePath == prior.node.relativePath && it.fragment == prior.fragment } } ?: -1
        mutableState.update { it.copy(root = root, isTreeLoading = false,
          expandedFolders = it.expandedFolders.intersect(nodesByUri.keys) + root.uri,
          canGoBack = historyIndex > 0, canGoForward = historyIndex in 0 until history.lastIndex) }
        val refreshed = active?.let { nodesByPath[pathKey(it.relativePath)] }
        if (refreshed != null) showDocument(refreshed)
        else if (active != null) {
          closeCompactDocument()
          showError(text(R.string.error_linked_document_missing, active.name))
        }
      }.onFailure { failure ->
        if (requestId == folderLoadId) mutableState.update { it.copy(isTreeLoading = false, errorMessage = failure.message ?: text(R.string.error_folder_load)) }
      }
    }
  }

  fun openSingleDocument(uri: Uri, persistPermission: Boolean = true) {
    if (uri.scheme != "content") { showError(text(R.string.error_document_read)); return }
    val requestId = ++folderLoadId
    if (persistPermission) runCatching { repository.persistReadPermission(uri) }
    mutableState.update { it.copy(isTreeLoading = true, errorMessage = null) }
    viewModelScope.launch {
      runCatching { repository.singleDocument(uri) }.onSuccess { node ->
        if (requestId != folderLoadId) return@onSuccess
        clearDocumentIndexes()
        nodesByPath = mapOf(pathKey(node.relativePath) to node)
        nodesByUri = mapOf(node.uri to node)
        val folder = FolderReference(node.uri, node.name)
        val root = DocumentNode("single:${node.uri}", node.name, "", DocumentKind.Folder, children = listOf(node))
        mutableState.update { it.copy(root = root, rootFolder = folder, expandedFolders = setOf(root.uri),
          recentFolders = if (repository.hasPersistedPermission(uri)) preferences.addRecent(folder) else it.recentFolders,
          isTreeLoading = false) }
        val bookmark = pendingBookmark?.takeIf { it.folderUri == folder.uri }
        if (bookmark != null) pendingBookmark = null
        selectTarget(node, bookmark?.fragment)
      }.onFailure { failure ->
        if (requestId == folderLoadId) mutableState.update { it.copy(isTreeLoading = false, errorMessage = failure.message ?: text(R.string.error_document_read)) }
      }
    }
  }

  fun openSharedText(content: String) {
    if (content.length > 12 * 1024 * 1024) { showError(text(R.string.error_markdown_too_large)); return }
    val request = ++folderLoadId
    viewModelScope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          val app = getApplication<Application>()
          val folder = java.io.File(app.cacheDir, "reader-imports").apply { mkdirs() }
          val file = java.io.File.createTempFile("Shared-", ".md", folder)
          file.writeText(content, Charsets.UTF_8)
          androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }
      }.onSuccess { if (request == folderLoadId) openSingleDocument(it, persistPermission = false) }
        .onFailure { showError(it.message ?: text(R.string.error_document_read)) }
    }
  }

  suspend fun checkLocalDocumentChange() {
    val state = mutableState.value
    val node = state.activeDocument ?: return
    if (!state.readerOptions.autoRefresh || state.isDocumentLoading || state.isTreeLoading || node.kind != DocumentKind.Markdown ||
      SmbDocumentUri.isSmb(node.uri) || OfflineFolderUri.id(state.rootFolder?.uri.orEmpty()) != null) return
    val stamp = runCatching { repository.documentStamp(node.uri) }.getOrNull()
    if (mutableState.value.activeDocument?.uri != node.uri) return
    val previous = observedLocalStamp
    observedLocalStamp = node.uri to stamp
    if (previous?.first != node.uri || previous.second == stamp) return
    if (stamp != null) showDocument(node.copy(sizeBytes = stamp.first, lastModified = stamp.second))
    else showError(text(R.string.error_document_read))
  }

  fun openSmbLocation(profile: SmbServerProfile, location: SmbFolderLocation) {
    val normalizedProfile =
      runCatching { profile.validated() }
        .getOrElse { failure ->
          showError(localizedSmbValidationMessage(failure.message))
          return
        }
    val normalizedLocation =
      runCatching { location.copy(serverProfileId = normalizedProfile.id).validated() }
        .getOrElse { failure ->
          showError(localizedSmbValidationMessage(failure.message))
          return
        }
    val config =
      runCatching { normalizedLocation.toConnectionConfig(normalizedProfile) }
        .getOrElse { failure ->
          showError(localizedSmbValidationMessage(failure.message))
          return
        }
    loadSmbConnection(
      config = config,
      saveProfile = normalizedProfile,
      saveLocation = normalizedLocation,
    )
  }

  fun openSmbLocation(locationId: String) {
    val location = smbLocationsById[locationId]
    val profile = location?.let { smbProfilesById[it.serverProfileId] }
    val config =
      if (location != null && profile != null) {
        runCatching { location.toConnectionConfig(profile) }.getOrNull()
      } else {
        null
      }
    if (config == null) {
      showError(text(R.string.error_saved_smb_missing))
      return
    }
    loadSmbConnection(config)
  }

  suspend fun listSmbShares(profile: SmbServerProfile): List<SmbShareInfo> =
    smbRepository.listShares(profile.validated())

  suspend fun listSmbDirectories(
    profile: SmbServerProfile,
    share: String,
    path: String,
  ): List<SmbDirectoryEntry> = smbRepository.listDirectories(profile.validated(), share, path)

  fun saveSmbProfile(profile: SmbServerProfile) {
    val saved =
      runCatching { smbPreferences.saveProfile(profile.validated()) }
        .getOrElse { failure ->
          showError(failure.message ?: text(R.string.error_smb_settings_save))
          return
        }
    applySmbState(saved)
  }

  private fun loadSmbConnection(
    config: SmbConnectionConfig,
    saveProfile: SmbServerProfile? = null,
    saveLocation: SmbFolderLocation? = null,
  ) {
    val folderRequestId = ++folderLoadId
    val normalized =
      runCatching { config.validated() }
        .getOrElse { failure ->
          showError(localizedSmbValidationMessage(failure.message))
          return
        }

    viewModelScope.launch {
      mutableState.update {
        it.copy(
          isTreeLoading = true,
          errorMessage = null,
        )
      }
      val root =
        runCatching { smbRepository.loadTree(normalized) }
          .getOrElse { failure ->
            if (folderRequestId != folderLoadId) return@launch
            mutableState.update {
              it.copy(
                isTreeLoading = false,
                errorMessage = failure.message ?: text(R.string.error_smb_folder_load),
              )
            }
            return@launch
          }
      if (folderRequestId != folderLoadId) return@launch
      val savedState =
        runCatching {
            if (saveProfile != null && saveLocation != null) {
              smbPreferences.save(
                saveProfile.copy(lastConnectedAt = System.currentTimeMillis()),
                saveLocation.copy(lastOpenedAt = System.currentTimeMillis()),
              )
            } else {
              null
            }
          }
          .getOrElse { failure ->
            mutableState.update {
              it.copy(
                isTreeLoading = false,
                errorMessage = failure.message ?: text(R.string.error_smb_settings_save),
              )
            }
            return@launch
          }
      if (savedState != null) applySmbState(savedState)

      documentLoadId += 1
      validatedOfficeUris.clear()
      val folder = FolderReference(uri = root.uri, name = root.name)
      val allNodes = root.flatten().toList()
      val recentFolders = preferences.addRecent(folder)
      val bookmarks = mutableState.value.bookmarks
      repository.releasePermissionsExcept(
        (recentFolders.map { it.uri } + bookmarks.map { it.uri }).toSet()
      )
      nodesByPath = allNodes.associateBy { pathKey(it.relativePath) }
      nodesByUri = allNodes.associateBy(DocumentNode::uri)

      history = emptyList()
      historyIndex = -1
      mutableState.update {
        it.copy(
          root = root,
          rootFolder = folder,
          activeDocument = null,
          markdown = "",
          toc = emptyList(),
          viewState = null,
          isFocusMode = false,
          expandedFolders = setOf(root.uri),
          recentFolders = recentFolders,
          smbProfiles = savedState?.profiles ?: it.smbProfiles,
          smbLocations = savedState?.locations ?: it.smbLocations,
          isTreeLoading = false,
          isDocumentLoading = false,
          documentErrorMessage = null,
          canGoBack = false,
          canGoForward = false,
          errorMessage = null,
          lastOpenedSmbLocationId = normalized.id,
          smbOpenGeneration = it.smbOpenGeneration + 1,
        )
      }
      restoreSession(folder)
    }
  }

  fun deleteSmbLocation(locationId: String) {
    val savedState =
      runCatching { smbPreferences.deleteLocation(locationId) }
        .getOrElse {
          showError(text(R.string.error_smb_settings_delete))
          return
        }
    applySmbState(savedState)
    val affectedFolders =
      (preferences.recentFolders() + preferences.bookmarks())
        .filter { SmbDocumentUri.parse(it.uri)?.connectionId == locationId }
    affectedFolders.forEach { preferences.removeFolder(it.uri) }
    val currentWasDeleted =
      SmbDocumentUri.parse(mutableState.value.rootFolder?.uri.orEmpty())?.connectionId == locationId
    mutableState.update {
      it.copy(
        root = if (currentWasDeleted) null else it.root,
        rootFolder = if (currentWasDeleted) null else it.rootFolder,
        activeDocument = if (currentWasDeleted) null else it.activeDocument,
        markdown = if (currentWasDeleted) "" else it.markdown,
        toc = if (currentWasDeleted) emptyList() else it.toc,
        smbProfiles = savedState.profiles,
        smbLocations = savedState.locations,
        recentFolders = preferences.recentFolders(),
        bookmarks = preferences.bookmarks(),
      )
    }
    if (currentWasDeleted) {
      nodesByPath = emptyMap()
      nodesByUri = emptyMap()
      history = emptyList()
      historyIndex = -1
    }
  }

  fun deleteSmbProfile(profileId: String) {
    val affectedLocationIds =
      smbLocationsById.values.filter { it.serverProfileId == profileId }.mapTo(mutableSetOf()) { it.id }
    val savedState =
      runCatching { smbPreferences.deleteProfile(profileId) }
        .getOrElse {
          showError(text(R.string.error_smb_settings_delete))
          return
        }
    (preferences.recentFolders() + preferences.bookmarks())
      .filter { SmbDocumentUri.parse(it.uri)?.connectionId in affectedLocationIds }
      .forEach { preferences.removeFolder(it.uri) }
    val currentLocationId =
      SmbDocumentUri.parse(mutableState.value.rootFolder?.uri.orEmpty())?.connectionId
    val currentWasDeleted = currentLocationId in affectedLocationIds
    applySmbState(savedState)
    mutableState.update {
      it.copy(
        root = if (currentWasDeleted) null else it.root,
        rootFolder = if (currentWasDeleted) null else it.rootFolder,
        activeDocument = if (currentWasDeleted) null else it.activeDocument,
        markdown = if (currentWasDeleted) "" else it.markdown,
        toc = if (currentWasDeleted) emptyList() else it.toc,
        recentFolders = preferences.recentFolders(),
        bookmarks = preferences.bookmarks(),
      )
    }
    if (currentWasDeleted) clearDocumentIndexes()
  }

  fun forgetSmbPassword(profileId: String) {
    val savedState =
      runCatching { smbPreferences.forgetPassword(profileId) }
        .getOrElse {
          showError(text(R.string.error_smb_settings_save))
          return
        }
    applySmbState(savedState)
  }

  fun toggleFolder(node: DocumentNode) {
    if (!node.isFolder) return
    mutableState.update { current ->
      val expanded = current.expandedFolders.toMutableSet()
      if (!expanded.add(node.uri)) expanded.remove(node.uri)
      current.copy(expandedFolders = expanded)
    }
  }

  fun selectDocument(node: DocumentNode) { selectTarget(node, null) }

  fun searchFolder(query: String) {
    searchJob?.cancel()
    val generation = ++searchGeneration
    val needle = query.trim().take(200)
    if (needle.isEmpty()) return
    val folderId = folderLoadId
    val candidates = nodesByUri.values.filter { it.kind == DocumentKind.Markdown }.sortedBy { it.relativePath }
    mutableState.update { it.copy(searchResults = emptyList(), searchRunning = true, searchSkipped = 0, searchLimited = false, searchQuery = needle) }
    searchJob = viewModelScope.launch {
      val results = mutableListOf<MarkdownSearchResult>()
      var skipped = 0
      var limited = candidates.size > 500
      var totalCharacters = 0
      val started = System.nanoTime()
      for (node in candidates.take(500)) {
        coroutineContext.ensureActive()
        if (results.size >= 200 || totalCharacters > 16_000_000 || System.nanoTime() - started > 10_000_000_000L) { limited = true; break }
        if (node.sizeBytes > 2 * 1024 * 1024) { skipped++; continue }
        val content = runCatching {
          val config = smbConfigForUri(node.uri)
          val encoding = mutableState.value.readerOptions.encoding
          if (config != null) smbRepository.readMarkdown(config, node.uri, encoding) else repository.readMarkdown(node.uri, encoding)
        }.getOrElse { skipped++; continue }
        totalCharacters += content.length
        for ((index, line) in content.lineSequence().withIndex()) {
          if (line.contains(needle, ignoreCase = true)) {
            results += MarkdownSearchResult(node, index + 1, line.trim().take(240))
            if (results.size >= 200) { limited = true; break }
          }
        }
      }
      if (generation == searchGeneration && folderId == folderLoadId) mutableState.update {
        it.copy(searchResults = results, searchRunning = false, searchSkipped = skipped, searchLimited = limited)
      }
    }
  }

  fun cancelFolderSearch() { searchGeneration++; searchJob?.cancel(); mutableState.update { it.copy(searchRunning = false) } }

  fun openSearchResult(result: MarkdownSearchResult, query: String) {
    selectTarget(result.document, null)
    mutableState.update { it.copy(findQuery = query.take(200)) }
  }

  private fun selectTarget(node: DocumentNode, fragment: String?) {
    if (node.isFolder) {
      toggleFolder(node)
      return
    }
    if (!node.isVisibleInTree) {
      showError(text(R.string.error_html_resource))
      return
    }
    captureHistoryPosition()
    val retained = history.take(historyIndex + 1)
    if (retained.lastOrNull()?.let { it.node.uri == node.uri && it.fragment == fragment } != true) {
      history = retained + NavigationEntry(node, fragment)
      historyIndex = history.lastIndex
    }
    showDocument(node, fragment)
  }

  fun navigateToReference(activePath: String, reference: String) {
    val node = resolveNode(activePath, reference)
    if (node == null || node.isFolder || !node.isVisibleInTree) {
      showError(text(R.string.error_linked_document_missing, reference))
      return
    }
    val fragment = if ('#' in reference) reference.substringAfter('#') else null
    selectTarget(node, fragment)
  }

  fun resolveResourceUri(activePath: String, reference: String): String? =
    resolveNode(activePath, reference)?.takeIf { !it.isFolder }?.uri

  fun isAllowedUri(uri: String): Boolean = nodesByUri.containsKey(uri)

  fun documentForUri(uri: String): DocumentNode? = nodesByUri[uri]

  fun openResource(uri: String): InputStream? {
    val node = nodesByUri[uri] ?: return null
    if (
      (node.kind == DocumentKind.Word || node.kind == DocumentKind.Presentation) &&
        !node.isLegacyOffice &&
        uri !in validatedOfficeUris
    ) {
      return null
    }
    val limit =
      when (node.kind) {
        DocumentKind.Image -> MAX_IMAGE_BYTES
        DocumentKind.Pdf -> MAX_PDF_BYTES
        DocumentKind.Word, DocumentKind.Presentation -> MAX_OFFICE_BYTES
        DocumentKind.Html -> MAX_HTML_BYTES
        DocumentKind.Resource -> MAX_HTML_RESOURCE_BYTES
        else -> return null
      }
    if (node.sizeBytes > limit) return null
    val smbConfig = smbConfigForUri(uri)
    return if (smbConfig != null) {
      smbRepository.openStream(
        config = smbConfig,
        uri = uri,
        maxBytes = limit,
        requirePdfHeader = node.kind == DocumentKind.Pdf,
      )
    } else {
      repository.openStream(
        uri = uri,
        maxBytes = limit,
        requirePdfHeader = node.kind == DocumentKind.Pdf,
      )
    }
  }

  fun resourceMimeType(uri: String): String {
    val node = documentForUri(uri)
    return if (SmbDocumentUri.isSmb(uri)) {
      smbRepository.mimeType(node?.name.orEmpty())
    } else {
      repository.mimeType(uri, node?.name.orEmpty())
    }
  }

  fun openRandomAccessDocument(uri: String): RandomAccessDocument? {
    val config = smbConfigForUri(uri) ?: return null
    return smbRepository.openRandomAccessDocument(config, uri)
  }

  suspend fun externalDocumentUri(document: DocumentNode): Uri {
    val config = smbConfigForUri(document.uri)
    return if (config != null) {
      smbRepository.materializeForExternalApp(config, document)
    } else {
      document.uri.toUri()
    }
  }

  fun goBack() {
    if (historyIndex <= 0) return
    captureHistoryPosition()
    historyIndex -= 1
    val entry = history[historyIndex]
    showDocument(entry.node, if (entry.viewState == null) entry.fragment else null, entry.viewState)
  }

  fun goForward() {
    if (historyIndex >= history.lastIndex) return
    captureHistoryPosition()
    historyIndex += 1
    val entry = history[historyIndex]
    showDocument(entry.node, if (entry.viewState == null) entry.fragment else null, entry.viewState)
  }

  fun closeCompactDocument() {
    documentLoadId += 1
    mutableState.update {
      it.copy(
        activeDocument = null,
        markdown = "",
        toc = emptyList(),
        viewState = null,
        isFocusMode = false,
        isDocumentLoading = false,
        documentErrorMessage = null,
      )
    }
  }

  fun saveDocumentViewState(activePath: String, serializedState: String) {
    if (serializedState.length !in 2..MAX_VIEW_STATE_CHARS) return
    val node = nodesByPath[pathKey(activePath)]?.takeIf { !it.isFolder } ?: return
    val expectedKind =
      when (node.kind) {
        DocumentKind.Markdown -> "markdown"
        DocumentKind.Image -> "image"
        DocumentKind.Pdf -> "pdf"
        DocumentKind.Video -> "video"
        DocumentKind.Word -> "word"
        DocumentKind.Presentation -> "presentation"
        DocumentKind.Html -> "html"
        DocumentKind.Folder, DocumentKind.Resource -> return
      }
    if (node.kind == DocumentKind.Video && !mutableState.value.settings.videoRememberPosition) return
    val normalized =
      runCatching {
          val state = JSONObject(serializedState)
          if (state.optString("kind") != expectedKind) return
          state.toString()
        }
        .getOrNull() ?: return
    documentViewStates[node.uri] = normalized
    while (documentViewStates.size > 100) documentViewStates.remove(documentViewStates.keys.first())
    savePositionsJob?.cancel()
    savePositionsJob = viewModelScope.launch { delay(350); readerPreferences.saveViewStates(documentViewStates) }
  }

  private fun captureHistoryPosition() {
    val entry = history.getOrNull(historyIndex) ?: return
    history = history.toMutableList().also { it[historyIndex] = entry.copy(viewState = documentViewStates[entry.node.uri]) }
  }

  fun receiveOutline(activePath: String, serialized: String) {
    if (activePath != mutableState.value.activeDocument?.relativePath || serialized.length > 1_000_000) return
    val items = runCatching {
      val array = JSONArray(serialized)
      (0 until array.length().coerceAtMost(5000)).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        TocItem(item.optString("text").take(1000), item.optInt("level"), item.optString("id").take(2000))
      }
    }.getOrNull() ?: return
    mutableState.update { it.copy(toc = validatedOutline(items)) }
  }

  fun receiveHeading(activePath: String, id: String) {
    if (activePath != mutableState.value.activeDocument?.relativePath || id.length > 2000) return
    mutableState.update { if (it.toc.any { heading -> heading.id == id }) it.copy(currentHeading = id) else it }
  }

  fun updateReaderOptions(serialized: String) {
    if (serialized.length > 4000) return
    val options = ReaderOptions.parse(serialized)
    val encodingChanged = options.encoding != mutableState.value.readerOptions.encoding
    readerPreferences.saveOptions(options)
    mutableState.update { it.copy(readerOptions = options) }
    if (encodingChanged) mutableState.value.activeDocument?.takeIf { it.kind == DocumentKind.Markdown }?.let { showDocument(it) }
  }

  fun toggleReadingBookmark(activePath: String, fragment: String, title: String) {
    val state = mutableState.value
    if (activePath != state.activeDocument?.relativePath || fragment.length > 2000) return
    val folder = state.rootFolder ?: return
    val bookmark = ReadingBookmark(folder.uri, activePath, fragment, title.take(500))
    mutableState.update { it.copy(readingBookmarks = readerPreferences.toggleBookmark(bookmark)) }
  }

  fun openReadingBookmark(bookmark: ReadingBookmark) {
    if (bookmark.folderUri == mutableState.value.rootFolder?.uri) {
      nodesByPath[pathKey(bookmark.path)]?.let { selectTarget(it, bookmark.fragment) }
        ?: showError(text(R.string.error_linked_document_missing, bookmark.path))
    } else {
      pendingBookmark = bookmark
      openSavedFolder(FolderReference(bookmark.folderUri, bookmark.folderUri))
    }
  }

  fun prepareHtmlExport(activePath: String, html: String) {
    val document = mutableState.value.activeDocument?.takeIf { it.relativePath == activePath } ?: return
    if (html.length > 40_000_000 || mutableState.value.htmlExport != null || htmlExportJob?.isActive == true) return
    htmlExportJob = viewModelScope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          val file = java.io.File.createTempFile("markdown-export-", ".html", getApplication<Application>().cacheDir)
          try { file.writeText(html, Charsets.UTF_8) }
          catch (error: Exception) { file.delete(); throw error }
          HtmlExportRequest(file, document.name.substringBeforeLast('.') + ".html")
        }
      }.onSuccess { request -> mutableState.update { it.copy(htmlExport = request) } }
        .onFailure { showError(it.message ?: text(R.string.error_document_read)) }
    }
  }

  fun saveHtmlExport(destination: Uri?) {
    val request = mutableState.value.htmlExport ?: return
    mutableState.update { it.copy(htmlExport = null) }
    viewModelScope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          try {
            if (destination != null) {
              requireNotNull(getApplication<Application>().contentResolver.openOutputStream(destination, "wt")).use { output ->
                request.file.inputStream().use { it.copyTo(output) }
              }
            }
          } finally { request.file.delete() }
        }
      }.onFailure { showError(it.message ?: text(R.string.error_document_read)) }
    }
  }

  private fun restoreSession(folder: FolderReference) {
    val bookmark = pendingBookmark?.takeIf { it.folderUri == folder.uri }
    if (bookmark != null) { pendingBookmark = null; openReadingBookmark(bookmark); return }
    val saved = readerPreferences.session()?.takeIf { it.folderUri == folder.uri } ?: return
    nodesByPath[pathKey(saved.path)]?.takeIf { !it.isFolder && it.isVisibleInTree }?.let { selectTarget(it, null) }
  }

  override fun onCleared() {
    readerPreferences.saveViewStates(documentViewStates)
    mutableState.value.htmlExport?.file?.delete()
  }

  fun toggleBookmark() {
    val folder = mutableState.value.rootFolder ?: return
    val bookmarks = preferences.toggleBookmark(folder)
    val recentFolders = mutableState.value.recentFolders
    repository.releasePermissionsExcept(
      (recentFolders.map { it.uri } + bookmarks.map { it.uri } + folder.uri).toSet()
    )
    mutableState.update { it.copy(bookmarks = bookmarks) }
  }

  fun openSavedFolder(folder: FolderReference) {
    OfflineFolderUri.id(folder.uri)?.let { openOfflineFolder(it); return }
    val smbLocation = SmbDocumentUri.parse(folder.uri)
    if (smbLocation != null) {
      val config = smbConfigForUri(folder.uri)
      if (config == null) {
        preferences.removeFolder(folder.uri)
        mutableState.update {
          it.copy(
            recentFolders = preferences.recentFolders(),
            bookmarks = preferences.bookmarks(),
            errorMessage = text(R.string.error_saved_smb_missing),
          )
        }
      } else {
        loadSmbConnection(config)
      }
      return
    }
    val uri = folder.uri.toUri()
    if (!repository.hasPersistedPermission(uri)) {
      preferences.removeFolder(folder.uri)
      mutableState.update {
        it.copy(
          recentFolders = preferences.recentFolders(),
          bookmarks = preferences.bookmarks(),
          errorMessage = text(R.string.error_folder_permission_expired),
        )
      }
      return
    }
    openFolder(uri, persistPermission = false)
  }

  fun setContentWidth(width: Int) {
    val clamped = width.coerceIn(560, 1600)
    preferences.setContentWidth(clamped)
    mutableState.update { it.copy(contentWidth = clamped) }
  }

  fun updateScreenAwakeMode(mode: com.example.markdownviewer.model.ScreenAwakeMode) {
    viewModelScope.launch {
      runCatching { settingsRepository.setScreenAwakeMode(mode) }
        .onFailure { showError(text(R.string.error_settings_save)) }
    }
  }

  fun updateSetting(key: ViewerSettingKey, enabled: Boolean) {
    viewModelScope.launch {
      runCatching { settingsRepository.set(key, enabled) }
        .onFailure { showError(text(R.string.error_settings_save)) }
    }
  }

  fun bindGesture(action: ViewerAction, trigger: GestureTrigger) {
    viewModelScope.launch {
      runCatching { settingsRepository.bindGesture(action, trigger) }
        .onFailure { showError(text(R.string.error_gesture_save)) }
    }
  }

  fun resetGestureBindings() {
    viewModelScope.launch {
      runCatching { settingsRepository.resetGestureBindings() }
        .onFailure { showError(text(R.string.error_gesture_reset)) }
    }
  }

  fun toggleFocusMode() {
    if (mutableState.value.activeDocument == null) return
    mutableState.update { it.copy(isFocusMode = !it.isFocusMode) }
  }

  fun exitFocusMode() {
    mutableState.update { it.copy(isFocusMode = false) }
  }

  fun clearError() {
    mutableState.update { it.copy(errorMessage = null) }
  }

  fun offlineRequest(node: DocumentNode): OfflineFolderRequest? = runCatching {
    require(node.isFolder)
    val parsed = requireNotNull(SmbDocumentUri.parse(node.uri))
    val location = requireNotNull(smbLocationsById[parsed.connectionId])
    offlineRequest(location.copy(name = node.name, path = parsed.path))
  }.getOrElse { showError(it.message ?: text(R.string.offline_failed)); null }

  fun offlineRequest(locationId: String): OfflineFolderRequest? = runCatching {
    offlineRequest(requireNotNull(smbLocationsById[locationId]))
  }.getOrElse { showError(it.message ?: text(R.string.offline_failed)); null }

  private fun offlineRequest(location: SmbFolderLocation): OfflineFolderRequest {
    val profile = requireNotNull(smbProfilesById[location.serverProfileId]) { text(R.string.error_saved_smb_missing) }
    requireOfflineCredentials(profile)
    val config = location.toConnectionConfig(profile)
    val identity = OfflineStore.digest(profile.identityKey + "\u0000" + config.share.lowercase(Locale.ROOT) + "\u0000" + config.initialPath)
    return OfflineFolderRequest(location.name, config,
      OfflineSource(profile.id, location.id, config.share, config.initialPath, identity))
  }

  suspend fun inspectOfflineFolder(request: OfflineFolderRequest): List<OfflineRemoteFile> = withContext(Dispatchers.IO) {
    val jobContext = coroutineContext
    smbRepository.openOfflineSession(request.config).use { remote -> remote.list { jobContext.ensureActive() } }
  }

  fun keepOffline(request: OfflineFolderRequest, includeVideos: Boolean) {
    viewModelScope.launch {
      runCatching {
        val record = offlineTransfers.create(request.name, request.source, includeVideos)
        offlineTransfers.startSync(request.config, record)
      }.onFailure { showError(it.message ?: text(R.string.offline_failed)) }
    }
  }

  fun syncOffline(record: OfflineCollection, force: Boolean = false) {
    runCatching {
      val request = offlineRequest(SmbFolderLocation(record.source.locationId, record.source.profileId,
        record.name, record.source.share, record.source.path))
      require(request.source.identity == record.source.identity) { text(R.string.offline_server_changed) }
      offlineTransfers.startSync(request.config, record, force)
    }.onFailure { showError(it.message ?: text(R.string.offline_failed)) }
  }

  fun downloadDocument(document: DocumentNode, destination: Uri) {
    runCatching {
      val config = requireNotNull(smbConfigForUri(document.uri))
      val location = requireNotNull(smbLocationsById[config.id])
      requireOfflineCredentials(requireNotNull(smbProfilesById[location.serverProfileId]))
      val path = requireNotNull(SmbDocumentUri.parse(document.uri)).path
      val prefix = config.initialPath.takeIf { it.isNotEmpty() }?.plus("\\").orEmpty()
      require(path.startsWith(prefix))
      val relative = path.removePrefix(prefix).replace('\\', '/')
      offlineTransfers.startDownload(config, OfflineRemoteFile(relative, document.sizeBytes, document.lastModified, document.kind), destination)
    }.onFailure {
      viewModelScope.launch(Dispatchers.IO) {
        runCatching { android.provider.DocumentsContract.deleteDocument(getApplication<Application>().contentResolver, destination) }
      }
      showError(it.message ?: text(R.string.offline_failed))
    }
  }

  private fun requireOfflineCredentials(profile: SmbServerProfile) {
    require(hasLocalNetworkPermission()) { text(R.string.smb_local_network_permission_denied) }
    require(profile.credentialState == SmbCredentialState.Ready || profile.password.isNotEmpty()) {
      text(R.string.offline_login_required)
    }
  }

  fun openOfflineFolder(id: String) {
    val folderRequestId = ++folderLoadId
    viewModelScope.launch {
      mutableState.update { it.copy(isTreeLoading = true, errorMessage = null) }
      runCatching { withContext(Dispatchers.IO) { offlineTransfers.repository.loadTree(id) } }
        .onSuccess { root ->
          if (folderRequestId != folderLoadId) return@onSuccess
          clearDocumentIndexes()
          val nodes = root.flatten().toList()
          nodesByPath = nodes.associateBy { pathKey(it.relativePath) }
          nodesByUri = nodes.associateBy(DocumentNode::uri)
          val folder = FolderReference(root.uri, root.name)
          mutableState.update { it.copy(
            root = root, rootFolder = folder, activeDocument = null, markdown = "", toc = emptyList(),
            viewState = null, isFocusMode = false, expandedFolders = setOf(root.uri),
            recentFolders = preferences.addRecent(folder), isTreeLoading = false, isDocumentLoading = false,
            documentErrorMessage = null, canGoBack = false, canGoForward = false,
          ) }
          restoreSession(folder)
        }.onFailure {
          if (folderRequestId != folderLoadId) return@onFailure
          showError(text(R.string.offline_open_failed)); mutableState.update { it.copy(isTreeLoading = false) }
        }
    }
  }

  fun removeOffline(record: OfflineCollection) {
    viewModelScope.launch {
      runCatching { offlineTransfers.remove(record.id) }.onSuccess {
        val uri = OfflineFolderUri.build(record.id)
        preferences.removeFolder(uri)
        if (OfflineFolderUri.id(mutableState.value.rootFolder?.uri.orEmpty()) == record.id) {
          clearDocumentIndexes()
          mutableState.update { it.copy(root = null, rootFolder = null, activeDocument = null, markdown = "",
            toc = emptyList(), viewState = null, isFocusMode = false, canGoBack = false, canGoForward = false) }
        }
        mutableState.update { it.copy(recentFolders = preferences.recentFolders(), bookmarks = preferences.bookmarks()) }
      }.onFailure { showError(it.message ?: text(R.string.offline_failed)) }
    }
  }

  private fun showDocument(node: DocumentNode, fragment: String? = null, restoredState: String? = null) {
    val loadId = ++documentLoadId
    mutableState.value.rootFolder?.let { readerPreferences.saveSession(it.uri, node.relativePath) }
    val requiresOfficeValidation =
      (node.kind == DocumentKind.Word || node.kind == DocumentKind.Presentation) &&
        !node.isLegacyOffice &&
        node.uri !in validatedOfficeUris
    mutableState.update {
      it.copy(
        activeDocument = node,
        markdown = "",
        toc = emptyList(),
        currentHeading = "",
        fragment = fragment,
        navigationId = loadId,
        findQuery = "",
        viewState =
          if (node.kind == DocumentKind.Video && !it.settings.videoRememberPosition) {
            null
          } else {
            restoredState ?: documentViewStates[node.uri]
          },
        isDocumentLoading = node.kind == DocumentKind.Markdown || requiresOfficeValidation,
        documentErrorMessage = null,
        canGoBack = historyIndex > 0,
        canGoForward = historyIndex in 0 until history.lastIndex,
        errorMessage = null,
      )
    }
    if (requiresOfficeValidation) {
      viewModelScope.launch {
        runCatching {
            val smbConfig = smbConfigForUri(node.uri)
            if (smbConfig != null) {
              smbRepository.validateOfficePackage(smbConfig, node.uri, node.kind)
            } else {
              repository.validateOfficePackage(node.uri, node.kind)
            }
          }
          .onSuccess {
            validatedOfficeUris += node.uri
            if (loadId != documentLoadId || mutableState.value.activeDocument?.uri != node.uri) return@onSuccess
            mutableState.update { it.copy(isDocumentLoading = false, documentErrorMessage = null) }
          }
          .onFailure { failure ->
            if (loadId != documentLoadId || mutableState.value.activeDocument?.uri != node.uri) return@onFailure
            mutableState.update {
              it.copy(
                isDocumentLoading = false,
                documentErrorMessage =
                  failure.message ?: text(R.string.error_office_invalid),
              )
            }
          }
      }
      return
    }
    if (node.kind != DocumentKind.Markdown) return

    viewModelScope.launch {
      runCatching {
          val smbConfig = smbConfigForUri(node.uri)
          val encoding = mutableState.value.readerOptions.encoding
          if (smbConfig != null) smbRepository.readMarkdown(smbConfig, node.uri, encoding)
          else repository.readMarkdown(node.uri, encoding)
        }
        .onSuccess { markdown ->
          if (loadId != documentLoadId || mutableState.value.activeDocument?.uri != node.uri) return@onSuccess
          mutableState.update {
            it.copy(
              markdown = markdown,
              toc = emptyList(),
              isDocumentLoading = false,
              documentErrorMessage = null,
            )
          }
        }
        .onFailure { failure ->
          if (loadId != documentLoadId || mutableState.value.activeDocument?.uri != node.uri) return@onFailure
          mutableState.update {
            it.copy(
              isDocumentLoading = false,
              documentErrorMessage = failure.message ?: text(R.string.error_markdown_read),
            )
          }
        }
    }
  }

  private fun resolveNode(activePath: String, reference: String): DocumentNode? {
    val normalized = SafDocumentRepository.normalizeReference(activePath, reference) ?: return null
    return nodesByPath[pathKey(normalized)] ?: if (SmbDocumentUri.isSmb(mutableState.value.rootFolder?.uri.orEmpty())) {
      nodesByPath.entries.singleOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
    } else null
  }

  private fun text(@StringRes resourceId: Int, vararg formatArgs: Any): String =
    AppLanguagePreferences.localizedContext(getApplication<Application>())
      .getString(resourceId, *formatArgs)

  private fun localizedSmbValidationMessage(message: String?): String =
    when (message) {
      "서버 주소를 입력해 주세요." -> text(R.string.smb_validation_host_required)
      "서버 주소에는 경로를 포함할 수 없습니다." -> text(R.string.smb_validation_host_path)
      "포트는 1~65535 사이여야 합니다." -> text(R.string.smb_validation_port)
      "공유 이름을 입력해 주세요." -> text(R.string.smb_validation_share_required)
      "공유 이름에는 경로 구분자를 포함할 수 없습니다." ->
        text(R.string.smb_validation_share_path)
      "SMB 연결 식별자가 올바르지 않습니다." -> text(R.string.smb_validation_id)
      "상위 폴더(..) 경로는 사용할 수 없습니다." ->
        text(R.string.smb_validation_parent_path)
      "폴더 경로에 제어 문자를 사용할 수 없습니다." ->
        text(R.string.smb_validation_control_character)
      null -> text(R.string.error_smb_invalid_settings)
      else -> message
    }

  private fun showError(message: String) {
    mutableState.update { it.copy(errorMessage = message) }
  }

  private fun applySmbState(savedState: SmbSavedState) {
    smbProfilesById = savedState.profiles.associateBy(SmbServerProfile::id)
    smbLocationsById = savedState.locations.associateBy(SmbFolderLocation::id)
    mutableState.update {
      it.copy(smbProfiles = savedState.profiles, smbLocations = savedState.locations)
    }
  }

  private fun clearDocumentIndexes() {
    cancelFolderSearch()
    documentLoadId += 1
    nodesByPath = emptyMap()
    nodesByUri = emptyMap()
    validatedOfficeUris.clear()
    history = emptyList()
    historyIndex = -1
  }

  private fun hasLocalNetworkPermission(): Boolean =
    Build.VERSION.SDK_INT < 37 ||
      ContextCompat.checkSelfPermission(getApplication(), LOCAL_NETWORK_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

  private fun smbConfigForUri(uri: String): SmbConnectionConfig? {
    val location = SmbDocumentUri.parse(uri) ?: return null
    val savedLocation = smbLocationsById[location.connectionId] ?: return null
    val profile = smbProfilesById[savedLocation.serverProfileId] ?: return null
    return runCatching { savedLocation.toConnectionConfig(profile) }.getOrNull()
  }

  private fun pathKey(path: String): String = path.replace('\\', '/')

  companion object {
    fun validatedOutline(items: List<TocItem>): List<TocItem> =
      items.filter { it.level in 1..6 && it.id.isNotEmpty() }.distinctBy { it.id }.take(5000)
    private const val MAX_VIEW_STATE_CHARS = 1024
    private const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    private const val MAX_PDF_BYTES = 50L * 1024 * 1024
    private const val MAX_OFFICE_BYTES = 60L * 1024 * 1024
    private const val MAX_HTML_BYTES = 10L * 1024 * 1024
    private const val MAX_HTML_RESOURCE_BYTES = 24L * 1024 * 1024
    private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
  }
}
