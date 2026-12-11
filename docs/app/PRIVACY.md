# Android Companion Privacy

The Android app connects directly to the watch over Bluetooth LE. Health history and settings are stored on the device by default; the app does not upload them to a project-operated backend.

## Data stored on the device

- Synced health records are kept in app-private files.
- Dashboard snapshots, watch settings, user goals, and pairing information are kept in app-private preferences.
- The notification allow/mute list reads installed app names and package IDs so users can choose which apps may forward notifications. This list and muted choices stay on the device.
- Notification forwarding requires Android notification-listener access. Notifications selected for forwarding are sent directly to the paired watch over Bluetooth; they are not uploaded to a project-operated backend.
- Pairing information includes the watch address and authentication key. The authentication key is encrypted with AES-GCM using a key held by Android Keystore before it is saved in app-private preferences. Existing plaintext pairing keys are encrypted and migrated on their next read; the legacy preference is removed only after the encrypted value is saved successfully. The watch address and display name remain in app-private preferences.
- The app disables Android application backup (`allowBackup="false"`).

Do not share pairing information, device addresses, health data, or sensitive screenshots in public issues or pull requests.

## Optional Google Drive backup

Users may choose to sign in and back up or restore settings, goals, and synced telemetry using the Google Drive `drive.appdata` scope. Backup is optional and uses the user's private app-data area; it is not a project-operated server. Users can revoke access from their Google Account.

## Network use

Network access supports community watch-face browsing, OpenStreetMap/Carto street map tiles for GPS workout maps, weather, optional client-side encrypted Google Drive backup, and checking GitHub Releases for app updates. Core Bluetooth watch communication and locally stored history do not require a project backend.

## Security reports

Please report security vulnerabilities privately according to [SECURITY.md](../../SECURITY.md), not through a public issue.
