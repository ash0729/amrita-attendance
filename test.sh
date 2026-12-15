#!/usr/bin/env bash
# Runs the pure-Java campus and update checks on the host JVM.
set -euo pipefail
cd "$(dirname "$0")"
out=build/campus-test
rm -rf "$out"
mkdir -p "$out"
javac -d "$out" src/com/ash/attendance/{Campus,UpdateRelease,AumsRecords,AumsLogin,ThemeColors,CgpaCalculator,AttendanceTerm}.java test/com/ash/attendance/{CampusTest,UpdateReleaseTest,AumsRecordsTest,AumsLoginTest,ThemeColorsTest,CgpaCalculatorTest,AttendanceTermTest}.java
java -cp "$out" com.ash.attendance.CampusTest
java -ea -cp "$out" com.ash.attendance.UpdateReleaseTest
java -ea -cp "$out" com.ash.attendance.AumsRecordsTest
java -ea -cp "$out" com.ash.attendance.AumsLoginTest
java -ea -cp "$out" com.ash.attendance.ThemeColorsTest
java -ea -cp "$out" com.ash.attendance.CgpaCalculatorTest
java -ea -cp "$out" com.ash.attendance.AttendanceTermTest
node test/aums-records.test.mjs
node test/aums-core.test.mjs
