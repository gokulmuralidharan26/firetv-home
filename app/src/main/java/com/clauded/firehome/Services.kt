package com.clauded.firehome

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityEvent

/**
 * Fire OS ignores third-party "default home" apps, so instead we watch for Amazon's home screen
 * appearing (Home button, boot, back-out of an app) and immediately show ours on top.
 * Enabled by the tune-up in Setup.
 */
class HomeGuardService : AccessibilityService() {
    private var lastJump = 0L
    private var lastStoreAt = 0L

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        val now = SystemClock.elapsedRealtime()
        // The Appstore shows its search and app pages inside Amazon's launcher. When the launcher
        // opens straight from the Appstore, let it stay for a while so apps can be installed.
        if (pkg == AppCatalog.STORE) { lastStoreAt = now; return }
        if (pkg != "com.amazon.tv.launcher") return
        if (now - lastStoreAt < 3_000) { Prefs.allowAmazonHomeFor(this, STORE_MS); return }
        val cls = e.className?.toString() ?: ""
        // Let Amazon's Settings / Live TV / Inputs screens (also in that package) through.
        if (cls.contains("settings", true) || cls.contains("livetv", true) || cls.contains("input", true)) return
        if (Prefs.allowAmazonHomeUntil(this) > SystemClock.elapsedRealtime()) return
        if (now - lastJump < 400) return
        lastJump = now
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    override fun onInterrupt() {}

    companion object { const val STORE_MS = 5 * 60_000L }
}

/** Gives us access to media sessions so the home screen & phone remote can show what's playing. */
class MediaWatcher : NotificationListenerService()

object NowPlaying {
    data class Info(val title: String, val artist: String, val app: String, val playing: Boolean)

    private fun controllers(ctx: Context): List<MediaController> = try {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)
        msm.getActiveSessions(ComponentName(ctx, MediaWatcher::class.java))
    } catch (e: SecurityException) { emptyList() }

    fun current(ctx: Context): Info? {
        val c = controllers(ctx).firstOrNull { it.metadata != null } ?: return null
        val md = c.metadata ?: return null
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        val label = try {
            ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(c.packageName, 0)).toString()
        } catch (e: Exception) { c.packageName }
        return Info(title, artist, label, c.playbackState?.state == PlaybackState.STATE_PLAYING)
    }
}

/** Keeps the phone-remote web server running in the background. */
class RemoteService : Service() {
    private var server: RemoteServer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable { SelfAdb.key(223) } // KEYCODE_SLEEP
    var sleepAt = 0L; private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        SelfAdb.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("remote", "Phone remote", NotificationManager.IMPORTANCE_MIN))
        startForeground(1, Notification.Builder(this, "remote")
            .setContentTitle("Phone remote is on").setSmallIcon(android.R.drawable.ic_media_play).build())
        server = RemoteServer(this, PORT).also { try { it.start(5000, false) } catch (e: Exception) { e.printStackTrace() } }
    }

    fun setSleepTimer(minutes: Int) {
        handler.removeCallbacks(sleepRunnable)
        sleepAt = if (minutes > 0) {
            handler.postDelayed(sleepRunnable, minutes * 60_000L)
            System.currentTimeMillis() + minutes * 60_000L
        } else 0L
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { server?.stop(); instance = null; super.onDestroy() }

    companion object {
        const val PORT = 8765
        @Volatile var instance: RemoteService? = null
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, RemoteService::class.java))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { RemoteService.start(ctx) }
}
