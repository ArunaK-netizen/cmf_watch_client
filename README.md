# ⌚ CMF Watch Client & Companion Ecosystem

[![Android](https://img.shields.io/badge/Android-8.0+-3DDC84?style=for-the-badge&logo=android&logoColor=white)](android/)
[![Kotlin](https://img.shields.io/badge/Kotlin-100%25-00A88E?style=for-the-badge&logo=kotlin&logoColor=white)](android/)
[![Python Version](https://img.shields.io/badge/Python-3.9%20%7C%203.10%20%7C%203.11%20%7C%203.12-blue.svg?style=for-the-badge&logo=python&logoColor=white)](cmf_watch_client/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=for-the-badge)](LICENSE)

An open-source, offline-first companion application and reverse-engineered BLE protocol client for **CMF by Nothing** smartwatches (**CMF Watch Pro 2**, **CMF Watch Pro**, and **CMF Watch 3 Pro**).

This project provides a complete ecosystem: a **native Android companion app** with a clean, clinical light-themed interface, and a **production-grade Python BLE driver & CLI** for direct local pairing, binary telemetry decoding, and cloud-free health data management.

---

## 📱 Screenshots

<p align="center">
  <img src="docs/images/vitals_dashboard.png" width="31%" alt="Today Dashboard">
  &nbsp;
  <img src="docs/images/vitals_detail.png" width="31%" alt="Clinical Vitals & Sleep">
  &nbsp;
  <img src="docs/images/workout_sync.png" width="31%" alt="Workouts & Watch Sync">
</p>

---

## 🌟 Key Features

### 📱 Native Android Companion App (`android/`)
- **Pairing:** scan the QR code shown on the watch, or pick it from nearby watches. Progress and errors are shown step by step, and the app reconnects automatically after drop-outs.
- **Health history:** steps, distance, calories, heart rate (including resting), SpO₂, stress, sleep stages with a nightly hypnogram, and workout summaries, all synced from the watch.
- **Notifications on the watch:** forwards phone notifications with the watch's app icons (WhatsApp, Telegram, Gmail and others) and incoming calls. Each app can be switched off.
- **Music control:** the watch's music screen shows the current track and controls play/pause, skip and volume on the phone.
- **Find my phone and Find my watch:** in both directions.
- **Watch settings:** continuous heart rate, all-day SpO₂, stress monitoring, heart-rate and SpO₂ alerts, raise to wake, move and water reminders, units, 12/24-hour time and goals.
- **Alarms, favourite contacts and the workout list:** managed from the phone.
- **Custom watch faces:** install a `.bin` face file.
- **Offline and private:** no account and no network permission. Data stays on the phone, and nothing is shown that the watch didn't measure.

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

- **100% Local Processing**: No personal data or health telemetry is uploaded to external third-party servers.
- **Sanitized Repositories**: Credentials, tokens, and hardware MAC addresses are kept out of git history.
- See [SECURITY.md](SECURITY.md) for vulnerability reporting and security policies.

---

## 📄 License

Distributed under the [MIT License](LICENSE).
