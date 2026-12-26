#!/usr/bin/env bash
# Runs the pure-Java campus and update checks on the host JVM.
set -euo pipefail
cd "$(dirname "$0")"
out=build/campus-test
rm -rf "$out"
mkdir -p "$out"
javac -d "$out" src/com/ash/attendance/{AcademicFormat,Campus,UpdateRelease,AumsRecords,AumsLogin,ThemeColors,CgpaCalculator,AttendanceTerm,AttendanceHome,AlertRules,DocumentRules,StudyRules,MarksBook,SkipAdvice}.java test/com/ash/attendance/{CampusTest,UpdateReleaseTest,AumsRecordsTest,AumsLoginTest,ThemeColorsTest,CgpaCalculatorTest,AttendanceTermTest,AttendanceHomeTest,AlertRulesTest,DocumentRulesTest,StudyRulesTest,MarksBookTest,SkipAdviceTest}.java
java -cp "$out" com.ash.attendance.CampusTest
java -ea -cp "$out" com.ash.attendance.UpdateReleaseTest
java -ea -cp "$out" com.ash.attendance.AumsRecordsTest
java -ea -cp "$out" com.ash.attendance.AumsLoginTest
java -ea -cp "$out" com.ash.attendance.ThemeColorsTest
java -ea -cp "$out" com.ash.attendance.CgpaCalculatorTest
java -ea -cp "$out" com.ash.attendance.AttendanceTermTest
java -cp "$out" com.ash.attendance.AttendanceHomeTest
java -ea -cp "$out" com.ash.attendance.AlertRulesTest
java -ea -cp "$out" com.ash.attendance.DocumentRulesTest
java -ea -cp "$out" com.ash.attendance.StudyRulesTest
java -ea -cp "$out" com.ash.attendance.MarksBookTest
java -ea -cp "$out" com.ash.attendance.SkipAdviceTest
node test/aums-study.test.mjs
node test/aums-records.test.mjs
node test/aums-core.test.mjs
