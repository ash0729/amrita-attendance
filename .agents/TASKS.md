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
