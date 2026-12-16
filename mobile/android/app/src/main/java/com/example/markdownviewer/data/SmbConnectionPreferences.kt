package com.example.markdownviewer.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

class SmbConnectionPreferences(context: Context) {
  private val preferences =
    context.getSharedPreferences("markdown_viewer_smb_connections", Context.MODE_PRIVATE)
  private val secretStore = AndroidSecretStore()

  fun snapshot(): SmbSavedState {
    if (preferences.getInt(KEY_SCHEMA_VERSION, 1) >= SCHEMA_VERSION) {
      readVersionTwo()?.let { saved ->
        if (preferences.contains(KEY_CONNECTIONS)) {
          check(preferences.edit().remove(KEY_CONNECTIONS).commit()) {
            "이전 SMB 연결 설정을 정리하지 못했습니다."
          }
        }
        return saved
      }
    }
    return migrateLegacy()
  }

  /** Compatibility view for repository instrumentation and older call sites. */
  fun connections(): List<SmbConnectionConfig> = snapshot().connections()

  fun find(id: String): SmbConnectionConfig? = snapshot().configFor(id)

  fun save(profile: SmbServerProfile, location: SmbFolderLocation): SmbSavedState {
    val normalizedProfile = profile.validated()
    val normalizedLocation = location.copy(serverProfileId = normalizedProfile.id).validated()
    val current = snapshot()
    val profiles = current.profiles.upsert(normalizedProfile) { it.id }
    val locations = current.locations.upsert(normalizedLocation) { it.id }
    return SmbSavedState(profiles, locations).also(::writeVersionTwo)
  }

  fun saveProfile(profile: SmbServerProfile): SmbSavedState {
    val normalized = profile.validated()
    val current = snapshot()
    return current.copy(profiles = current.profiles.upsert(normalized) { it.id })
      .also(::writeVersionTwo)
  }

  fun deleteLocation(id: String): SmbSavedState {
    val current = snapshot()
    return current.copy(locations = current.locations.filterNot { it.id == id })
      .also(::writeVersionTwo)
  }

  fun deleteProfile(id: String): SmbSavedState {
    val current = snapshot()
    return SmbSavedState(
        profiles = current.profiles.filterNot { it.id == id },
        locations = current.locations.filterNot { it.serverProfileId == id },
      )
      .also(::writeVersionTwo)
  }

  fun forgetPassword(id: String): SmbSavedState {
    val current = snapshot()
    val profile = current.profiles.firstOrNull { it.id == id } ?: return current
    val forgotten =
      profile.copy(
        password = "",
        rememberPassword = false,
        credentialState = SmbCredentialState.NotSaved,
      )
    return current.copy(profiles = current.profiles.upsert(forgotten) { it.id })
      .also(::writeVersionTwo)
  }

  private fun readVersionTwo(): SmbSavedState? =
    runCatching {
        val profilesArray = JSONArray(preferences.getString(KEY_PROFILES, "[]"))
        val profiles = buildList {
          for (index in 0 until profilesArray.length()) {
            val item = profilesArray.optJSONObject(index) ?: continue
            val id = item.optString("id")
            val host = item.optString("host")
            if (id.isBlank() || host.isBlank()) continue
            val rememberPassword = item.optBoolean("rememberPassword", true)
            val encryptedPassword = item.optString("password")
            val secret =
              if (!rememberPassword || encryptedPassword.isEmpty()) {
                SecretDecryption.Missing
              } else {
                secretStore.decrypt(encryptedPassword)
              }
            val username = item.optString("username")
            add(
              SmbServerProfile(
                  id = id,
                  name = item.optString("name", host),
                  host = host,
                  port = item.optInt("port", DEFAULT_SMB_PORT),
                  username = username,
                  password = (secret as? SecretDecryption.Available)?.value.orEmpty(),
                  domain = item.optString("domain"),
                  rememberPassword = rememberPassword,
                  credentialState =
                    when {
                      username.isBlank() && encryptedPassword.isEmpty() -> SmbCredentialState.Ready
                      secret is SecretDecryption.Available -> SmbCredentialState.Ready
                      secret is SecretDecryption.Invalidated -> SmbCredentialState.Invalidated
                      else -> SmbCredentialState.NotSaved
                    },
                  requireSigning = item.optBoolean("requireSigning", true),
                  requireEncryption = item.optBoolean("requireEncryption", false),
                  icon =
                    runCatching { SmbServerIcon.valueOf(item.optString("icon")) }
                      .getOrDefault(SmbServerIcon.Nas),
                  colorIndex = item.optInt("colorIndex", Math.floorMod(id.hashCode(), SMB_PROFILE_COLOR_COUNT)),
                  lastConnectedAt = item.optLong("lastConnectedAt", 0L),
                )
                .validated()
            )
          }
        }
        val profileIds = profiles.mapTo(mutableSetOf(), SmbServerProfile::id)
        val locationsArray = JSONArray(preferences.getString(KEY_LOCATIONS, "[]"))
        val locations = buildList {
          for (index in 0 until locationsArray.length()) {
            val item = locationsArray.optJSONObject(index) ?: continue
            val id = item.optString("id")
            val profileId = item.optString("serverProfileId")
            val share = item.optString("share")
            if (id.isBlank() || profileId !in profileIds || share.isBlank()) continue
            add(
              SmbFolderLocation(
                  id = id,
                  serverProfileId = profileId,
                  name = item.optString("name", share),
                  share = share,
                  path = item.optString("path"),
                  isPinned = item.optBoolean("isPinned", false),
                  lastOpenedAt = item.optLong("lastOpenedAt", 0L),
                )
                .validated()
            )
          }
        }
        SmbSavedState(profiles, locations)
      }
      .getOrNull()

  private fun migrateLegacy(): SmbSavedState {
    val legacy = readLegacyConnections()
    if (legacy.isEmpty()) {
      return SmbSavedState().also(::writeVersionTwo)
    }

    val profilesByIdentity = linkedMapOf<String, SmbServerProfile>()
    val locations = mutableListOf<SmbFolderLocation>()
    legacy.forEach { connection ->
      val candidate =
        SmbServerProfile(
            id = java.util.UUID.randomUUID().toString(),
            name = connection.name.takeIf { it != connection.share }.orEmpty().ifBlank { connection.host },
            host = connection.host,
            port = connection.port,
            username = connection.username,
            password = connection.password,
            domain = connection.domain,
            rememberPassword = true,
            credentialState =
              if (connection.username.isBlank() || connection.password.isNotEmpty()) {
                SmbCredentialState.Ready
              } else {
                SmbCredentialState.Invalidated
              },
            requireSigning = connection.requireSigning,
            requireEncryption = connection.requireEncryption,
            colorIndex = Math.floorMod(connection.host.hashCode(), SMB_PROFILE_COLOR_COUNT),
          )
          .validated()
      val existing = profilesByIdentity[candidate.identityKey]
      val profile =
        when {
          existing == null -> candidate.also { profilesByIdentity[candidate.identityKey] = it }
          existing.password.isEmpty() && candidate.password.isNotEmpty() ->
            existing.copy(password = candidate.password, credentialState = SmbCredentialState.Ready)
              .also { profilesByIdentity[candidate.identityKey] = it }
          else -> existing
        }
      locations +=
        SmbFolderLocation(
            id = connection.id,
            serverProfileId = profile.id,
            name = connection.name,
            share = connection.share,
            path = connection.initialPath,
          )
          .validated()
    }
    val migrated = SmbSavedState(profilesByIdentity.values.toList(), locations)
    writeVersionTwo(migrated)
    return migrated
  }

  private fun readLegacyConnections(): List<SmbConnectionConfig> {
    val raw = preferences.getString(KEY_CONNECTIONS, null) ?: return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        buildList {
          for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id")
            val host = item.optString("host")
            val share = item.optString("share")
            if (id.isBlank() || host.isBlank() || share.isBlank()) continue
            val secret = secretStore.decrypt(item.optString("password"))
            add(
              SmbConnectionConfig(
                  id = id,
                  name = item.optString("name", share),
                  host = host,
                  port = item.optInt("port", DEFAULT_SMB_PORT),
                  share = share,
                  initialPath = item.optString("initialPath"),
                  username = item.optString("username"),
                  password = (secret as? SecretDecryption.Available)?.value.orEmpty(),
                  domain = item.optString("domain"),
                  requireSigning = item.optBoolean("requireSigning", true),
                  requireEncryption = item.optBoolean("requireEncryption", false),
                )
                .validated()
            )
          }
        }
      }
      .getOrDefault(emptyList())
  }

  private fun writeVersionTwo(state: SmbSavedState) {
    val profilesArray = JSONArray()
    state.profiles.forEach { rawProfile ->
      val profile = rawProfile.validated()
      profilesArray.put(
        JSONObject()
          .put("id", profile.id)
          .put("name", profile.name)
          .put("host", profile.host)
          .put("port", profile.port)
          .put("username", profile.username)
          .put(
            "password",
            if (profile.rememberPassword) secretStore.encrypt(profile.password) else "",
          )
          .put("domain", profile.domain)
          .put("rememberPassword", profile.rememberPassword)
          .put("requireSigning", profile.requireSigning)
          .put("requireEncryption", profile.requireEncryption)
          .put("icon", profile.icon.name)
          .put("colorIndex", profile.colorIndex)
          .put("lastConnectedAt", profile.lastConnectedAt)
      )
    }
    val locationsArray = JSONArray()
    val profileIds = state.profiles.mapTo(mutableSetOf(), SmbServerProfile::id)
    state.locations.filter { it.serverProfileId in profileIds }.forEach { rawLocation ->
      val location = rawLocation.validated()
      locationsArray.put(
        JSONObject()
          .put("id", location.id)
          .put("serverProfileId", location.serverProfileId)
          .put("name", location.name)
          .put("share", location.share)
          .put("path", location.path)
          .put("isPinned", location.isPinned)
          .put("lastOpenedAt", location.lastOpenedAt)
      )
    }
    check(
      preferences.edit()
        .putString(KEY_PROFILES, profilesArray.toString())
        .putString(KEY_LOCATIONS, locationsArray.toString())
        .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
        .remove(KEY_CONNECTIONS)
        .commit()
    ) {
      "SMB 연결 설정을 저장하지 못했습니다."
    }
  }

  private companion object {
    const val KEY_CONNECTIONS = "connections"
    const val KEY_PROFILES = "profiles"
    const val KEY_LOCATIONS = "locations"
    const val KEY_SCHEMA_VERSION = "schema_version"
    const val SCHEMA_VERSION = 2
  }
}

private inline fun <T> List<T>.upsert(value: T, key: (T) -> String): List<T> {
  val index = indexOfFirst { key(it) == key(value) }
  if (index < 0) return this + value
  return toMutableList().also { it[index] = value }
}

private sealed interface SecretDecryption {
  data class Available(val value: String) : SecretDecryption

  data object Missing : SecretDecryption

  data object Invalidated : SecretDecryption
}

private class AndroidSecretStore {
  fun encrypt(value: String): String {
    if (value.isEmpty()) return ""
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
    val payload = ByteArray(1 + cipher.iv.size + encrypted.size)
    payload[0] = cipher.iv.size.toByte()
    cipher.iv.copyInto(payload, destinationOffset = 1)
    encrypted.copyInto(payload, destinationOffset = 1 + cipher.iv.size)
    return Base64.encodeToString(payload, Base64.NO_WRAP)
  }

  fun decrypt(value: String): SecretDecryption {
    if (value.isEmpty()) return SecretDecryption.Missing
    return runCatching {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.isNotEmpty())
        val ivLength = payload[0].toInt() and 0xff
        require(ivLength in 12..32 && payload.size > 1 + ivLength)
        val iv = payload.copyOfRange(1, 1 + ivLength)
        val encrypted = payload.copyOfRange(1 + ivLength, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        SecretDecryption.Available(cipher.doFinal(encrypted).toString(Charsets.UTF_8))
      }
      .getOrDefault(SecretDecryption.Invalidated)
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    generator.init(
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true)
        .build()
    )
    return generator.generateKey()
  }

  private companion object {
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val KEY_ALIAS = "markdown_viewer_smb_passwords_v1"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
  }
}
