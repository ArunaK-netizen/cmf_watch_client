# Android Health Data Model and Storage

This document describes the app's current Kotlin health models and local persistence. The app does not currently use Room or a MongoDB backend.

## Health and connection models

The main UI-facing summary is `DashboardSummary` in `HealthMetrics.kt`. It groups nullable health values, watch connection and sync state, and lists used by the dashboard and history views.

Telemetry records include:

- `HeartRateSample`: timestamp, BPM, and source opcode.
- `StepInterval`: timestamp, steps, distance, and calories.
- `SleepSession` and `SleepEpoch`: session times, total sleep duration, and stage intervals.
- `SpO2Sample` and `StressSample`: timestamped measurements.
- `SavedWorkout`: workout type, start, duration, distance, calories, heart-rate summary, sport code, and GPS availability.

Values can be absent until data has been synced. The UI should not invent measurements for disconnected or unsynced states.

## Local persistence

- `LocalTelemetryStore` keeps telemetry in app-private JSON files under the app's files directory. Writes use `AtomicFile`; in-memory records are upserted by timestamp, and retention is bounded by data type.
- `HealthSnapshotStore` keeps a small dashboard snapshot and preferred watch address in `SharedPreferences`.
- `WatchSettingsStore` and `UserGoalStore` keep watch settings and user goals in app-private preferences.

These are local app storage mechanisms, not a relational database or a remote service. Optional Google Drive backup is documented in [PRIVACY.md](PRIVACY.md) and [SYNC_ARCHITECTURE.md](SYNC_ARCHITECTURE.md).
