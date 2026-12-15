import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const { safePath, assignments, confirmsTotal } = createRequire(import.meta.url)('../browser/geckoview/aums-study.js');

const page = '/portal/site/1001/tool/asn-1001';
const file = '/access/content/group/1001/week1/reading/lecture1.pdf';
assert.equal(safePath(page, '1001'), page);
assert.equal(safePath(page, '1002'), '');
assert.equal(safePath(file, '1001', true), file);
for (const bad of [file + '?query', file + '#frag', file + '%2f', '/portal/logout', 'https://example.org' + file])
  assert.equal(safePath(bad, '1001', true), '');
const header = ['Assignment title', 'Due Date', 'Submission Status'];
const row = ['Test 1', 'Sep 5, 2026 6:00 pm', 'Not submitted'];
assert.deepEqual(assignments(header, [row], page), [
  { kind: 'Assignment', path: page, title: row[0], due: row[1], status: row[2] }
]);
assert.deepEqual(assignments(['Name', 'Due', 'Status'], [row], page), []);
assert.deepEqual(assignments(header, [row, row], page), []);
assert.deepEqual(assignments(header, [['Test 1']], page), []);
assert(confirmsTotal('Assignments (0)', null, 0));
assert(confirmsTotal('', '3', 2));
assert(!confirmsTotal('Assignments (3)', '2', 3));
assert(!confirmsTotal('', null, 1));
assert(!confirmsTotal('', '-1', 1));
console.log('Study metadata and navigation checks passed');
