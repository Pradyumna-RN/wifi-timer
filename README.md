# Wi-Fi Timer

<img src="docs/icon.svg" width="88" align="right" alt="Wi-Fi Timer icon" />

[![Android CI](https://github.com/Pradyumna-RN/wifi-timer/actions/workflows/android.yml/badge.svg)](https://github.com/Pradyumna-RN/wifi-timer/actions/workflows/android.yml)

A small Android utility that switches **Wi-Fi, Bluetooth, mobile data and GPS** on a
timetable — and a **sleep timer** that turns them off after a countdown.

Rules are points in time, not windows:

> At 11:00 PM on the chosen days, switch Wi-Fi off.

Each control keeps the state of whichever rule fired most recently, so an "off at 11:00 PM"
entry and an "on at 7:00 AM" entry work together with no start/end pairing. Times are shown in
12-hour format everywhere. Opening the app only reads state and never fires an action.

<p align="center">
  <img src="docs/preview.png" width="320" alt="Wi-Fi Timer design preview" />
</p>

## Features

- **Four control pages** — Wi-Fi, Bluetooth, mobile data and GPS each get a tab with the live
  state, a count of saved times and their own list.
- **Add time** opens one dialog for every control: On / Off / Leave per radio, a 12-hour time
  picker and Mon–Sun day chips. Each chosen radio gets its own entry.
- **Per-entry switch** to pause a rule; tapping an entry edits or removes it. A newer entry at
  the same control and minute replaces the older one.
- **Sleep timer** with a 270° dial: slow drags step 1 minute, fast flicks 5 minutes. Tap the big
  number for a custom duration, choose which radios to turn off (plus *Stop music/video & go
  home*), and the countdown runs from an ongoing notification with **Stop now**, **Cancel** and
  **Add 15 min**.
- **Quick Settings tile** — tap to start or cancel the last duration; long-press opens the timer
  setup (duration, then what it should do).
- **Automation** switch, last-run log, themes and Access setup live in the overflow → Settings.
- **Themes**: Vivid (lime, ink, orange), Plum (cream `#FFF3E6` / deep plum `#381932`),
  Material You (wallpaper colours on Android 12+) and a flat iOS palette.

## Access modes

Android does not let ordinary apps toggle mobile data or GPS at all, and from Android 13 it
also blocks Wi-Fi and Bluetooth. The app picks the best mechanism it is allowed to use:

| Access | Wi-Fi | Bluetooth | Mobile data | GPS | Survives reboot |
| --- | --- | --- | --- | --- | --- |
| Root (`su`, Magisk / KernelSU) | yes | yes | yes | yes | yes |
| Shizuku (wireless debugging, no root) | yes | yes | yes | yes | needs re-activation |
| No privileged access | Android ≤ 12 | Android ≤ 12 | no | no | — |

Open **Access setup** in the app to see the active mode and grant Shizuku access.

> Shizuku started over wireless debugging can be stopped by the system when the screen locks
> or Wi-Fi turns off. Exempt Shizuku from battery optimisation, or use root, if that happens.

## Install

1. Copy the APK to the phone (or `adb install -r WiFiTimer.apk`).
2. Open it, finish the setup prompt at the top if it appears, and grant root or Shizuku.
3. Add a time under a control and leave the app; alarms are re-armed on boot and clock changes.

The app is sideloaded, so Play Protect may ask you to confirm the install
(**More details → Install anyway**). Because it targets SDK 28 on purpose, some devices also
show an older-Android notice.

## Build

Requirements: JDK 17 and an Android SDK with platform 35.

```bat
gradlew.bat assembleRelease
```

APK: `app/build/outputs/apk/release/app-release.apk`

Signing is configured from `keystore/release.jks`, which is **not** committed. Add your own
keystore and update `app/build.gradle`, or run `assembleDebug` for a debug-signed build.

The app targets SDK 28 on purpose: Android only allows apps targeting below 29 to flip
Wi-Fi/Bluetooth through the framework APIs, and below 31 to use exact alarms without extra
permissions. Everything newer goes through root or Shizuku.

## Project structure

```
app/src/main/
├── java/com/prady/wifitimer/
│   ├── MainActivity.java        home screen: timer card, tabs, dialogs
│   ├── TimerManager.java        countdown, alarm, ongoing notification
│   ├── Automation.java          scheduled rules and rescheduling
│   ├── SchedulerReceiver.java   alarms, boot, time/timezone changes
│   ├── SettingsActivity.java    automation, theme, access
│   ├── SetupActivity.java       access setup and radio test
│   ├── ThemeManager.java        Vivid / Plum / Material You / iOS
│   ├── core/                    Backend (root/Shizuku), Shell, RadioController
│   ├── data/                    ScheduleStore (SharedPreferences + JSON)
│   ├── model/                   RadioEvent, TimeUtil
│   └── widget/                  CircularTimerView, PillSwitch, PressScale
└── res/
    ├── font/                    Outfit (400–800)
    ├── layout/                  screens, dialogs, list rows
    ├── values/ + values-night/   themes, colours, strings
    └── drawable/                icons and shapes
```

## Tests and CI

```bat
gradlew.bat test
```

Unit tests cover `TimeUtil` (day masks, 12-hour formatting), `RadioEvent.nextInstant` /
`lastInstant` (skipping unselected days, `since` filtering) and the Automation boundary rule
(an occurrence exactly at the last applied moment is never replayed).

GitHub Actions runs the tests and builds a debug APK on every push and pull request:
[`.github/workflows/android.yml`](.github/workflows/android.yml).

## Localization

All user-facing text lives in `res/values/strings.xml`. A starter Hindi translation is in
`res/values-hi/strings.xml` (missing entries fall back to English), and
`res/xml/locales_config.xml` exposes English and Hindi in Android 13's per-app language
picker. Add a `values-<code>` folder with translated strings to support another language.

## License

MIT - see [LICENSE](LICENSE).

## Notes

- Package `com.prady.wifitimer`, built with Java 17 on AndroidX AppCompat + Material 3 (Views).
- Some OEM ROMs (Xiaomi, Samsung, vivo…) restrict background alarms; allow the app to ignore
  battery optimisation if an event does not fire.
- Location uses `settings put secure location_mode` / `cmd location set-location-enabled` across
  Android versions.
