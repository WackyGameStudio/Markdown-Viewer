package com.example.markdownviewer.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.markdownviewer.MainActivity
import com.example.markdownviewer.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual, visible dataSync service; never scheduled at boot or silently restarted. */
class OfflineTransferService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val transfers by lazy { OfflineTransfers.get(this) }
  private var runningToken: String? = null
  private var wakeLock: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val token = intent?.getStringExtra(TOKEN)
    if (intent?.action == CANCEL) {
      transfers.cancel(token)
      if (runningToken == null) stopSelf()
      return START_NOT_STICKY
    }
    if (!transfers.owns(token)) { stopSelf(startId); return START_NOT_STICKY }
    if (runningToken != null) return START_NOT_STICKY
    runningToken = token
    getSystemService(NotificationManager::class.java).createNotificationChannel(
      NotificationChannel(CHANNEL, localized(R.string.offline_transfers), NotificationManager.IMPORTANCE_LOW),
    )
    try {
      ServiceCompat.startForeground(this, NOTIFICATION, notification(),
        if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
      wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
        "MarkdownViewer:OfflineTransfer").apply { acquire(6 * 60 * 60 * 1000L) }
    } catch (_: Exception) {
      runningToken = null
      ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
      stopSelf()
      transfers.failToStart(requireNotNull(token))
      return START_NOT_STICKY
    }
    scope.launch {
      try {
        transfers.run(requireNotNull(token)) {
          getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
        }
      } finally {
        releaseWakeLock()
        runningToken = null
        ServiceCompat.stopForeground(this@OfflineTransferService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        transfers.finish(requireNotNull(token))
      }
    }
    return START_NOT_STICKY
  }

  private fun notification(): Notification {
    val state = transfers.state.value
    val cancel = PendingIntent.getService(this, 1,
      Intent(this, OfflineTransferService::class.java).setAction(CANCEL).putExtra(TOKEN, runningToken),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val progress = state.progress
    val percent = if (progress.totalBytes > 0) (100.0 * progress.transferredBytes / progress.totalBytes).toInt().coerceIn(0, 100) else 0
    return NotificationCompat.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.ic_stat_download).setContentTitle(state.title)
      .setContentText(if (progress.scanning) localized(R.string.offline_scanning) else "${progress.completedFiles} / ${progress.totalFiles} · ${progress.fileName}")
      .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
      .setProgress(100, percent, progress.scanning || progress.totalBytes == 0L)
      .addAction(0, localized(R.string.offline_cancel), cancel).build()
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    transfers.cancel(runningToken)
    releaseWakeLock()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    if (runningToken != null) transfers.cancel(runningToken)
    releaseWakeLock()
    super.onDestroy()
  }

  private fun releaseWakeLock() { wakeLock?.let { if (it.isHeld) it.release() }; wakeLock = null }
  private fun localized(id: Int) = AppLanguagePreferences.localizedContext(this).getString(id)

  companion object {
    const val TOKEN = "transfer_token"
    private const val CANCEL = "com.example.markdownviewer.CANCEL_OFFLINE_TRANSFER"
    private const val CHANNEL = "offline_transfers"
    private const val NOTIFICATION = 1042
  }
}
