package com.daynix.buddy

object LoomStateStore {
    @Volatile var bleStatusText: String = "Disconnected"
    @Volatile var bleConnected: Boolean = false
    @Volatile var buddyMood: String = "HAPPY"
    @Volatile var trackTitle: String = ""
    @Volatile var trackArtist: String = ""
    @Volatile var isPlaying: Boolean = false
    @Volatile var activeSource: String = "NONE"

    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(cb: () -> Unit) {
        synchronized(listeners) { listeners.add(cb) }
    }

    fun removeListener(cb: () -> Unit) {
        synchronized(listeners) { listeners.remove(cb) }
    }

    fun notifyChanged() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        snapshot.forEach { runCatching { it() } }
    }

    fun toJson(): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        return "{\"bleStatus\":\"\${esc(bleStatusText)}\",\"bleConnected\":\$bleConnected,\"mood\":\"\${esc(buddyMood)}\",\"title\":\"\${esc(trackTitle)}\",\"artist\":\"\${esc(trackArtist)}\",\"playing\":\$isPlaying}"
    }
}
