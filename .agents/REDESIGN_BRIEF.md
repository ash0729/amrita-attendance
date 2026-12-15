# Redesign brief — "Editorial Contrast" (owner: GPT-6.3 Astra / Codex)

The user's words, which set the bar: the UI must be so consistent and so good that the official Amrita app looks
bad next to it; anyone who sees it should want to install it because it is so useful on a phone. No rough edges,
no mistakes. Treat this as the flagship release, not a reskin.

## Target look (from the user's concept board "Style 5 — Editorial Contrast")
- Palette: accent wine/crimson #8E1F3D, surface off-white #FAF9F7, base near-black #0B0B0C. Dark theme is the
  primary showcase; a light theme using the same system must be equally polished (the app already has themes —
  keep the user's theme choice working, make Editorial Contrast the default).
- Typography: large editorial serif display titles (e.g. "AUMS", "Campus Hub", "Course Details", "Notes &
  Resources"), clean sans for body/data. Strong hierarchy, generous spacing, high readability. Bundle an OFL font
  (e.g. a serif display face + the existing sans) — no unlicensed fonts.
- Surfaces: dark cards with subtle 1px borders, 16–20dp radius, no glow; one accent-filled hero card per screen
  (e.g. "OVERALL ATTENDANCE 92.4%" with an "Eligible" pill, progress bar, Present/Absent/Total row).
- Bottom navigation: Home · Campus · AUMS · More, selected item as an accent-filled rounded pill with icon+label.
- Screens on the board:
  1. Attendance dashboard (Home): greeting + name/programme/semester (from real data only), hero attendance card,
     "My Courses" list rows (name, code, % in green/amber/red, chevron), "View All".
  2. Campus Hub: serif title, subtitle, 2-column tile grid with line icons (Timetable, Mess, Transport,
     Placements, Clubs, Notices with an unread dot) — only tiles that map to features the app really has or links
     it really opens.
  3. AUMS overview: CGPA card (with change vs last semester when computable), list rows: Current Semester,
     Academic History, Grades & Results, Profile & Program, each with icon, subtitle and chevron.
  4. Course Details: back arrow, code + serif course name + credits pill, segmented tabs (Attendance / Course Info /
     Resources), attendance card with progress, and a "Verify Title" selector rendered as a clean native picker
     (selected row highlighted in accent with a check).
  5. Notes & Resources: filter chips (All / Notes / Slides / Labs / Links), file rows with type icon, size, download
     button.
- Optional atmospheric header imagery (campus-building photo in the concept): only use an image you are licensed
  to ship (own photo / CC0); otherwise use a tasteful abstract treatment. Do NOT use Amrita's official logo, crest,
  or trademarks, and do not make the app look like an official university product. The app name "Amrita
  Attendance" stays; the app icon must be original.

## Hard rules
- Real data only. The concept board's sample values (Arjun, 92.4%, CSE244, 8.76...) are placeholders: never
  hardcode academic data, names or numbers. Empty and loading states must be designed too (first run, no data,
  cached data shown with "Updated 3 h ago", offline, signed out, error).
- Keep every existing feature working (attendance, AUMS records, CGPA calculator/estimate, academic dashboard,
  feedback, campus portal, downloads, updater, themes). Do not remove features to simplify.
- Accessibility: TalkBack labels, 48dp touch targets, contrast >= 4.5:1 for text, font scaling to 200% without
  clipping, no colour-only meaning.
- Motion: subtle, consistent (shared durations/easing), respects "remove animations".
- Consistency: one design-token source (colours, type scale, spacing, radii, elevation) used by every screen and
  dialog; no one-off colours or sizes. Audit every screen and dialog (Glass*, dialogs, CgpaDialog, AcademicDashboard,
  CampusTab, MainActivity tabs, BrowserActivity toolbar, settings, update prompts) — nothing left in the old style.
- The in-portal AUMS phone layout (browser/geckoview/aums-mobile.js) should match the same system. You may edit
  ONLY its `const CSS = \`...\`` block (and colours sent through the existing aumsTheme accent message). Everything
  else in browser/geckoview/*.js, and the navigation/session logic in BrowserActivity.java, is owned by Claude
  (stability work in branch fix/aums-stability) — do not change it; propose changes in your report instead.

## Working rules
- Work only in this worktree: /home/sai/Work/amrita-redesign (branch feature/editorial-redesign). Commit in small,
  well-described commits. Do not push. Do not touch other worktrees.
- Do NOT use adb or the phone: Claude currently controls the device. Verify with ./test.sh, unit tests, and
  `./gradlew assembleDebug -PattendanceSideBySide`; render screens offscreen where possible (e.g. Robolectric-free
  layout snapshots, or an emulator if one is available locally) and save screenshots under docs/redesign/.
- At the end write docs/redesign/REPORT.md: what changed per screen, token table, screenshots, accessibility
  checks, anything not done, and a list of what needs on-device verification.

## Round 2 — critique from Claude (Opus 5.5) after reviewing docs/redesign renders

Branch now includes the latest stability work (merged fix/aums-stability; all suites green: ./test.sh, and
`CHROMIUM_BIN=/usr/bin/google-chrome-stable ./browser-test.sh <port>` → feedback 8/8, core 37/37, login 3/3,
mobile 36/36, records 13/13, study 13/13). Keep them green. Same ownership rules as before.

The bar is still "the official app looks bad next to this". Fix these, then do your own pixel-level audit:
1. Course Details is a dialog (Close / Open AUMS at the bottom, large dead area, back arrow boxed on its own row beside
   the code). Make it a real full-screen page like the concept: top bar with back arrow, code + credits pill, serif
   course title, programme/semester line, underline-style tabs (Attendance / Course Info / Resources), content that
   fills the screen; "Open in AUMS" as a secondary action in context, not a dialog button. System Back = back.
2. Notes & Resources: compact list rows like the concept — type icon, title, "PDF · 2.4 MB" (only when the size is
   known; otherwise kind only), trailing download/open icon button (48dp target). Move Edit into a row overflow or
   long-press. No stacked full-width buttons per item.
3. Type scale: serif only for screen titles and hero numbers/headers; section labels ("Class attendance · …",
   "Hostel and passes") should use a smaller, consistent section-header style. Check every screen for consistent
   heading levels.
4. Verify Title picker: keep the native picker, but the heading must not wrap awkwardly at normal font size; rows
   48dp+, selected row accent with check exactly like the concept.
5. Every list row, card, chip and button: same radii, paddings and press states from the tokens; no one-offs.
6. Smooth screen transitions (shared durations), no layout jumps when data arrives (reserve space / skeletons),
   pull-to-refresh where a refresh exists, haptics only where meaningful.
7. Re-render all screenshots (dark, light, 200%) and update docs/redesign/REPORT.md with a "Round 2" section.
Commit as you go (git now works: the shared .git directory is writable for you). Do not use adb or the phone.

## Round 3 — findings from Claude's check on the physical phone with real data (Editorial Contrast, dark)

Round 2 looks very good on device: full-screen course page, underline tabs, native picker, Back returns Home. Fix these
remaining inconsistencies, then re-check every screen for the same class of mistake:
1. Percent precision differs: Home course rows show "100.00%", the hero and course page show "100.0%" / "96.5%".
   Use one format everywhere (one decimal), including Campus/AUMS lists and the browser cards.
2. Campus Hub hero copy "Tap Use this page in the browser to keep a copy here." — the button name must be quoted
   (“Use this page”), consistent with the empty-state copy below it.
3. Course Info "Course sites · 2026-2027 Even Semester" vs "2026-27 Even Sem" elsewhere: show terms in one format
   in native UI (keep the portal's own text only where it is quoted as the source).
4. Resources empty state: "Add to this course" sits above the filter chips with no context; put the add action after
   the empty-state text (or as a trailing icon in the section header) and do not show filter chips when there are no items.
5. Users upgrading keep their old theme preference (this phone kept "Green"). Keep their choice, but make sure every
   preset (Classic … Graphite) renders the new screens with correct contrast — check the hero cards and selected tabs.
Same rules: keep all suites green, commit with git (if the index is blocked, a bundle again), update REPORT.md "Round 3".
