import assert from "node:assert/strict";
import fs from "node:fs";
import { normalizeCourseCode, resolveCourseTitle, courseLabel } from "./course-lookup.mjs";

const read = n => JSON.parse(fs.readFileSync(new URL(n, import.meta.url), "utf8"));
const lookup = read("./course-lookup.json");
const conflicts = read("./conflicts.json");
const review = read("./review-only.json");
const summary = read("./summary.json");
assert.equal(Object.keys(lookup).length, summary.lookup_codes);
assert.equal(Object.keys(conflicts).length, summary.conflicting_codes);
assert.equal(Object.keys(review).length, summary.review_only_codes);
for (const key of Object.keys(lookup)) {
  assert.equal(normalizeCourseCode(key), key);
  assert.ok(lookup[key].trim().length);
  assert.ok(!Object.hasOwn(conflicts, key));
  assert.ok(!Object.hasOwn(review, key));
}
assert.equal(normalizeCourseCode(" 24 cys202* "), "24CYS202");
assert.equal(normalizeCourseCode("19PHY102/19CHY101"), "");
assert.equal(normalizeCourseCode("CSE 100"), "CSE100");
assert.equal(normalizeCourseCode("toString"), "");
assert.equal(resolveCourseTitle("24CYS202", "", lookup), "User Interface Design");
assert.equal(resolveCourseTitle("24CYS202", "User Interface Design Lab", lookup), "User Interface Design Lab");
assert.equal(resolveCourseTitle("24CYS202", "24CYS202", lookup), "User Interface Design");
assert.equal(resolveCourseTitle("24CYS202", "—", lookup), "User Interface Design");
assert.equal(resolveCourseTitle("26ZZZ001", "", lookup), "26ZZZ001");
const ambiguous = Object.keys(conflicts)[0];
assert.ok(ambiguous && resolveCourseTitle(ambiguous, "", lookup) === ambiguous);
assert.equal(courseLabel("24CYS202", "", lookup), "User Interface Design (24CYS202)");
assert.equal(courseLabel("26ZZZ001", "", lookup), "26ZZZ001");
console.log("Lookup tests passed; all lookup keys and partitions validated.");

for (const [code, expected] of [
  ["21AIE315", "AI in Speech Processing"],
  ["21AIE401", "Deep Reinforcement Learning"],
  ["19EM703", "Flight Dynamics and Control"],
  ["19EM704", "Virtual Instrumentation"],
  ["19SC709", "Analysis and Design for Earthquake Forces"],
  ["19PE626", "Embedded Controllers"],
  ["23MEE231M", "Actuators and Drives"],
  ["23JAP2313", "Proficiency in Japanese Language (Higher)"],
  ["AES211", "Introduction to Aerospace Technology"],
]) {
  assert.equal(resolveCourseTitle(code, "", lookup).toLowerCase(), expected.toLowerCase());
}
const removed = fs.readFileSync(new URL("./code-corrections.csv", import.meta.url), "utf8")
  .trim().split(/\r?\n/).slice(1).map(row => row.split(",")[0]);
assert.equal(removed.length, summary.malformed_or_unverified_keys_removed);
for (const code of removed) {
  assert.ok(!Object.hasOwn(lookup, code) && !Object.hasOwn(conflicts, code) && !Object.hasOwn(review, code));
  assert.equal(courseLabel(code, "", lookup), code);
}
console.log("Code-boundary regression tests passed.");
