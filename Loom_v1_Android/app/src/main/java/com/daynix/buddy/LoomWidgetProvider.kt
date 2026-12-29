package com.daynix.buddy

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class LoomWidgetProvider : AppWidgetProvider() {
    companion object {
        fun pushUpdate(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val cn = ComponentName(context, LoomWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(cn)
            if (ids.isNotEmpty()) {
                val provider = LoomWidgetProvider()
                ids.forEach { id -> provider.updateOne(context, mgr, id) }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> updateOne(context, appWidgetManager, id) }
    }

    private fun servicePi(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, LoomPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateOne(context: Context, mgr: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_loom)
        views.setTextViewText(R.id.widgetTitle, LoomStateStore.trackTitle.ifBlank { "Loom v1" })
        views.setTextViewText(R.id.widgetArtist, LoomStateStore.trackArtist.ifBlank { "No track" })
        views.setImageViewResource(
            R.id.widgetPlayPause,
            if (LoomStateStore.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        views.setOnClickPendingIntent(R.id.widgetPrev, servicePi(context, LoomPlaybackService.ACTION_PREV, 11))
        views.setOnClickPendingIntent(R.id.widgetPlayPause, servicePi(context, LoomPlaybackService.ACTION_PLAY_PAUSE, 12))
        views.setOnClickPendingIntent(R.id.widgetNext, servicePi(context, LoomPlaybackService.ACTION_NEXT, 13))

        val openPi = PendingIntent.getActivity(
            context, 14, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widgetRoot, openPi)
        mgr.updateAppWidget(widgetId, views)
    }
}
