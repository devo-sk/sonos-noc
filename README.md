# Sonos Night

A tiny Android app that toggles **Night Mode** on a Sonos speaker — manually with one switch, or automatically on a daily schedule (e.g. on at 22:00, off at 7:00).

Everything happens locally on your Wi-Fi network. No cloud, no accounts, no analytics, no third-party libraries.

## Features

- **One-tap night mode** — a single switch shows the current state of the speaker and flips it.
- **Daily schedule** — turn night mode on and off at fixed times, every day, using exact Android alarms that survive idle.
- **Automatic discovery** — finds Sonos players on the network via SSDP, or add one by IP manually.
- **IP-change tolerant** — the speaker is identified by its unique device ID (UDN), not its address. If its IP changes (e.g. after a router reboot), the app re-finds it and keeps working.
- **Retries** — a failed scheduled switch is retried up to 3 times over 30 minutes; the last result is always visible in the app.
- **Speakers without night mode are detected** and the switch is disabled for them.

## How it works

The app speaks the Sonos local API directly:

1. **Discovery** — an SSDP `M-SEARCH` for `urn:schemas-upnp-org:device:ZonePlayer:1` on port 1900; answering players are probed with `GET /xml/device_description.xml`.
2. **Control** — night mode is a `RenderingControl` EQ setting: `GetEQ`/`SetEQ` with `EQType=NightMode` on port 1400 (SOAP).
3. **Schedule** — `AlarmManager` exact alarms fire a `BroadcastReceiver` that performs the switch, reschedules the next day, and retries on failure.

The UI is drawn entirely in code (no XML layouts) in a Material 3 style that follows your wallpaper colors (Material You) on Android 12+.

## Requirements

- Android 6.0 (API 23) or newer
- A Sonos speaker with night mode support (most modern models)
- Phone and speaker on the same Wi-Fi network

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Talk to the speaker on your LAN |
| `ACCESS_WIFI_STATE` / `CHANGE_WIFI_MULTICAST_STATE` | SSDP discovery (multicast lock) |
| `RECEIVE_BOOT_COMPLETED` | Reschedule alarms after reboot or app update |
| `WAKE_LOCK` | Keep the CPU awake long enough to run a scheduled switch |
| `USE_EXACT_ALARM` | Fire the schedule at the exact minute |

The app only connects to addresses on your local network; all traffic is plain HTTP to the speaker itself.

## Build

Requires the Android SDK (compileSdk 35) and JDK 11+.

```sh
./gradlew assembleDebug    # debug APK -> app/build/outputs/apk/debug/
./gradlew assembleRelease  # release APK, signed with key.jks
```

`key.jks` in the project root is a development keystore (password `android`); it is git-ignored. Replace it for real distribution.

## CI

GitHub Actions (`.github/workflows/build.yml`) builds a signed **release** APK (with R8 minification) on every push to `main`, on pull requests, and on manual dispatch. Download it from the workflow run's **Artifacts** section: `SonosNoc-release` (the APK) and `SonosNoc-release-mapping` (the R8 `mapping.txt`, needed to deobfuscate crash traces).

The build requires the `KEYSTORE_BASE64` repository secret (base64 of `key.jks`); optionally also `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Without the secret the job is skipped and no APK is produced.

## Install

```sh
./gradlew installDebug     # with a device connected via adb
# or
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Limitations

- The schedule uses exact alarms; if you revoke that permission, Android may deliver alarms late (batched in Doze mode).
- If the speaker is unreachable for longer than the retry window (~30 min), a scheduled switch is skipped until the next day.
- Battery optimizers on some OEMs (Xiaomi, Huawei, …) can kill background work; the app is not guaranteed to fire on time there.