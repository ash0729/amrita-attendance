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
const CORE = read('browser/geckoview/aums-core.js');
const MOBILE = read('browser/geckoview/aums-mobile.js');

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
      if (!msg || msg.type !== 'aumsTheme') throw new Error('unexpected native message');
      const t = localStorage.getItem('aums-shim-theme');
      return t === null ? undefined : t;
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
cdp.on((msg) => {
  if (msg.sessionId !== sessionId) return;
  if (msg.method === 'Page.loadEventFired') loadWaiters.splice(0).forEach((w) => w());
});

async function ev(expression) {
  const r = await S('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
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
  assert(JSON.stringify(look.idle) === JSON.stringify(['rgb(255, 255, 255)', 'rgb(176, 16, 63)', '999px', '44px', '14px']), 'idle chip: ' + JSON.stringify(look));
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
  // The fixture sets width:100%;height:1000px inline. Restore must put back that value without the !important priority we added.
  assert(/height:\s*1000px;/.test(sakaiAfter) && !sakaiAfter.includes('!important'), `sakai frame inline style restored: "${sakaiAfter}"`);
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

test('sakai frame is sized to its content, so nothing is clipped (360x780)', async () => {
  await freshState(); await openTop(360, 780);
  await waitFor('frame sized', () => inTop(`var f=document.getElementById('sakaiframeId')||(function(){var m=document.getElementById('maincontentframe').contentDocument.getElementById('Iframe1');return m.contentDocument.getElementById('sakaiframeId')})(); var d=f.contentDocument; return f.getBoundingClientRect().height >= d.documentElement.scrollHeight - 2 && d.documentElement.scrollHeight > 400;`), 10000);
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

test('tiles, search box and Sakai body keep the same white and grey palette in light and dark mode', async () => {
  const probe = () => inSakai(`var t=d.querySelector('#aamx-courses .aamx-tile'); var s=d.getElementById('aamx-search');
    return {tile:getComputedStyle(t).backgroundColor, search:getComputedStyle(s).backgroundColor, body:getComputedStyle(d.body).backgroundColor};`);
  await freshState(); await openTop(360, 780);
  const light = await probe();
  assert(light.tile === 'rgb(255, 255, 255)', 'light tile: ' + JSON.stringify(light));
  assert(light.search === 'rgb(255, 255, 255)', 'light search: ' + JSON.stringify(light));
  assert(light.body === 'rgb(238, 240, 247)', 'light body: ' + JSON.stringify(light));
  await S('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'dark' }] });
  try {
    await openTop(360, 780);
    const dark = await probe();
    assert(dark.tile === 'rgb(255, 255, 255)', 'dark tile: ' + JSON.stringify(dark));
    assert(dark.search === 'rgb(255, 255, 255)', 'dark search: ' + JSON.stringify(dark));
    assert(dark.body === 'rgb(238, 240, 247)', 'dark body: ' + JSON.stringify(dark));
    await shot('courses-dark-360.png');
  } finally {
    await S('Emulation.setEmulatedMedia', { features: [] });
  }
});

// Document Expired is simulated, not reproduced: the frame's src attribute stays same-origin while its window is moved to
// another origin (localhost, not the page host), so the page can no longer read it. The guard must reload it within ~3 s.
test('Document Expired: an unreadable same-origin Sakai frame is reloaded to its own page within 3 s', async () => {
  await freshState();
  await nav(`${BASE}/portal/site/fake-frame`);
  await waitFor('calendar frame loaded', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return !!f.contentDocument.getElementById('fake-cal'); } catch (e) { return false; }`), 10000);
  await inTop(`document.getElementById('portletMainIframe').contentWindow.location.href = 'http://localhost:${PORT}/__ping'; return true;`);
  await waitFor('frame unreadable', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return f.contentDocument === null; } catch (e) { return true; }`), 5000);
  await waitFor('calendar back in frame', () => inTop(`var f=document.getElementById('portletMainIframe');
    try { return !!f.contentDocument && !!f.contentDocument.getElementById('fake-cal') && f.contentDocument.location.pathname === '/portal/tool/fake-cal/calendar'; } catch (e) { return false; }`), 3000);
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

// ---------------- runner ----------------
let passed = 0;
let n = 0;
const failures = [];
for (const t of tests) {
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
