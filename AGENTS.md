# AGENTS.md — Working Agreement for Sonos Noc

Operating manual for anyone (human or AI agent) working on this project. Read it before making changes.

---

## 1. Project Overview

| Item | State |
|---|---|
| App | **Sonos Noc** (`sk.devo.app.sonosnoc`), version from git (see Versioning) |
| Purpose | Toggle "Night Mode" on one Sonos speaker, manually or on a daily schedule |
| Stack | Pure Java, Android framework only. No Kotlin, no AndroidX, no XML layouts, no third-party dependencies |
| SDK | compileSdk/targetSdk 35, minSdk 23, Java 11 source/target, AGP 8.7.3, Gradle wrapper 9.6.0 |
| Tests | None |
| Locales | Default (English), `values-sk`, `values-cs` |

Architecture in one paragraph: the app discovers Sonos players on the LAN with SSDP multicast, reads device info over HTTP, and switches night mode through the UPnP `RenderingControl` service (`GetEQ`/`SetEQ` with `EQType=NightMode`, port 1400). A daily schedule is implemented with exact `AlarmManager` alarms that fire `AlarmReceiver`, which calls the same switch logic with retries. All state lives in one `SharedPreferences` file.

### Source layout

| File | Role |
|---|---|
| `app/src/main/java/sk/devo/app/sonosnoc/Sonos.java` | Minimal UPnP/SSDP client. **Plain Java, no Android imports — keep it that way.** |
| `app/src/main/java/sk/devo/app/sonosnoc/Store.java` | SharedPreferences, alarm scheduling, retry logic, the blocking `apply()` that performs the switch |
| `app/src/main/java/sk/devo/app/sonosnoc/AlarmReceiver.java` | Broadcast receiver: scheduled switches, boot/update/time-change resync |
| `app/src/main/java/sk/devo/app/sonosnoc/MainActivity.java` | All UI and user actions; network runs on plain `Thread`s via `background()` |
| `app/src/main/java/sk/devo/app/sonosnoc/Ui.java` | Material 3 building blocks drawn with platform classes (cards, buttons, dialogs, custom switch) |

### SharedPreferences (file `"s"`)

| Key | Meaning |
|---|---|
| `ip`, `id`, `name` | Selected speaker: current IP, UDN (identity), display name |
| `enabled` | Schedule on/off |
| `on`, `off` | Scheduled times, minutes after midnight (defaults 22:00 / 7:00) |
| `lastWhen`, `lastOn`, `lastError` | Result of the most recent switch attempt (shown as "Last action") |

---

## 2. Collaboration Rules

- **Language.** Talk to the user in Slovak. Write everything in the repository in English: code, comments, docs, commit messages.
- **Dependency minimalism.** The zero-dependency, zero-XML-UI approach is a deliberate design choice, not an oversight. Do not add Kotlin, AndroidX, View Binding or layout files without asking.
- **Self-documenting code.** Expressive naming over comments. Comments only for non-obvious *why* (constraints, invariants, trade-offs), never to restate code.
- **Ask before** you add a dependency, change the signing setup, restructure the module layout, or add a feature beyond the current scope.
- **Do not commit or create branches** unless the user asks.
- **Never commit secrets.** `key.jks` and `local.properties` are git-ignored. The release keystore password is hardcoded in `app/build.gradle` (`android`) — treat it as a throwaway dev key, not a real secret to reuse elsewhere.
- **Reporting.** State what you verified (which commands, which results) and what you did not.

---

## 3. Architecture Rules

- **`Sonos.java` must stay Android-free.** It is the only file that talks to the speaker; keep it usable from plain JVM code.
- **The UI thread must never block.** All network work goes through `MainActivity.background()`, which runs a `Job` on a `Thread` and posts the UI update back with `runOnUiThread`.
- **UI is rebuilt, not bound.** `render()` clears and rebuilds the whole page from state (`found`, `busy`, `pending`, `status`). Add new state to those fields, not to widget instances.
- **`busy` guards single-flight.** Only one network operation may run at a time from the UI side. Note: the `AlarmReceiver` path does not share this flag.
- **Identity over address.** A speaker is identified by its UDN, never by IP. Before every command, `Store.apply()` verifies the saved IP still answers with the saved UDN; on mismatch or failure it re-runs discovery and re-saves the new IP.
- **Alarms are exact, with fallback.** `setExactAndAllowWhileIdle`, falling back to `setAndAllowWhileIdle` when the user revoked exact-alarm permission. Reschedule on `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` (handled in the manifest + `AlarmReceiver`).
- **Errors are codes, messages are local.** `Sonos` throws `IOException` with short codes (`net`, `not_sonos`, `reply`, `http:<code>`); `Store.apply()` adds `ip` and `select`. `Store.message()` maps them to localized strings. Add new codes to both places.
- **User-visible strings go to `strings.xml`** (all three locale files), never inline.

---

## 4. Commit Style

Use **Conventional Commits**, written in English, imperative mood, lowercase subject, max 72 chars.

```
<type>(<scope>): <imperative summary>
```

Types: `feat`, `fix`, `refactor`, `perf`, `docs`, `style`, `build`, `chore`.
Scopes: `sonos` (network client), `store` (prefs/scheduling), `ui`, `alarm`, `build`, `docs`.

One logical change per commit. Do not mix refactors with behavior changes.

---

## 5. Coding Guidelines

- Java 11 syntax level, but the codebase style is deliberately conservative: anonymous inner classes over lambdas, no records, no `var`. Match the surrounding code.
- No code comments except non-obvious *why* notes (see Collaboration Rules).
- Network constants and SOAP details live in `Sonos.java`; scheduling constants in `Store.java`. Do not duplicate them elsewhere.
- Time is stored as minutes after midnight; format only via `Store.format()` / `Store.time()`.
- When touching UI, remember everything is programmatic: spacing via `ui.dp()`, touch targets via `Ui.press()`, cards via `Ui.card()`.
- `EditText` inputs are validated in the dialog callback; invalid input shows a toast and keeps the dialog data (do not silently accept bad values).

---

## 6. Working Principles (Karpathy-inspired)

Behavioral guidelines for LLM-written code, based on Andrej Karpathy's observations about common coding-agent failure modes. Bias toward caution over speed; for trivial tasks, use judgment.

### Think Before Coding

- State assumptions explicitly. If uncertain, ask instead of guessing.
- If a request has multiple reasonable interpretations, present them rather than silently picking one.
- If a simpler approach exists, say so and push back when warranted.
- If something is unclear, stop, name what is confusing, and ask.

### Simplicity First

- Write the minimum code that solves the stated problem.
- No features beyond what was asked, no abstractions for single-use code, no configurability nobody requested.
- No error handling for scenarios that cannot happen in this app's context.
- If the solution is much longer than the problem warrants, rewrite it shorter.

### Surgical Changes

- Touch only what the request requires. Do not "improve" adjacent code, comments, or formatting.
- Match the existing style even if you would write it differently.
- Remove only imports, variables, and functions that your own change made unused; mention pre-existing dead code instead of deleting it.
- Every changed line must trace back to the request.

### Goal-Driven Execution

- Turn the task into a verifiable goal before starting (e.g. "build passes with `./gradlew assembleDebug`", "`Store.message()` covers the new code").
- For multi-step work, state a short plan where each step has a check.
- Loop until the check passes, then report what was verified and what was not (see Collaboration Rules, Reporting).

---

## 7. Verification Commands

There are no tests. Before reporting a task as done, run at least a build:

| Command | Purpose |
|---|---|
| `./gradlew assembleDebug` | Compile and package a debug APK |
| `./gradlew assembleRelease` | Release build (requires `key.jks`, signed with the dev key) |
| `./gradlew lintRelease` | Lint (release lint is disabled in `build.gradle`, so run it manually) |

Runtime behavior (discovery, switching, alarms) can only be verified on a real device on the same Wi-Fi as a Sonos speaker. Say so explicitly when reporting; do not claim runtime verification you did not do.

CI (`.github/workflows/build.yml`) runs on pushes to `main`, tags `v*`, pull requests and manual dispatch. A `check-secret` job publishes whether `KEYSTORE_BASE64` is set as an output (the secrets context is not available in job-level `if`); the `release-apk` job runs only when that output is true. It builds `assembleRelease` (R8 minification enabled); optional `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` secrets override the dev fallbacks in `app/build.gradle`. It uploads the release APK and the R8 `mapping.txt` (for deobfuscating crash traces). Without the secret the job is skipped and no APK is produced. A `v*` tag additionally publishes a GitHub Release with the APK and mapping attached.

### Versioning

Git is the source of truth; nothing in `app/build.gradle` is edited by hand for a release. `versionName` comes from `git describe --tags --match 'v[0-9]*'` (tag `v2.3.0` gives `2.3.0`, untagged commits give `2.3.0-5-gabc123`). `versionCode` is `100 + git rev-list --count HEAD`; the base of 100 keeps codes above the already shipped 2.2 (code 4) and leaves headroom against a shorter history, but a rewrite that drops more than 100 commits would still lower it, so avoid force-pushing `main`. Without git or tags the build uses `0.0.0-dev`. The CI checkout needs `fetch-depth: 0` and `fetch-tags: true`, otherwise both values are wrong.

### Gotchas

- All retry `PendingIntent`s share one slot per action (`which + ".retry"`, requestCode 0) and rely on `FLAG_UPDATE_CURRENT`. `Store.cancelRetries()` cancels both the `on` and `off` retry slots.
- `MainActivity.background()` catches only `IOException`. A `RuntimeException` inside a `Job` would leave `busy = true` forever (UI stuck). Keep jobs free of unchecked exceptions, or widen the catch when you touch it.
- `gradle.properties` sets `android.useAndroidX=true` but the app uses no AndroidX. Harmless, but do not "fix" it by adding AndroidX dependencies.
- Night mode is an EQ setting (`EQType=NightMode`), not a documented Sonos API. Some models/firmware may not support it; `Sonos.describe()` then sets `night = null` and the UI disables the switch.

---

## 8. Known Weaknesses (as of 2026-12-16)

Do not fix these opportunistically; raise them with the user first.

1. **Alarm reliability is the weakest link.** `goAsync()` + a raw thread + a 30 s `PARTIAL_WAKE_LOCK` in `AlarmReceiver` can be killed on stock Android time limits or aggressive OEM battery managers. The inexact fallback can delay switches by tens of minutes in Doze. A foreground service or a catch-up mechanism would be more robust.
2. **Finite retries with no catch-up.** 3 retries × 10 min; if the speaker is unreachable longer, the event is silently lost until the next day.
3. **Race between manual switch and alarm.** `busy` guards only the UI path; a fired alarm can run `Store.apply()` concurrently with a manual command.
4. **No state re-sync beyond `onResume`.** If the speaker's night mode is changed in the Sonos app, the UI only notices when the activity resumes.
