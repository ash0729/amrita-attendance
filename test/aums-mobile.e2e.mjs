// End-to-end test of browser/geckoview/aums-mobile.js against test/mock-aums.py, driving headless Chromium
// over raw CDP (Node's built-in WebSocket/fetch; no dependencies).
// Usage: node test/aums-mobile.e2e.mjs [port]   (the mock must already be running on that port)
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PORT = process.argv[2] || '8766';
const BASE = `http://127.0.0.1:${PORT}`;
const SHOTS = path.join(os.tmpdir(), 'amrita-aums-e2e');
fs.mkdirSync(SHOTS, { recursive: true });
const read = (p) => fs.readFileSync(path.join(ROOT, p), 'utf8');
// AUMS_CORE_JS / AUMS_MOBILE_JS point the run at other copies of the scripts (e.g. an older revision, to prove that a
// regression test fails on it); the default is the worktree's own files.
const CORE = process.env.AUMS_CORE_JS ? fs.readFileSync(process.env.AUMS_CORE_JS, 'utf8') : read('browser/geckoview/aums-core.js');
const MOBILE = process.env.AUMS_MOBILE_JS ? fs.readFileSync(process.env.AUMS_MOBILE_JS, 'utf8') : read('browser/geckoview/aums-mobile.js');

// Test harness: browser.storage shim (localStorage-backed, shared across frames) seeded with one fake portal title,
// and the AUMS test-host hook. Injected before every document, including iframes.
const SHIM = `
globalThis.__AUMS_TEST_HOSTS = ['127.0.0.1:${PORT}'];
(() => {
  const KEY = 'aums-shim-local';
  const DEFAULTS = { aumsTitles: { '21FAK101': { title: 'Fake Foundations of Testing', sem: '2026-2027 Odd Semester' } } };
  const read = () => { try { return JSON.parse(localStorage.getItem(KEY)) || {}; } catch (e) { return {}; } };
  const write = (o) => localStorage.setItem(KEY, JSON.stringify(o));
  if (!localStorage.getItem(KEY)) write(DEFAULTS);
  const listeners = [];
  const diff = (a, b) => {
    const c = {};
    for (const k of new Set([...Object.keys(a), ...Object.keys(b)])) {
      if (JSON.stringify(a[k]) !== JSON.stringify(b[k])) c[k] = { oldValue: a[k], newValue: b[k] };
    }
    return c;
  };
  const fire = (c) => { if (Object.keys(c).length) listeners.forEach((l) => l(c, 'local')); };
  addEventListener('storage', (e) => {
    if (e.key === KEY) fire(diff(JSON.parse(e.oldValue || '{}'), JSON.parse(e.newValue || '{}')));
  });
  // The app's theme colour: 'aums-shim-theme' in localStorage holds the colour it answers with (absent = no answer).
  globalThis.browser = { runtime: {
      getURL: name => location.origin + "/__assets/" + name,
    sendNativeMessage: async (app, msg) => {
      if (msg && msg.type === 'aumsTheme') {
        const t = localStorage.getItem('aums-shim-theme');
        return t === null ? undefined : t;
      }
      if (msg && msg.type === 'aumsAppearance') throw new Error('no appearance');
      throw new Error('unexpected native message');
    }
  }, storage: {
    local: {
      get: async (k) => {
        const o = read(); const keys = typeof k === 'string' ? [k] : Array.isArray(k) ? k : Object.keys(k || {});
        const r = {}; keys.forEach((x) => { if (x in o) r[x] = o[x]; }); return r;
      },
      set: async (obj) => { const o = read(); const next = { ...o, ...obj }; const c = diff(o, next); write(next); fire(c); }
    },
    onChanged: { addListener: (l) => listeners.push(l) }
  } };
})();`;
const INJECT = [SHIM, CORE, MOBILE].join('\n;\n');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'aums-chrome-'));
const chrome = spawn(process.env.CHROMIUM_BIN || ['/usr/bin/chromium', '/usr/bin/chromium-browser', '/usr/bin/google-chrome-stable', '/usr/bin/google-chrome'].find((b) => fs.existsSync(b)) || '/usr/bin/chromium', ['--headless=new', '--no-sandbox', '--disable-gpu', '--no-first-run',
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
  return {
    send(method, params = {}, sessionId) {
      const i = ++id;
      return new Promise((res, rej) => { pending.set(i, { res, rej }); ws.send(JSON.stringify({ id: i, method, params, sessionId })); });
    },
    on(l) { listeners.push(l); }
  };
}

const cdp = await connect();
const targets = (await cdp.send('Target.getTargets')).targetInfos;
const targetId = targets.find((t) => t.type === 'page').targetId;
const { sessionId } = await cdp.send('Target.attachToTarget', { targetId, flatten: true });
const S = (m, p) => cdp.send(m, p, sessionId);
await S('Page.enable'); await S('Runtime.enable');
await S('Page.addScriptToEvaluateOnNewDocument', { source: INJECT });

const loadWaiters = [];
// Execution contexts by frame id, so a test can run code inside a frame that its parent cannot read (document.domain split).
const contexts = new Map();
cdp.on((msg) => {
  if (msg.sessionId !== sessionId) return;
  if (msg.method === 'Runtime.executionContextCreated') {
    const c = msg.params.context;
    if (c.auxData && c.auxData.isDefault) contexts.set(c.auxData.frameId, c.id);
  } else if (msg.method === 'Runtime.executionContextDestroyed') {
    for (const [k, v] of contexts) if (v === msg.params.executionContextId) contexts.delete(k);
  } else if (msg.method === 'Runtime.executionContextsCleared') contexts.clear();
  if (msg.method === 'Page.loadEventFired') loadWaiters.splice(0).forEach((w) => w());
});

async function ev(expression) {
  const r = await S('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) throw new Error('eval failed: ' + (r.exceptionDetails.exception?.description || r.exceptionDetails.text));
  return r.result.value;
}
// Runs `expression` in the document of the frame whose URL path is `pathname`, readable or not.
async function evIn(pathname, expression) {
  const walk = (n) => [n.frame, ...(n.childFrames || []).flatMap(walk)];
  const frames = walk((await S('Page.getFrameTree')).frameTree);
  const fr = frames.find((f) => new URL(f.url).pathname === pathname);
  if (!fr) throw new Error('no frame at ' + pathname);
  const contextId = contexts.get(fr.id);
  if (!contextId) throw new Error('no context for ' + pathname);
  const r = await S('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true, contextId });
  if (r.exceptionDetails) throw new Error('eval failed: ' + (r.exceptionDetails.exception?.description || r.exceptionDetails.text));
  return r.result.value;
}
async function nav(url) {
  const loaded = new Promise((r) => loadWaiters.push(r));
  await S('Page.navigate', { url });
  await Promise.race([loaded, sleep(15000)]);
  await sleep(150);
}
async function waitFor(desc, fn, ms = 15000) {
  const end = Date.now() + ms; let last;
  while (Date.now() < end) {
    try { const v = await fn(); if (v) return v; last = v; } catch (e) { last = e.message; }
    await sleep(100);
  }
  throw new Error(`timeout waiting for ${desc} (last: ${JSON.stringify(last)})`);
}

// The Sakai frame sits at top > #maincontentframe > #Iframe1 > #sakaiframeId. inSakai(js) runs js with `d` = its document.
const SD = "(function(){var f=function(d,id){var e=d&&d.getElementById(id);return e&&e.tagName==='IFRAME'?e.contentDocument:null};return f(f(f(document,'maincontentframe'),'Iframe1'),'sakaiframeId');})()";
const inSakai = (body) => ev(`(function(){var d=${SD}; if(!d) return null; ${body} })()`);
const inTop = (body) => ev(`(function(){${body}})()`);
const sakaiPath = () => inSakai('return d.location.pathname');
const shot = async (name) => {
  const { data } = await S('Page.captureScreenshot', { format: 'png' });
  fs.writeFileSync(path.join(SHOTS, name), Buffer.from(data, 'base64'));
};
const fetchText = async (p) => (await fetch(BASE + p)).text();

async function freshState() {
  await fetch(BASE + '/__restore');
  await nav(BASE + '/__ping');
  await ev('localStorage.clear(); sessionStorage.clear(); true');
}
async function openTop(w = 360, h = 780) {
  await S('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: true });
  await nav(`${BASE}/aums/Jsp/Core_Common/index.jsp?task=off`);
  await waitFor('top bar', () => inTop(`return !!document.getElementById('aamx-bar')`));
  await waitFor('course panel', () => inSakai(`return !!d.getElementById('aamx-courses')`));
}
// Taps a course tile the way a user would: if its semester is hidden, its chip is tapped first.
const clickTile = async (siteId) => {
  await inSakai(`var g=d.querySelector('#aamx-courses .aamx-tile[data-site="${siteId}"]').closest('.aamx-term');
    if (g.hidden) [...d.querySelectorAll('#aamx-terms .aamx-chip-term')].find(function(x){return x.getAttribute('aria-label')===g.querySelector('.aamx-term-h').textContent}).click();
    return true;`);
  return inSakai(`d.querySelector('#aamx-courses .aamx-term:not([hidden]) .aamx-tile[data-site="${siteId}"]').click(); return true;`);
};
const chipState = () => inSakai(`return [...d.querySelectorAll('#aamx-terms .aamx-chip-term')].map(function(x){return {text:x.textContent, label:x.getAttribute('aria-label'), selected:x.getAttribute('aria-selected'), dim:x.classList.contains('aamx-chip-dim')}})`);
const visibleTiles = () => inSakai(`return [...d.querySelectorAll('#aamx-courses .aamx-term:not([hidden]) .aamx-tile')].map(function(x){return x.dataset.site})`);
const pickChip = (text) => inSakai(`[...d.querySelectorAll('#aamx-terms .aamx-chip-term')].find(function(x){return x.textContent===${JSON.stringify(text)}}).click(); return true;`);
const searchFor = (q) => inSakai(`var i=d.getElementById('aamx-search'); i.value=${JSON.stringify(q)}; i.dispatchEvent(new d.defaultView.Event('input')); return true;`);
// Opens a course from its tile, then the Resources chip on the course page.
async function openResources(siteId) {
  await clickTile(siteId);
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  await inSakai(`[...d.querySelectorAll('#aamx-chips .aamx-chip')].find(function(x){return x.textContent==='Resources'}).click(); return true;`);
}
const chipNames = () => inSakai(`return [...d.querySelectorAll('#aamx-chips .aamx-chip')].map(function(x){return x.textContent})`);
const clickRow = (name, button) => inSakai(`var c=[...d.querySelectorAll('#aamx-list .aamx-row')].find(function(x){return x.querySelector('.aamx-row-name').textContent===${JSON.stringify(name)}}); var b=[...c.querySelectorAll('button')].find(function(x){return x.textContent===${JSON.stringify(button)}}); b.click(); return true;`);
const rowNames = () => inSakai(`return [...d.querySelectorAll('#aamx-list .aamx-row')].map(function(x){return x.querySelector('.aamx-row-name').textContent});`);
const resCrumbs = () => inSakai(`var t=d.querySelector('#aamx-crumbs .aamx-trail'); return t?t.textContent:null;`);

// ---------------- tests ----------------
const tests = [];
const test = (name, fn) => tests.push({ name, fn });
function assert(c, m) { if (!c) throw new Error('assertion failed: ' + m); }

test('portal panel shows only the newest semester (by site id) with full titles that wrap, no sideways scroll (360x780)', async () => {
  await freshState(); await openTop(360, 780);
  const info = await inSakai(`var c=[...d.querySelectorAll('#aamx-courses .aamx-tile')];
    var v=[...d.querySelectorAll('#aamx-courses .aamx-term:not([hidden]) .aamx-tile')];
    var h=v.map(function(x){return x.querySelector('.aamx-tile-title')});
    return {terms:[...d.querySelectorAll('#aamx-courses .aamx-term:not([hidden]) .aamx-term-h')].map(function(x){return x.textContent}),
      chips:[...d.querySelectorAll('#aamx-terms .aamx-chip-term')].map(function(x){return x.textContent}),
      allTitles:c.map(function(x){return x.querySelector('.aamx-tile-title').textContent}),
      titles:h.map(function(x){return x.textContent}), cards:v.length,
      overflow: h[0] ? getComputedStyle(h[0]).textOverflow : null, wrap: h[0] ? getComputedStyle(h[0]).overflowWrap : null,
      sw:d.documentElement.scrollWidth, iw:d.defaultView.innerWidth};`);
  // 1005 and 1006 are the Even term: its site ids are the largest, so it is the default although the Odd term is first.
  assert(info.cards === 2, 'two visible cards: ' + info.cards);
  assert(JSON.stringify(info.terms) === JSON.stringify(['2025-2026 Even Semester']), 'visible terms: ' + info.terms);
  assert(JSON.stringify(info.chips) === JSON.stringify(['2026-27 Odd', '2025-26 Even']), 'chips: ' + info.chips);
  assert(info.allTitles.length === 6, 'six tiles in the DOM (hidden term kept): ' + info.allTitles.length);
  assert(info.allTitles.includes('22ADM211 · R.CYS.1'), 'ambiguous code: ' + info.allTitles);
  assert(info.allTitles.includes('Fake Foundations of Testing'), 'portal title: ' + info.allTitles);
  assert(JSON.stringify(info.titles) === JSON.stringify(['21FAK102 · R.FAK.1', '21FAK103 · R.FAK.2']), 'visible titles: ' + info.titles);
  // Live Sakai's main#content is a flex container: in a short flex parent the panel must keep its full height.
  const fit = await inSakai(`var p=d.getElementById('aamx-courses'), m=p.parentElement, s=m.style.cssText;
    m.style.cssText += ';display:flex;flex-direction:column;height:300px';
    var r={shrink:getComputedStyle(p).flexShrink, h:p.offsetHeight, content:p.scrollHeight};
    m.style.cssText = s; return r;`);
  assert(fit.shrink === '0' && fit.h >= fit.content - 1, 'panel shrinks in a flex parent: ' + JSON.stringify(fit));
  assert(info.overflow !== 'ellipsis' && info.wrap === 'break-word', 'titles wrap: ' + info.overflow + ' ' + info.wrap);
  assert(info.sw <= info.iw, `no sideways scroll: ${info.sw} > ${info.iw}`);
  await shot('courses-360.png');
});

test('semester chips: one per term, shortened labels, newest term selected, its tiles only (360px)', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('default chip selected', async () => (await chipState()).some((c) => c.selected === 'true'));
  const chips = await chipState();
  assert(JSON.stringify(chips.map((c) => c.text)) === JSON.stringify(['2026-27 Odd', '2025-26 Even']), 'chip texts: ' + JSON.stringify(chips));
  assert(JSON.stringify(chips.map((c) => c.label)) === JSON.stringify(['2026-2027 Odd Semester', '2025-2026 Even Semester']), 'chip labels: ' + JSON.stringify(chips));
  assert(JSON.stringify(chips.map((c) => c.selected)) === JSON.stringify(['false', 'true']), 'selected chip: ' + JSON.stringify(chips));
  assert(JSON.stringify(await visibleTiles()) === JSON.stringify(['1005', '1006']), 'default tiles: ' + JSON.stringify(await visibleTiles()));
  const roles = await inSakai(`return d.getElementById('aamx-terms').getAttribute('role') === 'tablist' && [...d.querySelectorAll('#aamx-terms .aamx-chip-term')].every(function(x){return x.getAttribute('role') === 'tab'})`);
  assert(roles, 'tablist and tab roles');
  const look = await inSakai(`var c=[...d.querySelectorAll('#aamx-terms .aamx-chip-term')]; var a=getComputedStyle(c[0]), b=getComputedStyle(c[1]);
    return {idle:[a.backgroundColor,a.color,a.borderRadius,a.minHeight,a.fontSize], on:[b.backgroundColor,b.color]};`);
  assert(JSON.stringify(look.idle) === JSON.stringify(['rgb(255, 255, 255)', 'rgb(176, 16, 63)', '999px', '48px', '14px']), 'idle chip: ' + JSON.stringify(look));
  assert(JSON.stringify(look.on) === JSON.stringify(['rgb(176, 16, 63)', 'rgb(255, 255, 255)']), 'selected chip: ' + JSON.stringify(look));
  const gap = await inSakai(`return getComputedStyle(d.getElementById('aamx-terms')).columnGap`);
  assert(gap === '8px', 'chip gap: ' + gap);
  await shot('courses-terms-360.png');
});

test('tapping the other chip shows only its tiles, saves it, and a reload selects the same semester', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('default chip selected', async () => (await chipState()).some((c) => c.selected === 'true'));
  await pickChip('2026-27 Odd');
  assert(JSON.stringify(await visibleTiles()) === JSON.stringify(['1001', '1002', '1003', '1004']), 'odd tiles: ' + JSON.stringify(await visibleTiles()));
  assert(JSON.stringify((await chipState()).map((c) => c.selected)) === JSON.stringify(['true', 'false']), 'odd chip selected');
  assert(await ev(`JSON.parse(localStorage.getItem('aums-shim-local')).aumsTerm`) === '2026-2027 Odd Semester', 'term saved under aumsTerm');
  await openTop(360, 780);
  await waitFor('saved semester selected after reload', async () => JSON.stringify((await chipState()).map((c) => c.selected)) === JSON.stringify(['true', 'false']), 15000);
  assert(JSON.stringify(await visibleTiles()) === JSON.stringify(['1001', '1002', '1003', '1004']), 'tiles after reload: ' + JSON.stringify(await visibleTiles()));
});

test('one semester: the chip row is hidden and its tiles still show', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('two chips', async () => (await chipState()).length === 2);
  // Remove the 2025-2026 group from the portal's term list; the panel re-renders from what is left.
  await inSakai(`[...d.querySelectorAll('#selectSiteModal .fav-sites-term')][1].remove(); d.getElementById('aamx-courses').remove(); return true;`);
  await waitFor('chip row hidden', () => inSakai(`var r=d.getElementById('aamx-terms'); return !!r && r.hidden && getComputedStyle(r).display === 'none'`), 10000);
  assert(JSON.stringify(await visibleTiles()) === JSON.stringify(['1001', '1002', '1003', '1004']), 'tiles: ' + JSON.stringify(await visibleTiles()));
});

test('a search finds a course in the hidden semester with its header; clearing returns to the chosen semester', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('default chip selected', async () => (await chipState()).some((c) => c.selected === 'true'));
  await searchFor('21fak999');
  const during = await inSakai(`var all=[...d.querySelectorAll('#aamx-courses .aamx-term')];
    return {heads: all.filter(function(x){return !x.hidden}).map(function(x){return x.querySelector('.aamx-term-h').textContent}),
      tiles: [...d.querySelectorAll('#aamx-courses .aamx-term:not([hidden]) .aamx-tile')].map(function(x){return x.dataset.site}),
      chips: [...d.querySelectorAll('#aamx-terms .aamx-chip-term')].map(function(x){return x.getAttribute('aria-selected') + ' ' + x.classList.contains('aamx-chip-dim')})};`);
  assert(JSON.stringify(during.heads) === JSON.stringify(['2026-2027 Odd Semester']), 'search header: ' + JSON.stringify(during));
  assert(JSON.stringify(during.tiles) === JSON.stringify(['1004']), 'search tiles: ' + JSON.stringify(during));
  assert(JSON.stringify(during.chips) === JSON.stringify(['false true', 'false true']), 'chips while searching: ' + JSON.stringify(during.chips));
  await searchFor('');
  await waitFor('chosen semester back', async () => JSON.stringify(await visibleTiles()) === JSON.stringify(['1005', '1006']), 5000);
  const after = await chipState();
  assert(JSON.stringify(after.map((c) => c.selected)) === JSON.stringify(['false', 'true']) && after.every((c) => !c.dim), 'chips after clearing: ' + JSON.stringify(after));
});

test('search by code narrows the list; duplicate codes stay distinguishable', async () => {
  await freshState(); await openTop(360, 780);
  await inSakai(`var i=d.getElementById('aamx-search'); i.value='21fak101'; i.dispatchEvent(new d.defaultView.Event('input')); return true;`);
  const meta = await inSakai(`return [...d.querySelectorAll('#aamx-courses .aamx-tile-meta')].map(function(x){return x.textContent})`);
  assert(meta.length === 2, 'two cards for 21FAK101: ' + JSON.stringify(meta));
  assert(meta[0] !== meta[1], 'secondary lines differ: ' + JSON.stringify(meta));
  assert(meta.some((m) => m.includes('R.FAK.1')) && meta.some((m) => m.includes('R.Com.16')), 'both sections shown');
});

test('search finds an ambiguous course by code', async () => {
  await freshState(); await openTop(360, 780);
  await inSakai(`var i=d.getElementById('aamx-search'); i.value='22ADM211'; i.dispatchEvent(new d.defaultView.Event('input')); return true;`);
  const n = await inSakai(`return d.querySelectorAll('#aamx-courses .aamx-tile').length`);
  assert(n === 1, 'one card for 22ADM211: ' + n);
  const none = await inSakai(`var i=d.getElementById('aamx-search'); i.value='zzz-none'; i.dispatchEvent(new d.defaultView.Event('input')); return d.getElementById('aamx-course-list').textContent`);
  assert(none === 'No courses match', 'empty search message: ' + none);
});

test('an uncertain course title can be verified, saved by class, and used in the course page', async () => {
  await freshState(); await openTop(360, 780);
  const prompt = "d.querySelector('[aria-label^=\"Verify title for 22ADM211\"]')";
  await waitFor('verify action', () => inSakai('return !!' + prompt));
  assert(await inSakai("return !d.querySelector('.aamx-tile[data-site=\"1001\"]').closest('.aamx-course-tile-wrap')"), 'official title has no verify action');
  await searchFor('22ADM211');
  await inSakai(prompt + '.click(); return true;');
  await waitFor('suggestions', () => inSakai("return !!d.getElementById('aamx-title-choices')"));
  const before = await inSakai("return d.getElementById('aamx-title-input').value");
  assert(before === '', 'a suggestion must be chosen by the user');
  await inSakai("d.querySelector('#aamx-title-dialog button[type=button]').click(); return true;");
  await waitFor('closed prompt', () => inSakai("return !d.getElementById('aamx-title-dialog')"));
  assert(await inSakai("return d.querySelector('.aamx-tile[data-site=\"1003\"]').textContent.includes('22ADM211')"), 'cancel preserves the code');
  await inSakai(prompt + '.click(); return true;');
  await waitFor('reopened suggestions', () => inSakai("return !!d.getElementById('aamx-title-choices')"));
  await inSakai("var s=d.getElementById('aamx-title-choices'); s.value='Leadership from Ramayana'; " +
    "s.dispatchEvent(new d.defaultView.Event('change')); d.querySelector('#aamx-title-dialog form').requestSubmit(); return true;");
  const name = "return d.querySelector('.aamx-tile[data-site=\"1003\"] .aamx-tile-title').textContent === 'Leadership from Ramayana'";
  await waitFor('confirmed title', () => inSakai(name));
  await openTop(360, 780);
  await waitFor('title after reload', () => inSakai(name));
  await searchFor('Leadership from Ramayana');
  assert(await inSakai("return d.querySelectorAll('.aamx-tile').length === 1"), 'search finds the confirmed tile');
  await clickTile('1003');
  await waitFor('course header', () => inSakai("return d.querySelector('#aamx-course h2')?.textContent === 'Leadership from Ramayana'"));
});

test('tapping a course tile opens that course (1001)', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1001');
  await waitFor('course home', async () => (await sakaiPath()) === '/portal/site/1001', 15000);
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 15000);
});

test('course page: Resources is the first chip, crimson, and opens Resources (1001)', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1001');
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  const chips = await chipNames();
  assert(chips[0] === 'Resources', 'first chip: ' + JSON.stringify(chips));
  const bg = await inSakai(`return getComputedStyle([...d.querySelectorAll('#aamx-chips .aamx-chip')][0]).backgroundColor`);
  assert(bg === 'rgb(176, 16, 63)', 'Resources chip background: ' + bg);
  await shot('course-page-360.png');
  await inSakai(`[...d.querySelectorAll('#aamx-chips .aamx-chip')][0].click(); return true;`);
  await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
  assert((await sakaiPath()) === '/portal/site/1001/tool/rsc-1001', 'path: ' + await sakaiPath());
  assert((await resCrumbs()) === 'Site Resources', 'root crumb: ' + await resCrumbs());
  await shot('resources-360.png');
});

test('theme from the app: course titles and the Resources chip use the green, chip text white', async () => {
  await freshState();
  await ev("localStorage.setItem('aums-shim-theme', '#1a7f37'); true");
  await openTop(360, 780);
  await waitFor('green course title', () => inSakai(`var t=d.querySelector('#aamx-courses .aamx-tile-title');
    return !!t && getComputedStyle(t).color === 'rgb(26, 127, 55)';`), 10000);
  await shot('courses-green-360.png');
  await clickTile('1001');
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  const chip = await inSakai(`var c=[...d.querySelectorAll('#aamx-chips .aamx-chip')][0];
    var cs=getComputedStyle(c); return {text:c.textContent, bg:cs.backgroundColor, fg:cs.color};`);
  assert(chip.text === 'Resources', 'first chip: ' + JSON.stringify(chip));
  assert(chip.bg === 'rgb(26, 127, 55)', 'Resources chip background: ' + chip.bg);
  assert(chip.fg === 'rgb(255, 255, 255)', 'Resources chip text: ' + chip.fg);
  const tiles = await inSakai(`var c=[...d.querySelectorAll('#aamx-chips .aamx-chip')]; return getComputedStyle(c[1]).color;`);
  assert(tiles === 'rgb(26, 127, 55)', 'other chip text: ' + tiles);
  await ev("localStorage.removeItem('aums-shim-theme'); true");
});

test('no answer from the app: course titles and the Resources chip keep the default crimson', async () => {
  await freshState();
  await openTop(360, 780);
  await waitFor('crimson course title', () => inSakai(`var t=d.querySelector('#aamx-courses .aamx-tile-title');
    return !!t && getComputedStyle(t).color === 'rgb(176, 16, 63)';`), 10000);
  await clickTile('1001');
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  const bg = await inSakai(`return getComputedStyle([...d.querySelectorAll('#aamx-chips .aamx-chip')][0]).backgroundColor`);
  assert(bg === 'rgb(176, 16, 63)', 'default Resources chip background: ' + bg);
});

test('assignment page keeps course tool chips; Back returns to the course tool list (1001)', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1001');
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  await inSakai(`[...d.querySelectorAll('#aamx-chips .aamx-chip')].find(function(x){return x.textContent==='Assignments'}).click(); return true;`);
  await waitFor('assignment page', async () => (await sakaiPath()) === '/portal/site/1001/tool/asn-1001', 20000);
  await waitFor('chips on assignment', () => inSakai(`return !!d.getElementById('aamx-chips') && !!d.getElementById('aamx-assignment-marker')`));
  const onTool = await chipNames();
  assert(onTool.includes('Resources') && onTool.includes('Assignments'), 'chips on assignment: ' + JSON.stringify(onTool));
  assert(onTool.includes('Announcements'), 'other tools still listed: ' + JSON.stringify(onTool));
  await inSakai(`d.defaultView.history.back(); return true;`);
  await waitFor('course home after back', async () => (await sakaiPath()) === '/portal/site/1001', 15000);
  await waitFor('chips after back', () => inSakai(`return !!d.getElementById('aamx-chips')`));
  const home = await chipNames();
  assert(home.includes('Assignments') && home.includes('Resources'), 'chips after back: ' + JSON.stringify(home));
});

test('course without a Resources tool shows no Resources chip (1004)', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1004');
  await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
  const chips = await chipNames();
  assert(chips.length > 0 && !chips.includes('Resources'), 'chips: ' + JSON.stringify(chips));
  assert((await sakaiPath()) === '/portal/site/1004', 'stays on course home');
});

test('course tiles are a grid: at least 3 columns at 360px and 2 at 320px', async () => {
  for (const [w, min] of [[360, 3], [320, 2]]) {
    await freshState(); await openTop(w, 780);
    // The Odd semester has four tiles, enough to fill three columns at 360px (the default Even semester has two).
    await pickChip('2026-27 Odd');
    const cols = await inSakai(`var t=[...d.querySelector('#aamx-courses .aamx-term:not([hidden]) .aamx-grid').querySelectorAll('.aamx-tile')];
      var top=t[0].offsetTop; return new Set(t.filter(function(x){return x.offsetTop===top}).map(function(x){return x.offsetLeft})).size;`);
    assert(cols >= min, `${w}px: ${cols} tile columns, want >= ${min}`);
  }
});

test('Resources list shows folder, file, link, empty and hidden rows; no self row; original table hidden', async () => {
  await freshState(); await openTop(360, 780);
  await openResources('1001');
  await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
  const kinds = await inSakai(`return [...d.querySelectorAll('#aamx-list .aamx-row')].map(function(x){return x.dataset.kind})`);
  assert(JSON.stringify(kinds) === JSON.stringify(['folder', 'file', 'folder', 'file', 'file', 'link', 'empty-folder', 'file']), 'kinds: ' + JSON.stringify(kinds));
  const names = await rowNames();
  assert(!names.includes('Site Resources'), 'root self row skipped');
  const hidden = await inSakai(`return [...d.querySelectorAll('#aamx-list .aamx-row')].filter(function(x){return x.textContent.includes('(hidden)')}).map(function(x){return x.querySelector('.aamx-row-name').textContent})`);
  assert(JSON.stringify(hidden) === JSON.stringify(['Draft notes (unreleased).pdf']), 'hidden rows: ' + JSON.stringify(hidden));
  const indent = await inSakai(`return [...d.querySelectorAll('#aamx-list .aamx-row')].map(function(x){return x.style.marginInlineStart||'0'})`);
  assert(indent[2] === '16px' && indent[3] === '32px', 'nested indent: ' + JSON.stringify(indent));
  assert(await inSakai(`return d.querySelector('table.aamx-hide') !== null`), 'original table hidden');
  assert(await inSakai(`return getComputedStyle(d.querySelector('table.aamx-hide')).display === 'none'`), 'original table display none');
  assert(await inSakai(`return getComputedStyle(d.querySelector('#aamx-list .aamx-row-name')).overflowWrap === 'break-word'`), 'names wrap');
  // Live Sakai nests its tree panel in the first crumb: the top folder has no Up and no panel text in the path.
  assert(!(await inSakai(`return !!d.querySelector('#aamx-crumbs .aamx-up')`)), 'no Up at the top folder');
  const trail = await inSakai(`return d.querySelector('#aamx-crumbs .aamx-trail').textContent`);
  assert(trail === 'Site Resources', 'top folder path: ' + JSON.stringify(trail));
  await shot('resources-list-360.png');
});

test('nested folder opens, and Up returns to the parent folder', async () => {
  await freshState(); await openTop(360, 780);
  await openResources('1001');
  await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
  await clickRow('Reading list', 'Open folder');
  // Reading 1.pdf is also a flattened row on the root page, so wait for the page without the root's Syllabus row.
  await waitFor('reading folder', async () => { const n = await rowNames(); return n.includes('Reading 1.pdf') && !n.includes('Syllabus 21FAK101.pdf'); }, 20000);
  assert((await resCrumbs()).includes('Reading list'), 'trail: ' + await resCrumbs());
  await inSakai(`d.querySelector('#aamx-crumbs .aamx-up').click(); return true;`);
  await waitFor('week 1 folder after Up', async () => (await rowNames()).includes('Lecture 1 notes.pdf') && !(await rowNames()).includes('Reading 1.pdf'), 20000);
  await inSakai(`d.querySelector('#aamx-crumbs .aamx-up').click(); return true;`);
  await waitFor('root after second Up', async () => (await rowNames()).includes('Syllabus 21FAK101.pdf'), 20000);
  assert((await resCrumbs()) === 'Site Resources', 'back at root: ' + await resCrumbs());
});

test('Save triggers a download request for the file', async () => {
  await freshState(); await openTop(360, 780);
  await openResources('1001');
  await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
  const before = JSON.parse(await fetchText('/__log')).length;
  await clickRow('Syllabus 21FAK101.pdf', 'Save');
  await waitFor('download request', async () => JSON.parse(await fetchText('/__log')).includes('/access/content/group/1001/syllabus.pdf'), 15000);
  assert(JSON.parse(await fetchText('/__log')).length > before, 'request logged');
  const head = await fetch(BASE + '/access/content/group/1001/syllabus.pdf');
  assert((head.headers.get('content-disposition') || '').startsWith('attachment'), 'attachment disposition');
});

test('empty folder shows the empty message', async () => {
  await freshState(); await openTop(360, 780);
  await openResources('1001');
  await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
  await clickRow('Week 3 — Empty', 'Open');
  await waitFor('empty message', () => inSakai(`var r=d.getElementById('aamx-res'); return !!r && r.textContent.includes('This folder is empty.')`), 20000);
  assert((await rowNames()).length === 0, 'no rows in empty folder');
});

test('session expiry shows the sign-in message in the frame and recovers after restore', async () => {
  await freshState();
  await fetch(BASE + '/__expire');
  await S('Emulation.setDeviceMetricsOverride', { width: 360, height: 780, deviceScaleFactor: 1, mobile: true });
  await nav(`${BASE}/aums/Jsp/Core_Common/index.jsp?task=off`);
  await waitFor('expired message', () => inSakai(`var e=d.getElementById('aamx-expired'); return !!e && e.textContent.includes('Your AUMS session has ended.')`), 20000);
  assert(await inSakai(`return !!d.querySelector('#aamx-expired button')`), 'sign-in button present');
  await fetch(BASE + '/__restore');
  await openTop(360, 780);
  assert(!(await inSakai(`return !!d.getElementById('aamx-expired')`)), 'message gone after restore');
});

test('Original layout removes every aamx- element, style and viewport meta; Phone layout brings them back', async () => {
  await freshState(); await openTop(360, 780);
  await inTop(`document.getElementById('aamx-toggle').click(); return true;`);
  await waitFor('original layout', () => inTop(`return !document.getElementById('aamx-style')`), 10000);
  const left = await inTop(`return document.querySelectorAll('[id^="aamx-"]:not(#aamx-restore), [class*="aamx-"]').length`);
  assert(await inTop(`return !!document.getElementById('aamx-restore')`), 'Phone layout pill shown in original layout');
  const leftSakai = await inSakai(`return document.querySelectorAll ? d.querySelectorAll('[id^="aamx-"], [class*="aamx-"]').length + (d.getElementById('aamx-style')?1:0) : -1`);
  assert(left === 0, 'top aamx elements left: ' + left);
  assert(leftSakai === 0, 'sakai aamx elements left: ' + leftSakai);
  assert(!(await inTop(`return !!document.querySelector('meta[name="viewport"]')`)), 'viewport meta removed');
  assert(await inTop(`return !!document.querySelector('.page-sidebar-wrapper') && getComputedStyle(document.querySelector('.page-sidebar-wrapper')).display !== 'none'`), 'AUMS sidebar visible again');
  const sakaiAfter = await inSakai(`return d.defaultView.frameElement.getAttribute('style')`);
  // The fixture sets width:100%;height:1000px inline. The layout never edits it, so it is exactly as served.
  assert(sakaiAfter === 'width:100%;height:1000px', `sakai frame inline style untouched: "${sakaiAfter}"`);
  const fitLeft = await inTop(`var out=[]; var chain=function(doc){ var h=doc.documentElement;
      if (h.classList.contains('aamx-fit')) out.push('class'); if (/--aamx-top/.test(h.getAttribute('style')||'')) out.push('prop');
      return doc; };
    var m=chain(document); var md=chain(document.getElementById('maincontentframe').contentDocument);
    chain(md.getElementById('Iframe1').contentDocument); return out;`);
  assert(fitLeft.length === 0, 'aamx-fit class or --aamx-top-* properties left after Original layout: ' + fitLeft);
  await inTop(`document.getElementById('aamx-btn-courses') === null`);
  // Return to the phone layout with the pill, the only control left in original mode.
  await inTop(`document.getElementById('aamx-restore').click(); return true;`);
  assert(!(await inTop(`return !!document.getElementById('aamx-restore')`)), 'pill removed in phone layout');
  await waitFor('bar back', () => inTop(`return !!document.getElementById('aamx-bar')`), 10000);
  await waitFor('panel back', () => inSakai(`return !!d.getElementById('aamx-courses')`), 10000);
  assert(await inTop(`return !!document.querySelector('meta[name="viewport"]')`), 'viewport meta back');
});

test('top bar buttons: Grades, Marks and Registration load their AUMS frames', async () => {
  await freshState(); await openTop(360, 780);
  const pairs = [['aamx-btn-grades', 'StudentGrade'], ['aamx-btn-marks', 'Marks'], ['aamx-btn-registration', 'StudentCourseRegistration']];
  for (const [id, needle] of pairs) {
    await inTop(`document.getElementById('${id}').click(); return true;`);
    await waitFor(id, () => inTop(`return document.getElementById('maincontentframe').getAttribute('src').includes('${needle}')`), 5000);
  }
});

test('Courses button returns the Sakai frame to workspace home', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1001');
  await waitFor('course home', async () => (await sakaiPath()) === '/portal/site/1001', 15000);
  await inTop(`document.getElementById('aamx-btn-courses').click(); return true;`);
  await waitFor('workspace home', async () => (await sakaiPath()).startsWith('/portal/site/%7E'), 15000);
  await waitFor('panel again', () => inSakai(`return !!d.getElementById('aamx-courses')`), 15000);
});

// Each of the three nested frames gets the rest of its OWN document's viewport: height = innerHeight - frame top.
const FRAME_FIT = `(function(){var out=[]; var add=function(doc,id){var f=doc.getElementById(id), w=doc.defaultView;
    var r=f.getBoundingClientRect(); out.push({id:id, h:r.height, top:r.top+w.scrollY, ih:w.innerHeight,
      fit:doc.documentElement.classList.contains('aamx-fit'), prop:doc.documentElement.style.getPropertyValue('--aamx-top-'+id), inline:f.style.height});
    return f.contentDocument;};
  var md=add(document,'maincontentframe'); var id=add(md,'Iframe1'); add(id,'sakaiframeId'); return out;})()`;
const fitProblems = (rows) => rows.flatMap((r) => {
  const want = Math.max(240, r.ih - Math.round(r.top));
  const p = [];
  if (Math.abs(r.h - want) > 2) p.push(`${r.id} height ${r.h} != ${want} (innerHeight ${r.ih}, top ${r.top})`);
  if (!r.fit) p.push(`${r.id} host lacks html.aamx-fit`);
  if (!r.prop) p.push(`${r.id} host lacks --aamx-top-${r.id}`);
  return p;
});

test('each nested frame fits the rest of its own document viewport and stays put for 6 s (360x780)', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('frames fitted', async () => fitProblems(await ev(FRAME_FIT)).length === 0, 10000);
  const first = await ev(FRAME_FIT);
  assert(first.every((r) => r.h > 300 && r.h <= 780), 'plausible heights: ' + JSON.stringify(first.map((r) => r.h)));
  for (let i = 0; i < 6; i++) {
    await sleep(1000);
    const rows = await ev(FRAME_FIT);
    assert(fitProblems(rows).length === 0, 'sample ' + i + ': ' + fitProblems(rows));
    assert(rows.every((r, k) => Math.abs(r.h - first[k].h) <= 1), `no growth at sample ${i}: ${rows.map((r) => r.h)} vs ${first.map((r) => r.h)}`);
  }
  assert(await inTop(`return document.documentElement.scrollWidth <= innerWidth`), 'top has no sideways scroll');
});

test('no sideways scroll at 320, 360 and 412 on the courses, course and resources pages', async () => {
  for (const w of [320, 360, 412]) {
    await freshState(); await openTop(w, 780);
    const r = await inSakai(`return {sw:d.documentElement.scrollWidth, iw:d.defaultView.innerWidth}`);
    assert(r.sw <= r.iw, `courses ${w}: ${r.sw} > ${r.iw}`);
    assert(await inTop(`return document.documentElement.scrollWidth <= innerWidth`), `top ${w}: sideways scroll`);
    await clickTile('1001');
    await waitFor('course page', () => inSakai(`return !!d.getElementById('aamx-course')`), 20000);
    const c = await inSakai(`return {sw:d.documentElement.scrollWidth, iw:d.defaultView.innerWidth}`);
    assert(c.sw <= c.iw, `course ${w}: ${c.sw} > ${c.iw}`);
    await inSakai(`[...d.querySelectorAll('#aamx-chips .aamx-chip')][0].click(); return true;`);
    await waitFor('resources page', () => inSakai(`return !!d.getElementById('aamx-res')`), 20000);
    const q = await inSakai(`return {sw:d.documentElement.scrollWidth, iw:d.defaultView.innerWidth}`);
    assert(q.sw <= q.iw, `resources ${w}: ${q.sw} > ${q.iw}`);
  }
});

test('tiles, search box and Sakai body follow Editorial Contrast in light and dark mode', async () => {
  const probe = () => inSakai(`var t=d.querySelector('#aamx-courses .aamx-tile'); var s=d.getElementById('aamx-search');
    return {tile:getComputedStyle(t).backgroundColor, search:getComputedStyle(s).backgroundColor, body:getComputedStyle(d.body).backgroundColor};`);
  await freshState(); await openTop(360, 780);
  const light = await probe();
  assert(light.tile === 'rgb(255, 255, 255)', 'light tile: ' + JSON.stringify(light));
  assert(light.search === 'rgb(255, 255, 255)', 'light search: ' + JSON.stringify(light));
  assert(light.body === 'rgb(255, 255, 255)', 'light body: ' + JSON.stringify(light));
  await S('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
  try {
    await openTop(360, 780);
    const dark = await probe();
    assert(dark.tile === 'rgb(0, 0, 0)', 'dark tile: ' + JSON.stringify(dark));
    assert(dark.search === 'rgb(0, 0, 0)', 'dark search: ' + JSON.stringify(dark));
    assert(dark.body === 'rgb(0, 0, 0)', 'dark body: ' + JSON.stringify(dark));
    await shot('courses-dark-360.png');
  } finally {
    await S('Emulation.setEmulatedMedia', { features: [] });
  }
});

// Document Expired is simulated, not reproduced: the frame's src attribute stays same-origin while its window is moved to
// another origin (localhost, not the page host), so the page can no longer read it. The guard pings it, hears nothing for
// PING_WAIT_MS (2.5 s), and reloads it on the next 1 s tick: well inside 2.5 s + 2 s + the reload itself.
test('Document Expired: an unreadable same-origin Sakai frame is reloaded to its own page once the ping goes unanswered (PING_WAIT_MS + guard ticks)', async () => {
  await freshState();
  await nav(`${BASE}/portal/site/fake-frame`);
  await waitFor('calendar frame loaded', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return !!f.contentDocument.getElementById('fake-cal'); } catch (e) { return false; }`), 10000);
  await inTop(`document.getElementById('portletMainIframe').contentWindow.location.href = 'http://localhost:${PORT}/__ping'; return true;`);
  await waitFor('frame unreadable', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return f.contentDocument === null; } catch (e) { return true; }`), 5000);
  const lostAt = Date.now();
  await waitFor('calendar back in frame', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return !!f.contentDocument && !!f.contentDocument.getElementById('fake-cal') && f.contentDocument.location.pathname === '/portal/tool/fake-cal/calendar'; } catch (e) { return false; }`), 5000);
  assert(Date.now() - lostAt >= 2000, 'not reloaded before the ping wait: ' + (Date.now() - lostAt) + ' ms');
  const src = await inTop(`return document.getElementById('portletMainIframe').getAttribute('src')`);
  assert(new URL(src, BASE).pathname === '/portal/tool/fake-cal/calendar', 'src attribute points at the same page: ' + src);
});

test('Calendar "Full details..." opens as its own page and leaves the course page as it was', async () => {
  await freshState();
  await nav(`${BASE}/portal/site/fake-frame`);
  await waitFor('calendar frame loaded', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return !!f.contentDocument.getElementById('fake-full'); } catch (e) { return false; }`), 10000);
  const opened = await inTop(`var w=document.getElementById('portletMainIframe').contentWindow; var calls=[];
    w.open = function(u, t){ calls.push([String(u), t]); return null; };
    w.document.getElementById('fake-full').click();
    return calls;`);
  assert(opened.length === 1 && /\/portal\/directtool\/fake-sched\?.*sakai_action=doDescription/.test(opened[0][0]) && opened[0][1] === '_blank',
    'window.open call: ' + JSON.stringify(opened));
  await new Promise((r) => setTimeout(r, 500));
  assert(await inTop(`return location.pathname === '/portal/site/fake-frame'`), 'course page stayed');
  assert(await inTop(`var f=document.getElementById('portletMainIframe'); try { return !!f.contentDocument.getElementById('fake-cal'); } catch (e) { return false; }`), 'calendar frame stayed');
});

// ---------------- regression tests for the live-phone failures (frame growth, spurious reloads, drifting dialog) ----------------
const hits = async () => JSON.parse(await fetchText('/__hits'));
const FRAME_CHAIN = `var m=document.getElementById('maincontentframe'), md=m.contentDocument, i=md.getElementById('Iframe1'), id=i.contentDocument, s=id.getElementById('sakaiframeId');`;
const frameHeights = () => ev(`(function(){${FRAME_CHAIN} return [m,i,s].map(function(f){return Math.round(f.getBoundingClientRect().height*10)/10})})()`);

test('Frames never grow: AUMS-style scrollHeight sizing scripts and a 20px-taller portal leave every frame height stable for 8 s', async () => {
  await freshState();
  await fetch(BASE + '/__mode?grow=1');
  await openTop(360, 780);
  await sleep(1500);
  // The mimic is live: the page scripts keep writing inline heights, which our stylesheet must outrank.
  const inline = (await ev(FRAME_FIT)).map((r) => r.inline);
  assert(inline.every((v) => /px$/.test(v)), 'the AUMS-style sizing script is running: ' + inline);
  const first = await frameHeights();
  for (let i = 0; i < 8; i++) {
    await sleep(1000);
    const h = await frameHeights();
    assert(h.every((v, k) => Math.abs(v - first[k]) <= 1 && v <= 780), `heights grew at ${i + 1} s: ${h} vs ${first}`);
  }
  const rows = await ev(FRAME_FIT);
  assert(fitProblems(rows).length === 0, 'fit: ' + fitProblems(rows));
});

test('Live Sakai frame unreadable by its parent is never reloaded (document.domain split, 22 s)', async () => {
  await freshState();
  await fetch(BASE + '/__mode?domain=1');
  await fetch(BASE + '/__hits?reset=1');
  await S('Emulation.setDeviceMetricsOverride', { width: 360, height: 780, deviceScaleFactor: 1, mobile: true });
  await nav(`${BASE}/aums/Jsp/Core_Common/index.jsp?task=off`);
  await waitFor('top bar', () => inTop(`return !!document.getElementById('aamx-bar')`));
  await waitFor('portal panel', () => evIn('/portal', `!!document.getElementById('aamx-courses')`));
  // The split is real: top reads the StaffHomePage frame, but neither it nor /index.jsp can read their live child.
  assert(await ev(`document.getElementById('maincontentframe').contentDocument !== null`), 'top can read maincontentframe');
  assert(await ev(`(function(){try { return document.getElementById('maincontentframe').contentDocument.getElementById('Iframe1').contentDocument === null; } catch (e) { return true; }})()`), 'top cannot read Iframe1 document');
  assert(await evIn('/aums/Jsp/DefineComponent/StaffHomePage.jsp', `(function(){try { return document.getElementById('Iframe1').contentDocument === null; } catch (e) { return true; }})()`), 'StaffHomePage cannot read /index.jsp');
  assert(await evIn('/index.jsp', `(function(){try { return document.getElementById('sakaiframeId').contentDocument === null; } catch (e) { return true; }})()`), '/index.jsp cannot read its portal child');
  const t0 = Date.now();
  for (;;) {
    const h = await hits();
    for (const p of ['/portal', '/index.jsp', '/aums/Jsp/DefineComponent/StaffHomePage.jsp']) {
      assert(h[p] === 1, `${p} was requested ${h[p]} times after ${Math.round((Date.now() - t0) / 1000)} s (expected 1): ${JSON.stringify(h)}`);
    }
    if (Date.now() - t0 > 22000) break;
    await sleep(1000);
  }
  assert(await evIn('/portal', `!!document.getElementById('aamx-courses')`), 'portal still shows the course panel');
  // And the frames still fit although nothing above them can read the child documents.
  const rows = await Promise.all([['/aums/Jsp/Core_Common/index.jsp', 'maincontentframe'], ['/aums/Jsp/DefineComponent/StaffHomePage.jsp', 'Iframe1'], ['/index.jsp', 'sakaiframeId']].map(([pth, id]) =>
    evIn(pth, `(function(){var f=document.getElementById('${id}'); var r=f.getBoundingClientRect(); return {id:'${id}', h:r.height, top:r.top+scrollY, ih:innerHeight, fit:document.documentElement.classList.contains('aamx-fit'), prop:document.documentElement.style.getPropertyValue('--aamx-top-${id}')}})()`)));
  assert(fitProblems(rows).length === 0, 'fit in split mode: ' + fitProblems(rows));
});

test('Verify title dialog stays put for 10 s of background DOM changes; saving replaces only that tile; the title survives a reload', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('verify action', () => inSakai(`return !!d.querySelector('[aria-label^="Verify title for 22ADM211"]')`));
  await pickChip('2026-27 Odd');
  await inSakai(`d.defaultView.__refs = [...d.querySelectorAll('#aamx-courses .aamx-term, #aamx-courses .aamx-tile, #aamx-courses .aamx-course-tile-wrap')];
    d.defaultView.__wrap = d.querySelector('.aamx-course-tile-wrap[data-site="1003"]'); return true;`);
  assert((await inSakai(`return d.defaultView.__refs.length`)) >= 6, 'several tiles present');
  await inSakai(`d.querySelector('[aria-label^="Verify title for 22ADM211"]').click(); return true;`);
  await waitFor('dialog open with its suggestions', () => inSakai(`var x=d.getElementById('aamx-title-dialog'); return !!x && x.open && !!d.getElementById('aamx-title-choices')`));
  // Simulated background refresh: the page keeps adding and removing nodes in every frame level.
  await inSakai(`var w=d.defaultView; w.__churn=w.setInterval(function(){var n=d.createElement('div'); n.className='fake-refresh'; n.textContent='x'; d.getElementById('content').appendChild(n);
    setTimeout(function(){n.remove()},60)},120); return true;`);
  await ev(`window.__churn=setInterval(function(){var n=document.createElement('i'); document.body.appendChild(n); setTimeout(function(){n.remove()},50)},150); true`);
  const rectJs = `var x=d.getElementById('aamx-title-dialog'); if(!x) return null; var r=x.getBoundingClientRect(); var w=d.defaultView, top=0, left=0, f=w.frameElement;
    while (f) { var fr=f.getBoundingClientRect(); top+=fr.top; left+=fr.left; f=f.ownerDocument.defaultView.frameElement; }
    return {open:x.open, t:r.top, l:r.left, b:r.bottom, r:r.right, absT:top+r.top, absB:top+r.bottom, absL:left+r.left, absR:left+r.right, ih:w.innerHeight, iw:w.innerWidth, topIh:w.top.innerHeight, topIw:w.top.innerWidth};`;
  const base = await inSakai(rectJs);
  assert(base && base.open, 'dialog open');
  for (let i = 0; i < 20; i++) {
    await sleep(500);
    const r = await inSakai(rectJs);
    assert(r && r.open, 'dialog still open at ' + i * 0.5 + ' s');
    for (const k of ['t', 'l', 'b', 'r', 'ih']) assert(Math.abs(r[k] - base[k]) <= 0.5, `dialog moved (${k}): ${JSON.stringify(r)} vs ${JSON.stringify(base)}`);
    assert(r.t >= 0 && r.b <= r.ih + 0.5 && r.l >= 0 && r.r <= r.iw + 0.5, 'inside the frame viewport: ' + JSON.stringify(r));
    assert(r.absT >= -1 && r.absB <= r.topIh + 1 && r.absL >= -1 && r.absR <= r.topIw + 1, 'inside the visible screen: ' + JSON.stringify(r));
  }
  await inSakai(`d.defaultView.clearInterval(d.defaultView.__churn); return true;`);
  await ev(`clearInterval(window.__churn); true`);
  await inSakai("var i=d.getElementById('aamx-title-input'); i.value='Leadership from Ramayana'; d.querySelector('#aamx-title-dialog form').requestSubmit(); return true;");
  await waitFor('new title', () => inSakai(`var t=d.querySelector('.aamx-tile[data-site="1003"] .aamx-tile-title'); return !!t && t.textContent==='Leadership from Ramayana'`));
  await waitFor('dialog removed', () => inSakai(`return !d.getElementById('aamx-title-dialog')`));
  const after = await inSakai(`var w=d.defaultView, oldWrap=w.__wrap, kept=0, lost=[];
    w.__refs.forEach(function(n){ if (n===oldWrap || oldWrap.contains(n)) return; if (n.isConnected) kept++; else lost.push(n.className+':'+(n.dataset.site||'')); });
    return {oldWrapGone: !oldWrap.isConnected, kept:kept, lost:lost, newWrap: !!d.querySelector('.aamx-course-tile-wrap[data-site="1003"]'), dialog: !!d.getElementById('aamx-title-dialog')};`);
  assert(after.oldWrapGone, 'the saved course tile wrapper was replaced');
  assert(after.lost.length === 0 && after.kept >= 4, 'every other node is the same live node: ' + JSON.stringify(after));
  assert(after.newWrap && !after.dialog, 'new wrapper present, dialog closed: ' + JSON.stringify(after));
  // Saving the same title again changes nothing.
  await inSakai(`d.defaultView.__wrap2 = d.querySelector('.aamx-course-tile-wrap[data-site="1003"]'); d.querySelector('.aamx-course-tile-wrap[data-site="1003"] .aamx-verify-title').click(); return true;`);
  await waitFor('dialog again', () => inSakai(`var x=d.getElementById('aamx-title-dialog'); return !!x && x.open && x.querySelector('input').value==='Leadership from Ramayana'`));
  await inSakai(`d.querySelector('#aamx-title-dialog form').requestSubmit(); return true;`);
  await waitFor('dialog closed', () => inSakai(`return !d.getElementById('aamx-title-dialog')`));
  assert(await inSakai(`return d.defaultView.__wrap2.isConnected && d.querySelector('.aamx-course-tile-wrap[data-site="1003"]') === d.defaultView.__wrap2`), 'unchanged title replaces nothing');
  await openTop(360, 780);
  await waitFor('persisted title', () => inSakai(`var t=d.querySelector('.aamx-tile[data-site="1003"] .aamx-tile-title'); return !!t && t.textContent==='Leadership from Ramayana'`));
});

test('Courses button navigates the Sakai frame once and never reloads #maincontentframe when Sakai is present', async () => {
  await freshState(); await openTop(360, 780);
  await clickTile('1001');
  await waitFor('course home', async () => (await sakaiPath()) === '/portal/site/1001', 15000);
  await sleep(500);
  const src0 = await inTop(`return document.getElementById('maincontentframe').getAttribute('src')`);
  await inTop(`var m=document.getElementById('maincontentframe'); m.contentWindow.__marker='same-document'; window.__mainLoads=0; m.addEventListener('load', function(){window.__mainLoads++}); return true;`);
  await fetch(BASE + '/__hits?reset=1');
  await inTop(`document.getElementById('aamx-btn-courses').click(); return true;`);
  await waitFor('workspace home', async () => (await sakaiPath()).startsWith('/portal/site/%7E'), 15000);
  await waitFor('panel again', () => inSakai(`return !!d.getElementById('aamx-courses')`), 15000);
  await sleep(5000); // past the 4 s fallback timer
  const h = await hits();
  assert(h['/portal/site/~fake.user'] === 1, 'workspace home requested once: ' + JSON.stringify(h));
  assert(!h['/aums/Jsp/DefineComponent/StaffHomePage.jsp'] && !h['/index.jsp'], 'no AUMS frame reloaded: ' + JSON.stringify(h));
  assert(await inTop(`return document.getElementById('maincontentframe').contentWindow.__marker === 'same-document' && window.__mainLoads === 0`), '#maincontentframe was not reloaded');
  assert((await inTop(`return document.getElementById('maincontentframe').getAttribute('src')`)) === src0, 'src attribute untouched');
});

test('Courses while the Sakai portal frame is still loading: the portal lands on the course list and #maincontentframe is not reloaded', async () => {
  await freshState();
  await fetch(BASE + '/__mode?delay=1500');
  await S('Emulation.setDeviceMetricsOverride', { width: 360, height: 780, deviceScaleFactor: 1, mobile: true });
  await nav(`${BASE}/aums/Jsp/Core_Common/index.jsp?task=off`);
  await waitFor('bar', () => inTop(`return !!document.getElementById('aamx-bar')`));
  await waitFor('Sakai frame element present, portal not answered yet', () => inTop(`try { var i=document.getElementById('maincontentframe').contentDocument.getElementById('Iframe1'); var s=i.contentDocument.getElementById('sakaiframeId'); return !!s && s.contentDocument.location.href === 'about:blank' ? true : String(!!s && s.contentDocument.location.href); } catch (e) { return 'err ' + e.message; }`), 15000);
  await inTop(`document.getElementById('maincontentframe').contentWindow.__marker='same-document'; window.__mainLoads=0; document.getElementById('maincontentframe').addEventListener('load', function(){window.__mainLoads++}); return true;`);
  await fetch(BASE + '/__hits?reset=1');
  await inTop(`document.getElementById('aamx-btn-courses').click(); return true;`);
  await waitFor('course list in the portal', () => inSakai(`return !!d.getElementById('aamx-courses') && d.location.pathname.indexOf('/portal') === 0`), 15000);
  await sleep(5000);
  assert(await inTop(`return document.getElementById('maincontentframe').contentWindow.__marker === 'same-document' && window.__mainLoads === 0`), '#maincontentframe was not reloaded');
  assert(await inTop(`return sessionStorage.getItem('aamx-home-at') === null`), 'the home request was consumed');
  assert(await inSakai(`return !!d.getElementById('aamx-courses')`), 'course list shown');
});

test('Courses after Grades reloads #maincontentframe immediately', async () => {
  await freshState(); await openTop(360, 780);
  const src0 = await inTop(`return document.getElementById('maincontentframe').getAttribute('src')`);
  await inTop(`document.getElementById('aamx-btn-grades').click(); return true;`);
  await waitFor('grades loaded', () => inTop(`try { var m=document.getElementById('maincontentframe'); return m.getAttribute('src').includes('StudentGrade') && m.contentDocument.location.pathname.includes('StudentGrade') && !!m.contentDocument.body; } catch (e) { return false; }`), 10000);
  await fetch(BASE + '/__hits?reset=1');
  const synchronous = await inTop(`document.getElementById('aamx-btn-courses').click(); return document.getElementById('maincontentframe').getAttribute('src')`);
  assert(synchronous === src0, 'src restored synchronously by the click: ' + synchronous);
  await waitFor('AUMS home back', () => inTop(`try { return !!document.getElementById('maincontentframe').contentDocument.getElementById('Iframe1'); } catch (e) { return false; }`), 15000);
  await waitFor('course list again', () => inSakai(`return !!d.getElementById('aamx-courses')`), 15000);
  const h = await hits();
  assert(h['/aums/Jsp/DefineComponent/StaffHomePage.jsp'] === 1, 'AUMS home loaded exactly once: ' + JSON.stringify(h));
});

test('running the scripts a second time in the same frames adds nothing: one bar, one panel, one style, one reply to a ping', async () => {
  await freshState(); await openTop(360, 780);
  const counts = () => inTop(`${FRAME_CHAIN} var q=function(doc,sel){return doc.querySelectorAll(sel).length};
    return {bar:q(document,'#aamx-bar'), style:q(document,'#aamx-style'), sstyle:q(s.contentDocument,'#aamx-style'), panel:q(s.contentDocument,'#aamx-courses'), restore:q(document,'#aamx-restore')};`);
  const before = await counts();
  assert(before.bar === 1 && before.style === 1 && before.sstyle === 1 && before.panel === 1, 'baseline: ' + JSON.stringify(before));
  await ev(`(0, eval)(${JSON.stringify(CORE)}); (0, eval)(${JSON.stringify(MOBILE)}); true`);
  await inSakai(`var w=d.defaultView; w.eval(${JSON.stringify(CORE)}); w.eval(${JSON.stringify(MOBILE)}); return true;`);
  await sleep(1500);
  assert(JSON.stringify(await counts()) === JSON.stringify(before), 'duplicates after second run: ' + JSON.stringify(await counts()));
  const replies = await inTop(`${FRAME_CHAIN} window.__r=[]; window.addEventListener('message', function(e){ if (e.data && e.data.aamx==='alive') window.__r.push(e.source===window?'top':e.source===m.contentWindow?'main':e.source===s.contentWindow?'sakai':'other') });
    window.postMessage({aamx:'ping'}, location.origin); s.contentWindow.postMessage({aamx:'ping'}, location.origin); return true;`);
  await sleep(600);
  const got = await inTop(`return window.__r.slice().sort()`);
  assert(JSON.stringify(got) === JSON.stringify(['sakai', 'top']), 'exactly one alive reply per pinged window: ' + JSON.stringify(got));
});

test('course header: the class id comes from the site entry whose title parses, not a decoy link before it (truncated header, 1007)', async () => {
  await freshState();
  await S('Emulation.setDeviceMetricsOverride', { width: 360, height: 780, deviceScaleFactor: 1, mobile: true });
  await nav(`${BASE}/portal/site/1007`);
  await waitFor('course header', () => ev(`!!document.querySelector('#aamx-course h2')`));
  assert((await ev(`document.querySelector('#aamx-course h2').textContent`)) === '21FAK777 · R.FAK.7', 'header: ' + await ev(`document.querySelector('#aamx-course h2').textContent`));
});

test('the course search text survives leaving the list and coming back', async () => {
  await freshState(); await openTop(360, 780);
  await searchFor('22ADM');
  await nav(`${BASE}/portal/site/1003`);
  await waitFor('course page', () => ev(`!!document.getElementById('aamx-course')`));
  await nav(`${BASE}/aums/Jsp/Core_Common/index.jsp?task=off`);
  await waitFor('panel', () => inSakai(`return !!d.getElementById('aamx-courses')`));
  assert((await inSakai(`return d.getElementById('aamx-search').value`)) === '22ADM', 'search text restored');
  assert((await inSakai(`return d.querySelectorAll('#aamx-courses .aamx-tile').length`)) === 1, 'list filtered by the restored text');
});

// ---------------- runner ----------------
let passed = 0;
let n = 0;
const failures = [];
for (const t of tests.filter((x) => !process.env.ONLY || x.name.includes(process.env.ONLY))) {
  n += 1;
  try {
    await t.fn();
    passed += 1;
    console.log(`PASS ${n} ${t.name}`);
  } catch (e) {
    failures.push(t.name);
    console.log(`FAIL ${n} ${t.name}\n    ${e.message}`);
    await shot(`failure-${n}.png`).catch(() => {});
  }
}
await S('Emulation.setEmulatedMedia', { features: [] }).catch(() => {});
console.log(failures.length === 0 ? `PASS ${passed}/${n} aums-mobile e2e scenarios` : `FAIL ${failures.length}/${n} aums-mobile e2e scenarios: ${failures.join('; ')}`);
cleanup();
process.exit(failures.length ? 1 : 0);
