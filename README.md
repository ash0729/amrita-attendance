<div align="center">

<img src="docs/media/hero.png" alt="Amrita Attendance: Home, Course details, AUMS and Campus hub screens" width="100%">

<br>

**Attendance, timetable, marks, AUMS, CGPA and course feedback for Amrita students, on your phone.**

[![Latest release](https://img.shields.io/github/v/release/ash0729/amrita-attendance?style=flat-square&color=8E1F3D&label=release)](https://github.com/ash0729/amrita-attendance/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-0B0B0C?style=flat-square&logo=android&logoColor=white)](#install)
[![License: MIT](https://img.shields.io/badge/license-MIT-0B0B0C?style=flat-square)](LICENSE)

[Download](https://github.com/ash0729/amrita-attendance/releases/latest) · [Features](#features) · [Privacy](#privacy) · [Build](#build-from-source) · [Test](#tests)

</div>

---

Amrita Attendance is an independent, open-source Android app for the Amrita student portal and Coimbatore AUMS. There is no server of its own, no analytics and no ads. You sign in on the university's own pages inside the app.

It is not affiliated with or endorsed by Amrita Vishwa Vidyapeetham.

## Features

**Attendance**
- Attended/total, absences and percentage for every course, plus an overall figure.
- Tells you how many classes you can still miss, or how many to attend to get back to 75%.
- Search your courses, show only those below target, and pick a default semester.
- The last saved table stays readable offline.

**Timetable and skip advice**
- Upload a photo of your timetable and enter your weekly periods.
- Uses your saved attendance to say which of today's and tomorrow's periods you can skip.

**Marks**
- Type in your scores and see them converted to their weightage as you type.
- Separate theory and lab weightage, with the internal total out of 60.

**AUMS**
- Course tiles, grades, marks and registration laid out for a phone.
- Course pages, resources and assignments are saved as you browse them.
- Offline files: download, open, share and delete.

**CGPA calculator**
- Fills completed semesters from your saved AUMS results.
- Target CGPA, predicted grades and saved what-if scenarios.

**Course feedback**
- Choose a rating once and the helper fills every question. You enter the OTP yourself.
- Final submission is left to you unless you turn on **Finish & submit by itself**.
- It gives every question the same answer, so choose one you mean. Check your college's rules before using it.

**Also**
- Day-wise attendance and hostel details, read from portal pages you open. These two have not been checked against the real pages yet.
- Opt-in notifications, separate local student profiles, ten colour themes, light and dark.
- Update checks against this repository's GitHub releases.

## Screens

<img src="docs/media/screens-dark.png" alt="Dark mode screens" width="100%">

<img src="docs/media/screens-light.png" alt="Light mode screens" width="100%">

<sub>Rendered with fictional courses and records. These images are from 2.3, so newer screens such as Timetable and Marks are not shown.</sub>

## Install

Requires Android 8.0 or newer on an arm64 phone.

1. Download `amrita-attendance.apk` from the [latest release](https://github.com/ash0729/amrita-attendance/releases/latest). The release may be older than the source in this repository.
2. Open it and allow installs from your browser or file manager when Android asks.

The APK is signed with a personal key, so Play Protect may warn you.

To update, open **More → Check for updates**.

## Privacy

- Microsoft sign-in happens on Microsoft's own page. The app does not see that password.
- If you choose to save your AUMS sign-in, Android Keystore protects it on the device.
- Attendance, records, timetable, marks and files stay in the app's private storage.
- Plain HTTP is blocked; Amrita's HTTP links are upgraded to HTTPS.

## Build from source

You need:
- JDK 17 or newer (the one bundled with Android Studio works)
- Android SDK platform 37 and Build Tools 36.0.0

```powershell
sdkmanager --channel=3 "platforms;android-37.0" "build-tools;36.0.0"
```

The commands below are for Windows PowerShell, run from the project folder.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```

### Debug build

No keystore or password needed. This installs as **Amrita Attendance (Test)** beside the release app.

```powershell
.\gradlew.bat assembleDebug -PattendanceSideBySide
```

Output: `build\outputs\apk\debug\amrita-attendance-debug.apk`

### Release build

A release build needs a keystore with the alias `key`. The default location is `%USERPROFILE%\.android\amrita-attendance.keystore`, and it must be a **file**.

To update an app that is already installed, you must sign with the same key as before. If you are starting fresh (a fork, or a first release), create one:

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\.android\amrita-attendance.keystore" -alias key -keyalg RSA -keysize 4096 -validity 10000
```

Back the keystore up somewhere safe. Then set the password for this terminal session and build:

```powershell
$env:AMRITA_ATTENDANCE_KEY_PASSWORD = "your-keystore-password"
```

```powershell
.\gradlew.bat assembleRelease
```

Output: `build\outputs\apk\release\amrita-attendance-release.apk`

To use a keystore stored elsewhere:

```powershell
.\gradlew.bat assembleRelease "-PattendanceKeystore=C:\path\to\amrita-attendance.keystore"
```

Never commit the keystore or its password.

On Linux, `./build.sh` builds the release APK and copies it to `dist/`.

### Publishing a release

1. Increase `versionCode` and set `versionName` in `build.gradle`.
2. Build the release APK and rename it to `amrita-attendance.apk`.
3. Attach it to a GitHub release tagged `v` plus the version name, for example `v2.6`.

## Tests

Both scripts are Bash scripts (Git Bash, WSL or Linux).

```bash
./test.sh           # Java logic and JavaScript parser checks (JDK and Node)
./browser-test.sh   # browser helpers against local mock portals (Node 22, Chromium, Python 3)
node catalog/test-lookup.mjs
```

## Project layout

| Path | Contents |
|---|---|
| `src/` | Android app (Java) |
| `browser/` | Feedback helper and the GeckoView extension |
| `catalog/` | [Course code catalog](catalog/README.md) |
| `res/`, `assets/` | Icons, theme and bundled assets |
| `test/`, `srcAndroidTest/`, `srcPreview/` | Tests and preview renders |
| `docs/` | Screenshots and reports |

Built with [Mozilla GeckoView](https://mozilla.github.io/geckoview/), the Firefox engine.

## License

[MIT](LICENSE)
