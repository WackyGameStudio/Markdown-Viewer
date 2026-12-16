package com.example.markdownviewer

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.markdownviewer.data.*
import com.example.markdownviewer.model.DocumentKind
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test

class OfflineTransferServiceDeviceTest {
  @Test fun singleFileExportContinuesAfterActivityMovesToBackground() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val config = SmbConnectionPreferences(context).connections().firstOrNull()
    assumeNotNull(config)
    val selected = SmbDocumentRepository(context).openOfflineSession(requireNotNull(config)).use { remote ->
      remote.list {}.first { it.size in 1..(2 * 1024 * 1024) && it.kind != DocumentKind.Video }
    }
    val directory = File(context.filesDir, "offline-content/test-export-${UUID.randomUUID()}")
    assertTrue(directory.mkdirs())
    val output = File(directory, selected.path.substringAfterLast('/'))
    val destination = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", output)
    val transfers = OfflineTransfers.get(context)
    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        scenario.onActivity {
          transfers.startDownload(config, selected, destination)
          assertThrows(IllegalStateException::class.java) { transfers.startDownload(config, selected, destination) }
        }
        // A transfer is service-owned, not tied to the activity or viewModel coroutine scope.
        scenario.onActivity { it.moveTaskToBack(true) }
        withTimeout(90_000) { transfers.state.filter { !it.busy }.first() }
        assertEquals(AppLanguagePreferences.localizedContext(context).getString(R.string.offline_download_done), transfers.state.value.message)
        assertEquals(selected.size, output.length())
        context.contentResolver.openInputStream(destination)!!.use { assertTrue(it.read() >= 0) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { transfers.clearMessage() }
      }
    } finally {
      transfers.cancel()
      output.delete()
      directory.delete()
    }
  }
}
