# CMF Watch Companion

An open-source, privacy-first companion app for **CMF by Nothing** smartwatches. Pair locally, sync your health and workouts, forward notifications, control music, and install custom watch faces — with no account and no cloud sync.

<p align="center">
  <img src="docs/images/vitals_dashboard.png" width="31%" alt="Today Dashboard">
  &nbsp;
  <img src="docs/images/vitals_detail.png" width="31%" alt="Vitals & Sleep">
  &nbsp;
  <img src="docs/images/workout_sync.png" width="31%" alt="Workouts & Sync">
</p>

## What's inside

- **Quick pairing & reliable sync** — Scan the watch's QR code or pick it from nearby watches. Reconnects automatically and syncs in the background.
- **Health & sleep tracking** — Steps, distance, calories, heart rate (all-day, resting, and workout), SpO₂, stress, nightly sleep hypnograms, and workout history. Everything comes straight from the watch — nothing is guessed or filled in.
- **Live workouts** — Detects when a workout starts on your wrist and shows live heart rate and duration.
- **Notifications, calls & music** — Forwards app notifications (with per-app mute toggles) and incoming calls, and lets your watch control phone playback and volume.
- **Find my phone & watch** — Ring your watch from the app, or ring your phone from the watch.
- **Watch settings** — Alarms, favourite contacts, workout list order, continuous HR/SpO₂/stress monitoring, HR/SpO₂ alerts, move & water reminders, raise to wake, units, and goals.
- **Watch faces** — Browse and install community watch faces from [fmc.tools](https://fmc.tools), sideload `.bin` files, or remove faces directly from the app.
- **Private by design** — No login, no analytics, and no health data ever leaves your phone. Internet access is used only to browse and download watch faces from `fmc.tools`.

## Supported watches

| Watch | Status |
|---|---|
| **CMF Watch Pro 2** | Tested & supported |
| **CMF Watch Pro** | Supported |
| **CMF Watch 3 Pro** | Supported |

See [Implementation Status](docs/app/IMPLEMENTATION_STATUS.md) for the full breakdown of verified features and protocol coverage.

## Build it yourself

Requires **Android 8.0+** on the phone, plus **JDK 17+** and the **Android SDK (API 34)** to build from source:

```bash
cd android
./gradlew assembleDebug
```

## Protocol & Python CLI

This repository also includes the reverse-engineered BLE protocol documentation ([docs/](docs/)) and a Python BLE client & CLI ([cmf_watch_client/](cmf_watch_client/)) for scanning, pairing, and exporting telemetry (`cmf-watch-client scan / pair / sync`).

## License

[MIT](LICENSE)
