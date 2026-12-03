# Android app: implementation status

Status as of 2026-11-29, tested against a CMF Watch Pro 2 (firmware 1.0.0.73) and a Nothing Phone (2a).

This status snapshot predates some app features now present in the source. In particular, weather sync has since been implemented; this page should not be read as a complete inventory of the current UI.

- **Verified**: observed working on the watch, or the watch acknowledged the command.
- **Built**: implemented to the documented byte format but not yet exercised end to end on the watch.
- **Not available**: the protocol isn't known yet; there's no UI for it.

Protocol facts come from Gadgetbridge's CMF Watch Pro driver (byte formats only; this is an
independent implementation) and from traffic logged on the watch.
For goals, a successful BLE write callback confirms transport only; this app has no
application-level acknowledgement or read-back to prove the watch applied them.

## Connection

| Feature | Status | Notes |
|---|---|---|
| QR pairing | Verified | QR payload → MAC → first-time key exchange (`AT GETSECRET`) |
| Nearby-watch pairing | Built | Same flow without the QR code |
| Session sign-in | Verified | About 7 s from connect to signed in |
| Auto-reconnect | Built | Direct retries, then `autoConnect` |
| Background connection | Built | Foreground service (`connectedDevice`) |

## Health data (watch → phone, via fetch)

| Data | Status | Notes |
|---|---|---|
| Heart rate (all-day, resting, workout) | Verified | |
| Steps / distance / calories | Built | Units picked from the data; compare with the watch |
| Sleep stages | Built | |
| SpO₂, stress | Built | |
| Workout summaries | Built | Sport names from Gadgetbridge's sport codes |
| Live workout status | Not available | Fetch returns no data during a workout. Needs the "exercise linkage" protocol |

## Phone → watch

| Feature | Opcode | Status |
|---|---|---|
| Find my watch | 0x005D/0x0001 | Verified |
| Time and time zone | 0xFFFF/0x8004 | Verified |
| 12/24-hour time | 0x005F/0x0001 | Verified (acked) |
| Continuous HR / SpO₂ / stress monitoring | 0x009B/0x0001 | Verified (acked) |
| Raise to wake | 0x0062/0x0001 | Verified (acked) |
| Move reminder | 0x0060/0x0001 | Verified (acked) |
| Water reminder | 0x0061/0x0001 | Verified (acked) |
| Goals | 0x005E/0x0001 | Built (BLE write only; application not confirmed) |
| Alarms | 0x0063/0x0001 | Verified (acked) |
| Music info | 0xFFFF/0x905C | Verified (acked) |
| Notifications and incoming calls | 0x0065/0x0001 | Built |
| Heart-rate / SpO₂ alerts | 0xFFFF/0x9059 | Built |
| Units | 0xFFFF/0x9067, 0x9068 | Built |
| Favourite contacts | 0x00D5/0x0001 | Built |
| Workout list order | 0x00DC/0x0001 | Built |
| Watch faces | 0xFFFF/0x8052 … | Built |
| Weather sync | 0xFFFF/0x906B | Built (fetches forecast data online; watch behavior not verified here) |

## Watch → phone requests

| Feature | Opcode | Status |
|---|---|---|
| Find my phone | 0x005B/0x0001 | Built (rings on the alarm stream with a Stop action) |
| Music buttons | 0xFFFF/0xA05D | Built (needs notification access) |

## Not available yet

Do-not-disturb schedule, quick replies, camera remote, live workouts and starting workouts
from the phone. Their payloads aren't documented.
