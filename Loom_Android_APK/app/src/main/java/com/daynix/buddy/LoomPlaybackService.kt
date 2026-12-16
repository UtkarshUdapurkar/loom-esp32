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
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat

class LoomPlaybackService : Service() {
    companion object {
        const val CHANNEL_ID = "loom_media_ctrl_channel"
        const val NOTIF_ID = 202
        const val ACTION_PREV = "com.daynix.buddy.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "com.daynix.buddy.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.daynix.buddy.ACTION_NEXT"
        const val ACTION_SYNC = "com.daynix.buddy.ACTION_SYNC"

        @Volatile
        var instance: LoomPlaybackService? = null

        @Volatile
        var commandListener: ((String) -> Unit)? = null

        fun updateNowPlaying(
            service: Service?,
            title: String,
            artist: String,
            playing: Boolean
        ) {
            val safeTitle = title.ifBlank { "Loom Player" }
            val safeArtist = artist.ifBlank { "Official Studio • Auto-Radio" }
            LoomStateStore.trackTitle = safeTitle
            LoomStateStore.trackArtist = safeArtist
            LoomStateStore.isPlaying = playing
            LoomStateStore.musicActive = true

            val svc = (service as? LoomPlaybackService) ?: instance ?: return
            svc.syncMetadata(safeTitle, safeArtist)
            val notif = svc.buildMediaNotification(safeTitle, safeArtist, playing)
            val nm = svc.getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIF_ID, notif)
        }
    }

    private var mediaSession: MediaSessionCompat? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureChannel()
        setupMediaSession()
        val t = LoomStateStore.trackTitle.ifBlank { "Loom Studio" }
        val a = LoomStateStore.trackArtist.ifBlank { "Background Link Active" }
        syncMetadata(t, a)
        val initial = buildMediaNotification(t, a, LoomStateStore.isPlaying)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, initial)
        }
    }

    private fun setupMediaSession() {
        try {
            val session = MediaSessionCompat(this, "LoomMediaSession")
            session.setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            session.setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    val nextPlaying = true
                    LoomStateStore.isPlaying = nextPlaying
                    updateNowPlaying(this@LoomPlaybackService, LoomStateStore.trackTitle, LoomStateStore.trackArtist, nextPlaying)
                    commandListener?.invoke("PLAY")
                }

                override fun onPause() {
                    val nextPlaying = false
                    LoomStateStore.isPlaying = nextPlaying
                    updateNowPlaying(this@LoomPlaybackService, LoomStateStore.trackTitle, LoomStateStore.trackArtist, nextPlaying)
                    commandListener?.invoke("PAUSE")
                }

                override fun onSkipToNext() {
                    commandListener?.invoke("NEXT")
                }

                override fun onSkipToPrevious() {
                    commandListener?.invoke("PREV")
                }
            })
            session.isActive = true
            mediaSession = session
            syncSessionPlaybackState(LoomStateStore.isPlaying)
        } catch (_: Exception) {}
    }

    private fun syncMetadata(title: String, artist: String) {
        try {
            val meta = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Loom Studio")
                .build()
            mediaSession?.setMetadata(meta)
        } catch (_: Exception) {}
    }

    private fun syncSessionPlaybackState(playing: Boolean) {
        try {
            mediaSession?.isActive = true
            val state = if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
            val pb = PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, if (playing) 1.0f else 0.0f)
                .build()
            mediaSession?.setPlaybackState(pb)
        } catch (_: Exception) {}
    }

    private fun servicePendingIntent(act: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, LoomPlaybackService::class.java).apply { action = act }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getService(this, reqCode, intent, flags)
    }

    fun buildMediaNotification(title: String, artist: String, playing: Boolean): Notification {
        syncSessionPlaybackState(playing)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val contentPi = PendingIntent.getActivity(this, 90, openIntent, openFlags)

        val prevAct = NotificationCompat.Action(
            android.R.drawable.ic_media_previous,
            "Prev",
            servicePendingIntent(ACTION_PREV, 21)
        )
        val playPauseAct = NotificationCompat.Action(
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (playing) "Pause" else "Play",
            servicePendingIntent(ACTION_PLAY_PAUSE, 22)
        )
        val nextAct = NotificationCompat.Action(
            android.R.drawable.ic_media_next,
            "Next",
            servicePendingIntent(ACTION_NEXT, 23)
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_loom)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText("Loom Live")
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(prevAct)
            .addAction(playPauseAct)
            .addAction(nextAct)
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
            ACTION_PREV -> commandListener?.invoke("PREV")
            ACTION_PLAY_PAUSE -> commandListener?.invoke("PLAY_PAUSE")
            ACTION_NEXT -> commandListener?.invoke("NEXT")
            ACTION_SYNC -> {
                val t = intent.getStringExtra("title") ?: LoomStateStore.trackTitle
                val a = intent.getStringExtra("artist") ?: LoomStateStore.trackArtist
                val p = intent.getBooleanExtra("playing", LoomStateStore.isPlaying)
                updateNowPlaying(this, t, a, p)
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        try {
            val restartIntent = Intent(applicationContext, LoomPlaybackService::class.java).apply {
                action = ACTION_SYNC
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                applicationContext.startForegroundService(restartIntent)
            } else {
                applicationContext.startService(restartIntent)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {}
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Loom Playback & Dynamic Controls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent media controls & background sync for Loom"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
        }
    }
}
