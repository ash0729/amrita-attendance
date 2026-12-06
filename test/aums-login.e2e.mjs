// End-to-end test of browser/geckoview/aums-login.js against the CAS fixture (fake data only), driving headless
// Chromium over raw CDP (Node's built-in WebSocket; no dependencies).
// Usage: node test/aums-login.e2e.mjs [port]   (python test/mock-aums.py must be serving on that port)
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PORT = process.argv[2] || '8765';
const BASE = `http://127.0.0.1:${PORT}`;
const LOGIN = fs.readFileSync(path.join(ROOT, 'browser/geckoview/aums-login.js'), 'utf8');
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const PRELUDE = `${LOGIN}\n`;

const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'aamr-login-'));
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
  await sleep(400);
}
function assert(c, m) { if (!c) throw new Error('assertion failed: ' + m); }

let passed = 0, failed = 0;
async function test(name, fn) {
  try { await fn(); console.log('PASS ' + name); passed++; }
  catch (e) { console.log('FAIL ' + name + ': ' + e.message); failed++; }
}

await test('the two fields are marked for the saved sign-in', async () => {
  await nav(`${BASE}/cas/login.html`);
  const attrs = await ev(`(() => {
    const u = document.querySelector('input[name=username]');
    const p = document.querySelector('input[name=password]');
    return { ua: u.getAttribute('autocomplete'), pa: p.getAttribute('autocomplete'),
             uc: u.getAttribute('autocapitalize'), us: u.getAttribute('spellcheck') };
  })()`);
  assert(attrs.ua === 'username', 'username autocomplete: ' + attrs.ua);
  assert(attrs.pa === 'current-password', 'password autocomplete: ' + attrs.pa);
  assert(attrs.uc === 'none' && attrs.us === 'false', 'field hints: ' + JSON.stringify(attrs));
});

await test('the caret lands in the first empty field and no value is written', async () => {
  const state = await ev(`(() => ({
    focused: document.activeElement && document.activeElement.name,
    user: document.querySelector('input[name=username]').value,
    pass: document.querySelector('input[name=password]').value
  }))()`);
  assert(state.focused === 'username', 'focused: ' + state.focused);
  assert(state.user === '' && state.pass === '', 'values changed: ' + JSON.stringify(state));
});

await test('a page without a sign-in form is left alone', async () => {
  await nav(`${BASE}/`);
  const state = await ev(`({ touched: document.querySelectorAll('[autocomplete]').length,
    focused: document.activeElement && document.activeElement.tagName })`);
  assert(state.touched === 0, 'a field was touched: ' + JSON.stringify(state));
});

console.log(`\n${passed} of ${passed + failed} login tests passed`);
cleanup();
process.exit(failed ? 1 : 0);
