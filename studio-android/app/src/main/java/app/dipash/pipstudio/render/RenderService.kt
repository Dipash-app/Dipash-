package app.dipash.pipstudio.render

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.dipash.pipstudio.JobKind
import app.dipash.pipstudio.MainActivity
import app.dipash.pipstudio.PipApp
import app.dipash.pipstudio.R
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while a render or upload the owner started is running, with a progress notification.
 * It stops itself as soon as nothing is running: no background work of its own.
 */
class RenderService : LifecycleService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ID, notification("Starting…", 0f), type)
        val jobs = (application as PipApp).studio.jobs
        lifecycleScope.launch {
            jobs.state.collect { all ->
                val active = all.values.filter { it.running && (it.kind == JobKind.render || it.kind == JobKind.upload || it.kind == JobKind.director || it.kind == JobKind.hunt) }
                if (active.isEmpty()) {
                    ServiceCompat.stopForeground(this@RenderService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val j = active.first()
                    getSystemService(NotificationManager::class.java).notify(ID, notification("${j.kind.label}: ${j.message}", j.progress))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String, progress: Float): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Pip Studio")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .setProgress(1000, (progress * 1000).toInt(), false)
            .build()
    }

    companion object {
        private const val ID = 7
        private const val CHANNEL = "work"

        fun start(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Renders and uploads", NotificationManager.IMPORTANCE_LOW))
            }
            ContextCompat.startForegroundService(context, Intent(context, RenderService::class.java))
        }
    }
}
