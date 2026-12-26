// Pure helpers for the Coimbatore AUMS phone layout. No DOM access at load time, so the same file
// runs as a GeckoView content script and under node (module.exports) in test/aums-core.test.mjs.
(function () {
  'use strict';

  if (globalThis.AumsCore) return;

  const CODE_RE = /^(?:\d{2}[A-Z]{2,6}\d{3,4}[A-Z]?|[A-Z]{2,6}\d{3,4})$/;
  const CLASS_RE = /^(.+?)\.\.(\d{4})(?:\.(.+?))?\.([^.]+)$/;
  let catalog = {};
  let catalogReady;

  function loadCatalog() {
    if (!catalogReady) {
      catalogReady = (async () => {
        try {
          const response = await fetch(browser.runtime.getURL('course-lookup.json'));
          if (response.ok) catalog = await response.json();
        } catch (e) { /* Portal titles and codes still work if the asset is unavailable. */ }
      })();
    }
    return catalogReady;
  }

  function normalizeCode(input) {
    if (typeof input !== 'string') return '';
    const code = input.normalize('NFKC').toUpperCase().replace(/[\s\u200B-\u200D\u2060\uFEFF]/g, '')
      .replace(/[*#†∗□]+$/u, '');
    return CODE_RE.test(code) ? code : '';
  }

  function parseClassId(str) {
    if (typeof str !== 'string') return null;
    const m = CLASS_RE.exec(str.trim());
    const code = m && normalizeCode(m[4]);
    return code ? { program: m[1], year: Number(m[2]), section: m[3] || '', code } : null;
  }

  function portalTitle(code, value) {
    const title = typeof value === 'string' ? value.trim() : '';
    return title && !/^(?:[–—-]+|n\/a|null|unknown|not available)$/i.test(title)
      && normalizeCode(title) !== code ? title : '';
  }

  function courseTitle(rawCode, portalTitles, rowTitle, confirmed) {
    const code = normalizeCode(rawCode);
    if (!code) return null;
    const saved = portalTitles && portalTitles[code];
    const live = portalTitle(code, rowTitle) || portalTitle(code, saved && saved.title);
    if (live) return { title: live, source: 'portal' };
    const manual = confirmed && confirmed.code === code && portalTitle(code, confirmed.title);
    if (manual) return { title: manual, source: 'confirmed' };
    return Object.prototype.hasOwnProperty.call(catalog, code) ? { title: catalog[code], source: 'catalog' } : null;
  }

  // entries: [{siteId, classId, label, term}] in display order. First entry per siteId wins.
  function buildCourses(entries, portalTitles, confirmedTitles) {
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
      const t = courseTitle(code, portalTitles, null, confirmedTitles?.[siteId]);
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
    // Assignments and other Sakai tools: /portal/site/{id}/tool/{tool} or /portal/site/{id}/page/{page}/tool/{tool}.
    if (/^\/portal\/site\/[^/]+\/(tool|tool-reset)\//.test(path)) return 'tool';
    if (/^\/portal\/site\/[^/]+\/page\/[^/]+\/(tool|tool-reset)\//.test(path)) return 'tool';
    if (/^\/portal\/site\/[^/]+\/?(page\/.*)?$/.test(path)) return 'course';
    return 'other';
  }

  // Course home for a Sakai site URL (/portal/site/{id}/…), or null for My Workspace (~id) and non-site paths.
  function courseHomePath(path) {
    const m = /^(\/portal\/site\/[^/]+)/.exec(path || '');
    if (!m) return null;
    try {
      if (decodeURIComponent(m[1].slice('/portal/site/'.length)).startsWith('~')) return null;
    } catch (e) { return null; }
    return m[1];
  }

  // Whether a same-origin iframe must be reloaded with a fresh GET. Firefox shows "Document Expired" (an about:
  // page) when Back replays a POST result inside a frame.
  // A frame the parent cannot read is NOT by itself broken: AUMS pages and the Sakai portal set document.domain to
  // amrita.edu while the Sakai container (/index.jsp) keeps aumscb.amrita.edu, so a live portal is unreadable from its
  // own parent. Such a frame counts as broken only when it also failed to answer a ping (pingedAt at least
  // PING_WAIT_MS ago, alive false): error pages run no content scripts, every AUMS and Sakai page does.
  // Rate limit: at most once per 15 s per frame and at most 3 reloads per page load (the caller keeps the counters).
  const RELOAD_GAP_MS = 15000;
  const RELOAD_MAX = 3;
  const PING_WAIT_MS = 2500;
  // A live answer is trusted this long; then an unreadable frame is asked again (Gecko fires no load event for a
  // network-error page shown in a frame, so liveness cannot depend on load events alone).
  const ALIVE_TTL_MS = 10000;
  // o: {srcAttr, pageOrigin, accessible, documentURI, alive, pingedAt, lastReloadAt, reloadCount, now}
  function shouldReloadFrame(o) {
    const a = o || {};
    if (typeof a.srcAttr !== 'string' || !a.srcAttr.trim()) return false;
    let target;
    try { target = new URL(a.srcAttr, a.pageOrigin); } catch (e) { return false; }
    if (target.origin !== a.pageOrigin || target.origin === 'null') return false;
    const uri = typeof a.documentURI === 'string' ? a.documentURI : '';
    // A readable frame is judged by what it shows; an earlier "alive" answer says nothing about an error page now.
    const silent = a.alive === false && typeof a.pingedAt === 'number' && (a.now || 0) - a.pingedAt >= PING_WAIT_MS;
    const broken = a.accessible ? (uri.startsWith('about:') && uri !== 'about:blank') : silent;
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
    loadCatalog,
    normalizeCode,
    portalTitle,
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
    courseHomePath,
    shouldReloadFrame,
    PING_WAIT_MS,
    ALIVE_TTL_MS,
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
