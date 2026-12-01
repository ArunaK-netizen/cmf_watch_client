# Android Companion Architecture

The Android app is a native Kotlin application. It connects directly to supported watches over Android Bluetooth LE APIs and does not depend on a backend service. The separately maintained [Python BLE client](https://github.com/ArunaK-netizen/cmf_watch_python_client) is not part of this app.

## Application flow

```text
Compose screens
      ↕ user actions / observed state
MainActivity and HomeViewModel
      ↕
Feature controllers and local stores
      ↕
CmfBleManager / foreground BLE service
      ↕ BluetoothGatt
CMF / Nothing watch
```

### Presentation

Jetpack Compose screens under `ui/` present device, activity, health, watch-face, and settings features. `MainActivity` wires app-level actions and hosts the navigation shell. View models expose state to the UI.

### Watch communication

`ble/` contains the Android Bluetooth connection/service and protocol handling. It implements pairing, session setup, commands, frame handling, and watch data transfer natively in Kotlin. Protocol changes should be validated with tests and, where possible, against a real watch.

### Features and domain

`features/` coordinates watch controls and app integrations. `domain/` contains models and calculation helpers. Screens invoke these components through the app's existing view-model/controller patterns.

### Local data and optional network features

Health telemetry is stored on-device in app-private storage. Settings, goals, and cached summaries use local preferences. The app does not sync data to a project-operated backend. Optional Google Drive backup writes to the user's private app-data area; network access is also used for community watch faces, weather, and checking GitHub Releases for updates.

See [DATA_MODEL.md](DATA_MODEL.md), [SYNC_ARCHITECTURE.md](SYNC_ARCHITECTURE.md), [PRIVACY.md](PRIVACY.md), and [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md) for the corresponding details and known limitations.
