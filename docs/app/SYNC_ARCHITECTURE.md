# Android Data Sync and Offline Behavior

The Android app syncs with the watch directly over Bluetooth LE. There is no project-operated API, cloud ingestion queue, or automatic cloud sync.

```text
CMF / Nothing watch
        │ Bluetooth LE
        ▼
Kotlin BLE connection and protocol handling
        │ decoded health records
        ▼
App-private local telemetry storage
        │
        ├── Compose screens read local and current connection state
        │
        └── Optional user-initiated Google Drive backup
```

## Watch sync

Connecting to the watch and transferring supported health data use Bluetooth LE. Internet access is not required for this transfer. The app persists supported telemetry locally and can show saved history when the watch is disconnected.

Connection and background behavior are Android-managed and subject to OS permissions and device power-management policies. This is not a WorkManager-based telemetry upload pipeline.

## Optional network features

The app uses network access for community watch-face data, weather, release update checks, and optional Google Drive backup. Drive backup is initiated by the user and uses the private app-data area of their Google account. See [PRIVACY.md](PRIVACY.md).
