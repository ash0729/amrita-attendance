# Amrita Attendance

An Android app for the Amrita student portal. It shows your attendance without the sideways scrolling, and it fills in the course feedback forms so you don't spend an evening tapping through them.

![Amrita Attendance 2.2 in dark mode, showing attendance, the semester CGPA calculator, and AUMS](screenshots/v2.2-dark-mode.png)

Real screenshots from the Android app, with fictional attendance and semester records.

| Light mode demo | AUMS semester grades demo | AUMS sign-in demo |
|---|---|---|
| ![Attendance in light mode](screenshots/demo/attendance-light.svg) | ![AUMS semester grades](screenshots/demo/grades.svg) | ![AUMS sign-in](screenshots/demo/sign-in.svg) |

| Course feedback | Feedback helper | Campus before sign-in |
|---|---|---|
| ![Course feedback](screenshots/feedback.png) | ![Feedback helper](screenshots/helper-panel.png) | ![Campus before sign-in](screenshots/browser2.png) |

[Open the screenshot gallery](screenshots/index.html).

**[Download the APK](https://github.com/ash0729/amrita-attendance/releases/latest)** (Android 8.0 or newer, arm64, about 90 MB because it carries its own Firefox engine for the app browser).

## Why I built this

Course feedback goes like this. You open the list, tap Submit Feedback on a course, press Send OTP, wait for the email, type the code, and the form shows you Question 1 of 5. Pick an option. Save & Next. Question 2. Pick an option. Save & Next. Then Finish, then "Are you sure?", then back to the list, where the next course wants its own OTP and its own five questions.

A semester of courses. The class TLP forms are worse, because there is one per faculty member: one of them had 15 questions, and I had a long list of them.

It adds up to about half an hour of tapping, and I don't think anyone reads the answers. I was picking "Agree" over and over without reading the question, which is a bad way to give feedback and a worse way to spend the time.

The attendance page had a smaller problem. It sits in the Beta portal behind a Microsoft login, the table is wider than a phone screen, and to find out how many classes I could still skip I did the 75% arithmetic in my head every time. That one I got tired of too.

## The official app

myAmrita has an Android app too. In the version on my phone (1.0.18) it covers the timetable, leaves, notifications, hostel details and a month-by-month class attendance view. Its Percentage screen shows one ring per course for the semester you pick: the percentage, and nothing else. No classes attended out of total, no overall figure, no answer to "how many can I still miss". There is no feedback section at all, so the forms stay on the website, which is built for a laptop screen.

So the app does the arithmetic and the clicking. The OTP stays with you, since it goes to your email.

## The portal rejected the Android WebView

On 19 November 2026 students.amrita.edu started answering this app with:

> Access denied. Custom Android applications are not allowed.

The old Attendance and Feedback screens loaded these pages in Android's installed WebView. The portal returned that denial, so both tabs now use the app's in-app Firefox browser to load portal pages. Attendance still keeps the last table saved on the phone.

The in-app browser uses GeckoView, Mozilla's Firefox engine, with a Chrome for Android User-Agent because the portal asks for Chrome or Safari. Attendance is read from the visible page and sent back to the app when you tap **Use attendance · [term]**.

## Browser inside the app

The **Open in app browser** button opens a browser screen powered by [Mozilla GeckoView](https://mozilla.github.io/geckoview/consumer/), the Firefox browser engine. It has an address bar, Back, Forward and Reload controls. If Microsoft’s passkey prompt stalls, choose another sign-in method or use **Open in Chrome or Edge**.

The browser keeps its cookies inside the app. They are separate from Android WebView, Firefox, and Chrome, so a sign-in saved by one of those will not carry over. Since 23 November 2026 students.amrita.edu has shown Firefox a "Please use Chrome or Safari browser" page. The app browser sends a Chrome for Android User-Agent. The portal may still block the embedded browser in other ways.

On the sign-in page the browser helps without ever touching your details. The two fields are marked so the phone's saved sign-in is offered, and the caret lands in the first empty field. The app never reads, stores or submits the form; the page's own **LOGIN** button does that, and cookies stay inside the app.

On the attendance page, the browser reads the visible table locally. Tap **Use attendance · [term]** to send it to the app, where the numbers are saved and shown in the attendance cards. There is no copy/paste step.

The app bundles [`browser/amrita-feedback.user.js`](browser/amrita-feedback.user.js) as a built-in GeckoView extension. From the Feedback tab, choose **Course feedback** or **Class TLP feedback**. The helper appears on those portal pages, so there is no separate extension or bookmarklet to install.

The helper panel lets you pick a rating from 1 to 5 and open the next pending form. Send and enter the OTP yourself, then tap **Fill every question**. The helper fills and saves the answers but stops before final submission. Use the portal’s **Finish** and confirmation yourself. The helper makes no network requests of its own and does not touch login fields.

## What it does

Attendance

- Sign in through the in-app Firefox browser, then tap **Use attendance · [term]** to save the table in the app.
- One card per course: percentage, classes attended out of total, absences.
- A ring for overall attendance, and a tick at 75% on every bar.
- Tells you "Can miss 5 more classes" or "Attend next 3 classes to reach 75%". It uses present plus duty leave over total, which is how the portal gets its own percentage (I checked every course).
- Choose **Default semester** to keep a term selected across restarts and refreshes. Use **Current semester (automatic)** to follow the current term again.
- The day-wise month selection is saved per semester and per local profile, and restored after a restart or a background refresh. Choosing a month with no records keeps that month selected and shows an empty state instead of jumping to another month.
- Keeps the last attendance table available offline. When you open the app or return from myAmrita, it tries to refresh the current term in the background.
- Tap Refresh to open the in-app browser when the portal needs you to sign in again.
- The Campus tab can open the official myAmrita app.

App browser

- Opens the whole student portal, laid out for a phone: the section buttons sit in a grid that fits one screen, the breadcrumb, footer and empty header band are gone, and tables wider than the screen turn into one card per row.
- If the portal has signed you out but Microsoft still remembers you, it presses LOGIN for you (once every 30 seconds at most). It never types anything.
- The ⋮ menu jumps straight to any portal section, and has **Hide parts of this page**: tap anything to hide it on every portal page, like Brave's element blocker. **Show everything I hid** brings it all back, and **Phone layout** switches the restyle off.
- Use Android’s file picker to choose where to save portal downloads. Open the Bus Pass from Downloads, then tap **Save bus pass as PDF**.
- The Absent Report under Class Attendance can be kept in the Campus tab: every missed class by date and period.

Feedback

- Open Course feedback or Class TLP feedback in the in-app Firefox browser.
- Choose a rating in the feedback helper. It fills and saves each question with that answer.
- Final submission and the confirmation dialog are always handled by the student.
- If an OTP box shows up at the end of a form, it waits for you to type the code and then leaves Finish to you.
- It stops and says why when something looks wrong: a save that doesn't advance, a question with fewer options than your number, a Finish you cancel.

AUMS course titles

- In **Campus**, tap **AUMS courses and records**. Use **Search course catalog** to look up a title or code offline.
- Expand a saved semester to see course-level grades, registration and marks as they become available.
- Open the Registration page once and the app reads every semester's course credits in the background, three requests at a time, without you switching the picker. **Fetch every semester** on that page runs the pass again.
- Course tiles, semester reports and saved Campus records use the title supplied by AUMS when available. The offline [curriculum catalog](catalog/README.md) supplies names for 7,165 codes. For a course tile with an unknown or conflicting title, tap **Verify title** to confirm a catalog suggestion or enter the title from AUMS Registration. The app remembers your choice for that class on the device.
- The Android build bundles only the lookup dictionary. Source tables, correction history and the catalog checks are in the `catalog` directory. Run `node catalog/test-lookup.mjs` to validate the data.

CGPA calculator

- Open **⋮ → CGPA calculator** or **Campus → AUMS → Estimate CGPA through Semester 3**.
- Saved AUMS results and registration data prefill completed semesters with their SGPA, credits, course codes and grades. Official imported values, manual edits and predictions are labelled separately, and editing anything only changes the local calculator.
- Enter an expected SGPA directly, or predict with individual course grades from a dropdown of the current semester's registered courses. Unanswered courses stay unselected and an incomplete prediction is marked as partial rather than filled with a default grade.
- Enter a target CGPA to see the required next-semester SGPA, the required average across several remaining semesters, and whether the target is mathematically reachable. If credits are missing, the advice is qualified instead of assuming an unrelated semester's total.
- Plan future semesters with SGPA or individual courses and custom credits, and save, rename, duplicate, compare and delete local what-if scenarios, such as **Best case** or **Target 8.0**.
- Weighted calculations use the applicable graded credits, include failed courses as defined by the 2023 B.Tech regulations, exclude withdrawn courses from the total and round final averages to two decimals. See the [Amrita B.Tech regulations](https://intranet.cb.amrita.edu/download/DeanEngg/Regulations/BTech-ASE-regulations-2023.pdf) R.21 for the grading scale.

Academic dashboard and course pages

- The **Academic dashboard** opens from the Campus tab and shows cached courses, attendance warnings, assignments, notes and resources without reloading the portal. Every item links to its course, assignment or resource.
- Each course has a native detail page with its code, section, credits, grades, marks, registered resources and assignments. Attendance warnings and totals appear on the dashboard and the Attendance tab.
- While you browse official AUMS pages in the app browser, a read-only bridge caches the visible course pages, assignments, nested resource folders and hidden-resource flags. It only captures metadata from authorized amrita.edu pages, never submits forms or downloads files automatically, and keeps cached entries when a page is partial or in an unknown layout.
- Courses are identified by stable site IDs and codes, not display titles alone, so similar titles, multiple sections and lecture/lab components stay separate. You can also add, edit and delete your own local notes and assignments for a course. Notes and assignments are plain local entries; they are never uploaded to AUMS.
- Removed portal assignments are reconciled after a complete, count-verified assignment table; removed resources may remain in the local cache until refreshed from the portal (documented limitation).

Offline files

- **⋮ → Offline files** lists files you chose to download with their size and local status. Downloads require confirmation, show progress, can be cancelled or retried, detect duplicates, validate file type and size (256 MiB limit) and write into a location you choose with Android's file picker.
- Downloaded files can be opened with a secure viewer, shared with another app, or deleted from the app after confirmation. Files stay profile-scoped and accessible offline.
- Downloaded documents and portal content are treated as untrusted data: scripts are not executed, filenames are sanitized, unsafe MIME types/installers are rejected, and the file-provider only exposes the selected file. Opening depends on an installed Android viewer; cloud-backed providers may need a connection to reopen a file.

Notifications and background refresh

- **⋮ → Notifications** has independent opt-in switches for new assignments, deadlines within 24 hours, new resources, attendance below the target and one absence from a shortage, plus an attendance target percentage. Android 13+ notification permission is requested when you enable a category.
- Notifications are de-duplicated per profile and per item; the first synchronization of a course establishes a baseline instead of notifying about historical items. Tapping a notification opens the relevant saved course or attendance screen.
- An hourly JobScheduler job evaluates saved records when categories are enabled. It never opens the portal or starts a browser session, so background work defers portal refresh until the next authorized foreground session.

Student profiles and offline storage

- **⋮ → Student profile** keeps a separate GeckoView context, preference scope, attendance cache, CGPA draft, file list, notification state and academic database for each local student on the device. The default profile keeps existing preferences and storage without migration.
- Academic snapshots (courses, assignments, resources, notes) are stored in a per-profile SQLite database with WAL and atomic batch writes. On first open, existing entries from the previous SharedPreferences store are copied into the database and the old store is left intact.
- Failed downloads and failed synchronization never replace valid cached data. Cached content shows its last saved time and remains readable offline.

Look and feel

- Liquid-glass surfaces over a quiet backdrop: cards, pills and the floating tab bar share one soft glass material, lit by the accent colour.
- AMOLED-black glass in dark mode, clean white glass in light mode. Text stays readable in both.
- Attendance opens with a large overall ring, the attended/total count and a stat row (attended, missed, target). Course cards carry a percentage badge, a bar with a tick at 75%, and a short "Can miss 2" or "Attend 3 more" line.
- A floating bottom bar with an icon and label per tab; the selection pill slides to your tab and the phone gives a light haptic tap.
- Light, warm animations: the ring draws itself, numbers count up, and cards settle in. The frosted backdrop is throttled so it does not run the battery down.
- One centred column capped at a comfortable width, so tablets and foldables get the same layout without edge-to-edge cards.
- Adaptive launcher icon, with a themed version for Android 13 and newer.

Privacy

- The app does not store your password. Microsoft sign-in for Attendance and Feedback opens in GeckoView, which keeps its cookies inside the app.
- No server of mine, analytics, or ads. The app browser opens HTTPS addresses and upgrades Amrita HTTP links to HTTPS. The feedback helper makes no network requests of its own.
- Saved numbers stay in the app's private storage on your phone.
- Plain http is blocked. The portal's http redirects are upgraded to https.

## Hostel passes and class attendance

These pages live behind the same portal and mobile API, so the same block applies. The plan, in order:

1. **Attendance** — done: saved numbers, browser handoff and official-app fallback.
2. **Class attendance by day or month** — built, untested against the real pages. The Campus tab has a month picker, month totals, a day-grouped list and the dates each course was missed. Data comes from a page you open yourself in the app browser: tap "Use this page" and the tables are read from it. Columns are found by header keywords (date, status, course, hour, month, attended, total) and cell shapes (dates, P/A/OD), in long or wide layouts, because I have not seen the real tables yet. Import one month at a time and they add up.
3. **Hostel details and passes** — built the same way, also untested against the real pages. Hostel block/room/warden, hostel attendance, the home-pass count and the gate-pass list with status pills. Read-only; any other table you open is kept as a collapsible card.
4. **Filing a home pass, gate pass or leave** — deliberately not built. A pass is a real permission to leave campus; the official app or the portal is the right place for it. An unofficial client that files one wrongly, or one the warden cannot trace, is not worth the risk. The Campus tab only links to the official route (the myAmrita app, or the portal in the app browser); it has no form that files anything.

Live campus data needs Amrita IT's permission or a supported API. The endpoint names visible in the official app are not public API documentation, and using its embedded credentials to impersonate it is off the table.

## The first test

This is the first time I ran the feedback list on my phone with Auto switched on. I tapped a pending course. Nothing happened, and the status line sat on "Opening…" for good.

Submit Feedback is a link with `target="_blank"`, which asks for a new browser tab. A WebView has no tabs, so it ignores the click. The app now reads the link's address and opens it in place.

Three other things broke before it worked at all:

1. The attendance rows are `<th>` cells, not `<td>`, so my first parser found zero courses. The page looked fine on screen, which is why it took a page dump to see it.
2. After sign-in the portal redirects to `http://`. Android refused that (`ERR_CLEARTEXT_NOT_PERMITTED`), so the attendance page never loaded.
3. The Finish button runs a JavaScript `confirm()`. A WebView cancels those unless the app handles them, so Finish did nothing until I added a dialog.

## What's tested, and what isn't

Checked on a real phone against the real portal: sign-in, the attendance numbers (the percentages match the official app's), the semester picker including a semester with no data yet, both feedback lists, and one-tap fill on a real course, where I tapped the last Save & Next and Finish myself.

Not seen working yet: tapping a pending card to open its form (the fix above is in, I haven't watched it succeed), the wait for an OTP at the end of a form, and everything on the class TLP forms. Nothing was pending when I wrote them, so the TLP side is written against a completed form I could only look at. I don't know what the end-of-form OTP screen looks like either. The app looks for a visible text box with "otp" in its name, id or placeholder, and if yours is called something else it will miss it. Whether it all survives a real run, we'll see.

For 1.3, ADB on a USB-connected Android phone confirmed that a portal link opened in Firefox's Custom Tab in the app's task, and Back returned to Amrita Attendance. I did not verify portal sign-in or page content.

For 1.4, I installed the 198 MB arm64 APK over USB ADB on the A059 phone (Android API 37), opened the portal through **Open in app browser**, and saw the myAmrita sign-in page inside the app. The browser close loop returned to MainActivity without a crash in three runs. I did not sign in, so the authenticated feedback page and its bundled helper remain unverified against the live portal.

For 1.5, a synthetic attendance table passed from GeckoView back to the attendance screen over USB ADB. The authenticated portal handoff still needs confirmation on a signed-in session.

For 2.0, GeckoView replaced the WebView on both tabs. On-device checks confirmed that the app could switch to the current semester, import attendance, match course cards to the portal table, and restore the numbers after a cold start. The feedback helper opened in the same browser.

For 2.1, tap the Campus title to switch to AUMS. The app requests the desktop site on aumscb.amrita.edu and presents a phone layout. Courses appear as separate tiles, and titles come from Registration when available or the published curriculum. Grades, SGPA, CGPA, marks and registered credits are shown for the selected semester. If you choose to save your sign-in, Android Keystore protects it on the device and autofill is limited to aumscb.amrita.edu. You submit the sign-in form yourself.

Nested Resources folders and downloads were exercised against synthetic pages in `./browser-test.sh`. Other campuses open the public AUMS directory.

For the browser helper: `./browser-test.sh` runs eight end-to-end checks in headless Chromium against `test/mock-portal.py`, a local copy of the page shapes the app was written against (userscript and bookmarklet modes, manual final submission, end-of-form OTP, the loop guard, TLP, and a blocked frame). On the phone I ran a whole course in Brave against that mock with real taps, from Send OTP to Finish and back to the list. Not tested: the real portal (its markup may have moved since the block), Firefox with Violentmonkey, and whether students.amrita.edu allows itself to be framed. If it doesn't, the bookmarklet says so and points you to Firefox.

For the redesign, the app kept its native Java structure and its stored data. A debug build was installed side by side on the A059 (`com.ash.attendance.debug`), and the attendance, Campus, AUMS, Feedback, menu and CGPA screens were checked in dark and light mode over USB ADB. The overall ring, the stat row, the course cards, the floating tab bar and the Campus ⇄ AUMS switch all render in both themes. Going back to the browser, the sign-in page shows the saved username and password already filled, so the session keeps working after a cold start. `node test/aums-login.e2e.mjs` covers the sign-in helper: it marks the fields, focuses the first empty one, writes no value, and leaves pages without a form alone. All host suites pass: 353 Java checks across the campus, update, AUMS, login, theme, CGPA and term tests, plus 35 core, 26 records, 27 mobile, 13 records e2e and 8 feedback checks.

For 2.3, the app adds the cached Academic dashboard and course pages, offline files, notification settings, local student profiles and a per-profile SQLite academic store with migration from the previous SharedPreferences store. The host suite passed (Campus 71, update 13, AUMS records 78, login 25, theme 69, CGPA assertions, attendance terms 20, alerts 9, document 27, study rule assertions), and the browser suite passed against local mock portals: 8 feedback, 3 login, 27 mobile, 13 records e2e and 13 offline study frame checks, plus 35 core and 26 records unit checks. On the A059 phone (Android API 37, arm64), the side-by-side `com.ash.attendance.debug` v2.3 (14) debug build passed 22 instrumented synthetic checks including the legacy-store migration and opened every tab and menu screen in a guarded smoke run with 0 crash/ANR events. Five cold starts on the final build had a median of 635 ms (the v2.2 five-run baseline was 583 ms; both are well under the 2 s target, and the UI rendered at a 90th-percentile 18 ms per frame in the run). The debug build is signed with the debug key because release signing is blocked: the keystore exists at `~/Backups/amrita-attendance.keystore`, but no password is configured in Gradle or the environment. Not verified on a live signed-in portal: authenticated AUMS import/capture, live downloads and the Android file picker, notification delivery, populated attendance restore after force-stop/reboot, and light-mode device rendering. Removed portal resources may linger in cache until refreshed from the portal. The existing primary app (`com.ash.attendance` v2.2, 13) was left installed and its data untouched.

## A note on answers

The app gives every question the same answer. Choose the one you mean. The forms are for your teachers, and it's your login and your decision. This project isn't connected to Amrita, so check your college's rules before using it.

## Install

Download `amrita-attendance.apk` from the [latest release](https://github.com/ash0729/amrita-attendance/releases/latest) on your phone, open it, and allow installs from your browser or file manager when Android asks. Or from a computer:

```
adb install -r dist/amrita-attendance.apk
```

It's signed with my own key, so Play Protect may complain. That's expected for an app outside the Play Store.

### Update from the app

Starting with 2.0.1, open **⋮ → Check for updates → Download update**. On the first update, Android may ask you to allow installs from Amrita Attendance in Settings. Then confirm the update in Android’s installer. Your saved attendance stays in the app.

For each release, increase `versionCode`, set `versionName` to match the GitHub tag (for example, `2.0.2` and `v2.0.2`), and attach the signed `dist/amrita-attendance.apk` to the latest stable release. Use the same signing key for each release.

## Build

You need JDK 17 or newer, the Android 17 SDK (API 37 preview), Build Tools 36.0.0, and the Android SDK command-line tools. The Gradle wrapper downloads GeckoView and its Android dependencies from Mozilla's Maven repository on the first build. This build currently targets arm64-v8a, the ABI on the phone used for development.

If these Android SDK packages are missing, install them with:

```
sdkmanager --channel=3 "platforms;android-37.0" "build-tools;36.0.0"
```

```
./build.sh
```

`./browser-test.sh` rebuilds the bookmarklet and runs the browser helper against the mock portal; it needs Node 22 and Chromium.

On Windows, run `gradlew.bat assembleDebug -PattendanceSideBySide` to build **Amrita Attendance (Test)** for ADB installation alongside the installed app.

Release builds use alias `key` and default to `~/.android/amrita-attendance.keystore`. Set the `attendanceKeyPassword` Gradle property privately or the `AMRITA_ATTENDANCE_KEY_PASSWORD` environment variable. No password is built in, and debug builds do not need one. Never commit credentials or the keystore.

```
src/        MainActivity.java (screens, portal logic), Glass.java (visuals)
test/       mock portal, browser helper e2e test
browser/    feedback helper, attendance handoff, bookmarklet and GeckoView extension
assets/     generated bookmarklet used by the browser helper tests
res/        icon, theme, strings
docs/       screenshots and the IT request draft
dist/       the built APK (not in git; attached to each release)
```

## License

MIT.
