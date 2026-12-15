# AUMS stability verification report

Branch `fix/aums-stability` (base `integration/amrita-2.3`, the installed 2.3 debug build). Device: Nothing A059
(Android, arm64) over ADB, the user's own authorized AUMS account, debug package `com.ash.attendance.debug` installed
with `adb install -r` (data kept). The primary app `com.ash.attendance` was not touched. Date: 2026-12-15.

All measurements come from a debug-only trace (`AumsTrace` logcat tag from `AumsTrace.java`, `[aamx]` console lines
from `aums-mobile.js`). The trace records host and path only. Sakai's per-user `/~id` path segment is redacted. It
records no query strings, cookies, form data, credentials or page text. Release builds are not debuggable and write
nothing. Device screenshots contain the student's real records, so they stay outside the repository. Synthetic e2e
fixtures cover the same states.

## Results

| # | Original symptom | Confirmed root cause | Fix | Before | After | Evidence | Status |
|---|---|---|---|---|---|---|---|
| 1 | ~5 s "reload" after AUMS sign-in | `guardFrames` treated any unreadable iframe as "Document Expired". AUMS JSPs and Sakai `/portal` set `document.domain = "amrita.edu"`, but the Sakai container `/index.jsp` does not, so it cannot read its live portal child. Result: the whole Sakai portal reloaded ~2 s after sign-in, then every 15 s, up to 3 times. | The parent pings an unreadable frame with a probe id. It reloads only when no matching `alive` reply arrives within 2.5 s. Error pages run no content scripts, so they never reply. | 3 cold sign-ins: course list built at +1.9 s, then **thrown away and rebuilt at +3.6 s, +18.7 s, +33.8 s** (4 Sakai portal loads in 40 s, 3 automatic); 1 UA-switch reload; 51–60 frame-height writes | 3 cold sign-ins: course list built once at +1.8–2.1 s; **1 Sakai load, 0 automatic reloads, 0 UA-switch reloads**, 3 frame-height writes | trace runs; e2e "Live Sakai frame unreadable by its parent is never reloaded" (fails on 2.3) | PASS |
| 2 | Verify Title dropdown expands, collapses, flickers, moves | `sizeFrames()` set each nested iframe to its child's `scrollHeight`. Sakai's `.Mrphs-pagebody` is `min-height:100vh` and the document is 20 px taller than its viewport. AUMS's own script also sets `style.height` to content height, overwriting ours. So every frame grew ~20 px per pass without end (`Iframe1` 21,862 → 29,040 px in 9 s). The modal `<dialog>` is centred in that ever-taller frame viewport, so it slid off-screen within ~1 s. | Frames fill their own document's viewport via stylesheet `!important` rules (AUMS's inline writes cannot override them). JS only passes the frame's top offset. The innermost page scrolls itself. Saving a title replaces only that tile. | dialog off-screen within ~1 s; heights growing ~860 px/s | dialog unchanged for 30 s (12 samples); native picker unchanged 6 s; title saved, still there after force-stop + new sign-in | device screenshots; e2e "Frames never grow", "Verify title dialog stays put" (frames test fails on 2.3) | PASS |
| 3 | Course pages reload, sometimes repeatedly | (a) Same as #1: the 15 s Sakai reloads sent the user back to the course list. (b) The **Courses** bar button could never reach the Sakai frame (`document.domain` split), so it always reset `#maincontentframe` and re-ran the 7-hop AUMS→CAS→Sakai sign-in chain. | #1. Courses sends `home` to the live Sakai frame, which clicks its own workspace link (or scrolls to top if already there). A Sakai page still loading picks up the request from sessionStorage. AUMS home reloads only when Grades/Marks/Registration replaced Sakai. | Courses → full frame-tree reload | Courses → 1 Sakai navigation; course, section, folder = 1 navigation each (folder expand = Sakai's own POST + redirect) | device trace (Test C) | PASS |
| 4 | Constant background refreshing | A 1 s `setInterval(run)` in every frame (8 frames), re-measuring and resizing frames each tick, plus #1. No native background job touches the AUMS browser session; the Attendance refresh uses its own hidden session on students.amrita.edu. | Polling removed; `run()` driven by DOM changes, frame loads, resize and storage. A frame's height is written only when it changes. | 10–13 `run()` per frame per 10 s; continuous height writes | 2–5 during load, 0 when idle; each frame fitted once | trace `runs/10s` | PASS |

### Additional defects found and fixed

| Defect | Cause | Fix | Status |
|---|---|---|---|
| Back past the AUMS home showed a blank page | Back replayed the CAS sign-in POST entry | Purge session history after the signed-in AUMS page loads successfully (bound to that session, via last committed location) | PASS (device: course → list → close browser, 0 CAS loads) |
| First AUMS load was denied and re-sent | New sessions start with the Chrome UA; `onLoadRequest` switched UA and reloaded | Set the UA for the URL before the first load (also for pop-ups) | PASS (0 `uaSwitchReload`) |
| Course card heading said "Course" | Sakai truncates the site header text | Read the class id from the site's menu entry whose `title` parses | PASS (device: "System Security · 24CYS213 · R.CYS.1") |
| Course list could show a wrong title/code | First link of a site entry may be a decoy ("Add to favorites") | Prefer the link whose title is a class id | PASS (e2e) |
| Tool chip "Help Opens in a new window" | Screen-reader text included in the label | Strip `.sr-only` / `.skip` text | PASS (device) |
| Desktop AUMS/Sakai header flashed after sign-in | Phone CSS arrived at `document_idle` | `aums-early.js` at `document_start` hides that chrome (skipped in Original layout) | PASS (build); visual check (device screen recording: no desktop header frame; a brief unstyled Sakai page remains, see limits) |
| Search text and list scroll lost after opening a course | Not persisted | sessionStorage; scroll restored after Back once the list is complete | PASS (e2e) |
| Fitted frames with `scrolling="no"` | AUMS markup | Set `auto` while fitted, restored on teardown | PASS (device swipe on Sakai home and Grades) |
| Review findings (pending-Courses timer overriding Grades, stale `alive` replies, 240 px floor clipping, search/filter consistency, listener accumulation) | See commit a0b8ad4 | Fixed | PASS (unit/e2e) |

## Physical device tests

| Test | Result | Notes |
|---|---|---|
| A Login performance | PASS | Tap LOGIN → AUMS page loaded: before 1.87/1.92/2.25 s, after 1.98/2.16/1.86 s (server redirect chain, unchanged). Tap → course list usable *and stays*: before ~33.8 s (last automatic rebuild), after 1.8–2.1 s. Automatic Sakai reloads in the first 40 s: before 3/3/3, after 0/0/0. |
| B Verify Title | PASS | 30 s open, picker stable, saved, persisted after force-stop |
| C Course navigation | PASS | Course, Resources, folder, Back, Courses, Grades, semester select, Courses: one necessary navigation each |
| D Rapid interaction | PASS | 11 rapid taps + 4 Backs: 0 crashes, 0 guard reloads, final screen = last action. Found the Back→CAS blank page (fixed) and the still-loading Courses case (fixed). |
| E Background sync during interaction | PASS (by construction) / PARTIAL | No background job reloads the page any more; the only automatic reloader (frame guard) is now silent for live pages, verified over 35 s idle and the long run. The app has no separate AUMS background sync to trigger. |
| F Long duration (11 min) | PASS | 11 min signed in with navigation at min 1, 2, 4, 5, 7, 8 (course, tool, My Workspace, Grades, Courses, course). 0 guard reloads, 0 crashes, 0 aamx JS errors, 1 Sakai sign-in load (the initial one), 2 frame fits (after Courses from Grades). Total PSS across all app processes 855 MB → 820 MB (no growth); CPU 0% idle, 21–25% only during navigation. |
| G Network and lifecycle | PARTIAL | Offline while opening a course: Gecko error page in the frame, no crash. **Found a bug**: the frame stayed on the error page after reconnect (stale "alive"); fixed in 0dd59bf, after which the rate-limited retry (15 s apart, max 3) restored the course list on reconnect with no user action. Background 60 s → return via launcher: same page, 0 loads. Force stop → fresh sign-in: Verify Title choice kept. Slow network and expired session: covered by mock e2e (1.5 s delayed Sakai; session expiry message + recovery), not reproducible on the live portal. Wi-Fi and mobile data restored to on/on. |
| Rotation | PASS | Portrait → landscape mid-session: one refit, no reload, no activity restart |

## Automated tests

`./test.sh`: all Java suites and node unit tests pass (aums-core 37/37). `./browser-test.sh`: feedback helper 8/8,
aums-core 37/37, login 3/3, aums-mobile e2e 36/36, records 13/13, study 13/13. The two root-cause regression tests
fail on `integration/amrita-2.3`. The frames test fails with heights growing about 120 px/s. In the reload test, `/portal`
is requested twice within 1 s.

## Not done / limits

- Cache-first native course browsing (section 6 of the request) is not implemented in this branch. AUMS course pages are
  server-rendered Sakai inside GeckoView. The app already caches records, courses, assignments and resources natively
  (Academic dashboard, Saved records, aums-study). The redesign branch builds native Course Details and Notes &
  Resources screens on that cache. Opening a course still loads the live Sakai page.
- About 2 s of the sign-in time is the university's own redirect chain (CAS → AUMS → ChangePassword → MultiLocation →
  Sakai login → CAS → Sakai). The app cannot shorten it without bypassing authentication, which it must not do.
- Sakai's own Back history across frames is GeckoView's joint session history. Back from an expanded Resources folder
  can step through Sakai's post/redirect entries.
- While a Sakai page loads, it shows in Sakai's own white styling for a fraction of a second before the phone styles
  apply (the early script hides only the desktop header). Making the whole style available at document start is the
  proper fix and is not done here.
- If offline for longer than the 3 automatic retries (~45 s), the frame keeps the error page until the user taps
  Courses or reload.
- If the Sakai workspace link's navigation itself fails after it acknowledged Courses, no fallback fires. The next Courses tap
  then falls back correctly.

## Models and commits

| Model | Verified available | Role |
|---|---|---|
| Claude Opus 5.5 (this session) | yes | Reproduction on the phone, instrumentation, root causes, all stability fixes, device tests A–G, report |
| Claude Sonnet (subagent) | yes | Regression tests: aums-core unit tests, mock AUMS modes, 36 e2e scenarios (commit 4c64b08, co-authored) |
| GPT-6.3 Astra (Codex CLI 0.175.0) | yes (`codex exec -m gpt-6.3-astra`) | Independent read-only review (11 findings, fixed in a0b8ad4); Editorial Contrast redesign on `feature/editorial-redesign` |

Commits on `fix/aums-stability`: 39ac739, 2e3100a, 4c64b08, a0b8ad4, 0dd59bf (+ this report). Nothing was pushed.
