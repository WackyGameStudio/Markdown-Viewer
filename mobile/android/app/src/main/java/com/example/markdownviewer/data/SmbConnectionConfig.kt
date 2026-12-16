package com.example.markdownviewer.data

import android.net.Uri
import androidx.core.net.toUri
import java.util.Locale
import java.util.UUID

data class SmbConnectionConfig(
  val id: String,
  val name: String,
  val host: String,
  val port: Int = DEFAULT_SMB_PORT,
  val share: String,
  val initialPath: String = "",
  val username: String = "",
  val password: String = "",
  val domain: String = "",
  val requireSigning: Boolean = true,
  val requireEncryption: Boolean = false,
) {
  fun validated(): SmbConnectionConfig {
    val normalizedHost = host.trim().removeSurrounding("[", "]")
    require(normalizedHost.isNotBlank()) { "서버 주소를 입력해 주세요." }
    require(normalizedHost.none { it == '/' || it == '\\' || it.isISOControl() }) {
      "서버 주소에는 경로를 포함할 수 없습니다."
    }
    require(port in 1..65_535) { "포트는 1~65535 사이여야 합니다." }

    val normalizedShare = share.trim()
    require(normalizedShare.isNotBlank()) { "공유 이름을 입력해 주세요." }
    require(normalizedShare.none { it == '/' || it == '\\' || it.isISOControl() }) {
      "공유 이름에는 경로 구분자를 포함할 수 없습니다."
    }

    val normalizedPath = normalizeSmbPath(initialPath)
    val normalizedId = id.ifBlank { UUID.randomUUID().toString() }
    require(SMB_ID_PATTERN.matches(normalizedId)) { "SMB 연결 식별자가 올바르지 않습니다." }

    return copy(
      id = normalizedId,
      name = name.trim().ifBlank { normalizedShare },
      host = normalizedHost,
      share = normalizedShare,
      initialPath = normalizedPath,
      username = username.trim(),
      domain = domain.trim(),
    )
  }

  val uncPath: String
    get() =
      buildString {
        append("\\\\")
        append(host)
        append('\\')
        append(share)
        if (initialPath.isNotBlank()) {
          append('\\')
          append(initialPath)
        }
      }

  companion object {
    fun defaultDraft(): SmbConnectionConfig =
      SmbConnectionConfig(
        id = UUID.randomUUID().toString(),
        name = "n100-share",
        host = "100.69.138.65",
        share = "n100-share",
      )

  }
}

enum class SmbServerIcon {
  Nas,
  Server,
  Computer,
}

enum class SmbCredentialState {
  Ready,
  NotSaved,
  Invalidated,
}

data class SmbServerProfile(
  val id: String,
  val name: String,
  val host: String,
  val port: Int = DEFAULT_SMB_PORT,
  val username: String = "",
  val password: String = "",
  val domain: String = "",
  val rememberPassword: Boolean = true,
  val credentialState: SmbCredentialState = SmbCredentialState.Ready,
  val requireSigning: Boolean = true,
  val requireEncryption: Boolean = false,
  val icon: SmbServerIcon = SmbServerIcon.Nas,
  val colorIndex: Int = 0,
  val lastConnectedAt: Long = 0L,
) {
  fun validated(): SmbServerProfile {
    val normalizedHost = host.trim().removeSurrounding("[", "]")
    require(normalizedHost.isNotBlank()) { "서버 주소를 입력해 주세요." }
    require(normalizedHost.none { it == '/' || it == '\\' || it.isISOControl() }) {
      "서버 주소에는 경로를 포함할 수 없습니다."
    }
    require(port in 1..65_535) { "포트는 1~65535 사이여야 합니다." }
    val normalizedId = id.ifBlank { UUID.randomUUID().toString() }
    require(SMB_ID_PATTERN.matches(normalizedId)) { "SMB 연결 식별자가 올바르지 않습니다." }

    return copy(
      id = normalizedId,
      name = name.trim().ifBlank { normalizedHost },
      host = normalizedHost,
      username = username.trim(),
      domain = domain.trim(),
      credentialState =
        when {
          password.isNotEmpty() || username.isEmpty() -> SmbCredentialState.Ready
          !rememberPassword -> SmbCredentialState.NotSaved
          else -> credentialState
        },
      colorIndex = Math.floorMod(colorIndex, SMB_PROFILE_COLOR_COUNT),
    )
  }

  val identityKey: String
    get() =
      listOf(
          host.trim().removeSurrounding("[", "]").lowercase(Locale.ROOT),
          port.toString(),
          username.trim().lowercase(Locale.ROOT),
          domain.trim().lowercase(Locale.ROOT),
          requireSigning.toString(),
          requireEncryption.toString(),
        )
        .joinToString("\u0000")

  companion object {
    fun newDraft(): SmbServerProfile {
      val id = UUID.randomUUID().toString()
      return SmbServerProfile(
        id = id,
        name = "",
        host = "",
        colorIndex = Math.floorMod(id.hashCode(), SMB_PROFILE_COLOR_COUNT),
      )
    }
  }
}

data class SmbFolderLocation(
  val id: String,
  val serverProfileId: String,
  val name: String,
  val share: String,
  val path: String = "",
  val isPinned: Boolean = false,
  val lastOpenedAt: Long = 0L,
) {
  fun validated(): SmbFolderLocation {
    val normalizedId = id.ifBlank { UUID.randomUUID().toString() }
    require(SMB_ID_PATTERN.matches(normalizedId)) { "SMB 연결 식별자가 올바르지 않습니다." }
    require(SMB_ID_PATTERN.matches(serverProfileId)) { "SMB 연결 식별자가 올바르지 않습니다." }
    val normalizedShare = share.trim()
    require(normalizedShare.isNotBlank()) { "공유 이름을 입력해 주세요." }
    require(normalizedShare.none { it == '/' || it == '\\' || it.isISOControl() }) {
      "공유 이름에는 경로 구분자를 포함할 수 없습니다."
    }
    val normalizedPath = normalizeSmbPath(path)
    val fallbackName = normalizedPath.substringAfterLast('\\').ifBlank { normalizedShare }
    return copy(
      id = normalizedId,
      name = name.trim().ifBlank { fallbackName },
      share = normalizedShare,
      path = normalizedPath,
    )
  }

  fun toConnectionConfig(profile: SmbServerProfile): SmbConnectionConfig {
    require(serverProfileId == profile.id) { "SMB 서버 프로필이 일치하지 않습니다." }
    val normalizedProfile = profile.validated()
    val normalizedLocation = validated()
    return SmbConnectionConfig(
        id = normalizedLocation.id,
        name = normalizedLocation.name,
        host = normalizedProfile.host,
        port = normalizedProfile.port,
        share = normalizedLocation.share,
        initialPath = normalizedLocation.path,
        username = normalizedProfile.username,
        password = normalizedProfile.password,
        domain = normalizedProfile.domain,
        requireSigning = normalizedProfile.requireSigning,
        requireEncryption = normalizedProfile.requireEncryption,
      )
      .validated()
  }

  val uncSuffix: String
    get() = if (path.isBlank()) share else "$share\\$path"

  companion object {
    fun newDraft(profileId: String): SmbFolderLocation =
      SmbFolderLocation(
        id = UUID.randomUUID().toString(),
        serverProfileId = profileId,
        name = "",
        share = "",
      )
  }
}

data class SmbSavedState(
  val profiles: List<SmbServerProfile> = emptyList(),
  val locations: List<SmbFolderLocation> = emptyList(),
) {
  fun profileFor(location: SmbFolderLocation): SmbServerProfile? =
    profiles.firstOrNull { it.id == location.serverProfileId }

  fun configFor(locationId: String): SmbConnectionConfig? {
    val location = locations.firstOrNull { it.id == locationId } ?: return null
    val profile = profileFor(location) ?: return null
    return runCatching { location.toConnectionConfig(profile) }.getOrNull()
  }

  fun connections(): List<SmbConnectionConfig> = locations.mapNotNull { configFor(it.id) }
}

data class SmbDocumentLocation(
  val connectionId: String,
  val path: String,
)

object SmbDocumentUri {
  const val SCHEME = "smb-doc"

  fun build(connectionId: String, path: String = ""): String {
    val builder = Uri.Builder().scheme(SCHEME).authority(connectionId)
    normalizeSmbPath(path)
      .split('\\')
      .filter(String::isNotEmpty)
      .forEach(builder::appendPath)
    return builder.build().toString()
  }

  fun parse(value: String): SmbDocumentLocation? {
    val uri = runCatching { value.toUri() }.getOrNull() ?: return null
    if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null
    val connectionId = uri.authority?.takeIf { it.isNotBlank() } ?: return null
    val path =
      runCatching { normalizeSmbPath(uri.pathSegments.joinToString("\\")) }.getOrNull()
        ?: return null
    return SmbDocumentLocation(connectionId = connectionId, path = path)
  }

  fun isSmb(value: String): Boolean = parse(value) != null
}

internal fun normalizeSmbPath(value: String): String {
  val result = mutableListOf<String>()
  value.replace('/', '\\').split('\\').forEach { rawPart ->
    val part = rawPart.trim()
    when {
      part.isEmpty() || part == "." -> Unit
      part == ".." -> throw IllegalArgumentException("상위 폴더(..) 경로는 사용할 수 없습니다.")
      part.any { it.isISOControl() } ->
        throw IllegalArgumentException("폴더 경로에 제어 문자를 사용할 수 없습니다.")
      else -> result += part
    }
  }
  return result.joinToString("\\")
}

const val DEFAULT_SMB_PORT = 445

const val SMB_PROFILE_COLOR_COUNT = 8

private val SMB_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,128}")
