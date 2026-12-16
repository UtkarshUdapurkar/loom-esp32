# Loom (`v6.10`)

Minimal, ad-free dark-theme Android music streamer (`#090908` / `#121210`, `#F3EFE6`, `#D4AF6A` **295** accent) paired with the **DAYNIX-Buddy** ESP32 BLE desk companion.

## Highlights
- **4-Tab Studio UI:** **Home** (quick artist/295 tiles, recently played, auto-radio suggestions), **Search** (keyless multi-endpoint search + optional YouTube v3 API key modal + official-track filter), **Library** (custom playlists), and **Buddy** (OLED face, clock/battery, soundscapes, weather & desk notes).
- **Live Player & Controls:** Real-time duration/seek bar, home screen widget (`LoomWidgetProvider`), lock-screen/notification media controls (`LoomPlaybackService`), and in-app control panel.
- **Persistent Background & BLE:** Foreground media & BLE services (`LoomBleService`) with `MediaSessionCompat`, auto-restart resilience, and automated APK signing via GitHub Actions.
