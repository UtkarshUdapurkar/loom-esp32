package com.daynix.buddy

import org.json.JSONObject

object LoomStateStore {
    @Volatile var bleConnected: Boolean = false
    @Volatile var bleStatusText: String = "Disconnected"
    @Volatile var batteryPct: Int = -1
    @Volatile var trackTitle: String = ""
    @Volatile var trackArtist: String = ""
    @Volatile var isPlaying: Boolean = false
    @Volatile var musicActive: Boolean = false
    @Volatile var volumePct: Int = 65
    @Volatile var muted: Boolean = false

    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("bleConnected", bleConnected)
        obj.put("bleStatus", bleStatusText)
        obj.put("battery", batteryPct)
        obj.put("title", trackTitle)
        obj.put("artist", trackArtist)
        obj.put("playing", isPlaying)
        obj.put("musicActive", musicActive)
        obj.put("volume", volumePct)
        obj.put("muted", muted)
        return obj.toString()
    }
}
