package com.localvault.encryptedfiles.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.localvault.encryptedfiles.MainActivity
import com.localvault.encryptedfiles.R
import com.localvault.encryptedfiles.data.TransferProgress
import com.localvault.encryptedfiles.ui.localizedTitle
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline-only foreground service (`dataSync`) that keeps large imports, encrypted backups,
 * restores, and exports running reliably when the user switches apps or locks the screen.
 *
 * Privacy contract:
 * - Zero network permissions in manifest.
 * - Notification uses [NotificationCompat.VISIBILITY_SECRET] and NEVER shows file or folder names.
 */
class VaultTransferService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelCallback?.invoke()
            if (!transferActive.get()) {
                stopForegroundAndSelf()
            }
            return START_NOT_STICKY
        }

        // Always promote immediately to satisfy Android 8+ startForegroundService timing contract,
        // even if the transfer finished while this Intent was queued on the main looper.
        promoteToForeground(latestProgress)

        if (!transferActive.get()) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        instance = this
        acquireWakeLock()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelCallback?.invoke()
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun promoteToForeground(progress: TransferProgress?) {
        val notification = buildNotification(progress)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        }
    }

    private fun notifyProgress(progress: TransferProgress) {
        mainHandler.post {
            if (!transferActive.get()) return@post
            val manager = getSystemService(NotificationManager::class.java) ?: return@post
            runCatching {
                manager.notify(NOTIFICATION_ID, buildNotification(progress))
            }
        }
    }

    private fun stopForegroundAndSelf() {
        mainHandler.post {
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            releaseWakeLock()
            stopSelf()
        }
    }

    private fun acquireWakeLock() {
        val existing = wakeLock
        if (existing != null && existing.isHeld) return
        val powerManager = getSystemService(PowerManager::class.java) ?: return
        val lock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "encryptedfiles:VaultTransferWakeLock"
        ).apply {
            setReferenceCounted(false)
        }
        runCatching {
            lock.acquire(WAKE_LOCK_TIMEOUT_MS)
            wakeLock = lock
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        wakeLock = null
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.transfer_notif_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.transfer_notif_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(progress: TransferProgress?): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, VaultTransferService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = progress?.kind?.localizedTitle(this) ?: getString(R.string.transfer_notif_generic_title)
        val isIndeterminate = progress == null || (progress.totalBytes <= 0L && progress.totalFiles <= 0)
        val percent = when {
            progress == null -> 0
            progress.totalBytes > 0L -> ((progress.bytesTransferred * 100L) / progress.totalBytes)
                .toInt().coerceIn(0, 100)
            progress.totalFiles > 0 -> ((progress.processedFiles * 100L) / progress.totalFiles)
                .toInt().coerceIn(0, 100)
            else -> 0
        }

        // Strict privacy: never expose currentFileName, paths, or folder names in notifications.
        val body = when {
            progress == null -> getString(R.string.transfer_notif_working)
            progress.totalBytes > 0L && progress.totalFiles > 0 ->
                getString(
                    R.string.transfer_notif_files_bytes,
                    progress.processedFiles,
                    progress.totalFiles,
                    formatBytes(progress.bytesTransferred),
                    formatBytes(progress.totalBytes),
                    percent
                )
            progress.totalBytes > 0L ->
                getString(
                    R.string.transfer_notif_bytes,
                    formatBytes(progress.bytesTransferred),
                    formatBytes(progress.totalBytes),
                    percent
                )
            progress.totalFiles > 0 ->
                getString(
                    R.string.transfer_notif_files,
                    progress.processedFiles,
                    progress.totalFiles,
                    percent
                )
            else -> getString(R.string.transfer_notif_processing)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, percent, isIndeterminate)
            .setContentIntent(openPendingIntent)
            .addAction(0, getString(R.string.common_cancel), cancelPendingIntent)
            .build()
    }

    private fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(
                Locale.getDefault(),
                "%.1f MB",
                safe / (1024.0 * 1024.0)
            )
            else -> String.format(
                Locale.getDefault(),
                "%.2f GB",
                safe / (1024.0 * 1024.0 * 1024.0)
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "vault_transfers"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_START = "com.localvault.encryptedfiles.action.TRANSFER_START"
        private const val ACTION_CANCEL = "com.localvault.encryptedfiles.action.TRANSFER_CANCEL"
        private const val WAKE_LOCK_TIMEOUT_MS = 6L * 60L * 60L * 1000L
        private const val MIN_NOTIFY_INTERVAL_MS = 450L

        private val transferActive = AtomicBoolean(false)

        @Volatile
        private var latestProgress: TransferProgress? = null

        @Volatile
        private var lastNotifyElapsedMs: Long = 0L

        @Volatile
        private var instance: VaultTransferService? = null

        @Volatile
        private var cancelCallback: (() -> Unit)? = null

        fun start(context: Context, initialProgress: TransferProgress, onCancel: () -> Unit) {
            cancelCallback = onCancel
            latestProgress = initialProgress
            lastNotifyElapsedMs = 0L
            transferActive.set(true)

            val active = instance
            if (active != null) {
                active.notifyProgress(initialProgress)
            } else {
                val appContext = context.applicationContext
                val intent = Intent(appContext, VaultTransferService::class.java).apply {
                    action = ACTION_START
                }
                runCatching {
                    ContextCompat.startForegroundService(appContext, intent)
                }
            }
        }

        fun updateProgress(progress: TransferProgress) {
            if (!transferActive.get()) return
            latestProgress = progress
            val now = SystemClock.elapsedRealtime()
            val isCompleteFileCount = progress.totalFiles > 0 && progress.processedFiles >= progress.totalFiles
            if (!isCompleteFileCount && now - lastNotifyElapsedMs < MIN_NOTIFY_INTERVAL_MS) {
                return
            }
            lastNotifyElapsedMs = now
            instance?.notifyProgress(progress)
        }

        fun stop(context: Context) {
            transferActive.set(false)
            latestProgress = null
            cancelCallback = null
            instance?.stopForegroundAndSelf()
        }
    }
}
