package com.daynix.buddy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat

class LoomPlaybackService : Service() {
    companion object {
        const val CHANNEL_ID = "loom_playback_v1"
        const val NOTIF_ID = 202
        const val ACTION_PREV = "com.daynix.buddy.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "com.daynix.buddy.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.daynix.buddy.ACTION_NEXT"
        const val ACTION_SYNC = "com.daynix.buddy.ACTION_SYNC"

        @Volatile var instance: LoomPlaybackService? = null
        @Volatile var onControlAction: ((String) -> Unit)? = null

        fun syncState(title: String, artist: String, playing: Boolean) {
            val safeTitle = title.ifBlank { "Loom Player" }
            val safeArtist = artist.ifBlank { "YouTube API Mode" }
            LoomStateStore.trackTitle = safeTitle
            LoomStateStore.trackArtist = safeArtist
            LoomStateStore.isPlaying = playing
            LoomStateStore.activeSource = "INTERNAL"
            LoomStateStore.notifyChanged()

            val svc = instance ?: return
            val nm = svc.getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIF_ID, svc.buildNotification(safeTitle, safeArtist, playing))
            LoomWidgetProvider.pushUpdate(svc)
        }
    }

    private var mediaSession: MediaSessionCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureChannel()
        initSession()
        val initial = buildNotification(
            LoomStateStore.trackTitle.ifBlank { "Loom Studio" },
            LoomStateStore.trackArtist.ifBlank { "Ready" },
            LoomStateStore.isPlaying
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, initial)
        }
        acquireWakeLock()
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            if (wakeLock == null) {
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Loom:PlaybackWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun initSession() {
        val session = MediaSessionCompat(this, "LoomV1Session")
        session.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() { onControlAction?.invoke("PLAY_PAUSE") }
            override fun onPause() { onControlAction?.invoke("PLAY_PAUSE") }
            override fun onSkipToNext() { onControlAction?.invoke("NEXT") }
            override fun onSkipToPrevious() { onControlAction?.invoke("PREV") }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun pi(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, LoomPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(this, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun buildNotification(title: String, artist: String, playing: Boolean): Notification {
        val state = if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        mediaSession?.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, if (playing) 1f else 0f)
                .build()
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this, 90, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_jamming_exact)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(NotificationCompat.Action(android.R.drawable.ic_media_previous, "Prev", pi(ACTION_PREV, 1)))
            .addAction(
                NotificationCompat.Action(
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (playing) "Pause" else "Play",
                    pi(ACTION_PLAY_PAUSE, 2)
                )
            )
            .addAction(NotificationCompat.Action(android.R.drawable.ic_media_next, "Next", pi(ACTION_NEXT, 3)))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        when (intent?.action) {
            ACTION_PREV -> onControlAction?.invoke("PREV")
            ACTION_PLAY_PAUSE -> onControlAction?.invoke("PLAY_PAUSE")
            ACTION_NEXT -> onControlAction?.invoke("NEXT")
            ACTION_SYNC -> syncState(
                intent.getStringExtra("title") ?: LoomStateStore.trackTitle,
                intent.getStringExtra("artist") ?: LoomStateStore.trackArtist,
                intent.getBooleanExtra("playing", LoomStateStore.isPlaying)
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        runCatching { mediaSession?.isActive = false; mediaSession?.release() }
        mediaSession = null
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Loom Playback", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
