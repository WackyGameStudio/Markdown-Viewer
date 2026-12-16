package com.example.markdownviewer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.KeyOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.markdownviewer.R
import com.example.markdownviewer.data.SMB_PROFILE_COLOR_COUNT
import com.example.markdownviewer.data.SmbCredentialState
import com.example.markdownviewer.data.SmbDirectoryEntry
import com.example.markdownviewer.data.SmbFolderLocation
import com.example.markdownviewer.data.SmbServerIcon
import com.example.markdownviewer.data.SmbServerProfile
import com.example.markdownviewer.data.SmbShareInfo
import kotlinx.coroutines.launch

private enum class SmbPage {
  Hub,
  EditServer,
  BrowseFolder,
}

private enum class ServerEditorPurpose {
  SaveOnly,
  AddFolder,
  OpenLocation,
  EditLocation,
}

@Composable
fun SmbConnectionsDialog(
  profiles: List<SmbServerProfile>,
  locations: List<SmbFolderLocation>,
  isConnecting: Boolean,
  lastOpenedLocationId: String?,
  openGeneration: Long,
  onOpenLocation: (String) -> Unit,
  onSaveAndOpen: (SmbServerProfile, SmbFolderLocation) -> Unit,
  onSaveProfile: (SmbServerProfile) -> Unit,
  onDeleteProfile: (String) -> Unit,
  onDeleteLocation: (String) -> Unit,
  onKeepOffline: (String) -> Unit,
  onForgetPassword: (String) -> Unit,
  onListShares: suspend (SmbServerProfile) -> List<SmbShareInfo>,
  onListDirectories: suspend (SmbServerProfile, String, String) -> List<SmbDirectoryEntry>,
  onDismiss: () -> Unit,
) {
  var page by remember { mutableStateOf(SmbPage.Hub) }
  var selectedProfileId by remember { mutableStateOf(profiles.firstOrNull()?.id) }
  var profileDraft by remember { mutableStateOf(SmbServerProfile.newDraft()) }
  var locationDraft by remember { mutableStateOf<SmbFolderLocation?>(null) }
  var editorPurpose by remember { mutableStateOf(ServerEditorPurpose.AddFolder) }
  var pendingOpenId by remember { mutableStateOf<String?>(null) }
  var pendingOpenGeneration by remember { mutableStateOf<Long?>(null) }
  var pendingDeleteProfile by remember { mutableStateOf<SmbServerProfile?>(null) }
  var pendingDeleteLocation by remember { mutableStateOf<SmbFolderLocation?>(null) }
  var pendingForgetProfile by remember { mutableStateOf<SmbServerProfile?>(null) }

  LaunchedEffect(profiles) {
    if (selectedProfileId !in profiles.map { it.id }) {
      selectedProfileId = profiles.firstOrNull()?.id
    }
  }
  LaunchedEffect(openGeneration, lastOpenedLocationId, pendingOpenId) {
    val baseline = pendingOpenGeneration ?: return@LaunchedEffect
    if (openGeneration > baseline && lastOpenedLocationId == pendingOpenId) onDismiss()
  }

  fun beginOpen(profile: SmbServerProfile, location: SmbFolderLocation) {
    pendingOpenId = location.id
    pendingOpenGeneration = openGeneration
    onSaveAndOpen(profile, location)
  }

  fun openSavedLocation(location: SmbFolderLocation) {
    val profile = profiles.firstOrNull { it.id == location.serverProfileId } ?: return
    if (profile.credentialState == SmbCredentialState.Ready || profile.username.isBlank()) {
      pendingOpenId = location.id
      pendingOpenGeneration = openGeneration
      onOpenLocation(location.id)
    } else {
      profileDraft = profile.copy(rememberPassword = true)
      locationDraft = location
      editorPurpose = ServerEditorPurpose.OpenLocation
      page = SmbPage.EditServer
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
      Surface(
        modifier = Modifier.fillMaxWidth(0.98f).fillMaxHeight(0.96f).widthIn(max = 1040.dp),
        shape = MaterialTheme.shapes.extraLarge,
        tonalElevation = 6.dp,
      ) {
        Column {
          SmbDialogHeader(page = page, onBack = { page = SmbPage.Hub }, onDismiss = onDismiss)
          HorizontalDivider()
          when (page) {
            SmbPage.Hub ->
              SmbHub(
                profiles = profiles,
                locations = locations,
                selectedProfileId = selectedProfileId,
                isConnecting = isConnecting,
                pendingOpenId = pendingOpenId,
                onSelectProfile = { selectedProfileId = it },
                onAddProfile = {
                  profileDraft = SmbServerProfile.newDraft()
                  locationDraft = null
                  editorPurpose = ServerEditorPurpose.AddFolder
                  page = SmbPage.EditServer
                },
                onEditProfile = { profile ->
                  profileDraft = profile
                  locationDraft = null
                  editorPurpose = ServerEditorPurpose.SaveOnly
                  page = SmbPage.EditServer
                },
                onAddLocation = { profile ->
                  profileDraft = profile
                  locationDraft = SmbFolderLocation.newDraft(profile.id)
                  if (profile.credentialState == SmbCredentialState.Ready || profile.username.isBlank()) {
                    page = SmbPage.BrowseFolder
                  } else {
                    profileDraft = profile.copy(rememberPassword = true)
                    editorPurpose = ServerEditorPurpose.AddFolder
                    page = SmbPage.EditServer
                  }
                },
                onOpenLocation = ::openSavedLocation,
                onEditLocation = edit@{ location ->
                  val profile = profiles.firstOrNull { it.id == location.serverProfileId }
                    ?: return@edit
                  profileDraft = profile
                  locationDraft = location
                  if (profile.credentialState == SmbCredentialState.Ready || profile.username.isBlank()) {
                    page = SmbPage.BrowseFolder
                  } else {
                    profileDraft = profile.copy(rememberPassword = true)
                    editorPurpose = ServerEditorPurpose.EditLocation
                    page = SmbPage.EditServer
                  }
                },
                onDeleteProfile = { pendingDeleteProfile = it },
                onDeleteLocation = { pendingDeleteLocation = it },
                onKeepOffline = { onKeepOffline(it.id) },
                onForgetPassword = { pendingForgetProfile = it },
              )
            SmbPage.EditServer ->
              SmbServerEditor(
                draft = profileDraft,
                existingProfiles = profiles,
                isNew = profiles.none { it.id == profileDraft.id },
                continueToFolder = editorPurpose != ServerEditorPurpose.SaveOnly,
                onDraftChange = { profileDraft = it },
                onCancel = { page = SmbPage.Hub },
                onConfirm = confirm@{ normalized ->
                  profileDraft = normalized
                  when (editorPurpose) {
                    ServerEditorPurpose.SaveOnly -> {
                      onSaveProfile(normalized)
                      selectedProfileId = normalized.id
                      page = SmbPage.Hub
                    }
                    ServerEditorPurpose.OpenLocation -> {
                      val location = locationDraft ?: return@confirm
                      beginOpen(normalized, location)
                    }
                    ServerEditorPurpose.AddFolder,
                    ServerEditorPurpose.EditLocation -> {
                      locationDraft =
                        (locationDraft ?: SmbFolderLocation.newDraft(normalized.id))
                          .copy(serverProfileId = normalized.id)
                      page = SmbPage.BrowseFolder
                    }
                  }
                },
              )
            SmbPage.BrowseFolder -> {
              val draftLocation =
                locationDraft ?: SmbFolderLocation.newDraft(profileDraft.id).also { locationDraft = it }
              SmbFolderBrowser(
                profile = profileDraft,
                initialLocation = draftLocation,
                isSaving = isConnecting && pendingOpenId == draftLocation.id,
                onListShares = onListShares,
                onListDirectories = onListDirectories,
                onBack = { page = SmbPage.Hub },
                onUseLocation = { chosen ->
                  locationDraft = chosen
                  beginOpen(profileDraft, chosen)
                },
              )
            }
          }
        }
      }
    }
  }

  pendingDeleteLocation?.let { location ->
    AlertDialog(
      onDismissRequest = { pendingDeleteLocation = null },
      title = { Text(stringResource(R.string.smb_delete_location_title)) },
      text = { Text(stringResource(R.string.smb_delete_location_message, location.name)) },
      confirmButton = {
        TextButton(onClick = { onDeleteLocation(location.id); pendingDeleteLocation = null }) {
          Text(stringResource(R.string.common_delete))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteLocation = null }) {
          Text(stringResource(R.string.common_cancel))
        }
      },
    )
  }

  pendingDeleteProfile?.let { profile ->
    val count = locations.count { it.serverProfileId == profile.id }
    AlertDialog(
      onDismissRequest = { pendingDeleteProfile = null },
      title = { Text(stringResource(R.string.smb_delete_server_title)) },
      text = {
        Text(pluralStringResource(R.plurals.smb_delete_server_message, count, profile.name, count))
      },
      confirmButton = {
        TextButton(onClick = { onDeleteProfile(profile.id); pendingDeleteProfile = null }) {
          Text(stringResource(R.string.common_delete))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteProfile = null }) {
          Text(stringResource(R.string.common_cancel))
        }
      },
    )
  }

  pendingForgetProfile?.let { profile ->
    AlertDialog(
      onDismissRequest = { pendingForgetProfile = null },
      title = { Text(stringResource(R.string.smb_forget_password_title)) },
      text = { Text(stringResource(R.string.smb_forget_password_message, profile.name)) },
      confirmButton = {
        TextButton(onClick = { onForgetPassword(profile.id); pendingForgetProfile = null }) {
          Text(stringResource(R.string.smb_forget_password_action))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingForgetProfile = null }) {
          Text(stringResource(R.string.common_cancel))
        }
      },
    )
  }
}

@Composable
private fun SmbDialogHeader(page: SmbPage, onBack: () -> Unit, onDismiss: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (page != SmbPage.Hub) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
      }
    } else {
      Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.padding(start = 8.dp))
    }
    Text(
      when (page) {
        SmbPage.Hub -> stringResource(R.string.smb_title)
        SmbPage.EditServer -> stringResource(R.string.smb_server_editor_title)
        SmbPage.BrowseFolder -> stringResource(R.string.smb_folder_browser_title)
      },
      modifier = Modifier.weight(1f).padding(start = 10.dp),
      style = MaterialTheme.typography.headlineSmall,
    )
    IconButton(onClick = onDismiss) {
      Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.smb_close))
    }
  }
}

@Composable
private fun SmbHub(
  profiles: List<SmbServerProfile>,
  locations: List<SmbFolderLocation>,
  selectedProfileId: String?,
  isConnecting: Boolean,
  pendingOpenId: String?,
  onSelectProfile: (String) -> Unit,
  onAddProfile: () -> Unit,
  onEditProfile: (SmbServerProfile) -> Unit,
  onAddLocation: (SmbServerProfile) -> Unit,
  onOpenLocation: (SmbFolderLocation) -> Unit,
  onEditLocation: (SmbFolderLocation) -> Unit,
  onDeleteProfile: (SmbServerProfile) -> Unit,
  onDeleteLocation: (SmbFolderLocation) -> Unit,
  onForgetPassword: (SmbServerProfile) -> Unit,
  onKeepOffline: (SmbFolderLocation) -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 720.dp
    val selected = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()
    if (profiles.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          shape = MaterialTheme.shapes.extraLarge,
        ) {
          Icon(
            Icons.Outlined.Storage,
            contentDescription = null,
            modifier = Modifier.padding(22.dp).size(48.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.smb_empty_servers_title), style = MaterialTheme.typography.titleLarge)
        Text(
          stringResource(R.string.smb_empty_servers_description),
          modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onAddProfile) {
          Icon(Icons.Outlined.Add, contentDescription = null)
          Text(stringResource(R.string.smb_add_server), modifier = Modifier.padding(start = 6.dp))
        }
      }
      return@BoxWithConstraints
    }

    if (wide) {
      Row(Modifier.fillMaxSize()) {
        LazyColumn(
          modifier = Modifier.width(240.dp).fillMaxHeight(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(profiles, key = SmbServerProfile::id) { profile ->
            ServerCard(
              profile = profile,
              locationCount = locations.count { it.serverProfileId == profile.id },
              selected = profile.id == selected?.id,
              compact = false,
              onClick = { onSelectProfile(profile.id) },
            )
          }
          item { AddServerCard(onClick = onAddProfile, compact = false) }
        }
        VerticalDivider()
        if (selected != null) {
          ServerLocations(
            profile = selected,
            locations = locations.filter { it.serverProfileId == selected.id },
            isConnecting = isConnecting,
            pendingOpenId = pendingOpenId,
            onEditProfile = { onEditProfile(selected) },
            onAddLocation = { onAddLocation(selected) },
            onOpenLocation = onOpenLocation,
            onEditLocation = onEditLocation,
            onDeleteProfile = { onDeleteProfile(selected) },
            onDeleteLocation = onDeleteLocation,
            onForgetPassword = { onForgetPassword(selected) },
            onKeepOffline = onKeepOffline,
            modifier = Modifier.weight(1f),
          )
        }
      }
    } else {
      Column(Modifier.fillMaxSize()) {
        LazyRow(
          modifier = Modifier.fillMaxWidth().height(122.dp),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(profiles, key = SmbServerProfile::id) { profile ->
            ServerCard(
              profile = profile,
              locationCount = locations.count { it.serverProfileId == profile.id },
              selected = profile.id == selected?.id,
              compact = true,
              onClick = { onSelectProfile(profile.id) },
            )
          }
          item { AddServerCard(onClick = onAddProfile, compact = true) }
        }
        HorizontalDivider()
        if (selected != null) {
          ServerLocations(
            profile = selected,
            locations = locations.filter { it.serverProfileId == selected.id },
            isConnecting = isConnecting,
            pendingOpenId = pendingOpenId,
            onEditProfile = { onEditProfile(selected) },
            onAddLocation = { onAddLocation(selected) },
            onOpenLocation = onOpenLocation,
            onEditLocation = onEditLocation,
            onDeleteProfile = { onDeleteProfile(selected) },
            onDeleteLocation = onDeleteLocation,
            onForgetPassword = { onForgetPassword(selected) },
            onKeepOffline = onKeepOffline,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun ServerCard(
  profile: SmbServerProfile,
  locationCount: Int,
  selected: Boolean,
  compact: Boolean,
  onClick: () -> Unit,
) {
  val (container, content) = serverColors(profile.colorIndex)
  Surface(
    modifier =
      Modifier.width(if (compact) 128.dp else 208.dp)
        .heightIn(min = if (compact) 94.dp else 82.dp)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    color = if (selected) container else MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = if (selected) content else MaterialTheme.colorScheme.onSurface,
    shape = MaterialTheme.shapes.large,
  ) {
    if (compact) {
      Column(
        modifier = Modifier.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(serverIcon(profile.icon), contentDescription = null, modifier = Modifier.size(28.dp))
        Text(
          profile.name,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelLarge,
        )
        Text(
          pluralStringResource(R.plurals.smb_folder_count, locationCount, locationCount),
          maxLines = 1,
          style = MaterialTheme.typography.labelSmall,
        )
      }
    } else {
      Row(
        modifier = Modifier.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(serverIcon(profile.icon), contentDescription = null, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
          Text(
            profile.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
          )
          Text(
            profile.host,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            pluralStringResource(R.plurals.smb_folder_count, locationCount, locationCount),
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }
    }
  }
}

@Composable
private fun AddServerCard(onClick: () -> Unit, compact: Boolean) {
  Surface(
    modifier =
      Modifier.width(if (compact) 112.dp else 208.dp)
        .heightIn(min = if (compact) 94.dp else 64.dp)
        .clickable(onClick = onClick),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = MaterialTheme.shapes.large,
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(Icons.Outlined.Add, contentDescription = null)
      Text(stringResource(R.string.smb_add_server), style = MaterialTheme.typography.labelMedium)
    }
  }
}

@Composable
private fun ServerLocations(
  profile: SmbServerProfile,
  locations: List<SmbFolderLocation>,
  isConnecting: Boolean,
  pendingOpenId: String?,
  onEditProfile: () -> Unit,
  onAddLocation: () -> Unit,
  onOpenLocation: (SmbFolderLocation) -> Unit,
  onEditLocation: (SmbFolderLocation) -> Unit,
  onDeleteProfile: () -> Unit,
  onDeleteLocation: (SmbFolderLocation) -> Unit,
  onForgetPassword: () -> Unit,
  onKeepOffline: (SmbFolderLocation) -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember(profile.id) { mutableStateOf(false) }
  Column(modifier) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val (_, iconColor) = serverColors(profile.colorIndex)
      Icon(
        serverIcon(profile.icon),
        contentDescription = null,
        tint = iconColor,
        modifier = Modifier.size(32.dp),
      )
      Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(
          profile.name,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          "${profile.host}:${profile.port}",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.smb_server_menu))
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
          DropdownMenuItem(
            text = { Text(stringResource(R.string.smb_edit_server)) },
            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
            onClick = { menuExpanded = false; onEditProfile() },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.smb_forget_password_action)) },
            leadingIcon = { Icon(Icons.Outlined.KeyOff, contentDescription = null) },
            onClick = { menuExpanded = false; onForgetPassword() },
          )
          DropdownMenuItem(
            text = { Text(stringResource(R.string.smb_delete_server_action)) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
            onClick = { menuExpanded = false; onDeleteProfile() },
          )
        }
      }
    }
    if (profile.credentialState != SmbCredentialState.Ready && profile.username.isNotBlank()) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
      ) {
        Text(
          stringResource(R.string.smb_password_required_notice),
          modifier = Modifier.padding(12.dp),
          color = MaterialTheme.colorScheme.onErrorContainer,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        FilledTonalButton(onClick = onAddLocation, modifier = Modifier.fillMaxWidth()) {
          Icon(Icons.Outlined.Add, contentDescription = null)
          Text(stringResource(R.string.smb_add_folder), modifier = Modifier.padding(start = 6.dp))
        }
      }
      if (locations.isEmpty()) {
        item {
          Text(
            stringResource(R.string.smb_empty_folders),
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      items(locations, key = SmbFolderLocation::id) { location ->
        var folderMenu by remember { mutableStateOf(false) }
        Surface(
          modifier = Modifier.fillMaxWidth(),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.large,
        ) {
          ListItem(
            headlineContent = {
              Text(location.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = {
              Text(
                "\\\\${profile.host}\\${location.uncSuffix}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            },
            leadingContent = {
              if (isConnecting && pendingOpenId == location.id) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null)
              }
            },
            trailingContent = {
              Box {
                IconButton(onClick = { folderMenu = true }) {
                  Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.offline_more))
                }
                DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                  DropdownMenuItem(text = { Text(stringResource(R.string.offline_keep)) },
                    onClick = { folderMenu = false; onKeepOffline(location) })
                  DropdownMenuItem(text = { Text(stringResource(R.string.smb_edit_folder)) },
                    onClick = { folderMenu = false; onEditLocation(location) })
                  DropdownMenuItem(text = { Text(stringResource(R.string.common_delete)) },
                    onClick = { folderMenu = false; onDeleteLocation(location) })
                }
              }
            },
            modifier = Modifier.clickable(enabled = !isConnecting) { onOpenLocation(location) },
          )
        }
      }
    }
  }
}

@Composable
private fun SmbServerEditor(
  draft: SmbServerProfile,
  existingProfiles: List<SmbServerProfile>,
  isNew: Boolean,
  continueToFolder: Boolean,
  onDraftChange: (SmbServerProfile) -> Unit,
  onCancel: () -> Unit,
  onConfirm: (SmbServerProfile) -> Unit,
) {
  var portText by remember(draft.id) { mutableStateOf(draft.port.toString()) }
  var showAdvanced by remember(draft.id) { mutableStateOf(false) }
  var validationMessage by remember(draft.id) { mutableStateOf<String?>(null) }
  val invalidInput = stringResource(R.string.smb_invalid_input)
  val duplicateMessage = stringResource(R.string.smb_duplicate_server)
  val credentialMessage = stringResource(R.string.smb_password_required)
  val validationMessages = validationMessages()

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        if (isNew) stringResource(R.string.smb_add_server_description)
        else stringResource(R.string.smb_edit_server_description),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
      )
    }
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SmbServerIcon.entries.forEach { icon ->
          val selected = draft.icon == icon
          val (container, content) = serverColors(draft.colorIndex)
          Surface(
            modifier =
              Modifier.size(52.dp)
                .selectable(
                  selected = selected,
                  onClick = { onDraftChange(draft.copy(icon = icon)) },
                ),
            color = if (selected) container else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (selected) content else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = MaterialTheme.shapes.medium,
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                serverIcon(icon),
                contentDescription = serverIconName(icon),
                modifier = Modifier.size(28.dp),
              )
            }
          }
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(
          onClick = {
            onDraftChange(
              draft.copy(colorIndex = (draft.colorIndex + 1) % SMB_PROFILE_COLOR_COUNT)
            )
          }
        ) {
          Icon(Icons.Outlined.Palette, contentDescription = null)
          Text(stringResource(R.string.smb_change_color), modifier = Modifier.padding(start = 4.dp))
        }
      }
    }
    item {
      SmbTextField(
        label = stringResource(R.string.smb_server_name),
        value = draft.name,
        onValueChange = { onDraftChange(draft.copy(name = it)) },
        supportingText = stringResource(R.string.smb_server_name_help),
      )
    }
    item {
      SmbTextField(
        label = stringResource(R.string.smb_server_address),
        value = draft.host,
        onValueChange = { onDraftChange(draft.copy(host = it)) },
      )
    }
    item {
      SmbTextField(
        label = stringResource(R.string.smb_port),
        value = portText,
        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
        keyboardType = KeyboardType.Number,
      )
    }
    item {
      SmbTextField(
        label = stringResource(R.string.smb_username),
        value = draft.username,
        onValueChange = { onDraftChange(draft.copy(username = it)) },
        supportingText = stringResource(R.string.smb_username_help),
      )
    }
    item {
      SmbTextField(
        label = stringResource(R.string.smb_password),
        value = draft.password,
        onValueChange = {
          onDraftChange(
            draft.copy(
              password = it,
              credentialState =
                if (it.isNotEmpty()) SmbCredentialState.Ready else draft.credentialState,
            )
          )
        },
        keyboardType = KeyboardType.Password,
        password = true,
        supportingText =
          when (draft.credentialState) {
            SmbCredentialState.Invalidated -> stringResource(R.string.smb_password_invalidated)
            SmbCredentialState.NotSaved -> stringResource(R.string.smb_password_not_saved)
            SmbCredentialState.Ready -> null
          },
      )
    }
    item {
      SmbSwitchRow(
        title = stringResource(R.string.smb_remember_password),
        description = stringResource(R.string.smb_remember_password_description),
        checked = draft.rememberPassword,
        onCheckedChange = { onDraftChange(draft.copy(rememberPassword = it)) },
      )
    }
    item {
      TextButton(onClick = { showAdvanced = !showAdvanced }) {
        Text(
          if (showAdvanced) stringResource(R.string.smb_hide_advanced)
          else stringResource(R.string.smb_show_advanced)
        )
      }
    }
    if (showAdvanced) {
      item {
        SmbTextField(
          label = stringResource(R.string.smb_domain),
          value = draft.domain,
          onValueChange = { onDraftChange(draft.copy(domain = it)) },
        )
      }
      item {
        SmbSwitchRow(
          title = stringResource(R.string.smb_require_signing),
          description = stringResource(R.string.smb_require_signing_description),
          checked = draft.requireSigning,
          onCheckedChange = { onDraftChange(draft.copy(requireSigning = it)) },
        )
      }
      item {
        SmbSwitchRow(
          title = stringResource(R.string.smb_require_encryption),
          description = stringResource(R.string.smb_require_encryption_description),
          checked = draft.requireEncryption,
          onCheckedChange = { onDraftChange(draft.copy(requireEncryption = it)) },
        )
      }
    }
    validationMessage?.let { message ->
      item {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
      }
    }
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      ) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
        Button(
          onClick = {
            if (
              draft.username.isNotBlank() &&
                draft.password.isBlank() &&
                draft.credentialState != SmbCredentialState.Ready
            ) {
              validationMessage = credentialMessage
              return@Button
            }
            val normalized =
              runCatching { draft.copy(port = portText.toIntOrNull() ?: 0).validated() }
                .getOrElse { failure ->
                  validationMessage =
                    validationMessages[failure.message] ?: failure.message ?: invalidInput
                  return@Button
                }
            if (
              existingProfiles.any {
                it.id != normalized.id && it.identityKey == normalized.identityKey
              }
            ) {
              validationMessage = duplicateMessage
              return@Button
            }
            validationMessage = null
            onConfirm(normalized)
          }
        ) {
          Text(
            if (continueToFolder) stringResource(R.string.smb_continue_to_folder)
            else stringResource(R.string.common_save)
          )
        }
      }
    }
  }
}

@Composable
private fun SmbFolderBrowser(
  profile: SmbServerProfile,
  initialLocation: SmbFolderLocation,
  isSaving: Boolean,
  onListShares: suspend (SmbServerProfile) -> List<SmbShareInfo>,
  onListDirectories: suspend (SmbServerProfile, String, String) -> List<SmbDirectoryEntry>,
  onBack: () -> Unit,
  onUseLocation: (SmbFolderLocation) -> Unit,
) {
  val scope = rememberCoroutineScope()
  var shares by
    remember(profile.id, initialLocation.id) { mutableStateOf<List<SmbShareInfo>>(emptyList()) }
  var share by remember(profile.id, initialLocation.id) { mutableStateOf(initialLocation.share) }
  var path by remember(profile.id, initialLocation.id) { mutableStateOf(initialLocation.path) }
  var name by remember(profile.id, initialLocation.id) { mutableStateOf(initialLocation.name) }
  var directories by
    remember(profile.id, initialLocation.id) {
      mutableStateOf<List<SmbDirectoryEntry>>(emptyList())
    }
  var loading by remember(profile.id, initialLocation.id) { mutableStateOf(true) }
  var error by remember(profile.id, initialLocation.id) { mutableStateOf<String?>(null) }
  var manualShare by remember(profile.id, initialLocation.id) { mutableStateOf(false) }
  var requestGeneration by remember(profile.id, initialLocation.id) { mutableIntStateOf(0) }

  fun loadDirectories(targetShare: String, targetPath: String) {
    if (targetShare.isBlank()) return
    val generation = ++requestGeneration
    loading = true
    error = null
    scope.launch {
      runCatching { onListDirectories(profile, targetShare, targetPath) }
        .onSuccess { result ->
          if (requestGeneration != generation) return@onSuccess
          share = targetShare
          path = targetPath
          directories = result
          loading = false
        }
        .onFailure { failure ->
          if (requestGeneration != generation) return@onFailure
          error = failure.message ?: "SMB folder error"
          loading = false
        }
    }
  }

  fun discoverShares() {
    val generation = ++requestGeneration
    loading = true
    error = null
    scope.launch {
      runCatching { onListShares(profile) }
        .onSuccess { discovered ->
          if (requestGeneration != generation) return@onSuccess
          shares = discovered
          val targetShare = share.ifBlank { discovered.singleOrNull()?.name.orEmpty() }
          if (targetShare.isNotBlank()) {
            loadDirectories(targetShare, if (targetShare == initialLocation.share) path else "")
          } else {
            manualShare = discovered.isEmpty()
            loading = false
          }
        }
        .onFailure { failure ->
          if (requestGeneration != generation) return@onFailure
          manualShare = true
          error = failure.message ?: "SMB share discovery error"
          loading = false
        }
    }
  }

  LaunchedEffect(
    profile.id,
    profile.host,
    profile.port,
    profile.username,
    profile.password,
    initialLocation.id,
  ) {
    discoverShares()
  }

  Column(Modifier.fillMaxSize()) {
    Surface(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      color = MaterialTheme.colorScheme.secondaryContainer,
      shape = MaterialTheme.shapes.medium,
    ) {
      Column(Modifier.padding(14.dp)) {
        Text(profile.name, style = MaterialTheme.typography.titleSmall)
        Text(
          "${profile.host}:${profile.port}",
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    if (shares.isNotEmpty()) {
      Text(
        stringResource(R.string.smb_choose_share),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge,
      )
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(shares, key = SmbShareInfo::name) { candidate ->
          AssistChip(
            onClick = { loadDirectories(candidate.name, "") },
            label = { Text(candidate.name) },
            leadingIcon = {
              Icon(
                if (candidate.name == share) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            },
          )
        }
        item {
          AssistChip(
            onClick = { manualShare = true },
            label = { Text(stringResource(R.string.smb_manual_share)) },
            leadingIcon = {
              Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            },
          )
        }
      }
    }
    if (manualShare || shares.isEmpty() && !loading) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = share,
          onValueChange = { share = it.replace("\\", "").replace("/", "") },
          label = { Text(stringResource(R.string.smb_share_name)) },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        Button(
          onClick = { loadDirectories(share.trim(), "") },
          enabled = share.isNotBlank() && !loading,
        ) {
          Text(stringResource(R.string.smb_browse_action))
        }
      }
    }
    if (share.isNotBlank()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AssistChip(onClick = { loadDirectories(share, "") }, label = { Text(share) })
        val segments = path.split('\\').filter(String::isNotBlank)
        segments.forEachIndexed { index, segment ->
          Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
          val target = segments.take(index + 1).joinToString("\\")
          AssistChip(onClick = { loadDirectories(share, target) }, label = { Text(segment) })
        }
      }
    }
    HorizontalDivider()
    Box(Modifier.weight(1f).fillMaxWidth()) {
      when {
        loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        share.isBlank() ->
          Text(
            stringResource(R.string.smb_select_share_prompt),
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        directories.isEmpty() ->
          Text(
            stringResource(R.string.smb_no_subfolders),
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        else ->
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          ) {
            items(directories, key = SmbDirectoryEntry::path) { directory ->
              ListItem(
                headlineContent = { Text(directory.name) },
                leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                modifier = Modifier.clickable { loadDirectories(share, directory.path) },
              )
            }
          }
      }
    }
    error?.let { message ->
      Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            message,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
          )
          IconButton(
            onClick = {
              if (share.isBlank()) discoverShares() else loadDirectories(share, path)
            }
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.common_retry))
          }
        }
      }
    }
    OutlinedTextField(
      value = name,
      onValueChange = { name = it },
      label = { Text(stringResource(R.string.smb_folder_display_name)) },
      supportingText = { Text(stringResource(R.string.smb_folder_display_name_help)) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
    )
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (path.isNotBlank()) {
        TextButton(
          onClick = {
            val parent = path.substringBeforeLast('\\', missingDelimiterValue = "")
            loadDirectories(share, parent)
          },
          enabled = !loading && !isSaving,
        ) {
          Text(stringResource(R.string.smb_parent_folder))
        }
      }
      TextButton(onClick = onBack, enabled = !isSaving) {
        Text(stringResource(R.string.common_cancel))
      }
      Button(
        onClick = {
          onUseLocation(
            initialLocation.copy(
              serverProfileId = profile.id,
              name = name,
              share = share,
              path = path,
            )
          )
        },
        enabled = share.isNotBlank() && !loading && !isSaving,
      ) {
        if (isSaving) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          Spacer(Modifier.width(8.dp))
        }
        Text(stringResource(R.string.smb_use_this_folder))
      }
    }
  }
}

@Composable
private fun SmbTextField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  supportingText: String? = null,
  keyboardType: KeyboardType = KeyboardType.Text,
  password: Boolean = false,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    supportingText = supportingText?.let { text -> ({ Text(text) }) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    visualTransformation =
      if (password) PasswordVisualTransformation()
      else androidx.compose.ui.text.input.VisualTransformation.None,
    modifier = Modifier.fillMaxWidth(),
  )
}

@Composable
private fun SmbSwitchRow(
  title: String,
  description: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(role = Role.Switch) { onCheckedChange(!checked) }
        .padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(
        description,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun validationMessages(): Map<String, String> =
  mapOf(
    "서버 주소를 입력해 주세요." to stringResource(R.string.smb_validation_host_required),
    "서버 주소에는 경로를 포함할 수 없습니다." to stringResource(R.string.smb_validation_host_path),
    "포트는 1~65535 사이여야 합니다." to stringResource(R.string.smb_validation_port),
    "공유 이름을 입력해 주세요." to stringResource(R.string.smb_validation_share_required),
    "공유 이름에는 경로 구분자를 포함할 수 없습니다." to stringResource(R.string.smb_validation_share_path),
    "SMB 연결 식별자가 올바르지 않습니다." to stringResource(R.string.smb_validation_id),
    "상위 폴더(..) 경로는 사용할 수 없습니다." to stringResource(R.string.smb_validation_parent_path),
    "폴더 경로에 제어 문자를 사용할 수 없습니다." to
      stringResource(R.string.smb_validation_control_character),
  )

@Composable
private fun serverColors(index: Int): Pair<Color, Color> =
  when (Math.floorMod(index, 6)) {
    0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    1 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    2 -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    3 -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    4 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
  }

private fun serverIcon(icon: SmbServerIcon): ImageVector =
  when (icon) {
    SmbServerIcon.Nas -> Icons.Outlined.Storage
    SmbServerIcon.Server -> Icons.Outlined.Dns
    SmbServerIcon.Computer -> Icons.Outlined.Computer
  }

@Composable
private fun serverIconName(icon: SmbServerIcon): String =
  when (icon) {
    SmbServerIcon.Nas -> stringResource(R.string.smb_icon_nas)
    SmbServerIcon.Server -> stringResource(R.string.smb_icon_server)
    SmbServerIcon.Computer -> stringResource(R.string.smb_icon_computer)
  }
