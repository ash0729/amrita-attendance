All paths relative to repository or src/com/ash/attendance. Read PLAN and TASKS before work.
ID | Work | Agent/model requested | Files | Depends | Acceptance | Status | Tests | Reviewer | Commit
A1 | Architecture and persistence audit | Claude Code opus | MainActivity, AttendanceTerm, AttendanceRefresh, AumsStore | none | cite defects and fixes | COMPLETE | trace restore and refresh | Astra | e32fb61 (setup)
B1 | Android baseline | Codex GPT-6.3 Astra | build.gradle, test.sh, debug APK | none | record build, device and startup evidence | COMPLETE | host and ADB | Opus | e32fb61 (setup)
T1 | Regression inventory | Claude Code sonnet | test/, test.sh | none | coverage gaps and checklist | COMPLETE | inspect assertions | Astra | e32fb61 (setup)
P1 | Persist month and semester | Codex GPT-6.3 Astra | CampusTab, MainActivity, AttendanceTerm, AttendanceRefresh | A1 B1 T1 | survive restart and refresh | BLOCKED | host + phone | GPT-6.2 Sol | 223735d, 33f7e83 + P1-ui.patch
T2 | Add month regression tests | Claude Code sonnet | AttendanceTermTest.java | P1 API | verify saved, stale, empty, newest and current | COMPLETE | test.sh | Astra | 927fe50
G1 | Verify existing B.Tech calculator | Codex GPT-6.2 Sol | CgpaCalculator, CgpaDialog | A1 | check R.21 weighting and rounding | COMPLETE | inspect CGPA tests | Astra | ec50e5d + local changes
R1 | Review persistence and refresh | Codex GPT-6.2 Sol | P1 files | P1 | verify lifecycle and flag wrong-term risks | COMPLETE | inspect actual patch | Astra | 223735d, 33f7e83 + P1-ui.patch
D1 | Device smoke test | Codex GPT-6.3 Astra | debug APK | R1 | verify signature and cold start | COMPLETE | A059 ADB | Sol | 33f7e83 + P1-ui.patch
B2 | Multi-run baseline | Codex Astra | debug APK | B1 | collect cold start, storage, RAM | COMPLETE | A059 | Sol | baseline median 583 ms
P2 | Profile and semester storage, empty months | Codex integration | AcademicProfile, CampusStore, CampusTab, BrowserActivity, MainActivity | P1 | restore empty selection, isolate profiles | COMPLETE | JVM, Android | Sol | 5287b75
G2 | Weighted planner, scenarios, targets | Codex Astra | Cgpa* | G1 | import, predict and save | COMPLETE | JVM, Android | Sol | d23a965
N2 | Native dashboard and visible metadata | Codex Astra | AcademicDashboard, AcademicStudy, aums-study.js | A1 | offline course detail and official links | COMPLETE | Java, JS, fixtures | Sol | b61c147
F2 | Offline files | Codex Astra | BrowserDownloads, OfflineFiles | B2 | safe open/share/delete/cancel | COMPLETE | JVM, Android compile | Sol | b30ceca
S2 | Alerts and refresh | Codex integration | AcademicAlerts, AttendanceRefresh | P2 N2 | opt-in, dedupe, defer offline | COMPLETE | host and phone | Sol | 0eb672d
D2 | Integration, regression and report | Codex Astra | APK, README, .agents, docs | G2 N2 F2 S2 | tested debug APK and evidence | COMPLETE | device, browser, host | Sol | 4cce470 + docs commit
D3 | Per-profile SQLite store and legacy migration | Codex integration | StudyDatabase, AcademicStudy | N2 | atomic per-profile DB and old-store migration | COMPLETE | host, Android | self-review | 4cce470
