package com.google.mediapipe.examples.llminference.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.mediapipe.examples.llminference.R

/**
 * Started (not bound) foreground service whose only job is to raise this
 * process's OOM priority for the duration of a long on-device benchmark run.
 *
 * Root cause it exists for: a heavy model (e.g. MedGemma 4B) can take minutes
 * per prompt. If the screen locks or the task gets swiped away from Recents
 * while a plain background process is mid-inference, Android deprioritizes it
 * and the low-memory killer reclaims it almost immediately under memory
 * pressure — killing the whole analysis run outright (observed: `lmkd:
 * Reclaim ... low watermark is breached` followed by `signal 9`). A foreground
 * service with a visible notification exempts the process from that.
 *
 * It does not host any benchmark logic itself — AnalysisViewModel and
 * ComparisonViewModel keep running their existing coroutines; this is purely
 * a keep-alive wrapper started before a run and stopped when it ends.
 */
class BenchmarkKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        return START_NOT_STICKY
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle(getString(R.string.app_name))
        .setContentText("Benchmark çalışıyor — bitene kadar uygulamayı kapatmayın")
        .setSmallIcon(android.R.drawable.ic_popup_sync)
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    companion object {
        private const val CHANNEL_ID = "benchmark_keep_alive"
        private const val NOTIFICATION_ID = 4201

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Benchmark",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "On-device LLM benchmark progress" }
            )
        }

        fun start(context: Context) {
            ensureChannel(context)
            val intent = Intent(context, BenchmarkKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BenchmarkKeepAliveService::class.java))
        }
    }
}
