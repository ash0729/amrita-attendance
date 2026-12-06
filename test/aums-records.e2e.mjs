// End-to-end test of browser/geckoview/aums-records.js against the AUMS mock (fake data only), driving headless
// Chromium over raw CDP (Node's built-in WebSocket; no dependencies). Mirrors test/feedback-helper.test.mjs.
// Usage: node test/aums-records.e2e.mjs [port]   (the mock must already be serving test/fixtures/aums on that port)
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PORT = process.argv[2] || '8765';
const HOST = `127.0.0.1:${PORT}`;
const BASE = `http://${HOST}`;
const RECORDS = fs.readFileSync(path.join(ROOT, 'browser/geckoview/aums-records.js'), 'utf8');
const CORE_FILE = path.join(ROOT, 'browser/geckoview/aums-core.js');
const CORE = fs.existsSync(CORE_FILE) ? fs.readFileSync(CORE_FILE, 'utf8') : '';

const GRADES = '/aums/Jsp/StudentGrade/StudentPerformanceWithSurvey.jsp';
const MARKS = '/aums/Jsp/Marks/ViewPublishedMark.jsp';
const REG = '/aums/Jsp/StudentCourseRegistration/RegisteredStudentsReports.jsp';

const SHOTS = path.join(os.tmpdir(), 'amrita-aums-e2e');
fs.mkdirSync(SHOTS, { recursive: true });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// Fake browser: messages go to sessionStorage (they must survive the page reloads of a walk), titles to localStorage.
const PRELUDE = `
globalThis.__AUMS_TEST_HOSTS = ${JSON.stringify([HOST])};
(function () {
  const list = (k) => { try { return JSON.parse(sessionStorage.getItem(k) || '[]'); } catch (e) { return []; } };
  window.browser = {
    runtime: {
      getURL: name => location.origin + "/__assets/" + name,
      sendNativeMessage(app, msg) {
        // The app's theme colour: '__e2e_theme' in sessionStorage is the answer; absent means no answer (undefined).
        if (msg && msg.type === 'aumsTheme') return Promise.resolve(sessionStorage.getItem('__e2e_theme') || undefined);
        if (sessionStorage.getItem('__e2e_fail')) return Promise.reject(new Error('app offline'));
        const sent = list('__e2e_sent');
        sent.push(JSON.parse(JSON.stringify({ app, msg })));
        sessionStorage.setItem('__e2e_sent', JSON.stringify(sent));
        return Promise.resolve('saved');
      }
    },
    storage: {
      local: {
        get(k) { return Promise.resolve({ [k]: JSON.parse(localStorage.getItem('__e2e_' + k) || 'null') }); },
        set(o) {
          for (const k of Object.keys(o)) localStorage.setItem('__e2e_' + k, JSON.stringify(o[k]));
          return Promise.resolve();
        }
      }
    }
  };
})();
${CORE}
${RECORDS}
`;

// ---------------- CDP plumbing ----------------
const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'aamr-chrome-'));
const chrome = spawn(process.env.CHROMIUM_BIN || '/usr/bin/chromium', ['--headless=new', '--no-sandbox', '--disable-gpu', '--no-first-run',
  '--no-default-browser-check', '--disable-extensions', '--remote-debugging-port=0', `--user-data-dir=${profile}`, 'about:blank'],
  { stdio: 'ignore' });
let cleaned = false;
function cleanup() {
  if (cleaned) return; cleaned = true;
  try { chrome.kill('SIGKILL'); } catch {}
  try { fs.rmSync(profile, { recursive: true, force: true }); } catch {}
}
process.on('exit', cleanup);

async function connect() {
  const f = path.join(profile, 'DevToolsActivePort');
  for (let i = 0; i < 100 && !fs.existsSync(f); i++) await sleep(100);
  const [port, wsPath] = fs.readFileSync(f, 'utf8').trim().split('\n');
  const ws = new WebSocket(`ws://127.0.0.1:${port}${wsPath}`);
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = () => rej(new Error('ws failed')); });
  let id = 0; const pending = new Map(); const listeners = [];
  ws.onmessage = (m) => {
    const msg = JSON.parse(m.data);
    if (msg.id) { const p = pending.get(msg.id); pending.delete(msg.id); msg.error ? p.rej(new Error(msg.error.message)) : p.res(msg.result); }
    else listeners.forEach((l) => l(msg));
  };
  const send = (method, params = {}, sessionId) => new Promise((res, rej) => {
    const i = ++id; pending.set(i, { res, rej }); ws.send(JSON.stringify({ id: i, method, params, sessionId }));
  });
  return { send, on: (l) => listeners.push(l) };
}

const cdp = await connect();
const { targetId } = await cdp.send('Target.createTarget', { url: 'about:blank' });
const { sessionId } = await cdp.send('Target.attachToTarget', { targetId, flatten: true });
const S = (m, p) => cdp.send(m, p, sessionId);
await S('Page.enable'); await S('Runtime.enable');
await S('Emulation.setDeviceMetricsOverride', { width: 360, height: 780, deviceScaleFactor: 1, mobile: true });
await S('Page.addScriptToEvaluateOnNewDocument', { source: PRELUDE });

let loadWaiters = [];
cdp.on((msg) => {
  if (msg.sessionId !== sessionId) return;
  if (msg.method === 'Page.loadEventFired') { loadWaiters.forEach((w) => w()); loadWaiters = []; }
});

async function ev(expression) {
  const r = await S('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) throw new Error('eval failed: ' + (r.exceptionDetails.exception?.description || r.exceptionDetails.text));
  return r.result.value;
}
async function nav(url) {
  const loaded = new Promise((r) => loadWaiters.push(r));
  await S('Page.navigate', { url });
  await loaded;
  await sleep(150);
}
async function waitFor(desc, fn, ms = 20000) {
  const end = Date.now() + ms; let last;
  while (Date.now() < end) {
    try { const v = await fn(); if (v) return v; last = v; } catch (e) { last = e.message; }
    await sleep(100);
  }
  throw new Error(`timeout waiting for ${desc} (last: ${JSON.stringify(last)})`);
}
function assert(c, m) { if (!c) throw new Error('assertion failed: ' + m); }

const sent = () => ev(`JSON.parse(sessionStorage.getItem('__e2e_sent') || '[]').map(x => x.msg)`);
const sentCount = () => ev(`JSON.parse(sessionStorage.getItem('__e2e_sent') || '[]').length`);
const statusText = () => ev(`(document.getElementById('aamr-status') || {}).textContent || ''`);
const queueActive = () => ev(`sessionStorage.getItem('aamr-queue') !== null`);
const choose = (value) => ev(`(() => {
  const s = document.getElementById('htmlPageTopContainer_selectStep');
  s.value = ${JSON.stringify(value)};
  s.dispatchEvent(new Event('change', { bubbles: true }));
})()`);
const clickAll = () => ev(`document.getElementById('aamr-all').click()`);
const resetSession = async () => {
  await nav(`${BASE}/`).catch(() => {});
  await ev(`sessionStorage.clear(); localStorage.clear()`);
};

// ---------------- helpers for the phone view ----------------
const viewText = () => ev(`(document.getElementById('aamr-view') || {}).textContent || ''`);
const viewBoxes = () => ev(`[...document.querySelectorAll('#aamr-view .aamr-box')].map(b => b.textContent)`);
const viewHeadings = () => ev(`[...document.querySelectorAll('#aamr-view .aamr-h')].map(h => h.textContent)`);
const tableDisplay = () => ev(`(function () {
  const t = [...document.querySelectorAll('table[border="1"]')][0];
  return t ? getComputedStyle(t).display : null;
})()`);
const setLayout = (v) => ev(`localStorage.setItem('__e2e_aumsLayout', ${JSON.stringify(JSON.stringify(v))}); true`);
const shot = async (name) => {
  const { data } = await S('Page.captureScreenshot', { format: 'png' });
  fs.writeFileSync(path.join(SHOTS, name), Buffer.from(data, 'base64'));
};
const noSideScroll = () => ev(`document.documentElement.scrollWidth <= innerWidth`);
// Visible text on the page: a text node or an input's value that is rendered (no display:none ancestor).
const shownText = (needle) => ev(`(function (n) { return [...document.querySelectorAll('body *')].some(function (e) {
  if (!e.getClientRects().length) return false;
  const own = [...e.childNodes].filter(function (c) { return c.nodeType === 3; }).map(function (c) { return c.textContent; }).join(' ');
  return own.includes(n) || (e.tagName === 'INPUT' && String(e.value).includes(n)); }); })(${JSON.stringify(needle)})`);

// ---------------- tests ----------------
const tests = [];
const test = (name, fn) => tests.push({ name, fn });

test('grades: no Save all or Stop buttons; unselected page sends nothing and shows the pick hint', async () => {
  await resetSession();
  await setLayout('mobile');
  await nav(`${BASE}${GRADES}`);
  await waitFor('pick hint', async () => (await viewText()).includes('Pick a semester to see its courses.'));
  assert((await sentCount()) === 0, 'unselected page sent something');
  assert(await ev(`!document.getElementById('aamr-all') && !document.getElementById('aamr-stop')`), 'Save all / Stop still present');
  assert(await ev(`document.documentElement.classList.contains('aamr-phone')`), 'phone class missing');
});

test('grades: picking semester 1 sends one record and shows courses, grades, SGPA and CGPA', async () => {
  await choose('7');
  await waitFor('one grades message', async () => (await sentCount()) === 1);
  const [m] = await sent();
  assert(m.type === 'aumsRecord' && m.kind === 'grades' && m.semValue === '7' && m.semLabel === '1', 'envelope: ' + JSON.stringify(m));
  assert(m.data.courses.length === 2 && m.data.sgpa === '9.12' && m.data.cgpa === '8.9', 'data: ' + JSON.stringify(m.data));
  await waitFor('view grades', async () => (await viewText()).includes('Fake Course'));
  assert(JSON.stringify(await viewHeadings()) === JSON.stringify(['Semester 1 grades']), 'heading: ' + await viewHeadings());
  const boxes = await viewBoxes();
  assert(boxes.length === 4, 'four boxes (2 courses, SGPA, CGPA): ' + JSON.stringify(boxes));
  assert(boxes[0].includes('24FAK101') && boxes[0].includes('A+'), 'first course box: ' + boxes[0]);
  assert(boxes[2] === 'SGPA 9.12' && boxes[3] === 'CGPA 8.9', 'sum boxes: ' + JSON.stringify(boxes.slice(2)));
  assert(await ev(`getComputedStyle(document.querySelector('#aamr-view .aamr-grade')).fontSize === '22px'`), 'grade is 22px');
  await waitFor('saved status', async () => (await statusText()) === 'Saved to the app');
  await waitFor('status visible', async () => await ev(`document.getElementById('aamr-status').style.opacity === '1'`));
  await waitFor('status faded', async () => await ev(`document.getElementById('aamr-status').style.opacity === '0'`), 6000);
});

test('grades: semester 2 shows its SGPA and no CGPA box when the CGPA is blank', async () => {
  const before = await sentCount();
  await choose('8');
  await waitFor('one more message', async () => (await sentCount()) === before + 1);
  await waitFor('semester 2 view', async () => (await viewText()).includes('Sample Theory'));
  const boxes = await viewBoxes();
  assert(boxes.some((b) => b === 'SGPA 8.40'), 'SGPA box: ' + JSON.stringify(boxes));
  assert(!boxes.some((b) => b.startsWith('CGPA')), 'CGPA box shown for blank CGPA');
  assert(boxes.some((b) => b.includes('Introduction to Aerospace Technology') && b.includes('AES211') && b.endsWith('O')), 'offline title, legacy code and grade shown');
});

test('grades: a failed send stays visible in the status line', async () => {
  await resetSession();
  await nav(`${BASE}${GRADES}`);
  await ev(`sessionStorage.setItem('__e2e_fail', '1'); true`);
  await choose('7');
  await waitFor('error status', async () => (await statusText()) === "Couldn't save: app offline");
  await sleep(3500);
  assert(await ev(`document.getElementById('aamr-status').style.opacity === '1'`), 'error status faded');
  await ev(`sessionStorage.removeItem('__e2e_fail'); true`);
});

test('marks: exam rows per course, NP shown as Not published, known titles used', async () => {
  await resetSession();
  await nav(`${BASE}${MARKS}`);
  await ev(`localStorage.setItem('__e2e_aumsTitles', JSON.stringify({ '24FAK101': { title: 'Fake Course Title', sem: 'x' } })); true`);
  await sleep(200);
  assert((await sentCount()) === 0, 'unselected marks page sent something');
  await choose('7');
  await waitFor('one marks message', async () => (await sentCount()) === 1);
  const [m] = await sent();
  assert(m.kind === 'marks' && m.semLabel === '1' && m.data.exams.length === 5, 'marks message: ' + JSON.stringify(m.data.exams.length));
  await waitFor('marks view', async () => (await viewBoxes()).length === 2);
  assert(JSON.stringify(await viewHeadings()) === JSON.stringify(['Semester 1 marks']), 'heading');
  const boxes = await viewBoxes();
  assert(boxes[0].startsWith('Fake Course Title'), 'known title: ' + boxes[0]);
  assert(boxes[1].startsWith('24FAK102'), 'code when title unknown: ' + boxes[1]);
  const rows = await ev(`[...document.querySelectorAll('#aamr-view .aamr-exam')].map(r => r.textContent)`);
  assert(JSON.stringify(rows) === JSON.stringify(['Assignment 118.5', 'Quiz 19', 'Mid TermNot published',
    'Assignment 1Not published', 'Quiz 17.5', 'Mid Term20']), 'exam rows: ' + JSON.stringify(rows));
  assert(!rows.some((r) => r.includes('End Semester')), 'empty exam was shown');
  await shot('marks-360.png');
});

test('marks: a semester without a table shows the empty note and sends nothing', async () => {
  const before = await sentCount();
  await choose('8');
  await waitFor('empty note', async () => (await viewText()).includes('Nothing published for this semester yet.'));
  assert((await sentCount()) === before, 'semester without a table was sent');
});

test('registration: every semester is read in one parallel pass, with its credits', async () => {
  await resetSession();
  await setLayout('mobile');
  await nav(`${BASE}${REG}`);
  await waitFor('both semesters', async () => {
    const values = (await sent()).filter((m) => m.kind === 'registration').map((m) => m.semValue);
    return values.includes('7') && values.includes('8');
  });
  const regs = (await sent()).filter((m) => m.kind === 'registration');
  const sem1 = regs.find((m) => m.semValue === '7'), sem2 = regs.find((m) => m.semValue === '8');
  assert(sem1.semLabel === '1' && sem1.data.totalCredits === '4.5' && sem1.data.courses.length === 2, 'sem 1: ' + JSON.stringify(sem1));
  assert(sem2.semLabel === '2' && sem2.data.totalCredits === '4.0' && sem2.data.courses[0].code === '21FAK201', 'sem 2: ' + JSON.stringify(sem2));
  assert(await ev(`document.getElementById('aamr-fetch-all').textContent`) === 'Fetch every semester', 'fetch-all chip missing');
  await choose('7');
  await waitFor('registration view', async () => (await viewBoxes()).length === 3);
  assert(JSON.stringify(await viewHeadings()) === JSON.stringify(['Semester 1 courses']), 'heading');
  const boxes = await viewBoxes();
  assert(boxes[0] === 'Fake Course21FAK101 · 3.0 credits · Regular', 'first course: ' + JSON.stringify(boxes[0]));
  assert(boxes[1] === 'Sample Lab21FAK102 · 1.5 credits · Regular', 'second course: ' + JSON.stringify(boxes[1]));
  assert(boxes[2] === 'Total credits: 4.5', 'total: ' + boxes[2]);
  const names = await ev(`[...document.querySelectorAll('#aamr-view .aamr-name')].map(n => getComputedStyle(n).color)`);
  assert(names.every((c) => c === 'rgb(176, 16, 63)'), 'course names crimson: ' + JSON.stringify(names));
  const titles = await ev(`JSON.parse(localStorage.getItem('__e2e_aumsTitles') || 'null')`);
  assert(titles && titles['21FAK101'] && titles['21FAK101'].title === 'Fake Course' && titles['21FAK101'].sem === '1', 'titles: ' + JSON.stringify(titles));
  assert(await ev(`sessionStorage.getItem('printClicked')`) === null, 'Print Report was clicked');
  await shot('registration-360.png');
});

test('registration: a second visit reuses the pass; the chip forces another one', async () => {
  await resetSession();
  await setLayout('mobile');
  await nav(`${BASE}${REG}`);
  await waitFor('first pass', async () => (await sent()).filter((m) => m.kind === 'registration').length === 2);
  const before = await sentCount();
  await nav(`${BASE}${REG}`);
  await sleep(800);
  assert((await sentCount()) === before, 'cached semesters were fetched again');
  await ev(`document.getElementById('aamr-fetch-all').click()`);
  await waitFor('forced pass', async () => (await sentCount()) >= before + 2, 10000);
  const last = (await sent()).slice(-2);
  assert(last.every((m) => m.kind === 'registration'), 'forced pass sent something else: ' + JSON.stringify(last.map((m) => m.kind)));
});

test('original layout: table visible and nothing of ours on the page; phone layout hides the table again', async () => {
  await resetSession();
  await setLayout('original');
  await nav(`${BASE}${REG}`);
  await sleep(200);
  assert(!(await ev(`document.documentElement.classList.contains('aamr-phone')`)), 'phone class in original mode');
  assert(await ev(`!document.getElementById('aamr-view') && !document.getElementById('aamr-style')`), 'view or style in original mode');
  assert(await ev(`getComputedStyle(document.getElementById('htmlPageTopContainer_selectStep').nextElementSibling).display !== 'none'`), 'Select2 box hidden in original mode');
  const before = await sentCount();
  await choose('7');
  await waitFor('sent in original mode', async () => (await sentCount()) === before + 1);
  assert(await tableDisplay() !== 'none', 'table hidden in original mode');
  assert(await ev(`!document.getElementById('aamr-view') && !document.getElementById('aamr-status')`), 'view or status in original mode');
  assert(await ev(`getComputedStyle(document.querySelector('.grid-stack-item-content')).position === 'absolute'`), 'AUMS overlay left as the page has it');
  await setLayout('mobile');
  await nav(`${BASE}${REG}`);
  await choose('7');
  await waitFor('phone view again', async () => (await viewBoxes()).length === 3);
  assert(await tableDisplay() === 'none', 'table visible in phone mode');
});

test('phone layout: semester select is at least 48px tall and is not overlapped by the view (360px)', async () => {
  await resetSession();
  await setLayout('mobile');
  await nav(`${BASE}${GRADES}`);
  await choose('7');
  await waitFor('view', async () => (await viewBoxes()).length === 4);
  const r = await ev(`(function () {
    const s = document.getElementById('htmlPageTopContainer_selectStep').getBoundingClientRect();
    const v = document.getElementById('aamr-view').getBoundingClientRect();
    const pos = [];
    for (let e = document.getElementById('htmlPageTopContainer_selectStep').parentElement; e && e !== document.body; e = e.parentElement) pos.push(getComputedStyle(e).position);
    return { h: s.height, sb: s.bottom, st: s.top, vt: v.top, sw: s.width, bodyW: document.documentElement.clientWidth, pos };
  })()`);
  assert(r.h >= 48, 'select height ' + r.h);
  assert(r.vt >= r.sb - 0.5, `view overlaps select: select bottom ${r.sb}, view top ${r.vt}`);
  assert(r.pos.every((p) => p === 'static'), 'container positions: ' + JSON.stringify(r.pos));
  assert(r.sw >= r.bodyW * 0.8, `select width ${r.sw} of ${r.bodyW}`);
  // Live AUMS uses Select2: its own box must be hidden, and the floating label must sit above the select, not on it.
  const s2 = await ev(`(function () {
    const s = document.getElementById('htmlPageTopContainer_selectStep');
    const box = s.nextElementSibling;
    const l = document.querySelector('label[for="htmlPageTopContainer_selectStep"]').getBoundingClientRect();
    const sr = s.getBoundingClientRect();
    return { boxShown: !!box && box.classList.contains('select2-container') && getComputedStyle(box).display !== 'none',
      labelBottom: l.bottom, selectTop: sr.top, labelPos: getComputedStyle(document.querySelector('label[for="htmlPageTopContainer_selectStep"]')).position };
  })()`);
  assert(!s2.boxShown, 'Select2 box still shown');
  assert(s2.labelPos === 'static' && s2.labelBottom <= s2.selectTop + 0.5, 'label over select: ' + JSON.stringify(s2));
  assert(await noSideScroll(), 'horizontal scroll on grades page');
  await shot('grades-360-clean.png');
});

test('phone layout hides the banner, student details, CGPA note and Print Report; picker, view and CGPA stay', async () => {
  for (const [page, caption, n] of [[GRADES, 'Students Performance Reports', 4], [MARKS, 'Student Mark Report', 2], [REG, 'Registered Subjects Report', 3]]) {
    await resetSession();
    await setLayout('mobile');
    await nav(`${BASE}${page}`);
    await choose('7');
    await waitFor('view ' + page, async () => (await viewBoxes()).length === n);
    for (const needle of [caption, 'FAKE.00000', 'Test Student', 'B.Tech2099', 'Current CGPA', 'NOTE: CGPA', 'Print Report']) {
      assert(!(await shownText(needle)), `${needle} visible in phone layout on ${page}`);
    }
    assert(await ev(`(function () {
      const s = document.getElementById('htmlPageTopContainer_selectStep');
      const v = document.getElementById('aamr-view');
      return s.getClientRects().length > 0 && v.getClientRects().length > 0;
    })()`), 'picker or view hidden on ' + page);
    if (page === GRADES) {
      assert((await viewBoxes()).includes('CGPA 8.9'), 'CGPA card lost: ' + JSON.stringify(await viewBoxes()));
    }
  }
  // Original layout: everything the phone layout hid is back on the page.
  await resetSession();
  await setLayout('original');
  await nav(`${BASE}${REG}`);
  await choose('7');
  await waitFor('original table', async () => (await tableDisplay()) !== null && (await ev(`!document.getElementById('aamr-view')`)));
  for (const needle of ['Registered Subjects Report', 'FAKE.00000', 'Test Student', 'B.Tech2099', 'Current CGPA', 'Print Report']) {
    assert(await shownText(needle), `${needle} not visible in original layout`);
  }
  await setLayout('mobile');
});

test('the app theme colour reaches the phone view headings and course names', async () => {
  await resetSession();
  await ev(`sessionStorage.setItem('__e2e_theme', '#1a7f37'); true`);
  await nav(`${BASE}${GRADES}`);
  await choose('7');
  await waitFor('grades view', async () => (await viewBoxes()).length === 4);
  await waitFor('green heading', async () => (await ev(`getComputedStyle(document.querySelector('#aamr-view .aamr-h')).color`)) === 'rgb(26, 127, 55)', 5000);
  const name = await ev(`getComputedStyle(document.querySelector('#aamr-view .aamr-name')).color`);
  assert(name === 'rgb(26, 127, 55)', 'course name colour: ' + name);
  await ev(`sessionStorage.removeItem('__e2e_theme'); true`);
});

test('no horizontal scroll at 360px on any record page; view boxes are white', async () => {
  for (const [page, sem, n] of [[REG, '7', 3], [MARKS, '7', 2], [GRADES, '7', 4]]) {
    await resetSession();
    await nav(`${BASE}${page}`);
    await choose(sem);
    await waitFor('view ' + page, async () => (await viewBoxes()).length === n || (await viewBoxes()).length > 0);
    assert(await noSideScroll(), 'sideways scroll on ' + page);
    const bgs = await ev(`[...document.querySelectorAll('#aamr-view .aamr-box')].map(b => getComputedStyle(b).backgroundColor)`);
    assert(bgs.length > 0 && bgs.every((c) => c === 'rgb(255, 255, 255)'), 'box backgrounds on ' + page + ': ' + JSON.stringify(bgs));
  }
});

let failures = 0;
try {
  for (const t of tests) {
    try {
      await t.fn();
      console.log(`PASS ${t.name}`);
    } catch (e) {
      failures++;
      console.log(`FAIL ${t.name}: ${e.message}`);
    }
  }
} finally {
  cleanup();
}
console.log(failures ? `${failures} of ${tests.length} tests failed` : `all ${tests.length} tests passed`);
process.exit(failures ? 1 : 0);
