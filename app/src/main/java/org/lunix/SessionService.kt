package org.lunix

import android.app.*
import android.content.Intent
import android.os.IBinder
import com.termux.terminal.TerminalSession

/** Keeps the process, and so the Linux session, alive in the background. */
class SessionService : Service() {
    companion object { var session: TerminalSession? = null }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("session", "Linux session", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        startForeground(1, Notification.Builder(this, "session")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(intent?.getStringExtra("title") ?: "Ubuntu session running")
            .setContentIntent(open)
            .build())
        return START_NOT_STICKY
    }
}
