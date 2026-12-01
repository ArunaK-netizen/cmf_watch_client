# ⌚ CMF Watch Client & Companion Ecosystem

[![Android](https://img.shields.io/badge/Android-8.0+-3DDC84?style=for-the-badge&logo=android&logoColor=white)](android/)
[![Kotlin](https://img.shields.io/badge/Kotlin-100%25-00A88E?style=for-the-badge&logo=kotlin&logoColor=white)](android/)
[![Python Version](https://img.shields.io/badge/Python-3.9%20%7C%203.10%20%7C%203.11%20%7C%203.12-blue.svg?style=for-the-badge&logo=python&logoColor=white)](cmf_watch_client/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=for-the-badge)](LICENSE)

An open-source, offline-first companion application and reverse-engineered BLE protocol client for **CMF by Nothing** smartwatches (**CMF Watch Pro 2**, **CMF Watch Pro**, and **CMF Watch 3 Pro**).

This project provides a complete ecosystem: a **native Android companion app** with a clean, clinical light-themed interface, and a **production-grade Python BLE driver & CLI** for direct local pairing, binary telemetry decoding, and cloud-free health data management.

---

## 📱 Showcase

<p align="center">
  <img src="assets/high_grade_studio_production_product_render_and_3d_device_showcase_featuring.png" width="46%" alt="Today Dashboard Showcase">
  &nbsp;
  <img src="assets/high_grade_studio_production_3d_product_showcase_mockup_render_featuring_the.png" width="46%" alt="Vitals & CMF Watch Pro 2 Hardware Showcase">
</p>

---

## 🌟 Key Features

### 📱 Native Android Companion App (`android/`)
- **Clinical Light Design System**: Clean off-white canvas with card-based surfaces, custom typography (Plus Jakarta Sans & Inter), custom popups & pickers, and adaptive/monochrome launcher icons.
- **Activity Rings & Today View**: Real-time tracking of Move, Exercise, and Stand goals, Heart Rate (BPM), Sleep summary, and interactive metric breakdowns.
- **Clinical Vitals & Sleep Architecture**: Deep analysis of sleep stages (Deep, Light, REM, Awake), Resting HR, SpO₂ saturation, Stress trends, and workout summaries synced directly from the watch.
- **Live Watch Dial & Device Hub**: Compact front-facing CMF Watch Pro / Pro 2 / Watch 3 Pro bezel preview displaying your currently active watch face alongside battery, sync status, and firmware telemetry.
- **Complete Watch Controls**: Weather (`0x906B` 7-day/24h forecast via Open-Meteo), World Clock (`0x906F`/`0x9083` with 125 watch cities), Women's Health cycle tracking (`0x9071`), Event Reminders (`0x9072`), notifications, calls, media controls, alarms, favourite contacts, workout ordering, and Find My Watch / Phone.
- **Watch Face Gallery & Optimizer**: Browse & flash community watch faces from [fmc.tools](https://fmc.tools) or install local `.bin` files with built-in resource optimization and firmware safety checks.
- **Optional Google Drive Backup & In-App Updates**: Privacy-first local storage by default, with optional private backup/restore to your own Google Drive (`drive.appdata`) and signed APK update prompts via GitHub Releases.

### 🐍 Python BLE Client & Protocol Engine (`cmf_watch_client/`)
- **Direct GATT BLE Driver**: Local communication over custom GATT services via `Bleak`.
- **First-Time Pairing**: Automated shell AT channel challenge exchange (`AT GETSECRET`) and long-term `authkey` derivation (`SHA256`).
- **AES-128-CBC Encryption**: Dynamic `sessionKey` derivation, fixed IV cipher, CRC32 verification, and `0xF5` 11-byte frame reassembly.
- **Binary Telemetry Decoders**: Normalizes raw byte streams into verified **Pydantic v2** models for steps, heart rate, sleep, SpO₂, stress, and workout sessions.
- **Command Line Utility**: CLI tools (`cmf-watch-client scan / pair / sync`) for easy terminal workflow and background scripting.

---

## ⌚ Supported Watch Models

| Device Model | Advertised Name Filter | Status | MCU / Platform |
|---|---|---|---|
| **CMF Watch Pro 2** | `CMF Watch Pro 2-XXXX` | **CONFIRMED (FULL SUPPORT)** | Actions Semi ATS3089C |
| **CMF Watch Pro** | `Watch Pro` | **CONFIRMED (FULL SUPPORT)** | Actions Semi ATS3085 |
| **CMF Watch 3 Pro** | `CMF Watch 3 Pro` | **SUPPORTED (Protocol Compatible)** | Actions Semi ATS3089C |

---

## 🏗 Project Architecture

```text
 ┌─────────────────────────────────────────────────────────────────────────────┐
 │                    PYTHON CMF WATCH CLIENT (cmf_watch_client)              │
 │  - Primary Protocol Source of Truth & Reverse-Engineering Engine           │
 │  - Asynchronous Bleak GATT Client, Decoders, CLI & Experiment Recorder     │
 └──────────────────────────────────────┬──────────────────────────────────────┘
                                        │
                         Shared Protocol Specification
                                        │
 ┌──────────────────────────────────────▼──────────────────────────────────────┐
 │                     ANDROID COMPANION APPLICATION (android/)                │
 │  - Consumer Companion App & Background Telemetry Sync Host                  │
 │  - Native Android BluetoothGatt, Room SQLite DB, Jetpack Compose UI        │
 └─────────────────────────────────────────────────────────────────────────────┘
```

For detailed architectural specifications and design standards, see:
- 📄 [System Architecture Specification](docs/ARCHITECTURE.md)
- 📄 [Android App Specifications](docs/app/ARCHITECTURE.md)

---

## 🚀 Getting Started

### 📱 Running the Android Companion App

The Android app source is located in the [`android/`](android/) directory.

#### Prerequisites
- JDK 17+
- Android SDK (compile/target API 34, minimum API 26 / Android 8.0)

#### Build and Install
```bash
cd android
./gradlew assembleDebug
```
The compiled APK will be generated at `android/app/build/outputs/apk/debug/app-debug.apk`.

---

### 🐍 Using the Python Client & CLI

The Python package is located in the root / [`cmf_watch_client/`](cmf_watch_client/) directory.

#### Installation
```bash
git clone https://github.com/ArunaK-netizen/cmf_watch_client.git
cd cmf_watch_client
pip install -e .
```

For development & testing:
```bash
pip install -e ".[dev]"
```

#### CLI Quickstart

1. **Scan for Watch**:
   ```bash
   cmf-watch-client scan
   ```
2. **Pair & Derive Auth Keys**:
   ```bash
   cmf-watch-client pair
   ```
3. **Sync Health Telemetry**:
   ```bash
   cmf-watch-client sync --out health_sync_latest.json
   ```

#### Python API Example

```python
import asyncio
from cmf_watch_client import CmfWatchClient, JSONStorageExporter

async def main():
    mac_address = "3C:B0:ED:3F:BA:70"
    authkey_bytes = bytes.fromhex("cc78921a307df9095405f67d0132a7f4")

    # 1. Initialize Client
    client = CmfWatchClient(mac_address, authkey=authkey_bytes)
    
    # 2. Connect & Authenticate Session
    await client.connect()
    await client.authenticate_session()

    # 3. Fetch Battery State
    battery_level, is_charging = await client.fetch_battery()
    print(f"Watch Battery: {battery_level}% (Charging: {is_charging})")

    # 4. Synchronize Health Telemetry
    telemetry = await client.sync_health_data(timeout=20.0)

    # 5. Process Metrics
    print(f"Decoded {len(telemetry['activity'])} activity interval samples.")
    print(f"Decoded {len(telemetry['heart_rate'])} heart rate samples.")
    print(f"Decoded {len(telemetry['sleep'])} sleep sessions.")

    # 6. Export Data
    exporter = JSONStorageExporter("latest_health_export.json")
    exporter.export(telemetry, {"mac_address": mac_address, "battery_level": battery_level})

    await client.disconnect()

if __name__ == "__main__":
    asyncio.run(main())
```

---

## 🛠 Reverse Engineering Specifications

Complete documentation on protocol reverse engineering and hardware packet structures:

- 📖 [GATT Protocol & Pairing Spec](docs/protocol-spec.md)
- 📖 [Packets & Opcode Registry](docs/packets-and-opcodes.md)
- 📖 [Crypto & Cipher Spec](docs/crypto-spec.md)
- 📖 [Health Telemetry Decoders Spec](docs/health-decoders-spec.md)
- 📖 [APK Reverse-Engineering Notes](docs/apk-reversing-notes.md)

---

## 🧪 Testing

Run automated tests for protocol framing, cryptography, decoders, and storage exporters:

```bash
pytest tests/
```

---

## 🔒 Security & Privacy

- **Local-First Processing**: All watch telemetry stays on your phone by default; optional cloud backup saves directly to your own private Google Drive (`drive.appdata`), never third-party analytics servers.
- **Sanitized Repositories**: Credentials, tokens, and hardware MAC addresses are kept out of git history.
- See [SECURITY.md](SECURITY.md) for vulnerability reporting and security policies.

---

## 🙏 Credits & Acknowledgments

This project stands on the shoulders of the open-source CMF / Nothing Watch reverse-engineering community:

| Project / Contributor | Contribution | Link |
|---|---|---|
| **FMC Tools (`fmctools/fmc` & `fmctools/companion`)** | Community watch face catalog API (`fmc.tools`), `WatchfaceFit` `.bin` resource optimizer & firmware safety checks, `0x9055`/`0x9075` watch face transfer flow, and stock dial tables | [github.com/fmctools](https://github.com/fmctools) · [fmc.tools](https://fmc.tools) |
| **`freethinkel/fmc_go`** | CMF Watch BLE protocol specification (`docs/cmf-protocol.md`), AT shell secret handshake, and payload encoders (weather `0x906B`, world clock `0x906F`/`0x9083`, cycle tracking `0x9071`, reminders `0x9072`, settings & telemetry) | [github.com/freethinkel/fmc_go](https://github.com/freethinkel/fmc_go) |
| **`joshuapassos/CMF-Watch-Pro-2-BLE-Protocol`** | Initial GATT UUID layout, `0xF5` 11-byte framing, AES-128-CBC fixed IV cipher discovery, and dial authoring documentation | [github.com/joshuapassos/CMF-Watch-Pro-2-BLE-Protocol](https://github.com/joshuapassos/CMF-Watch-Pro-2-BLE-Protocol) |
| **Gadgetbridge (`cmfwatchpro`)** | Open-source Android coordinator architecture, frame chunking, and watch telemetry reference | [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) |
| **`whatotter/cmf-watch-firmware`** | ATS3089C Watch Pro 2 firmware analysis (`v1.0.0.73`) | [github.com/whatotter/cmf-watch-firmware](https://github.com/whatotter/cmf-watch-firmware) |
| **ambraglow** | Nothing X companion app reverse-engineering research & methodology | [ambraglow.org](https://ambraglow.org/blog/nothing-x/a-look-into-the-nothing-x-smartwatch-app/) |
| **Open-Meteo** | Free, API-keyless weather forecasting, geocoding, and air quality data | [open-meteo.com](https://open-meteo.com) |
| **Nothing / CMF Community** | Testing, `.bin` watch faces, and hardware telemetry verification | [nothing.tech](https://nothing.tech/pages/product-data-information) |

---

## 📄 License

Distributed under the [MIT License](LICENSE).
