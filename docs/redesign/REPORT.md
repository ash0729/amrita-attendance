# Editorial Contrast · Amrita Attendance

## Round 2

The side-by-side debug build, host tests, six Chromium suites and four native preview configurations passed. The earlier frame-recovery failures are resolved on the merged stability baseline. All captures use synthetic fixtures. No phone, adb, emulator or live account was used.

- **Course Details** now occupies the activity viewport. The unboxed Back arrow and system Back return to the originating tab or Academics. A course code and known credits share the top bar when they fit. The title and saved semester sit above underlined tabs. On narrow screens at large font sizes, all three tabs stack so each label remains readable. The attendance view shows saved materials when available. Course Info groups faculty, registration, grades and marks by source. Open in AUMS uses the course URL when available and otherwise opens the AUMS landing page.
- **Notes & Resources** and **Academics** use the same page navigation. Filters wrap to fit. Each material has a type icon, title, kind or file extension, and a 48dp action. Tap a row for its full description, source and available actions. Long-press a personal item to edit it directly. Returning from the portal reloads saved records and restores the scroll offset.
- **Verify Title** keeps the native list, with a short heading, accent selection and check. Preview tests choose a title and verify the profile-local preference. The course code remains on the underlying page.
- **Hierarchy and input** use serif page titles and hero figures, sans section and dialog headings, shared card spacing, pill filters and consistent touch feedback. At 200% the main title receives its own line below the actions and Campus tiles stack. A haptic is requested only for a user switching bottom tabs. Page entry uses the shared 160ms easing and checks the system animation setting.
- **Refresh** uses AndroidX SwipeRefreshLayout on Home. The toolbar offers the same action. Cached attendance remains visible during a request. The first fetch reserves a hero and four rows. Update from portal still opens the manual browser flow. Campus, AUMS and Feedback open websites and have no in-place fetch. Their browser controls remain explicit.
- **Portal** changes are confined to the CSS literal in aums-mobile.js and native toolbar/menu styling. Portal section headings use sans, and button transitions respect reduced motion. Browser navigation, session handling and recovery code are unchanged.

| Home | Campus Hub | AUMS |
| --- | --- | --- |
| ![Dark Home with attendance summary and courses](dark-home.png) | ![Campus tools and saved sections](dark-campus.png) | ![Published CGPA and academic shortcuts](dark-aums.png) |

| Course Details | Verify Title | Notes & Resources |
| --- | --- | --- |
| ![Attendance tab](light-course.png) | ![Selected title and check](light-picker.png) | ![File and personal note](light-resources.png) |

## Screen audit

- **Home** uses the local time, optional profile nickname, selected term and relative cache age. The progress marker follows the saved target. Counts use the portal's reported absence count and credit duty leave as before. The target badge describes the student's setting, without claiming university eligibility. Four course rows open details. View all expands the list. A missing denominator shows a dash. First use, offline cache, fetching, refresh failure, sign-in and terms without classes have distinct copy.
- **Campus Hub** opens the portal and provides six working shortcuts for attendance, hostel and passes, saved pages, offline files, academics and feedback. Saved day and month views, legacy import review, hostel history, leave requests and generic tables remain available below. No unsupported services or unread indicators were added.
- **AUMS** shows the last published CGPA and its timestamp when present, plus the estimator. Students can open attendance, history, grades, profile, study materials, dashboard, catalog, Coimbatore AUMS, other campuses and an external browser. The existing clear-records and forget-sign-in controls remain. Registration and grade rows open the matching semester course.
- **Course Details** includes a back control, code, title, known credits, attendance, information and resources. Attendance rows retain faculty information. AUMS rows retain marks and registration details. Related records stay labeled by source. Verify Title uses original, saved and bundled catalog choices. Changes are private to the local profile and course identity. Browser title choices remain separate.
- **Notes & Resources** filters saved items by kind, title, extension and URL. Filters can overlap. Course views include assignments and personal editing. A site keeps its own items. Other course views can surface same-code materials with their source. AUMS downloads use the existing browser flow. Offline files still list verified saved document sizes and support open, share, remove and delete.
- **More** provides the profile switcher, both feedback flows, calculator, offline files, theme picker, notification settings and updater. Back from Feedback returns to More. The feedback helper and both generated bookmarklets use the new palette. Rating, OTP and submission behavior are unchanged.
- **Academic dashboard and calculator** retain deadlines, notes, saved work, grade scales, targets, scenarios and estimates. Large text stacks calculator fields and moves the summary into the scrolling content. Dialogs share sans headings, control surfaces and selected rows. This includes profile, settings, updates, downloads and browser prompts. Android owns external chooser, installer and permission UI.
- **Browser** has larger toolbar controls, flexible action heights and styled menus. BrowserActivity navigation and session handling are unchanged. Only the CSS template in aums-mobile.js changed under browser/geckoview. The existing theme message supplies the preset accent. The removable stylesheet covers the phone layout, course grid, search, semester controls, native title select, resources, records and expiry surfaces. The portal uses a local serif fallback.
- **Identity** uses an original open register and tick launcher mark. No campus photography, official seal or crest is bundled. More identifies the app as independent.

## Design tokens

ThemeColors owns the native palette and presets. Glass owns the native type, spacing, shape and motion roles. Launch XML, the constrained portal stylesheet and the standalone feedback helper mirror the necessary values. These copies are not generated automatically.

| Role | Dark | Light |
| --- | --- | --- |
| Base | #0B0B0C | #FAF9F7 |
| Card / sheet | #19181A | #FFFFFF |
| Control | #252326 | #F3F0EF |
| Edge | #403B40 | #DED9D8 |
| Ink / secondary | #FAF9F7 / #C0B9BE | #19171A / #5F585C |
| Editorial fill / on fill | #8E1F3D / #FFFFFF | #8E1F3D / #FFFFFF |
| Accent text | #FFA4B8 | #8E1F3D |
| Good / caution / shortage | #78DEAD / #FFCC76 / #FF9393 | #11633F / #824600 / #A41F32 |
| Page titles and hero type | DM Serif Display 34 / 26sp titles, 22sp hero headings, 42sp hero figures | Same |
| Section and dialog headings | System sans bold 18sp | Same |
| Data and body | System sans 16 / 15 / 14 / 13 / 12sp, tabular figures | Same |
| Spacing | 2 / 4 / 6 / 8 / 12 / 16 / 18 / 24dp | Same |
| Shape | Card 18dp, sheet 20dp, control 12dp, tag 8dp, pill 99dp | Same |
| Depth and motion | 1px edge, zero card elevation, 80ms press and 160ms release / entry, 4dp translation, decelerate | Same |

[DM Serif Display](https://github.com/google/fonts/tree/main/ofl/dmserifdisplay) ships with its [SIL Open Font License](../../assets/DMSerifDisplay-OFL.txt). Editorial Contrast is the fallback. All nine previous preference IDs still resolve. Several light accents were deepened for text contrast. The phone controls light and dark mode.

## Verification

| Check | Result |
| --- | --- |
| ./gradlew assembleDebug -PattendanceSideBySide | Passed. Debug application ID com.ash.attendance.debug. Android apksigner verified the APK. |
| ./test.sh | All ten Java suites passed, including 436 theme checks. Study, records and all 37 AUMS core checks passed. |
| Native layout and interaction tests | Four configurations passed, 64 native PNGs. Covers course expansion, Back, picker selection and height, filters, note details, offline refresh and registration credits. |
| Chromium browser-test.sh | Feedback 8/8, core 37/37, login 3/3, mobile 36/36, records 13/13 and study 13/13. |
| Ownership checks | Compared JavaScript outside the CSS literal byte for byte. Verified the packaged extension, font and license. No other GeckoView script changed. |

The APK is at `build/outputs/apk/debug/amrita-attendance-debug.apk`. Its SHA-256 is `8767256fdb4ab770f9e88ab593f84f89a1f903ab420b98963d9fd18a656937d1`.

The host uses a read-only XDG config directory. The following commands let the Android plugin use the writable debug signing directory. The optional Gradle init script adds Robolectric only for preview runs.

```sh
./test.sh
XDG_CONFIG_HOME="$HOME" ./gradlew assembleDebug -PattendanceSideBySide
XDG_CONFIG_HOME="$HOME" ./gradlew -I docs/redesign/preview.gradle testDebugUnitTest -PattendanceSideBySide
mkdir -p build/r2browser
AFH_SCREENSHOT="$PWD/build/r2browser/feedback.png" TMPDIR="$PWD/build/r2browser" CHROMIUM_BIN=/usr/bin/google-chrome-stable ./browser-test.sh 9164
```

### Accessibility and screenshots

The palette tests check a minimum 4.5:1 ratio for primary, secondary, status and preset text across native base, card and control surfaces, plus white on fills. The gesture test dispatches touch events and advances the indicator animation explicitly because offscreen draws share one drawing time. The preview traversal checks enabled views with click listeners for 48dp width and height, and checks non-editable text for ellipsis. It cannot certify every Android system control, live page, clipping case or spoken description. Controls expose labels and selection state. Status uses words and counts alongside color. Very narrow layouts keep all four navigation icons and the active label. The press and entry animations check the system animator setting.

All captures use isolated synthetic fixtures. Native images are Android 14 Robolectric native graphics renders at 390 × 844dp dark and light, plus 320 × 720dp light at normal size and dark at 200% font scale. Dialog PNGs show the dialog window alone. Browser screenshots use the repository's local mock pages and fallback accent. Test records never enter the shipping app.

| Screen | Dark | Light | 320dp | 200% |
| --- | --- | --- | --- | --- |
| First run offline | [dark](dark-welcome.png) | [light](light-welcome.png) | [compact](compact-welcome.png) | [large](large-welcome.png) |
| First fetch | [dark](dark-loading.png) | [light](light-loading.png) | [compact](compact-loading.png) | [large](large-loading.png) |
| Home | [dark](dark-home.png) | [light](light-home.png) | [compact](compact-home.png) | [large](large-home.png) |
| Campus Hub | [dark](dark-campus.png) | [light](light-campus.png) | [compact](compact-campus.png) | [large](large-campus.png) |
| AUMS | [dark](dark-aums.png) | [light](light-aums.png) | [compact](compact-aums.png) | [large](large-aums.png) |
| More | [dark](dark-more.png) | [light](light-more.png) | [compact](compact-more.png) | [large](large-more.png) |
| Course attendance | [dark](dark-course.png) | [light](light-course.png) | [compact](compact-course.png) | [large](large-course.png) |
| Course Info | [dark](dark-course-info.png) | [light](light-course-info.png) | [compact](compact-course-info.png) | [large](large-course-info.png) |
| Course resources | [dark](dark-course-resources.png) | [light](light-course-resources.png) | [compact](compact-course-resources.png) | [large](large-course-resources.png) |
| Registration and credits | [dark](dark-record.png) | [light](light-record.png) | [compact](compact-record.png) | [large](large-record.png) |
| Verify Title | [dark](dark-picker.png) | [light](light-picker.png) | [compact](compact-picker.png) | [large](large-picker.png) |
| Notes & Resources | [dark](dark-resources.png) | [light](light-resources.png) | [compact](compact-resources.png) | [large](large-resources.png) |
| Academics | [dark](dark-academics.png) | [light](light-academics.png) | [compact](compact-academics.png) | [large](large-academics.png) |
| CGPA calculator | [dark](dark-calculator.png) | [light](light-calculator.png) | [compact](compact-calculator.png) | [large](large-calculator.png) |
| Theme picker | [dark](dark-themes.png) | [light](light-themes.png) | [compact](compact-themes.png) | [large](large-themes.png) |
| Notifications | [dark](dark-alerts.png) | [light](light-alerts.png) | [compact](compact-alerts.png) | [large](large-alerts.png) |

Browser captures include [dark courses](courses-dark-360.png), [light courses](courses-360.png), [resources](resources-360.png) and [feedback](feedback.png).

### Open issues and handoff

- The current store exposes one published CGPA, no reliable programme or full student name, and no remote file sizes in the native study snapshot. Semester deltas, programme labels and remote sizes are omitted. A future bridge could expose stable course-to-term identifiers and verified file sizes. Attendance and enrollment are not automatically joined by code. No eligibility, notice or attendance values are fabricated.
- A live device still needs TalkBack traversal, keyboard and switch focus, 200% scaling with the keyboard open, landscape and split screen, system animation removal, system bars and launcher masks. Check real sign-in and expiry, account switching, term refresh, actual AUMS course titles, offline restart, downloads and sharing, both feedback flows, notifications, upgrade prompts and installer return. Hardware-backed sign-in, live portal behavior and Android instrumentation remain unverified.
- Round 2 began at `b77b41f` on `feature/editorial-redesign`. The shared object store was writable, but the linked worktree index was mounted read-only. Approval requests failed. Commits were preserved at `refs/redesign/round2` with an alternate index under `build/round2.git` and exported to `build/editorial-round2.bundle`. The checked-out files contain the changes. The checked-out ref was left at the baseline to avoid staging reverse changes against the read-only index. Nothing was pushed.

## Round 3

Home rows, attendance heroes, target labels, Campus summaries, academic alerts in the dashboard and browser download progress now show percentages to one decimal place. [Campus Hub](dark-campus.png) quotes “Use this page”. Semester captions use the short year range and season across Home, Campus, AUMS, [Course Info](dark-course-info.png), the calculator and browser import action. Original labels still drive storage, term matching and course identity.

Empty libraries hide filters. An empty course explains what can be saved immediately above “Add to this course”. Filters stay accessible when only the current filter has no matches. See [dark](dark-empty-resources.png), [light](light-empty-resources.png), [compact](compact-empty-resources.png) and [200%](large-empty-resources.png) captures.

### Saved theme checks

Each test starts the activity with the preset already saved. The hero and selected bottom navigation use white on a solid fill in both modes. The selected course tab uses the mode-specific foreground on the page background. Ratios below are calculated from the opaque palette values and rounded to two decimals. The minimum required for text is 4.5 to 1.

| Preset | Hero and navigation | Light tab | Dark tab | Web fill with white | Course renders |
| --- | ---: | ---: | ---: | ---: | --- |
| Editorial Contrast | 8.70 | 8.27 | 10.54 | 8.70 | [light](preset-day-editorial.png) · [dark](preset-night-editorial.png) |
| Classic | 6.70 | 6.37 | 9.72 | 7.02 | [light](preset-day-classic.png) · [dark](preset-night-classic.png) |
| Amrita crimson | 7.70 | 7.32 | 7.24 | 7.70 | [light](preset-day-crimson.png) · [dark](preset-night-crimson.png) |
| Blue | 7.14 | 6.78 | 7.49 | 7.14 | [light](preset-day-blue.png) · [dark](preset-night-blue.png) |
| Orange | 6.83 | 6.49 | 9.72 | 6.83 | [light](preset-day-orange.png) · [dark](preset-night-orange.png) |
| Green | 7.15 | 6.79 | 10.22 | 7.07 | [light](preset-day-green.png) · [dark](preset-night-green.png) |
| Purple | 6.48 | 6.16 | 7.76 | 6.48 | [light](preset-day-purple.png) · [dark](preset-night-purple.png) |
| Teal | 7.21 | 6.85 | 10.57 | 7.21 | [light](preset-day-teal.png) · [dark](preset-night-teal.png) |
| Pink | 7.05 | 6.70 | 7.56 | 7.05 | [light](preset-day-pink.png) · [dark](preset-night-pink.png) |
| Graphite | 10.54 | 10.02 | 12.35 | 10.54 | [light](preset-day-graphite.png) · [dark](preset-night-graphite.png) |

### Round 3 verification and handoff

- `./test.sh` passed all ten Java suites and the JavaScript checks. Chromium passed feedback 8/8, core 37/37, login 3/3, mobile 36/36, records 13/13 and study 13/13 on port 9176.
- All six Robolectric tests passed with 88 native renders. Four screen configurations cover empty and filtered lists, adding an item, saved site terms and the existing interaction checks. Two preset sweeps check the actual hero, navigation, selected chip and course tab colors. Existing tokens passed without changing saved preferences.
- The side-by-side debug build passed and apksigner verified it. APK SHA-256 is `97fe5a8b48fe66d7bf240f0dfb90e0d63b21a4de0d7a5e82336ea39bb87b91fb`.
- Browser record cards show exam scores and GPAs. They do not calculate attendance percentages. Original portal tables retain their source values. If those need rounding too, the portal script owner would need to format the displayed cells separately from captured data. GeckoView scripts and browser navigation and session logic are unchanged.
- No adb or device use. Verify a real upgrade with Green saved, TalkBack, live portal pages and semester switching on the phone.
- The linked index was read-only and elevation failed. The worktree remains on `feature/editorial-redesign` at `ac431cd`. The commits are in `build/editorial-round3.bundle` at `refs/redesign/round3`. Nothing was pushed.
