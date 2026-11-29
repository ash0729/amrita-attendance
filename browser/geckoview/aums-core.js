// Pure helpers for the Coimbatore AUMS phone layout. No DOM access at load time, so the same file
// runs as a GeckoView content script and under node (module.exports) in test/aums-core.test.mjs.
(function () {
  'use strict';

  // Official Amrita curriculum tables. Source "CYS24" =
  // https://intranet.cb.amrita.edu/download/DeanEngg/Curriculum_Syllabus/Undergraduate_Programs/B_Tech_24/BTech-CYS-2024-Curriculum.pdf
  // Source "AIDS23" = https://intranet.cb.amrita.edu/2025/Syllabus/BTECH-ARTIFICIAL-INTELLIGENCE-AND-DATA-SCIENCE-2023.pdf
  const VERIFIED_TITLES = {
    '22ADM101': { title: 'Foundation of Indian Heritage', source: 'CYS24,AIDS23' },
    '22ADM111': { title: 'Glimpses of Glorious India', source: 'CYS24,AIDS23' },
    '22ADM201': { title: 'Strategic Lessons from Mahabharatha', source: 'CYS24,AIDS23' },
    '22ADM211': { title: 'Leadership from Ramayana', source: 'CYS24,AIDS23' },
    '22AVP103': { title: 'Mastery Over Mind', source: 'CYS24' },
    '23ENG101': { title: 'Technical Communication', source: 'CYS24' },
    '23LSE201': { title: 'Life Skills for Engineers I', source: 'CYS24,AIDS23' },
    '23LSE211': { title: 'Life Skills for Engineers II', source: 'CYS24,AIDS23' },
    '24CYS101': { title: 'Cyber Security Essentials', source: 'CYS24' },
    '24CYS102': { title: 'Problem Solving and Algorithmic Thinking', source: 'CYS24' },
    '24CYS103': { title: 'Principles of Engineering', source: 'CYS24' },
    '24CYS104': { title: 'Computer Hardware and System Essentials', source: 'CYS24' },
    '24CYS111': { title: 'Digital Signal Processing', source: 'CYS24' },
    '24CYS112': { title: 'Computer Organisation and Architecture', source: 'CYS24' },
    '24CYS113': { title: 'Computer Programming', source: 'CYS24' },
    '24CYS114': { title: 'Classical Cryptography', source: 'CYS24' },
    '24CYS181': { title: 'Computer Programming Lab', source: 'CYS24' },
    '24CYS201': { title: 'Optimization Techniques', source: 'CYS24' },
    '24CYS202': { title: 'User Interface Design', source: 'CYS24' },
    '24CYS203': { title: 'Operating Systems', source: 'CYS24' },
    '24CYS204': { title: 'Advanced Programming', source: 'CYS24' },
    '24CYS205': { title: 'Database Management System', source: 'CYS24' },
    '24CYS206': { title: 'Modern Cryptography', source: 'CYS24' },
    '24CYS211': { title: 'Probability and Statistics', source: 'CYS24' },
    '24CYS212': { title: 'Multimedia Processing', source: 'CYS24' },
    '24CYS213': { title: 'System Security', source: 'CYS24' },
    '24CYS214': { title: 'Machine Learning in Cyber Security', source: 'CYS24' },
    '24CYS215': { title: 'Data Structures and Algorithms', source: 'CYS24' },
    '24CYS281': { title: 'Operating Systems Lab', source: 'CYS24' },
    '24CYS282': { title: 'System Security Lab', source: 'CYS24' },
    '24CYS283': { title: 'Data Structures and Algorithms Lab', source: 'CYS24' },
    '24CYS284': { title: 'Android Application Development', source: 'CYS24' },
    '24MAT109': { title: 'Linear Algebra', source: 'CYS24' },
    '24MAT118': { title: 'Discrete Mathematics', source: 'CYS24' },
    '24MAT119': { title: 'Number Theory and Algebra', source: 'CYS24' },
    '24PHY105': { title: 'Modern Physics', source: 'CYS24' }
  };

  // Amrita course codes: 2 digits, 2-4 letters, 3-4 digits, optional letter suffix (24CYS214, M.Tech 23HU601,
  // MCA 25CSA501A, MBA 23GM101C, minor 23MEE231M, 19JAP2313), from the official curriculum PDFs of 2019-2026.
  const CODE_RE = /^\d{2}[A-Z]{2,4}\d{3,4}[A-Z]?$/;
  const CLASS_RE = /^(.+?)\.\.(\d{4})(?:\.(.+?))?\.(\d{2}[A-Z]{2,4}\d{3,4}[A-Z]?)$/;

  // "B.Tech..2025.R.CYS.1.22ADM211" -> program "B.Tech", year 2025, section "R.CYS.1", code "22ADM211".
  function parseClassId(str) {
    if (typeof str !== 'string') return null;
    const m = CLASS_RE.exec(str.trim());
    if (!m) return null;
    return { program: m[1], year: Number(m[2]), section: m[3] || '', code: m[4] };
  }

  function courseTitle(code, portalTitles) {
    if (!code) return null;
    const p = portalTitles && Object.prototype.hasOwnProperty.call(portalTitles, code) ? portalTitles[code] : null;
    if (p && p.title) return { title: String(p.title), source: 'portal' };
    if (Object.prototype.hasOwnProperty.call(VERIFIED_TITLES, code)) {
      const v = VERIFIED_TITLES[code];
      return { title: v.title, source: v.source };
    }
    return null;
  }

  // entries: [{siteId, classId, label, term}] in display order. First entry per siteId wins.
  function buildCourses(entries, portalTitles) {
    const seen = new Set();
    const out = [];
    for (const e of entries || []) {
      if (!e || e.siteId == null || e.siteId === '') continue;
      const siteId = String(e.siteId);
      if (seen.has(siteId)) continue;
      seen.add(siteId);
      const info = parseClassId(e.classId);
      const code = info ? info.code : '';
      const section = info ? info.section : '';
      const t = courseTitle(code, portalTitles);
      const title = t ? t.title : null;
      let display;
      if (title) display = title;
      else if (code) display = code + (section ? ' · ' + section : '');
      else display = e.label || e.classId || siteId;
      const secondary = [code, section, e.term].filter(Boolean).join(' · ');
      out.push({
        siteId,
        code,
        section,
        term: e.term || '',
        classId: e.classId || '',
        title,
        titleSource: t ? t.source : null,
        display,
        secondary,
        key: siteId
      });
    }
    return out;
  }

  function filterCourses(list, query) {
    const q = String(query || '').trim().toLowerCase();
    if (!q) return (list || []).slice();
    return (list || []).filter((c) =>
      [c.title, c.code, c.section, c.classId].some((v) => v && String(v).toLowerCase().includes(q)));
  }

  // info: {iconClasses, srText, anchorHref, anchorOnclick, anchorTitle, indentEm, hasPs3, emptyTitle, inactive, name}
  function classifyResourceRow(info) {
    const i = info || {};
    const icon = String(i.iconClasses || '');
    const sr = String(i.srText || '').trim();
    const at = String(i.anchorTitle || '').trim();
    const onclick = String(i.anchorOnclick || '');
    const href = i.anchorHref ? String(i.anchorHref) : null;
    const linkish = /\bweb link\b|\burl\b/i;
    let kind;
    if (i.emptyTitle) kind = 'empty-folder';
    else if (/doNavigate/.test(onclick) || sr === 'Folder' || at === 'Folder' || /fa-folder/.test(icon)) kind = 'folder';
    else if (linkish.test(at) || linkish.test(sr) || /fa-link|\blink-/.test(icon)) kind = 'link';
    else if (href && href.includes('/access/content/')) kind = 'file';
    else return null;
    const indent = parseFloat(i.indentEm);
    const depth = Number.isFinite(indent) && indent > 0 ? Math.round(indent) : (i.hasPs3 ? 1 : 0);
    const coll = /collectionId['"]?\)?\.value\s*=\s*['"]([^'"]+)['"]/.exec(onclick);
    const isFolder = kind === 'folder' || kind === 'empty-folder';
    return {
      kind,
      name: String(i.name || '').trim(),
      depth,
      collectionId: coll ? coll[1] : null,
      href: isFolder ? null : href,
      hidden: !!i.inactive
    };
  }

  // courses: buildCourses() items in display order. The saved term wins when it is still present. Otherwise the term
  // holding the largest numeric siteId (AUMS gives newer semesters' sites higher ids), otherwise the first course's
  // term. Null when there are no courses.
  function pickDefaultTerm(courses, savedTerm) {
    const list = Array.isArray(courses) ? courses : [];
    if (!list.length) return null;
    if (typeof savedTerm === 'string' && list.some((c) => c.term === savedTerm)) return savedTerm;
    let best = null;
    let bestId = -1;
    for (const c of list) {
      const id = String(c.siteId == null ? '' : c.siteId);
      if (!/^\d+$/.test(id)) continue;
      const n = Number(id);
      if (best === null || n > bestId) { best = c; bestId = n; }
    }
    return (best || list[0]).term;
  }

  // "2026-2027 Even Semester" -> "2026-27 Even". Anything else is returned unchanged.
  const TERM_RE = /^(\d{4})-(\d{4})\s+(\w+)\s+Semester$/i;
  function termChipLabel(term) {
    const t = String(term || '');
    const m = TERM_RE.exec(t.trim());
    return m ? m[1] + '-' + m[2].slice(2) + ' ' + m[3] : t;
  }

  // location may be a Location, a URL or a string. Test hosts (127.0.0.1:port) are allowed only through
  // the globalThis.__AUMS_TEST_HOSTS hook or the testHosts argument.
  function isAumsHost(loc, testHosts) {
    let u;
    try { u = typeof loc === 'string' ? new URL(loc) : loc; } catch (e) { return false; }
    if (!u || !u.host || !u.protocol) return false;
    if (u.username || u.password) return false;
    const extra = [].concat(testHosts || [], globalThis.__AUMS_TEST_HOSTS || []);
    if ((u.protocol === 'http:' || u.protocol === 'https:') && extra.includes(u.host)) return true;
    return u.protocol === 'https:' && u.host === 'aumscb.amrita.edu' && u.port === '';
  }

  // flags: {hasShowForm, hasCollectionInput} from the document.
  function pageKind(loc, flags) {
    const f = flags || {};
    const path = (loc && loc.pathname) || '';
    if (path.startsWith('/cas/login')) return 'cas';
    if (path === '/aums/Jsp/Core_Common/index.jsp') return 'top';
    if (f.hasShowForm && f.hasCollectionInput) return 'resources';
    if (path.startsWith('/aums/Jsp/') || path === '/index.jsp') return 'aums-frame';
    if (path === '/portal' || path === '/portal/' || /^\/portal\/site\/(~|%7e)/i.test(path)) return 'portal-home';
    if (/^\/portal\/site\/[^/]+\/?(page\/.*)?$/.test(path)) return 'course';
    return 'other';
  }

  // Whether a same-origin iframe must be reloaded with a fresh GET. Firefox shows "Document Expired" (an about:
  // page) when Back replays a POST result inside a frame; an inaccessible frame is one the page can no longer read.
  // Rate limit: at most once per 15 s per frame and at most 3 reloads per page load (the caller keeps the counters).
  const RELOAD_GAP_MS = 15000;
  const RELOAD_MAX = 3;
  // o: {srcAttr, pageOrigin, accessible, documentURI, lastReloadAt, reloadCount, now}
  function shouldReloadFrame(o) {
    const a = o || {};
    if (typeof a.srcAttr !== 'string' || !a.srcAttr.trim()) return false;
    let target;
    try { target = new URL(a.srcAttr, a.pageOrigin); } catch (e) { return false; }
    if (target.origin !== a.pageOrigin || target.origin === 'null') return false;
    const uri = typeof a.documentURI === 'string' ? a.documentURI : '';
    const broken = !a.accessible || (uri.startsWith('about:') && uri !== 'about:blank');
    if (!broken) return false;
    if ((a.reloadCount || 0) >= RELOAD_MAX) return false;
    if (typeof a.lastReloadAt === 'number' && (a.now || 0) - a.lastReloadAt < RELOAD_GAP_MS) return false;
    return true;
  }

  // Theme colour. The app answers {type: 'aumsTheme'} with a hex colour; anything else means the default.
  const DEFAULT_ACCENT = '#b0103f';
  const ACCENT_KEY = 'aamx-accent';
  const HEX_RE = /^#[0-9a-f]{6}$/i;
  function isAccent(v) { return typeof v === 'string' && HEX_RE.test(v); }

  // Pressed-tile tint: the accent mixed about 6% into white. Not a colour: null for anything but #rrggbb.
  function accentPress(hex) {
    if (!isAccent(hex)) return null;
    const channels = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
    return '#' + channels.map((c) => Math.round(c * 0.06 + 255 * 0.94).toString(16).padStart(2, '0')).join('');
  }

  // Sets the accent custom properties on a root element. An invalid colour sets the default.
  function applyAccent(root, hex) {
    const accent = isAccent(hex) ? hex.toLowerCase() : DEFAULT_ACCENT;
    root.style.setProperty('--aamx-accent', accent);
    root.style.setProperty('--aamx-accent-press', accentPress(accent));
    root.style.setProperty('--aamx-on-accent', '#ffffff');
  }

  // Asks the app once. Resolves to a valid lower-case hex colour, or null (no answer, rejection, no browser API).
  function requestAccent(scope) {
    let call;
    try {
      const rt = scope.browser && scope.browser.runtime;
      if (!rt || typeof rt.sendNativeMessage !== 'function') return Promise.resolve(null);
      call = Promise.resolve(rt.sendNativeMessage('browser', { type: 'aumsTheme' }));
    } catch (e) { return Promise.resolve(null); }
    return call.then((v) => (isAccent(v) ? v.toLowerCase() : null), () => null);
  }

  function cachedAccent(scope) {
    try {
      const v = scope.sessionStorage.getItem(ACCENT_KEY);
      return isAccent(v) ? v.toLowerCase() : null;
    } catch (e) { return null; }
  }

  // apply(hex) runs at once with the cached or default colour, and again when the app answers with a valid colour.
  // A valid answer is cached in sessionStorage, so later frames and reloads of the page session do not wait for it.
  // Only one question is in flight per frame, however many scripts ask.
  function startAccent(scope, apply) {
    const cached = cachedAccent(scope);
    apply(cached || DEFAULT_ACCENT);
    if (cached) return Promise.resolve(cached);
    if (!scope.__aamxAccentAsk) {
      scope.__aamxAccentAsk = requestAccent(scope).then((hex) => {
        if (hex) { try { scope.sessionStorage.setItem(ACCENT_KEY, hex); } catch (e) { /* storage blocked */ } }
        return hex;
      });
    }
    return scope.__aamxAccentAsk.then((hex) => { if (hex) apply(hex); return hex; });
  }

  const AumsCore = {
    VERIFIED_TITLES,
    parseClassId,
    isCourseCode: (s) => CODE_RE.test(String(s || '')),
    courseTitle,
    buildCourses,
    filterCourses,
    pickDefaultTerm,
    termChipLabel,
    classifyResourceRow,
    isAumsHost,
    pageKind,
    shouldReloadFrame,
    DEFAULT_ACCENT,
    isAccent,
    accentPress,
    applyAccent,
    requestAccent,
    startAccent
  };
  globalThis.AumsCore = AumsCore;
  if (typeof module !== 'undefined') module.exports = AumsCore;
})();
