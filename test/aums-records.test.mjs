// Unit tests for the pure parsers in browser/geckoview/aums-records.js (fake data only).
// Usage: node test/aums-records.test.mjs
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const { parseGrades, parseMarks, parseRegistration } = require(path.join(ROOT, 'browser/geckoview/aums-records.js'));

let checks = 0;
let failed = 0;
function eq(what, want, got) {
  checks++;
  const a = JSON.stringify(want);
  const b = JSON.stringify(got);
  if (a !== b) {
    failed++;
    console.log(`FAIL ${what}: want ${a} got ${b}`);
  } else {
    console.log(`PASS ${what}`);
  }
}

// ---------------------------------------------------------------- grades
const gradeRows = [
  ['Sem', 'Course Code', 'Course Name', 'Academic Term Period', 'Type', 'Grade'],
  ['1', '24FAK101', 'Fake Course', '2025-2026Odd Semester', 'Regular', 'A+'],
  ['1', '24FAK102', 'Sample Lab', '2025-2026Odd Semester', 'Regular', 'B'],
  ['', '', '', '', 'SGPA', '9.12']
];

eq('grades: courses and SGPA', {
  kind: 'grades',
  courses: [
    { code: '24FAK101', name: 'Fake Course', term: '2025-2026Odd Semester', type: 'Regular', grade: 'A+' },
    { code: '24FAK102', name: 'Sample Lab', term: '2025-2026Odd Semester', type: 'Regular', grade: 'B' }
  ],
  sgpa: '9.12',
  cgpa: '8.9'
}, parseGrades(gradeRows, ' 8.9 '));

eq('grades: CGPA absent is null', { kind: 'grades', courses: [], sgpa: null, cgpa: null },
  parseGrades([['Course Code', 'Grade']], null));

eq('grades: blank CGPA text is null', null, parseGrades(gradeRows, '').cgpa);
eq('grades: unpublished CGPA 0.0 is null', null, parseGrades(gradeRows, '0.0').cgpa);

eq('grades: CGPA text that is not a number is null', null, parseGrades(gradeRows, 'NOTE: wait').cgpa);

eq('grades: header found below a title row', ['24FAK101', '24FAK102'],
  parseGrades([['Fake results'], ...gradeRows], '').courses.map(c => c.code));

eq('grades: unknown grade text is dropped, not sent', '', parseGrades(
  [['Course Code', 'Course Name', 'Grade'], ['24FAK101', 'Fake', 'Absent note']], '').courses[0].grade);

eq('grades: non-course row without SGPA ignored', null, parseGrades(
  [['Course Code', 'Grade'], ['Note', 'text']], '').sgpa);

// ---------------------------------------------------------------- marks
const markRows = [
  ['Exam Name', 'Academic Period', 'Exam Type', '24FAK101', '24FAK102'],
  ['Assignment 1', '2026-2027', 'Regular', '18.5', 'NP'],
  ['Quiz 1 ', '2026-2027', 'Regular', '9', ''],
  ['Quiz 1', '2026-2027', 'Regular', '', '7.5'],
  ['Mid Term', '2026-2027', 'Regular', 'NP', '20'],
  ['End Semester', '2026-2027', 'Regular', 'Absent', '']
];

eq('marks: courses from header codes', ['24FAK101', '24FAK102'], parseMarks(markRows).courses);

eq('marks: exams trimmed, empty cells omitted, NP kept', [
  { name: 'Assignment 1', period: '2026-2027', type: 'Regular', marks: { '24FAK101': '18.5', '24FAK102': 'NP' } },
  { name: 'Quiz 1', period: '2026-2027', type: 'Regular', marks: { '24FAK101': '9' } },
  { name: 'Quiz 1', period: '2026-2027', type: 'Regular', marks: { '24FAK102': '7.5' } },
  { name: 'Mid Term', period: '2026-2027', type: 'Regular', marks: { '24FAK101': 'NP', '24FAK102': '20' } },
  { name: 'End Semester', period: '2026-2027', type: 'Regular', marks: {} }
], parseMarks(markRows).exams);

eq('marks: no header means no data', { kind: 'marks', courses: [], exams: [] }, parseMarks([['Quiz 1', '18']]));

// ---------------------------------------------------------------- other programmes' codes
const otherReg = parseRegistration([
  ['Course Code', 'Course Name', 'Type', 'Registration Category', 'Add To Class', 'Credits'],
  ['23HU601', 'Fake M.Tech Humanities', 'Regular', 'Regular', 'Yes', '2.0'],
  ['25CSA501A', 'Fake MCA Course', 'Regular', 'Regular', 'Yes', '4.0'],
  ['19JAP2313', 'Fake Japanese', 'Regular', 'Regular', 'Yes', '3.0'],
  ['', '', '', 'Total Credits', '', '9.0']
]);
eq('registration: M.Tech, MCA and 4-digit codes kept', ['23HU601', '25CSA501A', '19JAP2313'], otherReg.courses.map(c => c.code));
const otherMarks = parseMarks([
  ['Exam Name', 'Academic Period', 'Exam Type', '23HU601', '23GM101C'],
  ['Quiz 1', '2026-2027', 'Regular', '8.5', 'NP']
]);
eq('marks: M.Tech and MBA code columns', ['23HU601', '23GM101C'], otherMarks.courses);

// ---------------------------------------------------------------- registration
const regRows = [
  ['Course Code', 'Course Name', 'Type', 'Registration Category', 'Add To Class', 'Credits'],
  ['21FAK101', 'Fake Course', 'Regular', 'Regular', 'Yes', '3.0'],
  ['21FAK102', 'Sample Lab', 'Regular', 'Regular', 'No', '1.5'],
  ['', '', '', 'Total Credits', '', '4.5']
];

eq('registration: courses and total', {
  kind: 'registration',
  courses: [
    { code: '21FAK101', name: 'Fake Course', type: 'Regular', category: 'Regular', addToClass: 'Yes', credits: '3.0' },
    { code: '21FAK102', name: 'Sample Lab', type: 'Regular', category: 'Regular', addToClass: 'No', credits: '1.5' }
  ],
  totalCredits: '4.5'
}, parseRegistration(regRows));

eq('registration: no total row is null', null, parseRegistration([regRows[0], regRows[1]]).totalCredits);

// ---------------------------------------------------------------- garbage
const garbage = [undefined, null, 'x', 42, {}, [], [null], [[]], [[1, 2, 3]], [['Course Code']], [['Exam Name', null]]];
for (const g of garbage) {
  let ok = true;
  try {
    const a = parseGrades(g, g);
    const b = parseMarks(g);
    const c = parseRegistration(g);
    ok = a.courses.length === 0 && a.sgpa === null && b.exams.length === 0 && c.courses.length === 0;
  } catch (e) {
    ok = false;
  }
  eq(`garbage input ${JSON.stringify(g)} gives empty results`, true, ok);
}

console.log(`${checks} checks, ${failed} failed`);
if (failed > 0) process.exit(1);
