// Unit tests for browser/geckoview/aums-core.js (pure functions, no browser needed).
// Usage: node test/aums-core.test.mjs
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const require = createRequire(import.meta.url);
const Core = require(path.join(ROOT, 'browser/geckoview/aums-core.js'));

const catalog = require('../catalog/course-lookup.json');
globalThis.browser = { runtime: { getURL: () => 'data:application/json,' + encodeURIComponent(JSON.stringify(catalog)) } };
await Core.loadCatalog();
delete globalThis.browser;

let failures = 0;
let count = 0;
function test(name, fn) {
  count += 1;
  try {
    fn();
    console.log(`PASS ${count} ${name}`);
  } catch (e) {
    failures += 1;
    console.log(`FAIL ${count} ${name}\n    ${e.message.split('\n').join('\n    ')}`);
  }
}

const site = (siteId, classId, term = '2026-2027 Odd Semester', label = 'B.Tech..2025.R. ...') => ({ siteId, classId, label, term });

test('parseClassId reads program, year, section and code', () => {
  assert.deepEqual(Core.parseClassId('B.Tech..2025.R.CYS.1.22ADM211'),
    { program: 'B.Tech', year: 2025, section: 'R.CYS.1', code: '22ADM211' });
  assert.deepEqual(Core.parseClassId('B.Tech..2025.R.Com.16.22ADM211'),
    { program: 'B.Tech', year: 2025, section: 'R.Com.16', code: '22ADM211' });
});

test('course codes from other programmes are recognised; years, numbers and elective labels are not', () => {
  for (const c of ['24CYS214', '23HU601', '25MT601', '25CSA501A', '23GM101C', '23FI408E', '23MEE231M', '19JAP2313', '23BRP001C', '24CYSEE214', 'AES211'])
    assert.equal(Core.isCourseCode(c), true, c);
  for (const c of ['2025', '2026-2027', '123456', '21fak101', '2CYS214', '24C214', '24CYS21', 'Elective I', '', null, '24CYS214AB'])
    assert.equal(Core.isCourseCode(c), false, String(c));
  assert.deepEqual(Core.parseClassId('M.Tech..2025.R.CSE.1.23HU601'),
    { program: 'M.Tech', year: 2025, section: 'R.CSE.1', code: '23HU601' });
  assert.deepEqual(Core.parseClassId('MCA..2025.R.CA.2.25CSA501A'),
    { program: 'MCA', year: 2025, section: 'R.CA.2', code: '25CSA501A' });
});

test('parseClassId rejects labels without a course code', () => {
  assert.equal(Core.parseClassId('B.Tech..2025.R. ...'), null);
  assert.equal(Core.parseClassId('Workspace'), null);
  assert.equal(Core.parseClassId(undefined), null);
});

test('catalog handles legacy codes, formatting, portal overrides and unresolved titles', () => {
  assert.deepEqual(Core.courseTitle(' AES 211* '), { title: 'Introduction to Aerospace Technology', source: 'catalog' });
  for (const title of ['24 cys202', '—', 'n/a', 'Unknown']) {
    assert.equal(Core.courseTitle('24CYS202', { '24CYS202': { title } }).title, 'User Interface Design');
  }
  assert.deepEqual(Core.courseTitle('22ADM211', { '22ADM211': { title: 'Portal Title' } }), { title: 'Portal Title', source: 'portal' });
  assert.equal(Core.courseTitle('24CYS202', { '24CYS202': { title: 'Saved' } }, 'Current').title, 'Current');
  for (const code of ['22ADM211', '21FAK999', '19PHY102/19CHY101', 'constructor']) assert.equal(Core.courseTitle(code), null);
});

test('confirmed titles stay scoped to the site and code, and AUMS takes priority', () => {
  const active = site('1', 'B.Tech..2025.R.CYS.1.22ADM201');
  const other = site('2', 'B.Tech..2025.R.CYS.2.22ADM201');
  const confirmed = { '1': { code: '22ADM201', title: 'Strategic Lessons from Mahabharata' } };
  const [yes, no] = Core.buildCourses([active, other], {}, confirmed);
  assert.equal(yes.title, 'Strategic Lessons from Mahabharata');
  assert.equal(yes.titleSource, 'confirmed');
  assert.equal(no.title, null);
  assert.equal(Core.courseTitle('22ADM211', {}, null, confirmed['1']), null);
  assert.equal(Core.buildCourses([active], { '22ADM201': { title: 'Portal title' } }, confirmed)[0].title, 'Portal title');
});

test('buildCourses keeps repeated truncated labels as distinct items', () => {
  const items = Core.buildCourses([site('1', 'B.Tech..2025.R.FAK.1.21FAK999'), site('2', 'B.Tech..2025.R.CYS.1.22ADM211'), site('3', 'B.Tech..2025.R.Com.16.21FAK999')]);
  assert.equal(items.length, 3);
  assert.deepEqual(items.map((i) => i.key), ['1', '2', '3']);
  assert.equal(new Set(items.map((i) => i.key)).size, 3);
});

test('buildCourses uses curriculum titles and the full secondary line', () => {
  const [item] = Core.buildCourses([site('9', 'B.Tech..2025.R.CYS.1.24CYS202', '2026-2027 Odd Semester')]);
  assert.equal(item.title, 'User Interface Design');
  assert.equal(item.display, 'User Interface Design');
  assert.equal(item.secondary, '24CYS202 · R.CYS.1 · 2026-2027 Odd Semester');
  assert.equal(item.code, '24CYS202');
  assert.equal(item.section, 'R.CYS.1');
  assert.equal(item.titleSource, 'catalog');
});

test('buildCourses makes cards for other programmes: code fallback first, the Registration title once saved', () => {
  const sites = [site('31', 'M.Tech..2025.R.CSE.1.23HU601', '2026-2027 Odd Semester'),
    site('32', 'MCA..2025.R.CA.2.25CSA501A', '2026-2027 Odd Semester')];
  const plain = Core.buildCourses(sites);
  assert.deepEqual(plain.map((c) => c.display), ['23HU601 · R.CSE.1', '25CSA501A · R.CA.2']);
  const named = Core.buildCourses(sites, { '23HU601': { title: 'Fake Research Methods', sem: '1' } });
  assert.equal(named[0].display, 'Fake Research Methods');
  assert.equal(named[1].display, '25CSA501A · R.CA.2');
});

test('buildCourses lets the portal title beat the curriculum table', () => {
  const [item] = Core.buildCourses([site('9', 'B.Tech..2025.R.CYS.1.22ADM211')], { '22ADM211': { title: 'Portal Leadership' } });
  assert.equal(item.display, 'Portal Leadership');
  assert.equal(item.titleSource, 'portal');
});

test('buildCourses falls back to code and section when no title is known', () => {
  const [item] = Core.buildCourses([site('4', 'B.Tech..2025.R.FAK.1.21FAK999', '2026-2027 Odd Semester')]);
  assert.equal(item.title, null);
  assert.equal(item.display, '21FAK999 · R.FAK.1');
  assert.equal(item.secondary, '21FAK999 · R.FAK.1 · 2026-2027 Odd Semester');
});

test('buildCourses shows two cards for one code in two sections', () => {
  const items = Core.buildCourses([site('1001', 'B.Tech..2025.R.FAK.1.21FAK101'), site('1002', 'B.Tech..2025.R.Com.16.21FAK101')], { '21FAK101': { title: 'Fake Foundations' } });
  assert.equal(items.length, 2);
  assert.notEqual(items[0].key, items[1].key);
  assert.notEqual(items[0].secondary, items[1].secondary);
  assert.equal(items[0].display, 'Fake Foundations');
  assert.equal(items[1].display, 'Fake Foundations');
});

test('buildCourses keeps the first entry for a repeated siteId and the entry order', () => {
  const items = Core.buildCourses([site('7', 'B.Tech..2025.R.FAK.1.21FAK101'), site('8', 'B.Tech..2025.R.FAK.1.21FAK102'), site('7', 'B.Tech..2025.R.Com.16.21FAK103')]);
  assert.deepEqual(items.map((i) => i.siteId), ['7', '8']);
  assert.equal(items[0].code, '21FAK101');
});

test('filterCourses matches title and code case-insensitively, and empty query keeps all', () => {
  const items = Core.buildCourses([site('1', 'B.Tech..2025.R.CYS.1.24CYS202'), site('2', 'B.Tech..2025.R.FAK.1.21FAK101')], { '21FAK101': { title: 'Fake Foundations' } });
  assert.deepEqual(Core.filterCourses(items, 'INTERFACE').map((i) => i.siteId), ['1']);
  assert.deepEqual(Core.filterCourses(items, '21fak101').map((i) => i.siteId), ['2']);
  assert.deepEqual(Core.filterCourses(items, 'fak').map((i) => i.siteId), ['2']);
  assert.equal(Core.filterCourses(items, '  ').length, 2);
  assert.equal(Core.filterCourses(items, 'no-such-course').length, 0);
});

test('classifyResourceRow: folder from doNavigate onclick, with collectionId', () => {
  const r = Core.classifyResourceRow({
    iconClasses: 'fa fa-folder-o', srText: 'Folder', anchorHref: '#', anchorTitle: 'Folder',
    anchorOnclick: "document.getElementById('sakai_action').value='doNavigate';document.getElementById('collectionId').value='/group/1001/week1/';submit()",
    indentEm: 0, name: 'Week 1'
  });
  assert.deepEqual(r, { kind: 'folder', name: 'Week 1', depth: 0, collectionId: '/group/1001/week1/', href: null, hidden: false });
});

test('classifyResourceRow: file under /access/content/ and hidden flag', () => {
  const r = Core.classifyResourceRow({
    iconClasses: 'pdf-icon fa-file-pdf-o', srText: 'PDF document', anchorHref: '/access/content/group/1001/draft.pdf',
    anchorTitle: 'PDF document', inactive: true, name: 'Draft notes.pdf'
  });
  assert.equal(r.kind, 'file');
  assert.equal(r.href, '/access/content/group/1001/draft.pdf');
  assert.equal(r.hidden, true);
  assert.equal(r.collectionId, null);
});

test('classifyResourceRow: web link', () => {
  const r = Core.classifyResourceRow({ iconClasses: 'fa fa-link', srText: 'Web link (URL)', anchorHref: '/access/content/group/1001/links.url', anchorTitle: 'Web link (URL)', name: 'Course links' });
  assert.equal(r.kind, 'link');
  assert.equal(r.href, '/access/content/group/1001/links.url');
});

test('classifyResourceRow: empty folder by icon title', () => {
  const r = Core.classifyResourceRow({ iconClasses: 'fa fa-folder-o', srText: 'Folder', emptyTitle: true, anchorOnclick: "document.getElementById('collectionId').value='/group/1001/week3/';submit()", name: 'Week 3' });
  assert.equal(r.kind, 'empty-folder');
  assert.equal(r.collectionId, '/group/1001/week3/');
  assert.equal(r.href, null);
});

test('classifyResourceRow: nested depth from text-indent and from ps-3', () => {
  const base = { iconClasses: 'fa fa-folder-o', srText: 'Folder', anchorOnclick: "document.getElementById('collectionId').value='/group/1001/x/'" };
  assert.equal(Core.classifyResourceRow({ ...base, indentEm: 2 }).depth, 2);
  assert.equal(Core.classifyResourceRow({ ...base, indentEm: 0 }).depth, 0);
  assert.equal(Core.classifyResourceRow({ ...base, hasPs3: true }).depth, 1);
  assert.equal(Core.classifyResourceRow({ ...base, hasPs3: false }).depth, 0);
});

test('classifyResourceRow returns null for rows it cannot place', () => {
  assert.equal(Core.classifyResourceRow({ iconClasses: 'fa fa-cog', srText: 'Other', anchorHref: '#', name: 'x' }), null);
  assert.equal(Core.classifyResourceRow(undefined), null);
});

test('isAumsHost accepts only https aumscb.amrita.edu without port or userinfo', () => {
  assert.equal(Core.isAumsHost(new URL('https://aumscb.amrita.edu/aums/Jsp/Core_Common/index.jsp')), true);
  assert.equal(Core.isAumsHost('https://aumscb.amrita.edu/portal'), true);
  assert.equal(Core.isAumsHost('http://aumscb.amrita.edu/portal'), false);
  assert.equal(Core.isAumsHost('https://aumscb.amrita.edu:8443/portal'), false);
  assert.equal(Core.isAumsHost('https://user@aumscb.amrita.edu/portal'), false);
  assert.equal(Core.isAumsHost('https://user:pw@aumscb.amrita.edu/portal'), false);
  assert.equal(Core.isAumsHost('https://my.amrita.edu/'), false);
  assert.equal(Core.isAumsHost('https://aumscb.amrita.edu.evil.example/'), false);
  assert.equal(Core.isAumsHost('not a url'), false);
  assert.equal(Core.isAumsHost('http://127.0.0.1:9/portal'), false);
  assert.equal(Core.isAumsHost('http://127.0.0.1:9/portal', ['127.0.0.1:9']), true);
  assert.equal(Core.isAumsHost('https://127.0.0.1:9/portal', ['127.0.0.1:8']), false);
});

test('pageKind classifies the AUMS and Sakai page shapes', () => {
  const at = (p) => ({ pathname: p });
  assert.equal(Core.pageKind(at('/aums/Jsp/Core_Common/index.jsp'), {}), 'top');
  assert.equal(Core.pageKind(at('/cas/login'), {}), 'cas');
  assert.equal(Core.pageKind(at('/aums/Jsp/DefineComponent/StaffHomePage.jsp'), {}), 'aums-frame');
  assert.equal(Core.pageKind(at('/index.jsp'), {}), 'aums-frame');
  assert.equal(Core.pageKind(at('/portal'), {}), 'portal-home');
  assert.equal(Core.pageKind(at('/portal/site/%7Efake.user'), {}), 'portal-home');
  assert.equal(Core.pageKind(at('/portal/site/~fake.user'), {}), 'portal-home');
  assert.equal(Core.pageKind(at('/portal/site/1001'), {}), 'course');
  assert.equal(Core.pageKind(at('/portal/site/1001/page/p1'), {}), 'course');
  assert.equal(Core.pageKind(at('/portal/site/1001/tool/rsc-1001'), {}), 'tool');
  assert.equal(Core.pageKind(at('/portal/site/1001/tool-reset/asn-1001'), {}), 'tool');
  assert.equal(Core.pageKind(at('/portal/site/1001/page/p1/tool/asn-1001'), {}), 'tool');
  assert.equal(Core.pageKind(at('/portal/site/1001/tool/rsc-1001'), { hasShowForm: true, hasCollectionInput: true }), 'resources');
  assert.equal(Core.pageKind(at('/portal/site/1001/tool/rsc-1001'), { hasShowForm: true, hasCollectionInput: false }), 'tool');
  assert.equal(Core.pageKind(at('/unknown'), {}), 'other');
});

test('courseHomePath is the site root for course and tool URLs', () => {
  assert.equal(Core.courseHomePath('/portal/site/1001'), '/portal/site/1001');
  assert.equal(Core.courseHomePath('/portal/site/1001/tool/asn-1001'), '/portal/site/1001');
  assert.equal(Core.courseHomePath('/portal/site/1001/tool-reset/asn-1001'), '/portal/site/1001');
  assert.equal(Core.courseHomePath('/portal/site/1001/page/p1'), '/portal/site/1001');
  assert.equal(Core.courseHomePath('/portal/site/~fake.user'), null);
  assert.equal(Core.courseHomePath('/portal/site/%7Efake.user/tool/x'), null);
  assert.equal(Core.courseHomePath('/portal'), null);
  assert.equal(Core.courseHomePath('/aums/Jsp/Core_Common/index.jsp'), null);
});

test('shouldReloadFrame reloads a same-origin frame that shows a Document Expired page', () => {
  const origin = 'https://aumscb.amrita.edu';
  const base = { srcAttr: '/portal/tool/fake-cal/calendar', pageOrigin: origin, accessible: true,
    documentURI: 'about:neterror?e=expired', alive: false, pingedAt: null, lastReloadAt: null, reloadCount: 0, now: 1000 };
  assert.equal(Core.shouldReloadFrame(base), true);
  assert.equal(Core.shouldReloadFrame({ ...base, documentURI: 'about:neterror' }), true);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: 'portal/tool/x', pageOrigin: 'http://127.0.0.1:8766' }), true);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: 'http://127.0.0.1:9999/x', pageOrigin: 'http://127.0.0.1:8766' }), false);
});

test('shouldReloadFrame never reloads a frame that answered the alive ping', () => {
  const origin = 'https://aumscb.amrita.edu';
  const base = { srcAttr: '/portal', pageOrigin: origin, accessible: false, documentURI: null,
    alive: true, pingedAt: 0, lastReloadAt: null, reloadCount: 0, now: 100000 };
  assert.equal(Core.shouldReloadFrame(base), false);
  // A readable frame is judged by what it shows: an earlier alive answer does not cover an error page shown now.
  assert.equal(Core.shouldReloadFrame({ ...base, accessible: true, documentURI: 'about:neterror' }), true);
  assert.equal(Core.shouldReloadFrame({ ...base, accessible: true, documentURI: origin + '/portal' }), false);
  assert.equal(Core.ALIVE_TTL_MS, 10000);
});

test('shouldReloadFrame: an unreadable frame is broken only PING_WAIT_MS after an unanswered ping', () => {
  const origin = 'https://aumscb.amrita.edu';
  assert.equal(Core.PING_WAIT_MS, 2500);
  const base = { srcAttr: '/portal', pageOrigin: origin, accessible: false, documentURI: null,
    alive: false, pingedAt: 10000, lastReloadAt: null, reloadCount: 0 };
  assert.equal(Core.shouldReloadFrame({ ...base, now: 10000 + 2499 }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, now: 10000 + 2500 }), true);
  assert.equal(Core.shouldReloadFrame({ ...base, now: 10000 + 60000 }), true);
  assert.equal(Core.shouldReloadFrame({ ...base, pingedAt: null, now: 999999 }), false, 'never pinged');
  assert.equal(Core.shouldReloadFrame({ ...base, pingedAt: undefined, now: 999999 }), false, 'never pinged');
  assert.equal(Core.shouldReloadFrame({ ...base, alive: undefined, now: 999999 }), false, 'alive unknown');
  assert.equal(Core.shouldReloadFrame({ ...base, documentURI: undefined, now: 999999 }), true);
});

test('shouldReloadFrame leaves cross-origin, about:blank, normal and missing-src frames alone', () => {
  const origin = 'https://aumscb.amrita.edu';
  const base = { srcAttr: '/portal/tool/fake-cal/calendar', pageOrigin: origin, accessible: false,
    documentURI: null, alive: false, pingedAt: 0, lastReloadAt: null, reloadCount: 0, now: 100000 };
  assert.equal(Core.shouldReloadFrame(base), true, 'sanity: the base frame is broken');
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: 'https://example.org/x' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: '//example.org/x' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: 'http://aumscb.amrita.edu/x' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: 'javascript:void(0)' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: null }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, srcAttr: '   ' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, accessible: true, documentURI: 'about:blank' }), false);
  assert.equal(Core.shouldReloadFrame({ ...base, accessible: true, documentURI: `${origin}/portal/tool/fake-cal/calendar` }), false);
});

test('shouldReloadFrame respects the 15 s gap and the 3 reloads per page', () => {
  const origin = 'https://aumscb.amrita.edu';
  const broken = { srcAttr: '/portal/x', pageOrigin: origin, accessible: false, documentURI: null, alive: false, pingedAt: 0 };
  assert.equal(Core.shouldReloadFrame({ ...broken, lastReloadAt: 1000, reloadCount: 1, now: 15999 }), false);
  assert.equal(Core.shouldReloadFrame({ ...broken, lastReloadAt: 1000, reloadCount: 1, now: 16000 }), true);
  assert.equal(Core.shouldReloadFrame({ ...broken, lastReloadAt: 1000, reloadCount: 3, now: 99999 }), false);
  assert.equal(Core.shouldReloadFrame({ ...broken, lastReloadAt: null, reloadCount: 2, now: 2500 }), true);
  const neterror = { ...broken, accessible: true, documentURI: 'about:neterror', alive: false, pingedAt: null };
  assert.equal(Core.shouldReloadFrame({ ...neterror, lastReloadAt: 1000, reloadCount: 1, now: 15999 }), false);
  assert.equal(Core.shouldReloadFrame({ ...neterror, lastReloadAt: 1000, reloadCount: 3, now: 99999 }), false);
  assert.equal(Core.shouldReloadFrame({ ...neterror, lastReloadAt: null, reloadCount: 0, now: 1 }), true);
});

test('accentPress mixes the accent about 6% into white; anything that is not #rrggbb gives null', () => {
  assert.equal(Core.accentPress('#b0103f'), '#faf1f3');
  assert.equal(Core.accentPress('#1a7f37'), '#f1f7f3');
  assert.equal(Core.accentPress('#B0103F'), '#faf1f3');
  for (const bad of ['b0103f', '#b0103', '#b0103fa', '#zz0000', 'crimson', '', null, undefined, 42]) {
    assert.equal(Core.accentPress(bad), null, String(bad));
  }
});

test('applyAccent sets the accent, press tint and on-accent properties; an invalid colour gives the default', () => {
  const props = new Map();
  const root = { style: { setProperty: (k, v) => props.set(k, v) } };
  Core.applyAccent(root, '#1A7F37');
  assert.equal(props.get('--aamx-accent'), '#1a7f37');
  assert.equal(props.get('--aamx-accent-press'), '#f1f7f3');
  assert.equal(props.get('--aamx-on-accent'), '#ffffff');
  Core.applyAccent(root, 'green');
  assert.equal(props.get('--aamx-accent'), '#b0103f');
  assert.equal(props.get('--aamx-accent-press'), '#faf1f3');
});

function fakeScope(reply, stored = new Map()) {
  const sessionStorage = { getItem: (k) => (stored.has(k) ? stored.get(k) : null), setItem: (k, v) => stored.set(k, String(v)) };
  const scope = { sessionStorage, browser: { runtime: { sendNativeMessage: (app, msg) => { scope.asked.push([app, msg]); return reply(); } } }, asked: [] };
  return scope;
}

await testAsync('startAccent applies the default at once, then the app colour, and caches it for the session', async () => {
  const stored = new Map();
  const scope = fakeScope(() => Promise.resolve('#1a7f37'), stored);
  const seen = [];
  const done = Core.startAccent(scope, (hex) => seen.push(hex));
  assert.deepEqual(seen, ['#b0103f']);
  assert.equal(await done, '#1a7f37');
  assert.deepEqual(seen, ['#b0103f', '#1a7f37']);
  assert.equal(stored.get('aamx-accent'), '#1a7f37');
  assert.deepEqual(scope.asked, [['browser', { type: 'aumsTheme' }]]);
  // Another frame in the same session takes the cached colour and does not ask again.
  const other = fakeScope(() => Promise.resolve('#000000'), stored);
  const seen2 = [];
  await Core.startAccent(other, (hex) => seen2.push(hex));
  assert.deepEqual(seen2, ['#1a7f37']);
  assert.deepEqual(other.asked, []);
});

await testAsync('startAccent keeps the default for no answer, a rejection, an invalid colour or no browser API', async () => {
  const cases = [
    fakeScope(() => Promise.resolve(undefined)),
    fakeScope(() => Promise.reject(new Error('app offline'))),
    fakeScope(() => Promise.resolve('#zzz')),
    { sessionStorage: { getItem: () => null, setItem: () => {} } }
  ];
  for (const scope of cases) {
    const seen = [];
    const result = await Core.startAccent(scope, (hex) => seen.push(hex));
    assert.equal(result, null);
    assert.deepEqual(seen, ['#b0103f']);
    assert.equal(scope.sessionStorage.getItem('aamx-accent'), null);
  }
});

test('pickDefaultTerm: a saved term that is still present wins, even over a newer one', () => {
  const list = Core.buildCourses([
    site('1005', 'B.Tech..2024.R.FAK.1.21FAK102', '2025-2026 Even Semester'),
    site('1001', 'B.Tech..2025.R.FAK.1.21FAK101', '2026-2027 Odd Semester')
  ]);
  assert.equal(Core.pickDefaultTerm(list, '2026-2027 Odd Semester'), '2026-2027 Odd Semester');
  assert.equal(Core.pickDefaultTerm(list, '2025-2026 Even Semester'), '2025-2026 Even Semester');
});

test('pickDefaultTerm: a saved term that is gone picks the term with the largest numeric site id', () => {
  const list = [
    { siteId: '1001', term: 'Odd' },
    { siteId: '1002', term: 'Odd' },
    { siteId: '1005', term: 'Even' },
    { siteId: '1006', term: 'Even' }
  ];
  assert.equal(Core.pickDefaultTerm(list, 'Gone Semester'), 'Even');
  assert.equal(Core.pickDefaultTerm(list, undefined), 'Even');
  assert.equal(Core.pickDefaultTerm(list, null), 'Even');
  // The largest id can be in a term that is not first in display order.
  assert.equal(Core.pickDefaultTerm([{ siteId: '2001', term: 'A' }, { siteId: '3000', term: 'B' }], null), 'B');
});

test('pickDefaultTerm: site ids compare as numbers, not text', () => {
  assert.equal(Core.pickDefaultTerm([{ siteId: '999', term: 'Old' }, { siteId: '1000', term: 'New' }], null), 'New');
});

test('pickDefaultTerm: non-numeric site ids are ignored for the largest rule', () => {
  assert.equal(Core.pickDefaultTerm([{ siteId: 'abc', term: 'X' }, { siteId: '5', term: 'Y' }], null), 'Y');
  assert.equal(Core.pickDefaultTerm([{ siteId: 'zzz', term: 'X' }, { siteId: '', term: 'Y' }, { siteId: '9', term: 'Z' }], null), 'Z');
});

test('pickDefaultTerm: ties and no numeric ids give the first term in display order', () => {
  assert.equal(Core.pickDefaultTerm([{ siteId: 'abc', term: 'X' }, { siteId: 'def', term: 'Y' }], null), 'X');
  assert.equal(Core.pickDefaultTerm([{ siteId: '07', term: 'P' }, { siteId: '7', term: 'Q' }], null), 'P');
  assert.equal(Core.pickDefaultTerm([{ siteId: 'x', term: '' }, { siteId: 'y', term: 'Late' }], null), '');
});

test('pickDefaultTerm: no courses gives null', () => {
  assert.equal(Core.pickDefaultTerm([], 'Anything'), null);
  assert.equal(Core.pickDefaultTerm(undefined, null), null);
});

test('termChipLabel shortens "YYYY-YYYY Word Semester" and leaves other names alone', () => {
  assert.equal(Core.termChipLabel('2026-2027 Even Semester'), '2026-27 Even');
  assert.equal(Core.termChipLabel('2025-2026 Odd Semester'), '2025-26 Odd');
  assert.equal(Core.termChipLabel('2025-2026 odd semester'), '2025-26 odd');
  assert.equal(Core.termChipLabel('OTHER'), 'OTHER');
  assert.equal(Core.termChipLabel('2025-2026 Odd'), '2025-2026 Odd');
  assert.equal(Core.termChipLabel(''), '');
});

async function testAsync(name, fn) {
  count += 1;
  try {
    await fn();
    console.log(`PASS ${count} ${name}`);
  } catch (e) {
    failures += 1;
    console.log(`FAIL ${count} ${name}\n    ${e.message.split('\n').join('\n    ')}`);
  }
}

console.log(failures === 0 ? `PASS ${count - failures}/${count} aums-core unit tests` : `FAIL ${failures}/${count} aums-core unit tests`);
if (failures) process.exit(1);
