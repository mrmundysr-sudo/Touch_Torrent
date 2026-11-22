package com.mundymorning.touchtorrent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mundymorning.touchtorrent.engine.TransferSnapshot
import com.mundymorning.touchtorrent.engine.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the process alive while transfers exist and shows progress with controls.
 * It stops itself after the transfer list has been empty for a few seconds.
 */
class TorrentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observer: Job? = null
    private val engine get() = EngineHolder.engine

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        Breadcrumbs.add(this, "service start action=${intent?.action}")
        val initial = buildNotification(emptyList())
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }
        engine.start()

        when (intent?.action) {
            ACTION_PAUSE_ALL -> engine.pauseAll()
            ACTION_RESUME_ALL -> engine.resumeAll()
            ACTION_STOP -> {
                engine.pauseAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (observer == null) {
            observer = scope.launch {
                engine.transfers.collectLatest { list ->
                    if (list.isEmpty()) {
                        delay(IDLE_STOP_MS)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notificationManager().notify(NOTIFICATION_ID, buildNotification(list))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+ limits dataSync foreground services; when the limit hits, pause and stop cleanly. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Breadcrumbs.add(this, "service timeout")
        engine.pauseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        Breadcrumbs.add(this, "service destroy")
        observer?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManager().createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, TorrentService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(list: List<TransferSnapshot>): Notification {
        val active = list.count { it.state == TransferState.DOWNLOADING || it.state == TransferState.CHECKING || it.state == TransferState.FETCHING_METADATA }
        val down = list.sumOf { it.downloadRateBytesPerSec.toLong() }
        val up = list.sumOf { it.uploadRateBytesPerSec.toLong() }
        val wanted = list.sumOf { it.bytesWanted }
        val done = list.sumOf { it.bytesDone }
        val percent = if (wanted > 0) ((done * 100) / wanted).toInt() else 0
        val text = when {
            list.isEmpty() -> "Starting..."
            engine.networkPaused.value -> "Waiting for wifi (mobile data is off in settings)"
            else -> "${list.size} transfer(s), $active active - down ${rate(down)}, up ${rate(up)}"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Touch Torrent")
            .setContentText(text)
            .setProgress(100, percent, list.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Pause all", serviceIntent(ACTION_PAUSE_ALL, 1))
            .addAction(0, "Resume all", serviceIntent(ACTION_RESUME_ALL, 2))
            .addAction(0, "Stop", serviceIntent(ACTION_STOP, 3))
            .build()
    }

    private fun rate(bytesPerSec: Long): String = when {
        bytesPerSec >= 1_000_000 -> "%.1f MB/s".format(bytesPerSec / 1_000_000.0)
        bytesPerSec >= 1_000 -> "%.0f kB/s".format(bytesPerSec / 1_000.0)
        else -> "$bytesPerSec B/s"
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 1
        const val ACTION_PAUSE_ALL = "com.mundymorning.touchtorrent.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.mundymorning.touchtorrent.RESUME_ALL"
        const val ACTION_STOP = "com.mundymorning.touchtorrent.STOP"
        private const val IDLE_STOP_MS = 5_000L
    }
}
