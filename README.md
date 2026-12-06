# Amrita Attendance

An Android app for the Amrita student portal. It shows your attendance without the sideways scrolling, and it fills in the course feedback forms so you don't spend an evening tapping through them.

![Attendance, Campus tab and the app browser](docs/screenshots/1.6/cover.png)

| Attendance | Missed classes by day | Campus tab |
|---|---|---|
| ![Attendance](docs/screenshots/1.6/1-attendance.png) | ![Missed classes by day](docs/screenshots/1.6/3-campus-days.png) | ![Campus tab](docs/screenshots/1.6/2-campus.png) |
| **Portal home in the app browser** | **Hide parts of a page** | **Portal attendance, phone layout** |
| ![Portal home](docs/screenshots/1.6/4-portal-home.png) | ![Hide parts of a page](docs/screenshots/1.6/6-hide.png) | ![Portal attendance](docs/screenshots/1.6/7-portal-attendance.png) |
| **AUMS courses (2.1)** | **AUMS grades, one semester (grades blurred)** | **Semester CGPA calculator (2.2)** |
| ![AUMS courses](docs/screenshots/2.1/1-aums-courses.png) | ![AUMS grades](docs/screenshots/2.1/2-aums-grades.png) | ![CGPA sheet](screenshots/cgpa.png) |
| **Attendance — dark (2.2)** | **Attendance — light (2.2)** | **Campus ⇄ AUMS (2.2)** |
| ![Attendance dark 2.2](screenshots/final-dark.png) | ![Attendance light 2.2](screenshots/final-light.png) | ![Campus 2.2](screenshots/campus-dark.png) |
| **Course feedback (2.2)** | **Overflow menu (2.2)** | **AUMS sign-in, saved credentials (2.2)** |
| ![Course feedback](screenshots/feedback.png) | ![Overflow menu](screenshots/menu.png) | ![AUMS sign-in](screenshots/logincheck2.png) |

Every 2.2 capture, including the in-app browser passes, is in the [screenshot gallery](screenshots/index.html) (open it locally, or browse the [folder](screenshots/)).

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
- Choose **Default semester** to keep a term selected across restarts and refreshes. Use **Current semester (automatic)** to follow the current term again; saved attendance is kept separately per selected term.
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
- For each semester, enter its SGPA and graded credits or add individual course letter grades/grade points and their credits. Saved AUMS SGPA and registration totals prefill the form, and saved registration courses prefill the course rows (credits, plus the published grade when available). A semester with a published SGPA but no saved registration of its own is weighed with the newest saved registration total and says so on the row. Confirm they match the credits counted toward GPA.
- The calculator weights by graded credits, saves drafts on the phone, and does not change official AUMS results. See the [Amrita B.Tech regulations](https://intranet.cb.amrita.edu/download/DeanEngg/Regulations/BTech-ASE-regulations-2023.pdf) for the grading scale.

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

For 2.0, the in-app browser replaced the WebView on both tabs. On the A059 over USB ADB, GeckoView booted and loaded students.amrita.edu. The page opened on 2025-26 Even Sem, and the app moved itself to the current semester, 2026-27 Odd Sem. **Use attendance** then saved 388 of 419 classes (92.6%), and every course card matched the portal's own table: Leadership from Ramayana 14/16, Advanced Programming 62/68, Database Management System 60/61. The saved numbers were still there after a cold start. The feedback list opens in the same browser with the helper's panel on the page. Not tested: filling a real pending form, because every course on the list already read Completed.

For 2.1, Campus got a second view: tap the Campus title and it switches to AUMS. I signed in to Coimbatore AUMS (aumscb.amrita.edu) in the app browser on the A059. The first try ended on the Play Store page for the official AUMS app, because AUMS sends phone browsers there after sign-in, so the app now asks for the desktop site on that one host and puts its own phone layout on top. Your courses come up as one tile each. The portal only labels them with class IDs like `B.Tech..2025.R.CYS.1.22ADM211`, so the full name comes from your Registration page once you've opened it, or else from Amrita's CYS 2024 curriculum PDF. My two sections of 22ADM211 showed up as two tiles, as they should. Grades with SGPA, the current CGPA, marks, and registered courses with credits show as cards for whichever semester you pick, and that semester is kept on the phone under Campus → AUMS; my semesters 1 and 2 saved and still showed after a cold start. AUMS shows a CGPA of 0.0 until the Registrar publishes it, so the app says "not published yet" instead. The first time you sign in, the app offers to save your username and password. They're encrypted with an Android Keystore key and filled in only on aumscb.amrita.edu, and you still press LOGIN yourself. On the A059 the prompt came up, and after a restart both fields were filled. Calendar "Full details" on a course home used to end in Firefox's "Document Expired" page and now opens as its own page.

Not tested for 2.1: nested Resources folders and file downloads. Every course I could open had an empty Resources folder (40 of them), so those only ran against fake pages in `./browser-test.sh`, served by `test/mock-aums.py`. Also not tried: other campuses, which only get a link to Amrita's AUMS directory, and phones narrower than the A059, which I checked in headless Chromium at 320 and 360 px but not on a device. I didn't recheck the feedback lists or the bus pass for this release.

For the browser helper: `./browser-test.sh` runs eight end-to-end checks in headless Chromium against `test/mock-portal.py`, a local copy of the page shapes the app was written against (userscript and bookmarklet modes, manual final submission, end-of-form OTP, the loop guard, TLP, and a blocked frame). On the phone I ran a whole course in Brave against that mock with real taps, from Send OTP to Finish and back to the list. Not tested: the real portal (its markup may have moved since the block), Firefox with Violentmonkey, and whether students.amrita.edu allows itself to be framed. If it doesn't, the bookmarklet says so and points you to Firefox.

For the redesign, the app kept its native Java structure and its stored data. A debug build was installed side by side on the A059 (`com.ash.attendance.debug`), and the attendance, Campus, AUMS, Feedback, menu and CGPA screens were checked in dark and light mode over USB ADB. The overall ring, the stat row, the course cards, the floating tab bar and the Campus ⇄ AUMS switch all render in both themes. Going back to the browser, the sign-in page shows the saved username and password already filled, so the session keeps working after a cold start. `node test/aums-login.e2e.mjs` covers the sign-in helper: it marks the fields, focuses the first empty one, writes no value, and leaves pages without a form alone. All host suites pass: 353 Java checks across the campus, update, AUMS, login, theme, CGPA and term tests, plus 35 core, 26 records, 27 mobile, 13 records e2e and 8 feedback checks.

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
