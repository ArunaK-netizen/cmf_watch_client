# CMF Watch Companion

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](android/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android%20app-7F52FF?logo=kotlin&logoColor=white)](android/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

An independent, offline-first Android companion for CMF by Nothing smartwatches. Pair your watch, sync health data, manage watch settings and faces, and keep your data on your phone by default.

This repository contains the native Android app, implemented in Kotlin with Jetpack Compose. It communicates with the watch directly over Bluetooth LE.

## What the app does

- Pair with a watch using its QR code or nearby-device scanning, then connect and sync over Bluetooth LE.
- View activity, heart-rate, sleep, SpO₂, stress, and workout information collected from the watch.
- Manage supported watch settings, alarms, notifications, media controls, and phone/watch finder features.
- Browse community watch faces or install local watch-face files, with compatibility checks and optimization.
- Optionally back up app data to the app's private Google Drive area and check for APK updates from GitHub Releases.

Watch capabilities vary by model and firmware. See the [implementation status](docs/app/IMPLEMENTATION_STATUS.md) for what has been tested on-device versus implemented from documented protocol formats.

## Supported watches

| Watch | Compatibility |
|---|---|
| CMF Watch Pro 2 | Primary tested device |
| CMF Watch Pro | Supported; feature coverage may vary |
| CMF Watch 3 Pro | Protocol-compatible; feature coverage may vary |

Compatibility can differ between firmware versions. Please include the watch model and firmware version in bug reports, but never include a MAC address, pairing key, or personal health data.

## Get the Android app

Download an APK from [GitHub Releases](https://github.com/ArunaK-netizen/cmf_watch_client/releases). Install it on Android 8.0 or later. Android may ask you to allow installation from the browser or file manager you used to download it.

## Build from source

Requirements: JDK 17 or newer and the Android SDK (the project targets API 34).

```bash
cd android
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
./gradlew assembleRelease
```

On Windows, run `.\gradlew.bat` instead of `./gradlew`. The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.

## Privacy

Health and device data are stored locally by default. Google Drive backup is optional and uses the user's private app-data area. The app also uses the internet for community watch faces, weather, optional backup, and release update checks. See [Privacy & Security](docs/app/PRIVACY.md).

## Repository map

- [`android/`](android/) — the primary native Android companion app.
- [`docs/app/`](docs/app/) — Android architecture, behavior, privacy, and implementation status.
- [`docs/`](docs/) and [`reverse-engineering/`](reverse-engineering/) — BLE protocol documentation and research.
- [Python BLE client](https://github.com/ArunaK-netizen/cmf_watch_python_client) — the separately maintained Python library and CLI, for users who want to work with watches from Python. It is not required to build or run this Android app.

## Protocol and contribution docs

- [Android app architecture](docs/app/ARCHITECTURE.md)
- [Android implementation status](docs/app/IMPLEMENTATION_STATUS.md)
- [BLE protocol specification](docs/protocol-spec.md)
- [Packet and opcode reference](docs/packets-and-opcodes.md)
- [Contributing](CONTRIBUTING.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [Getting support](SUPPORT.md)
- [Accessibility](ACCESSIBILITY.md)
- [Security policy](SECURITY.md)

Pull requests that change files under `android/` or the CI workflow run Android unit tests, lint, and a release build in GitHub Actions. Other changes keep the required CI check but skip those Android tasks. See the [CI workflow](.github/workflows/ci.yml).

## Credits

This project builds on public protocol research and community work:

| Project / contributor | Contribution |
|---|---|
| [FMC Tools](https://github.com/fmctools) · [fmc.tools](https://fmc.tools) | Community watch-face catalog and related watch-face research |
| [freethinkel/fmc_go](https://github.com/freethinkel/fmc_go) | CMF watch protocol and command-format research |
| [CMF Watch Pro 2 BLE Protocol](https://github.com/joshuapassos/CMF-Watch-Pro-2-BLE-Protocol) | Early GATT, framing, and cryptography research |
| [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) | Independent open-source watch protocol reference |
| [whatotter/cmf-watch-firmware](https://github.com/whatotter/cmf-watch-firmware) | Watch firmware research |
| [Open-Meteo](https://open-meteo.com) | Weather data |

## License

Distributed under the [MIT License](LICENSE).
