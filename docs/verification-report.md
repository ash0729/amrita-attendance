# Amrita Attendance 2.3 — Verification Report

Date: 2026-12-15

## Deliverables

- Branch: `integration/amrita-2.3` (worktree `/tmp/amrita-delivery-v2`). The original checkout `/home/sai/Work/amrita-attendance` remains on `integration/amrita-improvements` with the ten pre-existing local changes still uncommitted.
- APK: `dist/amrita-attendance-2.3-debug.apk`
  - Package: `com.ash.attendance.debug` (side-by-side test build)
  - Version: 2.3, versionCode 14
  - ABI: arm64-v8a; minSdk 26; targetSdk 34
  - Signing: debug key (standard debug signature)
  - SHA-256: `4db271523d2a1fe280c4f4e7e47e3b2826f3c6da7cd3c97e16fce765c68b324a`
  - Installed APK SHA-256 matched the built APK.
- Release APK: **BLOCKED**. `/home/sai/Backups/amrita-attendance.keystore` exists, but no signing password is configured (`attendanceKeyPassword` / `AMRITA_ATTENDANCE_KEY_PASSWORD` unset). No password was guessed or invented.
- Primary app `com.ash.attendance` v2.2 (13) was not uninstalled, cleared or modified. The test package was installed side by side with `adb install -r` on the A059 phone (Android 17 / API 37, arm64-v8a).

## Original issues, root causes and fixes

| Issue | Root cause | Fix |
|---|---|---|
| Selected day-wise attendance month forgotten after restart or refresh | Month existed only in memory and was not scoped by semester/profile | Persist month per academic scope; restore it on start/refresh; keep an explicit empty month selected and show an empty state |
| Wrong semester could complete a refresh | A repeated message from the previous semester finished the refresh early | Require the requested semester ID before accepting a refresh; cancel on semester change or pause (`33f7e83`) |
| Profile switch could read/write another student's data | Preferences and AUMS autofill resolved the active profile at callback time | Scope preferences, Gecko storage and study data per local profile; bind credential callbacks to the originating profile (`5287b75`, `0eb672d`) |
| CGPA prefill ignored `0.00` SGPA and could borrow another semester's credits | Prefill skipped zero SGPA and substituted the newest registration total | Import graded credits per semester; label imported/manual/predicted values; qualify incomplete estimates; reject unrelated credit totals (`d23a965`) |
| Target CGPA advice could undercount remaining credits | Remaining credits were assumed when a semester was missing | Suppress/qualify advice until remaining credits are known (`d23a965`, `0eb672d`) |
| Removed assignments stayed on the dashboard and triggered stale reminders | Capture only upserted records | Reconcile portal assignments only after a complete, count-verified assignment table (`b61c147`, `0eb672d`) |
| Attendance risk was marked handled even when a notification was blocked | Deduplication key was recorded before successful delivery | Record the key only after `notify` succeeds (`0eb672d`) |
| Interrupted download picker could leave an empty file after activity recreation | Pending save was held in a destroyed Activity/browser | Persist pending picker state across recreation and report an unrecoverable interruption (`b30ceca`, `0eb672d`) |
| Academic snapshots coupled in SharedPreferences and written synchronously | Single monolithic prefs store | Per-profile SQLite database with WAL, atomic transactions and copy-on-first-open migration from the old prefs store (`4cce470`) |
| Glass visual effects redrew continuously | Animated shader/value-animator redraw loop | Kept the existing glass identity using static gradient/radial shaders with the existing colour controls (`0eb672d`) |

## New features

- Native **Academic dashboard** and **course pages** from cached AUMS metadata, with stable course site IDs/codes, local notes/assignments, marks, SGPA/credits and direct AUMS links.
- Read-only AUMS page capture extension (`browser/geckoview/aums-study.js`) for courses, assignments, nested resource folders, hidden-resource flags and session/origin validation.
- CGPA planner: imported completed semesters, quick expected SGPA, course-grade dropdowns, partial/incomplete state, target CGPA with required SGPA/average and reachability, future-semester/custom-credit planning and local scenarios (create, rename, duplicate, compare, delete).
- Offline files: confirmed downloads, progress/cancel/retry, duplicate detection, size limit (256 MiB), type/filename validation, secure open/share/delete via FileProvider, offline access.
- Notifications: per-category opt-in (new assignments, due within 24 hours, new resources, below target, one absence from shortage), target percentage, Android 13 permission request, deduplication and deep links; hourly JobScheduler evaluation of saved data only.
- Local student profiles with isolated preferences, GeckoView contexts and SQLite academic stores.
- Safe legacy-store migration: existing `local:`, `site:` and `portal:` records are copied into the new database on first open; the old store is left intact.

## Architecture changes

- `AcademicProfile` scopes preferences, profile labels and GeckoView storage per local student.
- `StudyDatabase` extends `SQLiteOpenHelper`: one database per profile, WAL enabled, batch writes in one transaction, legacy prefs migrated inside `onCreate`.
- `AcademicStudy` now reads/writes through `StudyDatabase`; page capture runs on a single-thread executor and returns a `GeckoResult`, checking the active profile before alerts.
- `AumsStore` validates records and protects cached terms from empty/invalid overwrites.
- Browser bridge validates `https://aumscb.amrita.edu` origin/session and captures metadata only; no form submission, automatic download or outbound network request.
- Existing UI identity and glass surfaces retained; Windows/desktop and phone layouts remain responsive.

## Automated test results

### Host suite (`bash test.sh`, exit 0)

- Campus: 71 checks, 0 failed
- Update release: 13 checks passed
- AUMS records: 78 checks, 0 failed
- AUMS login: 25 checks, 0 failures
- Theme colors: 69 checks, 0 failed
- CGPA calculator assertions: passed (weighting, failed course, withdrawn exclusion, partial results, target/max/required, invalid input)
- Attendance terms: 20 checks passed
- Alert rules: 9 checks passed
- Document rules: 27 checks passed
- Study rules assertions: passed
- Node unit: `aums-records.test.mjs` 26 checks, 0 failed; `aums-core.test.mjs` 35/35 passed; `aums-study.test.mjs` metadata/navigation assertions passed

### Browser end-to-end suite (`CHROMIUM_BIN=/usr/bin/google-chrome-stable ./browser-test.sh 18915`, exit 0)

Against local synthetic mock portals only (no live portal requests):

- Feedback helper: 8 passed
- AUMS core unit: 35/35 passed
- Login helper: 3 of 3 passed
- Mobile phone-layout scenarios: 27/27 passed
- AUMS records e2e: 13 passed
- Offline study frame checks (courses, nested resources, assignments, unsafe/partial pages): 13 passed

### Clean delivery branch check

`/tmp/amrita-delivery-v2`: `bash test.sh` exit 0; offline Gradle `assembleDebug assembleDebugAndroidTest -PattendanceSideBySide` succeeded in 9 s.

### Android instrumentation (`AcademicChecks`, synthetic stores only)

`am instrument -w com.ash.attendance.debug.test/com.ash.attendance.AcademicChecks` on A059:

- `INSTRUMENTATION_RESULT: passed=22`
- Covers profile/term/month scoping, stored terms and caches, CGPA plan/save/reload, SQLite study save/close/reopen/delete, legacy SharedPreferences → SQLite migration, and rejection of invalid capture.

## Physical device results

- Device: A059, Android API 37, arm64-v8a, authorized over USB ADB.
- Final test APK installed over the existing test package without clearing data (`adb install -r`); `firstInstallTime` remained 2026-12-10, `lastUpdateTime` 2026-12-15, installed SHA-256 matched.
- Guarded smoke run on the final committed build:
  - Five cold starts: 624, 664, 635, 599, 664 ms — median 635 ms, mean 637.2 ms. Baseline v2.2 five-run median was 583 ms (751, 637, 548, 583, 507 ms). Both are under the ~2 s initial-screen target; the 2.3 debug build is ~52 ms slower than the 2.2 baseline.
  - Opened and verified: Campus tab, Academic dashboard, Feedback tab, theme picker, CGPA calculator, Scenarios list, Offline files list, Notification settings, Attendance tab. No edits or preference selections were performed.
  - Same PID remained active after navigation; MainActivity resumed.
  - Memory during run: TOTAL PSS 118260 KiB, TOTAL RSS 228344 KiB, TOTAL SWAP PSS 150 KiB.
  - Graphics: 525 frames rendered, 35 janky (6.67%), 90th percentile 18 ms, 95th 20 ms, 99th 48 ms.
  - Logcat events: 0 `am_crash` / `am_anr` events for `com.ash.attendance.debug` during the run.
- Sanitized static screenshots (no personal data): `docs/screenshots/v2.3-feedback-dark.png`, `docs/screenshots/v2.3-theme-picker.png`.
- No passwords, OTPs, session tokens, personal academic records or personal screens were logged or stored in evidence.

## Verification table

| Feature | Test environment | Expected behavior | Actual result | Status | Evidence |
|---|---|---|---|---|---|
| Attendance month persistence per semester/profile | A059 Android instrumentation (synthetic) + host JVM | Restore saved month after store reopen; keep empty month selected; isolate scopes | Restored; scope change drops old month; empty month logic tested | PASS | `AcademicChecks` passed=22; `AttendanceTermTest` 20 checks |
| Semester override and current-semester detection | Host JVM | Saved term wins when present; missing term picks newest; automatic picks current | All term selection assertions passed | PASS | `test.sh`; `aums-core.test.mjs` 35/35 |
| Background refresh stale-term race | Code review + development synthetic checks | Old-term message cannot complete a refresh | Fixed in `33f7e83`; independent reviewer verified; no committed automated regression test | PARTIAL | `.agents/TEST_RESULTS.md`; review note |
| Month/semester restore after force-stop or reboot (populated) | A059 | Selection restored after force-stop/reboot | Not exercised; user had not confirmed sign-in and phone data was preserved | NOT TESTED | — |
| Attendance calculations (overall, course, can-miss/attend-needed, target) | Host JVM | Correct percentages and thresholds | 71 checks, 0 failed | PASS | `CampusTest` |
| CGPA weighted calculations and rounding | Host JVM | Credit-weighted; failed counted; withdrawn excluded; 2-decimal rounding | Assertions passed | PASS | `CgpaCalculatorTest` |
| CGPA quick SGPA / course grade prediction / partial state | Host JVM + A059 dialog smoke | Immediate credit-weighted prediction; partial state clearly marked | Calculation assertions passed; dialog and Scenarios screen opened; edit flows not exercised on device | PARTIAL | `CgpaCalculatorTest`; smoke log |
| CGPA target and future-semester planning | Host JVM + Android instrumentation | Required SGPA/average, maximum, impossible target handling | Assertions including required/max/reject invalid passed | PASS | `CgpaCalculatorTest`; `AcademicChecks` plan save/read |
| CGPA scenarios create/rename/duplicate/compare/delete | Host JVM + A059 | Local scenarios persist and never modify AUMS | Save/read tested; device only opened Scenarios list without edits | PARTIAL | `AcademicChecks`; smoke log |
| Failed/repeated/withdrawn/non-credit rules per R.21 | Host JVM + rules review | Correct treatment per regulations | Failed counted, withdrawn excluded, invalid input rejected; repeated-course handling not explicitly tested with live records | PARTIAL | `CgpaCalculatorTest`; README regulations reference |
| AUMS course/title/grade/marks/registration parsing on mock pages | Headless Chrome local mock portals | Correct parsing, phone layout, semester switching, session expiry | 27 mobile + 13 records scenarios passed | PASS | `browser-test.sh` log |
| Live authenticated AUMS import | A059 live portal | Grades/marks/registration/course pages imported into cache | Not run; no confirmed signed-in session and no credentials used | NOT TESTED | — |
| Academic dashboard and course detail screens | A059 smoke + browser tests | Cached dashboard and course pages open without portal reload | Dashboard opened; course/resources/assignments frame checks passed; populated live data not verified | PARTIAL | Smoke log; `aums-study.e2e.mjs` 13 checks |
| Assignment and resource capture/reconciliation | Browser e2e (synthetic) + host | Nested folders, hidden flags, complete-table stale removal; partial/unsafe pages preserve cache | 13 frame checks passed including partial/unsafe cases; count-verified reconciliation | PASS | `aums-study.e2e.mjs`; `StudyRulesTest` |
| Removed portal resource cleanup | Code review | Removed resource disappears after refresh | Resources remain upsert-only; stale resources may linger until refreshed (documented) | PARTIAL | Reviewer note on `0eb672d`; `AcademicStudy.java` |
| Profile isolation | A059 Android instrumentation + host | Separate preferences and academic data per profile | Second profile had no first profile's scopes/semesters; invalid capture rejected | PASS | `AcademicChecks` passed=22 |
| SQLite academic store and legacy migration | A059 Android instrumentation | Atomic writes, WAL, legacy prefs copied once, old store untouched | Legacy note migrated; values survived close/reopen and deletion worked | PASS | `AcademicChecks`; `StudyDatabase.java` |
| Document validation and offline-file rules | Host JVM + Android build | Sanitize filenames, reject unsafe MIME/installers, enforce size/dedup/cancel rules | 27 document checks passed; Android compile succeeded | PASS | `DocumentRulesTest`; Gradle build |
| Live download, cancellation, file picker and viewer | A059 | Confirm, progress, cancel/retry, open/share/delete offline | Offline files list opened; no live download/picker/viewer flow exercised on device | PARTIAL | Smoke log; `DocumentRulesTest` |
| Notification settings screen | A059 smoke | Show categories/target; Cancel changes nothing | Opened and cancelled with no changes | PASS | Smoke log |
| Notification delivery, deduplication and deep links | Host/code inspection | No duplicate/historical alerts; deep link opens item; permission handled | Logic inspected; no real notification delivery test on device | NOT TESTED | `AcademicAlerts.java` review |
| Dark mode, glass identity and theme picker | A059 smoke + screenshots | Readable glass UI; theme picker opens without changing selection | Screens captured; theme list opened and backed out unchanged | PASS | `docs/screenshots/v2.3-feedback-dark.png`, `v2.3-theme-picker.png` |
| Light mode, large fonts, rotation, keyboard, accessibility | Browser e2e + prior v2.2 device evidence | Responsive layouts, touch targets, readable contrast | Browser 320/360/412 + touch-target checks passed; 2.3 device light/rotation/keyboard not retested | PARTIAL | `aums-mobile.e2e.mjs`; prior README evidence |
| In-place app upgrade preserves data | A059 `adb install -r` | Upgrade over compatible build keeps data | Installed successfully; `firstInstallTime` unchanged; data not cleared | PASS | `dumpsys package com.ash.attendance.debug` |
| Crash/ANR-free navigation | A059 smoke + logcat events | No crashes or ANRs during tested screens | 0 crash/ANR events; same PID after navigation | PASS | Final smoke log |
| Initial screen responsiveness target (~2 s) | A059 5 cold runs | Responsive cold launch under ~2 s | Median 635 ms (baseline 583 ms); target met, slight regression vs baseline | PASS | Final smoke log |
| Cached screen target (~300–500 ms) | A059 | Cached screens appear quickly without network | Not directly timed; static screens opened without portal load; 90th-percentile frame 18 ms | PARTIAL | Final smoke log |
| Release-signed APK | Gradle | Signed release APK compatible with existing installation | Blocked: keystore exists but signing password not configured | BLOCKED | `build.gradle` signing check; env check |
| Security and privacy review | Code review + host tests | No credentials/analytics; TLS; private session; safe file access; profile binding | No credentials/analytics found; profile binding, validation and FileProvider checks passed; independent review found no new release blocker | PASS | Review notes; `DocumentRulesTest`; `StudyRulesTest` |
| Live portal sign-in/session restoration | A059 live portal | Existing session reused; reauth prompt on expiry | Not verified in 2.3; requires manual sign-in confirmation | NOT TESTED | — |

## Remaining bugs and limitations

- Removed AUMS resources remain in the local cache until refreshed from the portal; assignments are reconciled only with a complete count-verified table.
- Live authenticated AUMS import, live downloads/file picker, notifications, populated attendance restore after force-stop/reboot and light-mode device rendering remain to be tested with a signed-in session.
- Cold start median is 635 ms vs the 583 ms v2.2 baseline; both meet the ~2 s target but no improvement over baseline was achieved.
- Release signing is blocked until the keystore password is supplied.
- If the document picker cannot be restored after process/activity recreation, the app reports the interruption and leaves any empty destination file for manual cleanup in Files.
- Repeated-course and excluded-credit rules follow the documented R.21 behaviour but have not been verified against a real student record set.

## Features requiring additional live testing

1. Authenticated AUMS import of completed semesters, registration, grades and marks.
2. Live read-only assignment/resource metadata capture on each course site (including nested folders).
3. Real file download, cancellation/retry, Android picker save, open/share/delete and offline reopening.
4. Notification permission prompts, delivery, deduplication and deep-link navigation.
5. Attendance month/semester restoration with populated records across force-stop, reboot and APK update.
6. Light theme, large system fonts, screen rotation and keyboard behaviour on the physical device.

## Git commits (`integration/amrita-2.3`)

- `090db3b` Preserve pre-existing local UI and P1 integration as the build baseline
- `5287b75` P2 Scope profile storage, protect cached terms and preserve empty attendance months
- `d23a965` G2 Import graded credits and support course predictions, targets and local scenarios
- `b30ceca` F2 Validate saved files and support cancellable downloads and offline access
- `b61c147` N2 Add cached academic dashboard, course notes and validated AUMS page imports
- `0eb672d` S2 Wire profile-aware alerts, calendar selection, dashboard and Android tests into 2.3
- `4cce470` Store academic snapshots in a per-profile SQLite database with legacy store migration
- Documentation commit: see `git log -1` on this branch.
