package app.locker.vault.core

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
import androidx.core.app.ServiceCompat
import app.locker.vault.LockerApp
import app.locker.vault.MainActivity
import app.locker.vault.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Keeps the microphone recording alive while Locker is in the background or the screen is off.
 * The recording itself is owned by [VoiceRecordingController]; this service only holds the
 * process and exposes pause/resume/stop from the notification.
 */
class VoiceRecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: VoiceRecordingController
    private var observeJob: Job? = null
    private var lastSecond = -1L
    private var lastPaused = false

    override fun onCreate() {
        super.onCreate()
        controller = (application as LockerApp).container.voiceRecording
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> controller.pause()
            ACTION_RESUME -> controller.resume()
            ACTION_STOP -> controller.stop()
            else -> Unit
        }
        val state = controller.state.value
        startInForeground(buildNotification(state))
        observe()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observeJob?.cancel()
        observeJob = null
        notifyManager().cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun observe() {
        if (observeJob != null) return
        observeJob = scope.launch {
            controller.state.collect { state ->
                if (!state.recording) {
                    notifyManager().cancel(NOTIFICATION_ID)
                    stopSelf()
                    return@collect
                }
                val second = state.elapsedMs / 1000L
                if (second != lastSecond || state.paused != lastPaused) {
                    lastSecond = second
                    lastPaused = state.paused
                    notifyManager().notify(NOTIFICATION_ID, buildNotification(state))
                }
            }
        }
    }

    private fun startInForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        }
    }

    private fun buildNotification(state: RecordingState): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseOrResume = if (state.paused) {
            NotificationCompat.Action(
                0,
                "Resume",
                serviceIntent(ACTION_RESUME, 1)
            )
        } else {
            NotificationCompat.Action(
                0,
                "Pause",
                serviceIntent(ACTION_PAUSE, 2)
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_lock)
            .setContentTitle(
                if (state.paused) "Voice memo paused" else "Recording voice memo"
            )
            .setContentText(clock(state.elapsedMs) + " · encrypted on this device")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(pauseOrResume)
            .addAction(
                NotificationCompat.Action(0, "Stop", serviceIntent(ACTION_STOP, 3))
            )
            .build()
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, VoiceRecordingService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notifyManager()
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Voice recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows the microphone recording in progress"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun notifyManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)

    private fun clock(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }

    companion object {
        const val ACTION_START = "app.locker.vault.recording.START"
        const val ACTION_PAUSE = "app.locker.vault.recording.PAUSE"
        const val ACTION_RESUME = "app.locker.vault.recording.RESUME"
        const val ACTION_STOP = "app.locker.vault.recording.STOP"
        private const val CHANNEL_ID = "locker_recording"
        private const val NOTIFICATION_ID = 4211
    }
}
