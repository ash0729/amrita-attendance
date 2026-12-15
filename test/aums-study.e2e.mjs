// Run with CHROMIUM_BIN=/path/to/chrome node test/aums-study.e2e.mjs. Only synthetic local pages.
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const core = read('browser/geckoview/aums-core.js');
const study = read('browser/geckoview/aums-study.js');
const origin = 'https://aumscb.amrita.edu';
const course = '/portal/site/1001';
const resources = course + '/tool/rsc-1001';
const assignments = course + '/tool/asn-1001';
const fixture = file => read('test/fixtures/aums' + file);
const row = '<tr><td>Report</td><td>2026-09-05 18:00</td><td>Not submitted</td></tr>';
const table = (body, total, extra = '') => fixture(course + '/index.html').replace('</body>',
  extra + '<table><caption>Assignments (' + total + ')</caption><thead><tr><th>Title</th><th>Due</th>' +
  '<th>Status</th></tr></thead><tbody>' + body + '</tbody></table></body>');
const cases = [
  ['/portal/', fixture('/portal/index.html')],
  [course, fixture(course + '/index.html')],
  [resources, fixture(resources + '/index-group-1001.html')],
  [resources, fixture(resources + '/index-group-1001-week1-reading.html')],
  [assignments, table(row, 1)],
  [assignments, table('', 0)],
  [assignments, table(row, 2)],
  [assignments, table(row, 1, '<a rel="next">Next</a>')],
  [assignments, table(row + row, 2)],
  [assignments, table('<tr><td>Invalid</td></tr>', 1)],
  [assignments, table(row, 1), 'https://example.org'],
  [assignments, table(row + row.replace('<tr>', '<tr hidden>'), 1)],
  [assignments, table(Array.from({ length: 200 }, (_, i) => row.replace('Report', 'Report ' + i)).join(''), 200)]
];

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'aums-study-'));
try {
  // Run each source in an actual child frame. Only the Location argument is synthetic.
  const frames = cases.map(([route, html, host = origin], n) => {
    const url = host + route;
    const script = '<script>globalThis.browser = {runtime:{sendNativeMessage:async (app,m)=>parent.out[' +
      n + '].push(m)}};' + core + '\n; ((location)=>{' + study + '})(new URL(' + JSON.stringify(url) + '));</script>';
    const page = html.replace('<head>', '<head><base href="' + url + '">').replace('</body>', script + '</body>');
    return '<iframe srcdoc="' + page.replaceAll('&', '&amp;').replaceAll('"', '&quot;') + '"></iframe>';
  });
  const file = path.join(tmp, 'test.html');
  fs.writeFileSync(file, '<!doctype html><meta charset="utf-8"><body><script>window.out=' +
    JSON.stringify(cases.map(() => [])) + ';onload=()=>document.body.textContent=JSON.stringify(out)</script>' + frames.join(''));
  const bin = process.env.CHROMIUM_BIN || '/usr/bin/chromium';
  const chrome = spawnSync(bin, ['--headless=new', '--disable-background-networking', '--disable-extensions',
    '--no-first-run', '--disable-gpu', '--user-data-dir=' + path.join(tmp, 'profile'), '--dump-dom', 'file://' + file],
    { encoding: 'utf8', timeout: 30000, maxBuffer: 4 * 1024 * 1024 });
  if (chrome.error) throw chrome.error;
  assert.equal(chrome.status, 0, chrome.stderr.slice(-500));
  const sites = JSON.parse(chrome.stdout.split('<body>')[1].split('</body>')[0]).map(messages => messages.flatMap(m => m.sites));
  assert(sites[0].some(s => s.site === '1002' && s.code === '21FAK101'));
  assert(sites[1].some(s => s.assignments === assignments && s.resources === resources));
  for (const n of [2, 3]) {
    const items = sites[n].flatMap(s => s.items);
    assert(items.some(i => i.detail === 'week1 / reading'));
    assert(!items.some(i => i.path.includes('draft.pdf')));
  }
  assert.equal(sites[4][0].assignmentCount, 1);
  assert.equal(sites[4][0].items[0].title, 'Report');
  assert.equal(sites[5][0].assignmentCount, 0);
  for (const n of [6, 7, 8, 9, 11, 12]) {
    assert(sites[n].length > 0);
    assert(sites[n].every(s => s.assignmentCount === undefined), 'unsafe reconciliation in case ' + n);
  }
  assert.deepEqual(sites[10], []);
  console.log('Passed ' + cases.length + ' offline course, resource and assignment frame checks');
} finally {
  fs.rmSync(tmp, { recursive: true, force: true });
}
