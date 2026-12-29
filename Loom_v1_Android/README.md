# Loom v1 (Android + Liquid Glass UI)

Hybrid Android media player & ESP32 (`DAYNIX-Buddy`) BLE bridge:
- **UI**: Black & White Liquid Glass `assets/index.html` (2 tabs: Player & Search, gold-free monochrome glass theme, conditional Buddy face only when BLE connected, no special transition on Sidhu Moose Wala / 295).
- **Search & Playback**: YouTube Data API v3 search + WebView IFrame playback + `LoomPlaybackService` notification controls + `LoomWidgetProvider` home screen widget.
- **BLE Bridge**: `LoomBleService` foreground service (`DAYNIX-Buddy`).

## Build APK via GitHub Actions
1. Push this repo to GitHub (`main` branch).
2. Open **Actions** -> **Build Loom v1 APK** -> run or wait for completion.
3. Download **Loom-Mobile-APK** artifact.
