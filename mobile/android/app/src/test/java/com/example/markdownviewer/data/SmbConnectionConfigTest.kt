package com.example.markdownviewer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SmbConnectionConfigTest {
  @Test
  fun defaultDraftUsesProvidedShare() {
    val config = SmbConnectionConfig.defaultDraft()

    assertEquals("100.69.138.65", config.host)
    assertEquals("n100-share", config.share)
    assertEquals("\\\\100.69.138.65\\n100-share", config.uncPath)
  }

  @Test
  fun validatedNormalizesFolderSeparators() {
    val config =
      SmbConnectionConfig(
          id = "connection-1",
          name = " Documents ",
          host = " server.local ",
          share = " share ",
          initialPath = " notes/2026\\August ",
        )
        .validated()

    assertEquals("Documents", config.name)
    assertEquals("server.local", config.host)
    assertEquals("share", config.share)
    assertEquals("notes\\2026\\August", config.initialPath)
  }

  @Test
  fun validatedRejectsTraversal() {
    assertThrows(IllegalArgumentException::class.java) {
      SmbConnectionConfig(
          id = "connection-1",
          name = "share",
          host = "server.local",
          share = "share",
          initialPath = "notes/../private",
        )
        .validated()
    }
  }

  @Test
  fun serverProfileCanBackMultipleFolderLocationsWithoutDuplicatingCredentials() {
    val profile =
      SmbServerProfile(
          id = "server-1",
          name = " Home NAS ",
          host = " 192.168.0.10 ",
          username = "reader",
          password = "secret",
        )
        .validated()
    val documents =
      SmbFolderLocation(
          id = "location-documents",
          serverProfileId = profile.id,
          name = "Documents",
          share = "public",
          path = "docs/2026",
        )
        .validated()
    val books =
      SmbFolderLocation(
          id = "location-books",
          serverProfileId = profile.id,
          name = "Books",
          share = "public",
          path = "books",
        )
        .validated()

    val state = SmbSavedState(profiles = listOf(profile), locations = listOf(documents, books))

    assertEquals("reader", state.configFor(documents.id)?.username)
    assertEquals("secret", state.configFor(books.id)?.password)
    assertEquals("docs\\2026", state.configFor(documents.id)?.initialPath)
    assertEquals("location-books", state.configFor(books.id)?.id)
  }

  @Test
  fun folderLocationUsesLeafNameWhenDisplayNameIsBlank() {
    val location =
      SmbFolderLocation(
          id = "location-1",
          serverProfileId = "server-1",
          name = " ",
          share = "public",
          path = "library/reference",
        )
        .validated()

    assertEquals("reference", location.name)
    assertEquals("library\\reference", location.path)
    assertEquals("public\\library\\reference", location.uncSuffix)
  }

  @Test
  fun profileIdentityDoesNotDependOnDisplayNameOrPassword() {
    val first =
      SmbServerProfile(
        id = "server-1",
        name = "Home NAS",
        host = "SERVER.local",
        username = "Reader",
        password = "old",
      )
    val second =
      first.copy(id = "server-2", name = "Renamed", host = "server.LOCAL", password = "new")

    assertEquals(first.identityKey, second.identityKey)
  }
}
