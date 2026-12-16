package com.daynix.buddy

import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class LoomMediaListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            val extras = sbn?.notification?.extras ?: return
            val title = extras.getCharSequence("android.title")?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence("android.text")?.toString()?.trim().orEmpty()
            val pkg = sbn.packageName.orEmpty()
            if (title.isNotEmpty() && (pkg.contains("spotify") || pkg.contains("music") || pkg.contains("youtube"))) {
                LoomStateStore.trackTitle = title
                LoomStateStore.trackArtist = text
                LoomStateStore.isPlaying = true
                LoomBleService.pushTrackToOled(title, text, true)
            }
        } catch (_: Exception) {}
    }
}
