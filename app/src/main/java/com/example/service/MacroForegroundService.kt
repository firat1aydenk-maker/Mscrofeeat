package com.example.service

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.MacroDatabase
import com.example.data.local.MacroRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class MacroForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var schedulerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        createAlertNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                RuntimeBus.update {
                    it.copy(
                        foregroundServiceRunning = false,
                        isRunning = false,
                        isPaused = false,
                        activeMacroId = null,
                        activeMacroName = null,
                        lastEventMessage = "Ön plan servisi durduruldu"
                    )
                }
                ScreenCaptureManager.stopProjection()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_PROJECTION -> {
                // Android 14+ requires ServiceCompat.startForeground with MEDIA_PROJECTION BEFORE getMediaProjection()
                val notification = buildNotification("MediaProjection ekran yakalama aktif")
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                RuntimeBus.update { it.copy(foregroundServiceRunning = true) }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                @Suppress("DEPRECATION")
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }
                if (dataIntent != null) {
                    // Single-use token rule: consumed immediately once right here, never cached.
                    ScreenCaptureManager.startProjection(applicationContext, resultCode, dataIntent)
                }
                startEventSchedulerLoop()
            }
            ACTION_UPDATE_TITLE -> {
                val status = intent.getStringExtra(EXTRA_STATUS)
                    ?: getString(R.string.notification_idle_text)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(status))
            }
            else -> {
                val status = intent?.getStringExtra(EXTRA_STATUS)
                    ?: getString(R.string.notification_idle_text)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(status), fgsType)
                RuntimeBus.update {
                    it.copy(
                        foregroundServiceRunning = true,
                        lastEventMessage = "Ön plan servisi aktif (Doze koruması)"
                    )
                }
                startEventSchedulerLoop()
            }
        }
        return START_STICKY
    }

    private fun startEventSchedulerLoop() {
        schedulerJob?.cancel()
        val repo = MacroRepository(MacroDatabase.getInstance(applicationContext).macroDao())
        schedulerJob = scope.launch {
            while (isActive) {
                runCatching {
                    val cal = Calendar.getInstance()
                    val nowHm = String.format(
                        Locale.US,
                        "%02d:%02d",
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE)
                    )
                    val enabled = repo.getEnabledSchedules()
                    for (rule in enabled) {
                        if (rule.startTime == nowHm &&
                            System.currentTimeMillis() - rule.lastTriggeredAt > 65_000L
                        ) {
                            repo.markScheduleTriggered(rule.id)
                            repo.log(
                                rule.macroId,
                                "SCHEDULE",
                                "Etkinlik saati geldi: ${rule.eventName} ($nowHm) -> Hedefler: ${rule.targetKeywordsCsv}"
                            )
                            postAlertNotification(
                                applicationContext,
                                "Etkinlik Başladı: ${rule.eventName}",
                                "Saat $nowHm · Hedefler: ${rule.targetKeywordsCsv}"
                            )
                            RuntimeBus.update {
                                it.copy(
                                    lastEventMessage = "Etkinlik tetiklendi: ${rule.eventName} ($nowHm)"
                                )
                            }
                            onScheduleTriggered?.invoke(rule.macroId, rule.eventName, rule.targetKeywordsCsv)
                        }
                    }
                }
                delay(25_000L)
            }
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MacroForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_running_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun createAlertNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Macro Harler Uyarıları",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Etkinlik başlangıcı ve Lua Device.notify uyarıları"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        schedulerJob?.cancel()
        scope.cancel()
        RuntimeBus.update { it.copy(foregroundServiceRunning = false) }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "macro_harler_runtime"
        const val ALERT_CHANNEL_ID = "macro_harler_alerts"
        const val NOTIFICATION_ID = 2026
        const val ACTION_START = "com.example.action.START_FGS"
        const val ACTION_START_PROJECTION = "com.example.action.START_PROJECTION"
        const val ACTION_STOP = "com.example.action.STOP_FGS"
        const val ACTION_UPDATE_TITLE = "com.example.action.UPDATE_FGS"
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"

        @Volatile
        var onScheduleTriggered: ((macroId: String, eventName: String, targetsCsv: String) -> Unit)? = null

        fun start(context: Context, statusText: String? = null) {
            val intent = Intent(context, MacroForegroundService::class.java).apply {
                action = ACTION_START
                statusText?.let { putExtra(EXTRA_STATUS, it) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startWithProjection(context: Context, resultCode: Int, projectionData: Intent) {
            val intent = Intent(context, MacroForegroundService::class.java).apply {
                action = ACTION_START_PROJECTION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, projectionData)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MacroForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun postAlertNotification(context: Context, title: String, message: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify((System.currentTimeMillis() and 0xFFFF).toInt() + 3000, notif)
        }
    }
}
