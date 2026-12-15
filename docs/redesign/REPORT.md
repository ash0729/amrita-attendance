# Editorial Contrast · Amrita Attendance

The side-by-side debug build passes and its signature verifies. **Release verification remains open.** Two frame-recovery unit tests and three browser scenarios fail on both this revision and the starting revision. No phone, emulator, adb, live account or university data was used.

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
- **Academic dashboard and calculator** retain deadlines, notes, saved work, grade scales, targets, scenarios and estimates. Large text stacks calculator fields and moves the summary into the scrolling content. Dialogs share display headings, control surfaces and selected rows. This includes profile, settings, updates, downloads and browser prompts. Android owns external chooser, installer and permission UI.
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
| Headings | DM Serif Display 34 / 22sp | Same |
| Data and body | System sans 42 / 16 / 15 / 14 / 13 / 12sp, tabular figures | Same |
| Spacing | 4 / 8 / 12 / 16 / 18 / 24dp | Same |
| Shape | Card 18dp, sheet 20dp, control 12dp, tag 8dp, pill 99dp | Same |
| Depth and motion | 1px edge, zero card elevation, 80ms press and 160ms release / entry, decelerate | Same |

[DM Serif Display](https://github.com/google/fonts/tree/main/ofl/dmserifdisplay) ships with its [SIL Open Font License](../../assets/DMSerifDisplay-OFL.txt). Editorial Contrast is the fallback. All nine previous preference IDs still resolve. Several light accents were deepened for text contrast. The phone controls light and dark mode.

## Verification

| Check | Result |
| --- | --- |
| ./gradlew assembleDebug -PattendanceSideBySide | Passed. Debug application ID com.ash.attendance.debug. Android apksigner verified the APK. |
| ./test.sh | All ten Java suites passed, including 436 theme checks. Study and records JavaScript passed. AUMS core passed 33 of 35. |
| Native layout and interaction tests | Three configurations passed, 36 native PNGs. Tests expand and collapse the list, open a course and picker, change course tabs and filter resources. |
| Feedback helper | All 8 passed, including manual completion and 48px controls. The browser-test.sh wrapper then stops at the core failures. |
| Separate local Chromium suites | Login 3/3, records 13/13, study 13/13 and mobile 24/27. Mobile tested widths 320, 360 and 412px. |
| Ownership checks | Compared JavaScript before and after the CSS literal byte for byte. Verified the packaged extension, font and license. No other GeckoView script changed. |

The APK is at `build/outputs/apk/debug/amrita-attendance-debug.apk`. Its SHA-256 is `8d7d83c979ca2b8aa67fb46e025ccf889ccd23ef3882ccf9793b7dc087ee443c`.

The host uses a read-only XDG config directory. The following commands let the Android plugin use the writable debug signing directory. The optional Gradle init script adds Robolectric only for preview runs.

```sh
./test.sh
XDG_CONFIG_HOME="$HOME" ./gradlew assembleDebug -PattendanceSideBySide
XDG_CONFIG_HOME="$HOME" ./gradlew -I docs/redesign/preview.gradle testDebugUnitTest -PattendanceSideBySide
CHROMIUM_BIN=/opt/google/chrome/chrome ./browser-test.sh 9144
```

### Accessibility and screenshots

The palette tests check a minimum 4.5:1 ratio for primary, secondary, status and preset text across native base, card and control surfaces, plus white on fills. The preview traversal checks enabled views with click listeners for 48dp width and height, and checks non-editable text for ellipsis. It cannot certify every Android system control, live page, clipping case or spoken description. Controls expose labels and selection state. Status uses words and counts alongside color. Very narrow layouts keep all four navigation icons and the active label. The press and entry animations check the system animator setting.

All captures use isolated synthetic fixtures. Native images are Android 14 Robolectric native graphics renders at 390 × 844dp or 320 × 720dp at 200% font scale. Dialog PNGs show the dialog window alone. Browser screenshots use the repository's local mock pages and fallback accent. Test records never enter the shipping app.

| Screen | Dark | Light | 200% |
| --- | --- | --- | --- |
| First run offline | [dark](dark-welcome.png) | [light](light-welcome.png) | [large](large-welcome.png) |
| Home | [dark](dark-home.png) | [light](light-home.png) | [large](large-home.png) |
| Campus Hub | [dark](dark-campus.png) | [light](light-campus.png) | [large](large-campus.png) |
| AUMS | [dark](dark-aums.png) | [light](light-aums.png) | [large](large-aums.png) |
| More | [dark](dark-more.png) | [light](light-more.png) | [large](large-more.png) |
| Course Details | [dark](dark-course.png) | [light](light-course.png) | [large](large-course.png) |
| Verify Title | [dark](dark-picker.png) | [light](light-picker.png) | [large](large-picker.png) |
| Notes & Resources | [dark](dark-resources.png) | [light](light-resources.png) | [large](large-resources.png) |
| Academics | [dark](dark-academics.png) | [light](light-academics.png) | [large](large-academics.png) |
| CGPA calculator | [dark](dark-calculator.png) | [light](light-calculator.png) | [large](large-calculator.png) |
| Theme picker | [dark](dark-themes.png) | [light](light-themes.png) | [large](large-themes.png) |
| Notifications | [dark](dark-alerts.png) | [light](light-alerts.png) | [large](large-alerts.png) |

Browser captures include [dark courses](courses-dark-360.png), [light courses](courses-360.png), [resources](resources-360.png) and [feedback](feedback.png).

### Open issues and handoff

- Starting revision 39ac739 reproduced core failures 22 and 24 and mobile failures 20, 23 and 26 in an isolated archive. The core tests expect immediate reload without the current liveness evidence. The mobile scenarios cover restoring inline frame height, sizing Sakai content and recovering an unreadable frame. The stability owner should reconcile the mock liveness and timing assumptions with the current bridge and review frame restoration. No recovery behavior or failing assertions were changed.
- The current store exposes one published CGPA, no reliable programme or full student name, and no remote file sizes in the native study snapshot. Semester deltas, programme labels and remote sizes are omitted. A future bridge could expose stable course-to-term identifiers and verified file sizes. Attendance and enrollment are not automatically joined by code. No eligibility, notice or attendance values are fabricated.
- A live device still needs TalkBack traversal, keyboard and switch focus, 200% scaling with the keyboard open, landscape and split screen, system animation removal, system bars and launcher masks. Check real sign-in and expiry, account switching, term refresh, actual AUMS course titles, offline restart, downloads and sharing, both feedback flows, notifications, upgrade prompts and installer return. Hardware-backed sign-in, live portal behavior and Android instrumentation remain unverified.
- The worktree stayed on feature/editorial-redesign. The sandbox denied access to its linked Git index and approval requests failed. The files remain in place. The commit series was created in an isolated Git database inside this worktree and exported to `build/editorial-redesign.bundle` based on 39ac739. The checked-out branch reference has not advanced. Nothing was pushed.
