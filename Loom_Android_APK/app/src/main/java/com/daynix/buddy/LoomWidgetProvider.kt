package com.daynix.buddy

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews

class LoomWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION_WIDGET_PREV = "com.daynix.buddy.WIDGET_PREV"
        const val ACTION_WIDGET_PLAY_PAUSE = "com.daynix.buddy.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.daynix.buddy.WIDGET_NEXT"

        fun refreshAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val comp = android.content.ComponentName(context, LoomWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(comp)
            if (ids != null && ids.isNotEmpty()) {
                updateWidgets(context, mgr, ids)
            }
        }

        fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val title = LoomStateStore.trackTitle.ifBlank { "Loom • Ready" }
            val artist = LoomStateStore.trackArtist.ifBlank { "Official Original Only" }
            val playing = LoomStateStore.isPlaying

            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.loom_widget)
                views.setTextViewText(R.id.widget_title, title)
                views.setTextViewText(R.id.widget_artist, artist)
                views.setImageViewResource(
                    R.id.widget_play_btn,
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                )

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)

                views.setOnClickPendingIntent(
                    R.id.widget_open_area,
                    PendingIntent.getActivity(context, id * 10 + 1, openAppIntent, flags)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_prev_btn,
                    broadcastAction(context, id * 10 + 2, ACTION_WIDGET_PREV)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_play_btn,
                    broadcastAction(context, id * 10 + 3, ACTION_WIDGET_PLAY_PAUSE)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next_btn,
                    broadcastAction(context, id * 10 + 4, ACTION_WIDGET_NEXT)
                )

                mgr.updateAppWidget(id, views)
            }
        }

        private fun broadcastAction(context: Context, reqCode: Int, act: String): PendingIntent {
            val i = Intent(context, LoomWidgetProvider::class.java).apply { action = act }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            return PendingIntent.getBroadcast(context, reqCode, i, flags)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_PREV -> LoomPlaybackService.commandListener?.invoke("PREV")
            ACTION_WIDGET_PLAY_PAUSE -> LoomPlaybackService.commandListener?.invoke("PLAY_PAUSE")
            ACTION_WIDGET_NEXT -> LoomPlaybackService.commandListener?.invoke("NEXT")
        }
        refreshAllWidgets(context)
    }
}
