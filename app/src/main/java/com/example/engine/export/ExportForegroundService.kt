package com.example.engine.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.DocuMakerApplication
import com.example.MainActivity
import com.example.R
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ExportConfig
import com.example.data.model.ExportSessionState
import com.example.data.model.ExportStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object ExportCoordinator {
    private val _activeSession = MutableStateFlow<ExportSessionState?>(null)
    val activeSession: StateFlow<ExportSessionState?> = _activeSession.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var currentJob: Job? = null
    private var cancelFlag = AtomicBoolean(false)

    fun startExport(
        context: Context,
        project: DocumentaryProjectData,
        config: ExportConfig
    ) {
        if (currentJob?.isActive == true) return
        val app = context.applicationContext as DocuMakerApplication
        val sessionId = UUID.randomUUID().toString()
        cancelFlag = AtomicBoolean(false)

        val initial = ExportSessionState(
            sessionId = sessionId,
            projectId = project.id,
            projectName = project.name,
            stage = ExportStage.QUEUED,
            progressPercent = 0,
            fps = config.fps,
            codecLabel = config.codec.label
        )
        _activeSession.value = initial

        // Start ForegroundService for reliable long-running rendering
        val serviceIntent = Intent(context, ExportForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.startForegroundService(serviceIntent) }
        } else {
            runCatching { context.startService(serviceIntent) }
        }

        val exporter = NativeMp4Exporter(app, app.repository, app.mediaAssetManager)
        currentJob = scope.launch {
            try {
                val resultState = exporter.executeExport(
                    project = project,
                    config = config,
                    sessionId = sessionId,
                    cancelled = cancelFlag
                ) { state ->
                    _activeSession.value = state
                    ExportForegroundService.updateNotification(app, state)
                }
                _activeSession.value = resultState
                ExportForegroundService.updateNotification(app, resultState)
            } finally {
                runCatching { context.stopService(Intent(context, ExportForegroundService::class.java)) }
            }
        }
    }

    fun cancelActiveExport() {
        cancelFlag.set(true)
    }

    fun clearSessionBanner() {
        if (_activeSession.value?.stage?.isTerminal == true) {
            _activeSession.value = null
        }
    }
}

class ExportForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DocuMaker::ExportWakeLock").apply {
            acquire(30 * 60 * 1000L) // 30-min safety cap
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = ExportCoordinator.activeSession.value ?: ExportSessionState()
        val notification = buildNotification(this, state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "documaker_export_channel"
        private const val NOTIFICATION_ID = 4091

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.export_notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = context.getString(R.string.export_notification_channel_desc)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        fun updateNotification(context: Context, state: ExportSessionState) {
            ensureChannel(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(context, state))
        }

        fun buildNotification(context: Context, state: ExportSessionState): Notification {
            val openIntent = Intent(context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (state.stage.isTerminal) {
                "${state.projectName}: ${state.stage.label}"
            } else {
                "Exporting ${state.projectName} (${state.progressPercent}%)"
            }
            val text = when (state.stage) {
                ExportStage.COMPLETED -> "Verified MP4 saved to Movies/DocumentaryVideoMaker"
                ExportStage.FAILED -> state.errorMessage ?: "Export failed"
                ExportStage.CANCELLED -> "Export cancelled"
                else -> "${state.stage.label} • ${state.outputWidth}x${state.outputHeight} @ ${state.fps}fps"
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher_round)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pending)
                .setOngoing(!state.stage.isTerminal)
                .setOnlyAlertOnce(true)
                .setProgress(100, state.progressPercent, state.stage == ExportStage.QUEUED)
                .build()
        }
    }
}
