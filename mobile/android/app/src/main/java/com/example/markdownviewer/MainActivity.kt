package com.example.markdownviewer

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import com.example.markdownviewer.ui.LocalReaderControls
import com.example.markdownviewer.ui.LocalScreenAwake
import com.example.markdownviewer.ui.ReaderControls
import com.example.markdownviewer.ui.ReaderSessionViewModel
import com.example.markdownviewer.ui.ScreenAwakeController
import com.example.markdownviewer.ui.ReaderWindowCallback
import com.example.markdownviewer.theme.MarkdownViewerTheme
import com.example.markdownviewer.ui.MarkdownViewerApp
import com.example.markdownviewer.ui.MarkdownViewerViewModel
import com.example.markdownviewer.data.AppLanguagePreferences
import java.util.Locale

class MainActivity : ComponentActivity() {
  private val readerViewModel: MarkdownViewerViewModel by viewModels()
  private val readerSession: ReaderSessionViewModel by viewModels()
  private val readerControls = ReaderControls()
  private lateinit var screenAwake: ScreenAwakeController
  private var restoringConfiguration = false

  override fun attachBaseContext(newBase: Context) {
    // Preserve the Activity's service context (required by PrintManager).
    super.attachBaseContext(newBase)
    applyOverrideConfiguration(Configuration().apply {
      setLocale(Locale.forLanguageTag(AppLanguagePreferences.current(newBase).languageTag))
    })
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    restoringConfiguration = savedInstanceState != null
    screenAwake = ScreenAwakeController(readerSession.screenPolicy)
    screenAwake.attach(window)
    window.callback = ReaderWindowCallback(window.callback, readerControls, screenAwake)

    enableEdgeToEdge()
    if (savedInstanceState == null) receiveDocument(intent)
    setContent {
      CompositionLocalProvider(LocalReaderControls provides readerControls, LocalScreenAwake provides screenAwake) {
        MarkdownViewerTheme {
          Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MarkdownViewerApp(readerViewModel)
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    screenAwake.resume(resetIdle = !restoringConfiguration)
    restoringConfiguration = false
  }

  override fun onPause() {
    screenAwake.pause()
    readerControls.resetInput()
    super.onPause()
  }

  override fun onDestroy() {
    screenAwake.close()
    super.onDestroy()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    receiveDocument(intent)
  }

  private fun receiveDocument(intent: Intent) {
    val uri = when (intent.action) {
      Intent.ACTION_VIEW -> intent.data
      Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
      else -> null
    }
    if (uri?.scheme == "content") {
      readerViewModel.openSingleDocument(uri, intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0)
    } else if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
      intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(readerViewModel::openSharedText)
    }
  }
}
