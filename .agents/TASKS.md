All paths relative to repository or src/com/ash/attendance. Read PLAN and TASKS before work.
ID | Work | Agent/model requested | Files | Depends | Acceptance | Status | Tests | Reviewer | Commit
A1 | Architecture and persistence audit | Claude Code opus | MainActivity, AttendanceTerm, AttendanceRefresh, AumsStore | none | cite defects and fixes | IN_PROGRESS | trace restore and refresh | Astra | pending
B1 | Android baseline | Codex GPT-6.3 Astra | build.gradle, test.sh, debug APK | none | record build, device and startup evidence | IN_PROGRESS | host and ADB | Opus | pending
T1 | Regression inventory | Claude Code sonnet | test/, test.sh | none | coverage gaps and checklist | IN_PROGRESS | inspect assertions | Astra | pending
P1 | Persist month and semester | Codex GPT-6.3 Astra | MainActivity, AttendanceTerm, AttendanceRefresh | A1 B1 T1 | survive restart and refresh | TODO | host + phone | Sonnet | pending
