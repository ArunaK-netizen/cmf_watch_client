# Repository Architecture

This repository contains the native Android companion for CMF/Nothing watches. The Python BLE client has been moved to its own repository: [cmf_watch_python_client](https://github.com/ArunaK-netizen/cmf_watch_python_client).

## Components

```text
CMF / Nothing watch
       │ Bluetooth LE
       ▼
Native Android app (android/)
Kotlin · BluetoothGatt · Jetpack Compose
Local telemetry and settings storage
```

The app's entry point is `MainActivity`. It hosts Compose navigation and coordinates UI actions with the app's view models. BLE connection and protocol work is handled by Kotlin code under `android/app/src/main/java/com/cmfwatch/companion/ble/`, with the foreground BLE service supporting a connected-device session.

Feature and domain code decode watch data and expose it to Compose screens. Telemetry is persisted locally by the app's storage classes; current storage uses app-private files and preferences rather than a Room database. Watch settings and user goals are also stored locally. Optional Google Drive backup is a separate, user-initiated feature.

The app uses network access only for features that need it, including community watch faces, weather, optional Drive backup, and release update checks. Core watch communication and local data viewing do not require a project backend.

For implementation details, see [Android app architecture](app/ARCHITECTURE.md), [data model](app/DATA_MODEL.md), [privacy](app/PRIVACY.md), and [implementation status](app/IMPLEMENTATION_STATUS.md).

## Protocol and research material

- `docs/` contains protocol specifications, Android app documentation, and algorithm notes.
- `reverse-engineering/` contains public protocol and firmware research notes.
- Android unit tests live under `android/app/src/test/`.

Protocol research is not a promise that every command or watch model is supported. Consult the Android [implementation status](app/IMPLEMENTATION_STATUS.md) for the current on-device verification level.
