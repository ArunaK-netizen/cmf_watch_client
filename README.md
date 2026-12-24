# CMF Watch Client

<p align="center">
  <img width="99%" alt="CMF Watch Client promotional banner" src="assets/CMF%20Watch%20Client%20Promotional%20Banner.png" />
</p>

<p align="center">
  Independent companion app for CMF by Nothing smartwatches
</p>

<p align="center">
  <a href="https://github.com/ArunaK-netizen/cmf_watch_client/releases"><img alt="GitHub downloads" src="https://img.shields.io/github/downloads/ArunaK-netizen/cmf_watch_client/total?style=for-the-badge&logo=android&logoColor=white&label=Downloads" /></a>
  <a href="https://github.com/ArunaK-netizen/cmf_watch_client/issues?q=is%3Aissue%20is%3Aopen%20in%3Atitle%20%22%5BBug%5D%3A%22"><img alt="Open bug reports" src="https://img.shields.io/github/issues-search/ArunaK-netizen/cmf_watch_client?query=is%3Aissue%20is%3Aopen%20in%3Atitle%20%22%5BBug%5D%3A%22&style=for-the-badge&logo=github&logoColor=white&label=Bugs" /></a>
  <a href="https://github.com/ArunaK-netizen/cmf_watch_client/issues?q=is%3Aissue%20is%3Aopen%20in%3Atitle%20%22%5BFeature%5D%3A%22"><img alt="Open feature requests" src="https://img.shields.io/github/issues-search/ArunaK-netizen/cmf_watch_client?query=is%3Aissue%20is%3Aopen%20in%3Atitle%20%22%5BFeature%5D%3A%22&style=for-the-badge&logo=github&logoColor=white&label=Feature%20requests" /></a>
  <a href="https://github.com/sponsors/ArunaK-netizen"><img alt="Buy me a coffee via GitHub Sponsors" src="https://img.shields.io/badge/Buy_me_a_coffee-GitHub_Sponsors-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white" /></a>
</p>

<p align="center">
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=cmf-companion"><img height="54" alt="Get it on Orion Store" src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/main/assets/orion-badge.png" /></a>
</p>

---

## Navigation

- [Features](#features)
- [Requirements](#requirements)
- [Screenshots](#screenshots)
- [Installation](#installation)
- [Privacy](#privacy)
- [Contributing](CONTRIBUTING.md)

## Features

- **Direct BLE pairing & connection**: Pair via watch QR code or nearby-device scan and stay connected directly over Bluetooth LE without third-party cloud relays.
- **Health, vitals & emergency screening**: Sync daily steps, heart rate, resting heart rate, sleep stages, SpO₂, stress, and women's health tracking, plus **Heart Abnormality Detection (`BETA`)** for non-diagnostic resting BPM/baseline screening and optional **Emergency SOS** alerts with contact-picker selection, safe countdown SMS test, and automatic dispatch to emergency contacts.
- **Workouts (`BETA`), GPS & sharing**: Start/control workouts from your phone with 1 Hz GPS route streaming, live HR/pace/calorie/distance telemetry, OpenStreetMap street-tile route maps, Active Score & Training Load tracking, **Strava-style PNG share cards**, and **PDF health/workout reports**.
- **BYOK AI Health Coach & planner**: Dedicated Coach tab with ChatGPT-style Markdown chat, multi-thread history, bring-your-own-key multi-provider settings, and a visual week/month workout calendar linked to `Start Workout` triggers that auto-check off completed sessions against synced workouts.
- **Nothing OS Android home widgets**: Six responsive Android home-screen widgets (Steps ring, Watch battery, Heart Rate, Sleep stages, SpO₂, and Start Workout) with live telemetry updates and deep links into app screens.
- **Watch customization & controls**: Configure and preview 97 official Watch Pro 2 widget styles on circular watch previews, DND schedules, quick replies, weather, world clocks, reminders, camera remote, media controls, alarms, and phone/watch finder alerts (with notification silence/reconnect actions).
- **Watch Faces**: Browse, search, sort, and favorite community watch faces, or install local custom watch-face files.
- **Localization, encrypted backup & auto-updates**: Switch UI language directly in-app (including English and French), optionally back up settings and synced telemetry with client-side encryption to Google Drive's private app-data space, and automatically detect app updates from GitHub Releases with formatted release notes.

Watch capabilities vary by model and firmware. See the [implementation status](docs/app/IMPLEMENTATION_STATUS.md) for what has been tested on-device versus implemented from documented protocol formats.

## Supported watches

| Watch | Compatibility |
|---|---|
| CMF Watch Pro 2 | Primary tested device |
| CMF Watch Pro | Supported; feature coverage may vary |
| CMF Watch 3 Pro | Protocol-compatible; feature coverage may vary |

Compatibility can differ between firmware versions. Please include the watch model and firmware version in bug reports, but never include a MAC address, pairing key, or personal health data.

## Screenshots

<p align="center">
  <img width="31%" alt="Home screen" src="assets/Today%20Screen.png" />
  <img width="31%" alt="Vitals screen" src="assets/Vitals%20Screen.png" />
  <img width="31%" alt="Workout screen" src="assets/Workout%20Screen.png" />
</p>
<p align="center">
  <img width="31%" alt="Device screen" src="assets/Device%20Screen.png" />
  <img width="31%" alt="Watch Faces screen" src="assets/Watch%20Faces.png" />
</p>
<p align="center">
  <img width="31%" alt="AI Coach screen" src="assets/AI%20Coach%20Screen.png" />
  <img width="31%" alt="Nothing OS Android home widgets" src="assets/Home%20Widgets.png" />
</p>

> *Note: Sample metrics and text in these preview mockups are illustrative placeholders and may not reflect realistic workout or health readings, though the layout and design match the actual in-app UI.*

## Requirements

- Android 8.0 or later.
- A supported CMF watch; compatibility varies by model and firmware.

## Installation

Download the APK from the project's [official GitHub Releases](https://github.com/ArunaK-netizen/cmf_watch_client/releases) page or via [Orion Store](https://rookieenough.github.io/Orion-Data/app/?id=cmf-companion), and install it on Android 8.0 or later. If Android asks, allow the browser, store app, or file manager you used to install apps.

### If Play Protect blocks installation

Some Android devices may block an APK installed outside the Play Store when device protection or Play Protect is enabled. First make sure the APK came from the official release page. If Play Protect identifies it as harmful, do not install it or turn off protection to get around that warning.

The screenshots below show one Android settings layout; menu names and locations can differ by device. Pausing device protection or Play Protect reduces your phone's security. Only consider doing this if you have verified the APK source and accept that risk; do not do it on a work-managed device. Turn both protections back on immediately after installation, and disable the install-from-this-source permission for your browser or file manager.

1. If you see the block screen, cancel and confirm you downloaded the official APK.

   <p align="center">
     <img width="45%" alt="Android Play Protect blocked-app warning" src="assets/0%20-%20App%20Installation%20Blocked.png" />
   </p>

2. In Android Settings, search for **Advanced Protection**.

   <p align="center">
     <img width="31%" alt="Settings screen" src="assets/1%20-%20Settings.png" />
     <img width="31%" alt="Searching Settings for Advanced Protection" src="assets/2%20-%20Search.png" />
     <img width="31%" alt="Advanced Protection device-protection control" src="assets/3%20-%20Advanced%20Protection.png" />
   </p>

3. If you decide to proceed with the verified APK, you can temporarily pause device protection from that screen. Restore it as soon as the installation is complete.

4. Open the Play Store, tap your account icon, and select **Play Protect**.

   <p align="center">
     <img width="31%" alt="Play Store" src="assets/4%20-%20Play%20Store.png" />
     <img width="31%" alt="Play Store account menu" src="assets/5%20-%20Play%20Store%20Settings.png" />
     <img width="31%" alt="Play Protect screen and settings control" src="assets/6%20-%20Play%20Protect.png" />
   </p>

5. Open Play Protect settings. If you chose to proceed, temporarily switch off **Scan apps with Play Protect** for this installation only. Leave **Improve harmful app detection** on, then restore scanning immediately after installation.

   <p align="center">
     <img width="35%" alt="Play Protect scanning settings" src="assets/7%20-%20Play%20Protect%20Settings.png" />
   </p>

## Privacy

Health and device data are stored locally by default. Google Drive backup is optional, client-side encrypted, and uses the user's private app-data area. The app also uses the internet for community watch faces, OpenStreetMap/Carto street map tiles for GPS workouts, weather, optional backup, release update checks, and user-configured BYOK AI Coach requests when enabled. Emergency SOS uses selected contacts and SMS dispatch only when explicitly configured by the user. See [Privacy & Security](docs/app/PRIVACY.md).

## Related project

The [Python BLE client](https://github.com/ArunaK-netizen/cmf_watch_python_client) is maintained separately for users who want to work with CMF watches from Python. It is not required to build or run this Android app.

## Documentation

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

## Report a bug or suggest a feature

- [Report a bug](https://github.com/ArunaK-netizen/cmf_watch_client/issues/new?template=bug_report.yml)
- [Request a feature](https://github.com/ArunaK-netizen/cmf_watch_client/issues/new?template=feature_request.yml)
- [Browse existing issues](https://github.com/ArunaK-netizen/cmf_watch_client/issues)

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

## Contributors

<a href="https://github.com/ArunaK-netizen/cmf_watch_client/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=ArunaK-netizen/cmf_watch_client" alt="Repository contributors" />
</a>

## Stars

<a href="https://star-history.com/#ArunaK-netizen/cmf_watch_client&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=ArunaK-netizen/cmf_watch_client&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=ArunaK-netizen/cmf_watch_client&type=Date" />
    <img alt="Star history chart" src="https://api.star-history.com/svg?repos=ArunaK-netizen/cmf_watch_client&type=Date" />
  </picture>
</a>
