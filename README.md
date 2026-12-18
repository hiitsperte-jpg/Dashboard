# Dashboard

A native Android phone dashboard: big clock and date, live weather (open-meteo,
no API key), now playing from the phone's media sessions, battery and next
alarm. Plain Java, framework APIs only: no AndroidX, no external libraries.

Package: com.matthew.dash | minSdk 26 | targetSdk 34 | version 1.0

## What it shows

- Clock and full date, ticking every second, 12/24h follows the system setting.
- Weather card: current temperature, condition, feels-like, high/low, wind,
  humidity. Location comes from the device's last known location (falls back
  to London). Tapping Refresh reloads it.
- Now playing card: title, artist and album art from the active media session,
  with play/pause and skip buttons. Needs the system's notification listener
  access; the app links you straight to that settings screen.
- Device card: battery percentage and charging state, plus the next alarm.

## Project layout

    app/src/main/java/com/matthew/dash/
      MainActivity.java         UI, clock tick, weather fetch, media session wiring
      MediaListenerService.java the NotificationListenerService media sessions need
    app/src/main/res/           layout, drawables, colours, theme
    app/src/main/AndroidManifest.xml

## Build

```bash
gradle assembleDebug        # or gradle wrapper --gradle-version 8.0 first
```

APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

## Permissions

- INTERNET (weather), fine/coarse location (last known position for weather)
- The now-playing card needs the notification listener access granted in
  system settings; the app asks with a button.

Note: minSdk is 26 so the launcher icon can be the vector adaptive icon only.

## Releases

Push a commit to `main` whose message contains `[release]` and CI builds the debug APK, packages a source zip and publishes both to a GitHub release.

MIT License, (c) 2026 Matthew.
