package app.noiseprofilemasker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/** Keeps playback alive with the screen off (foreground service, mediaPlayback type). */
class PlaybackService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Engine.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            changed()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Playback", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PlaybackService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle("Masking: " + (intent?.getStringExtra("name") ?: "noise"))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        Engine.start()
        changed()
        return START_NOT_STICKY
    }

    private fun changed() = sendBroadcast(Intent(ACTION_CHANGED).setPackage(packageName))

    override fun onDestroy() {
        Engine.stop()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "playback"
        const val ACTION_STOP = "app.noiseprofilemasker.STOP"
        const val ACTION_CHANGED = "app.noiseprofilemasker.CHANGED"
    }
}
