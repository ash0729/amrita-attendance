// Phone layout for Coimbatore AUMS (https://aumscb.amrita.edu). Runs in every frame. Injected DOM uses
// ids/classes prefixed aamx-; all CSS lives in <style id="aamx-style">, so removing it restores the page.
(function () {
  'use strict';
  function boot() {
  const Core = globalThis.AumsCore;
  if (!Core || !Core.isAumsHost(location)) return false;
  if (globalThis.__aamxRunning) return true;
  globalThis.__aamxRunning = true;
  // Debug trace (logcat via the app's debug build only). Paths only, with Sakai's per-user "~id" segments removed.
  const T = (ev, d) => {
    try { console.log('[aamx] ' + Math.round(performance.now()) + ' ' + ev + ' ' + location.pathname.replace(/\/(~|%7e)[^/]*/ig, '/~') + (d ? ' ' + d : '')); } catch (e) { /* trace only */ }
  };
  T('boot', window.top === window ? 'top' : 'frame');

  const IS_TOP = window.top === window;
  // The bar, viewport and restore pill belong to the AUMS page itself, not the CAS sign-in page.
  const isShell = () => IS_TOP && location.pathname.startsWith('/aums/');
  const PATH = location.pathname;
  const HAS_EXT = typeof browser !== 'undefined' && !!browser && !!browser.storage;
  const LOGIN_BASE = globalThis.__AUMS_TEST_HOSTS ? location.origin : 'https://aumscb.amrita.edu';
  const LOGIN_URL = LOGIN_BASE + '/aums/Jsp/Core_Common/index.jsp?task=off';
  const GLYPH = { folder: '\u{1F4C1}', 'empty-folder': '\u{1F4C1}', file: '\u{1F4C4}', link: '\u{1F517}' };
  const KIND_LABEL = { folder: 'Folder', 'empty-folder': 'Empty folder', file: 'File', link: 'Web link' };

  let mode = null;            // 'mobile' | 'original'
  let observer = null;
  let timer = null;
  let frameTimer = null;      // runs in both layouts: it repairs Document Expired frames, which the phone layout does not own
  const frameState = new WeakMap(); // iframe -> {lastReloadAt, reloadCount}
  let scheduled = 0;
  let mainSrc0 = null;        // original src of #maincontentframe, used when the Sakai frame is gone
  let portalTitles = {};
  let courseDataReady = false;
  let titleChoices;
  let savedTerm = null;       // the semester chip the user picked last (storage key aumsTerm)
  const saved = new Map();    // element -> {property: [value, priority]}

  // ---------- small helpers ----------
  function mk(tag, attrs, text) {
    const e = document.createElement(tag);
    for (const k of Object.keys(attrs || {})) e.setAttribute(k, attrs[k]);
    if (text != null) e.textContent = text;
    return e;
  }
  function txt(e) { return e ? e.textContent.replace(/\s+/g, ' ').trim() : ''; }
  function siteIdFromHref(href) {
    try {
      const m = /^\/portal\/site\/([^/]+)\/?$/.exec(new URL(href, location.href).pathname);
      if (!m) return null;
      const id = decodeURIComponent(m[1]);
      return id.startsWith('~') ? null : id;
    } catch (e) { return null; }
  }
  // ---------- storage (browser.storage.local, or localStorage when the page runs outside the extension) ----------
  async function storeGetMany(keys) {
    try {
      if (HAS_EXT) return await browser.storage.local.get(keys) || {};
      return Object.fromEntries(keys.map(key => [key, JSON.parse(localStorage.getItem(key) || 'null')]));
    } catch (e) { return {}; }
  }
  async function storeGet(key) {
    return (await storeGetMany([key]))[key];
  }
  async function storeSet(key, value) {
    try {
      if (HAS_EXT) await browser.storage.local.set({ [key]: value });
      else localStorage.setItem(key, JSON.stringify(value));
      return true;
    } catch (e) { return false; }
  }
  function storeWatch(key, fn) {
    if (HAS_EXT && browser.storage.onChanged) {
      browser.storage.onChanged.addListener((changes, area) => {
        if (area === 'local' && changes[key]) fn(changes[key].newValue);
      });
    } else {
      addEventListener('storage', (e) => {
        if (e.key !== key) return;
        try { fn(JSON.parse(e.newValue)); } catch (err) { fn(undefined); }
      });
    }
  }

  // ---------- layout switch ----------
  function setMode(m) {
    const next = m === 'original' ? 'original' : 'mobile';
    try { sessionStorage.setItem('aamx-layout', next); } catch (e) { /* storage blocked */ }
    if (next === mode) return;
    mode = next;
    if (mode === 'original') teardown();
    else build();
  }

  function build() {
    const restore = document.getElementById('aamx-restore');
    if (restore) restore.remove();
    ensureStyle();
    // AUMS's own pages (not Sakai) get flat wrappers; the class scopes those rules away from Sakai's Bootstrap layouts.
    if (location.pathname.startsWith('/aums/')) document.documentElement.classList.add('aamx-aums');
    if (isShell()) { ensureViewport(); ensureBar(); }
    if (!observer && document.body) {
      observer = new MutationObserver(() => schedule());
      observer.observe(document.body, { childList: true, subtree: true });
    }
    // No polling: DOM changes, frame loads, viewport resizes and storage answers drive run().
    if (!timer) {
      timer = true;
      addEventListener('resize', schedule);
      addEventListener('load', schedule);
    }
    run();
  }

  function teardown() {
    document.documentElement.classList.remove('aamx-aums');
    if (observer) { observer.disconnect(); observer = null; }
    if (timer) { removeEventListener('resize', schedule); removeEventListener('load', schedule); timer = null; }
    document.documentElement.classList.remove('aamx-fit');
    for (const id of FIT_IDS) document.documentElement.style.removeProperty('--aamx-top-' + id);
    for (const [f, v] of scrollingSaved) f.setAttribute('scrolling', v);
    scrollingSaved.clear();
    cancelCourses();
    for (const [el, props] of saved) {
      for (const p of Object.keys(props)) {
        el.style.removeProperty(p);
        if (props[p][0]) el.style.setProperty(p, props[p][0], props[p][1]);
      }
    }
    saved.clear();
    document.querySelectorAll('.aamx-hide').forEach((n) => n.classList.remove('aamx-hide'));
    document.querySelectorAll('[id^="aamx-"], .aamx-el').forEach((n) => n.remove());
    if (isShell()) ensureRestore();
  }

  // The only thing left in the original layout: a small pill that brings the phone layout back. Inline styles,
  // because the injected stylesheet is gone in this mode.
  function ensureRestore() {
    if (document.getElementById('aamx-restore') || !document.body) return;
    const b = mk('button', { id: 'aamx-restore', type: 'button' }, 'Phone layout');
    b.setAttribute('style', 'position:fixed;right:12px;bottom:12px;z-index:2147483647;min-height:44px;padding:0 18px;'
      + 'border-radius:16px;border:0;font:500 15px system-ui,sans-serif;color-scheme:light;'
      + 'background:#ffffff;color:var(--aamx-accent);box-shadow:0 1px 4px rgba(30,40,90,.07)');
    b.addEventListener('click', () => { setMode('mobile'); storeSet('aumsLayout', 'mobile'); });
    document.body.appendChild(b);
  }

  function schedule() {
    if (scheduled) return;
    scheduled = setTimeout(() => { scheduled = 0; run(); }, 30);
  }

  function ensureStyle() {
    if (document.getElementById('aamx-style')) return;
    const s = mk('style', { id: 'aamx-style' }, CSS);
    (document.head || document.documentElement).appendChild(s);
  }

  function ensureViewport() {
    if (document.querySelector('meta[name="viewport"]')) return;
    const m = mk('meta', { id: 'aamx-viewport', name: 'viewport', content: 'width=device-width, initial-scale=1' });
    (document.head || document.documentElement).appendChild(m);
  }

  // ---------- top frame: app bar ----------
  function clickSidebar(label) {
    const a = Array.from(document.querySelectorAll('a')).find((x) => txt(x) === label);
    if (a) a.click();
    return !!a;
  }

  // The app can ask for one AUMS page once the signed-in shell is ready (the CGPA estimate asks for Registration, whose
  // page reads every semester's credits). Asked once per shell page, after AUMS has built its menu; the app answers
  // only once per request, so a reload or Back does not open it again.
  let intentAsked = false;
  function takeIntent() {
    if (intentAsked || !isShell() || !HAS_EXT) return;
    if (!Array.from(document.querySelectorAll('a')).some((x) => txt(x) === 'View Course Registration')) return;
    intentAsked = true;
    let reply;
    try { reply = browser.runtime.sendNativeMessage('browser', { type: 'aumsIntent' }); } catch (e) { return; }
    Promise.resolve(reply).then((v) => {
      if (v !== 'registration') return;
      // A semester marked empty earlier is asked again: this visit is for the credits.
      try { localStorage.removeItem('aamrRegistrationEmpty'); } catch (e) { /* storage blocked */ }
      T('intent', 'registration');
      cancelCourses();
      clickSidebar('View Course Registration');
    }).catch(() => { /* older app: no intents */ });
  }

  // Courses: the live Sakai frame goes back to its course list itself (one navigation, or none when it is already
  // there). AUMS frames cannot reach into the Sakai frame (document.domain differs), so this asks by message. Only
  // when no Sakai frame answers (Grades, Marks or Registration replaced it) is the AUMS home loaded again.
  let homeAnswered = false;
  let homeTimer = 0;
  const HOME_KEY = 'aamx-home-at';
  const HOME_WAIT_MS = 4000;
  // A newer navigation (another bar button, Original layout) supersedes a Courses request still waiting for Sakai.
  function cancelCourses() {
    clearTimeout(homeTimer);
    homeTimer = 0;
    try { sessionStorage.removeItem(HOME_KEY); } catch (e) { /* storage blocked */ }
  }
  function goCourses() {
    cancelCourses();
    const main = document.getElementById('maincontentframe');
    let mainDoc = null;
    try { mainDoc = main && main.contentDocument; } catch (e) { mainDoc = null; }
    // Grades, Marks or Registration replaced the frame that held Sakai: the AUMS home must load again.
    if (main && mainSrc0 && mainDoc && mainDoc.body && !mainDoc.getElementById('Iframe1')) {
      T('coursesReloadMain', 'no-sakai');
      main.setAttribute('src', mainSrc0);
      return;
    }
    homeAnswered = false;
    // A Sakai page that is still loading cannot answer yet: it finds this request when it starts (pendingHome).
    try { sessionStorage.setItem(HOME_KEY, String(Date.now())); } catch (e) { /* storage blocked */ }
    eachFrame(window, (w) => { try { w.postMessage({ aamx: 'home' }, location.origin); } catch (e) { /* closed */ } });
    clearTimeout(homeTimer);
    // Last resort for a Sakai frame that never answers (an error page): load the AUMS home again.
    homeTimer = setTimeout(() => {
      if (homeAnswered) return;
      try { sessionStorage.removeItem(HOME_KEY); } catch (e) { /* storage blocked */ }
      T('coursesReloadMain', 'no-answer');
      if (main && mainSrc0) main.setAttribute('src', mainSrc0);
    }, HOME_WAIT_MS);
  }

  function ensureBar() {
    if (document.getElementById('aamx-bar') || !document.body) return;
    const bar = mk('nav', { id: 'aamx-bar', class: 'aamx-el', 'aria-label': 'AUMS phone layout' });
    const row = mk('div', { id: 'aamx-bar-row', class: 'aamx-el' });
    const buttons = [
      ['aamx-btn-courses', 'Courses', goCourses],
      ['aamx-btn-grades', 'Grades', () => { cancelCourses(); clickSidebar('View Grades'); }],
      ['aamx-btn-marks', 'Marks', () => { cancelCourses(); clickSidebar('View Marks'); }],
      ['aamx-btn-registration', 'Registration', () => { cancelCourses(); clickSidebar('View Course Registration'); }]
    ];
    for (const [id, label, fn] of buttons) {
      const b = mk('button', { id, type: 'button', class: 'aamx-el' }, label);
      b.addEventListener('click', fn);
      row.appendChild(b);
    }
    const toggle = mk('button', { id: 'aamx-toggle', type: 'button', class: 'aamx-el' }, 'Original layout');
    toggle.addEventListener('click', () => { setMode('original'); storeSet('aumsLayout', 'original'); });
    row.appendChild(toggle);
    bar.appendChild(row);
    document.body.insertBefore(bar, document.body.firstChild);
  }

  // ---------- AUMS frames: let every nested frame use the full width and its real height ----------
  function saveStyle(el, prop) {
    if (!saved.has(el)) saved.set(el, {});
    const rec = saved.get(el);
    if (!rec[prop]) rec[prop] = [el.style.getPropertyValue(prop), el.style.getPropertyPriority(prop)];
  }
  function setStyle(el, prop, value) {
    saveStyle(el, prop);
    el.style.setProperty(prop, value, 'important');
  }

  // AUMS nests its content three frames deep (maincontentframe > Iframe1 > sakaiframeId). Each frame is given the
  // rest of its own document's viewport, so every frame's viewport is the visible screen: the innermost page scrolls
  // itself, keeps its own scroll position, and centred dialogs (ours and Sakai's) appear where the user is looking.
  // The height lives in our stylesheet (!important), not in the frame's inline style: AUMS's own page script also
  // sizes these frames to their content with el.style.height, which silently replaces any inline value, and the two
  // resizers fed each other. Only the frame's top offset is passed in, as a custom property on this document.
  const FIT_IDS = ['maincontentframe', 'Iframe1', 'sakaiframeId'];
  const scrollingSaved = new Map(); // frame -> original scrolling attribute
  function fitFrames() {
    let hosts = false;
    const root = document.documentElement;
    for (const id of FIT_IDS) {
      const f = document.getElementById(id);
      if (!f || f.tagName !== 'IFRAME') continue;
      hosts = true;
      // The fitted frame's own document scrolls now, so AUMS's scrolling="no" must not stay (restored on teardown).
      if ((f.getAttribute('scrolling') || '').toLowerCase() === 'no') {
        if (!scrollingSaved.has(f)) scrollingSaved.set(f, f.getAttribute('scrolling'));
        f.setAttribute('scrolling', 'auto');
      }
      const top = Math.max(0, Math.round(f.getBoundingClientRect().top + window.scrollY)) + 'px';
      const name = '--aamx-top-' + id;
      if (root.style.getPropertyValue(name) !== top) { root.style.setProperty(name, top); T('fit', id + ' top=' + top + ' vh=' + innerHeight); }
    }
    // A document that only hosts the next frame does not scroll itself; the frame inside does.
    if (root.classList.contains('aamx-fit') !== hosts) root.classList.toggle('aamx-fit', hosts);
  }

  // ---------- portal home: course panel ----------
  function readCourseEntries() {
    const out = [];
    document.querySelectorAll('#selectSiteModal .fav-sites-term').forEach((t) => {
      const term = txt(t.querySelector('h3.favorites-term-header'));
      // A site entry can hold several links to the site (name, favourite star...): the one whose title is a class id
      // wins; a link without one is used only when its site has no better link in this entry.
      t.querySelectorAll('li.fav-sites-entry').forEach((li) => {
        const links = Array.from(li.querySelectorAll('a[title]')).filter((a) => siteIdFromHref(a.getAttribute('href')));
        const a = links.find((x) => Core.parseClassId(x.getAttribute('title'))) || links[0];
        if (!a) return;
        out.push({ siteId: siteIdFromHref(a.getAttribute('href')), classId: a.getAttribute('title'),
          label: txt(a.querySelector('span.fullTitle')) || a.getAttribute('title'), term });
      });
    });
    if (!out.length) {
      document.querySelectorAll('ul#topnav li.Mrphs-sitesNav__menuitem a.link-container[title]').forEach((a) => {
        const siteId = siteIdFromHref(a.getAttribute('href'));
        if (siteId) out.push({ siteId, classId: a.getAttribute('title'), label: txt(a) || a.getAttribute('title'), term: 'Favourites' });
      });
    }
    return out;
  }

  function findSiteAnchor(siteId) {
    const cands = document.querySelectorAll('#selectSiteModal li.fav-sites-entry a[href], ul#topnav a[href]');
    return Array.from(cands).find((a) => siteIdFromHref(a.getAttribute('href')) === siteId) || null;
  }

  function openSite(siteId) {
    const a = findSiteAnchor(siteId);
    if (a) a.click();
  }

  function confirmedTitleKey(siteId) {
    return 'aumsConfirmedTitle:' + siteId;
  }

  function loadTitleChoices() {
    if (!titleChoices) {
      titleChoices = (async () => {
        if (!HAS_EXT) return {};
        try {
          const response = await fetch(browser.runtime.getURL('course-title-choices.json'));
          return response.ok ? await response.json() : {};
        } catch (e) { return {}; }
      })();
    }
    return titleChoices;
  }

  function verifyCourseTitle(course, button, onSave) {
    T('verifyOpen');
    if (document.getElementById('aamx-title-dialog')) return;
    const dialog = mk('dialog', { id: 'aamx-title-dialog', class: 'aamx-el', 'aria-labelledby': 'aamx-title-heading' });
    const form = mk('form', { class: 'aamx-title-form' });
    const heading = mk('h2', { id: 'aamx-title-heading' }, 'Verify course title');
    const details = mk('p', {}, course.secondary);
    const description = mk('p', {}, 'Check AUMS Registration, then enter the title for this class.');
    const input = mk('input', { id: 'aamx-title-input', type: 'text', required: '', maxlength: '120', autocomplete: 'off' });
    if (course.titleSource === 'confirmed') input.value = course.title;
    const label = mk('label', { for: input.id }, 'Course title');
    label.appendChild(input);
    const status = mk('p', { role: 'status' });
    const actions = mk('div', { class: 'aamx-title-actions' });
    const cancel = mk('button', { type: 'button', class: 'aamx-chip' }, 'Cancel');
    const confirm = mk('button', { type: 'submit', class: 'aamx-chip aamx-primary' }, 'Save title');
    cancel.addEventListener('click', () => dialog.close());
    actions.append(cancel, confirm);
    form.append(heading, details, description, label, status, actions);
    dialog.appendChild(form);
    document.body.appendChild(dialog);
    dialog.addEventListener('close', () => {
      dialog.remove();
      if (button.isConnected) button.focus();
    }, { once: true });
    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      const title = Core.portalTitle(course.code, input.value).replace(/\s+/g, ' ');
      if (!title || title.length > 120 || /[\u0000-\u001f\u007f]/.test(title)) {
        status.textContent = 'Enter a course title for ' + course.code + '.';
        return;
      }
      confirm.disabled = true;
      const saved = { code: course.code, title };
      if (await storeSet(confirmedTitleKey(course.siteId), saved)) {
        if (dialog.open) dialog.close();
        onSave(saved);
      } else {
        confirm.disabled = false;
        status.textContent = 'Could not save this title on the device. Try again.';
      }
    });
    // showModal centres the dialog in this frame's viewport, which is the visible screen (see fitFrames).
    dialog.showModal();
    cancel.focus();
    loadTitleChoices().then((choices) => {
      const options = choices[course.code];
      if (!dialog.isConnected || !options?.length) return;
      const select = mk('select', { id: 'aamx-title-choices' });
      select.appendChild(mk('option', { value: '' }, 'Choose a suggested title'));
      for (const title of options) select.appendChild(mk('option', { value: title }, title));
      select.addEventListener('change', () => { if (select.value) input.value = select.value; });
      const suggestion = mk('label', { for: select.id }, 'Catalog suggestions');
      suggestion.appendChild(select);
      form.insertBefore(suggestion, label);
    });
  }

  function renderPortal() {
    if (document.getElementById('aamx-courses')) return;
    const target = document.getElementById('content') || document.querySelector('main') || document.body;
    const entries = readCourseEntries();
    if (!target || (!entries.length && document.readyState !== 'complete')) return;

    const panel = mk('section', { id: 'aamx-courses', class: 'aamx-el', 'aria-label': 'Courses', lang: 'en' });
    panel.appendChild(mk('h2', { class: 'aamx-el' }, 'Courses'));
    const input = mk('input', { id: 'aamx-search', class: 'aamx-el', type: 'search', 'aria-label': 'Search by title or code', placeholder: 'Search by title or code' });
    panel.appendChild(input);
    const chips = mk('div', { id: 'aamx-terms', class: 'aamx-el', role: 'tablist', 'aria-label': 'Semester' });
    panel.appendChild(chips);
    const list = mk('div', { id: 'aamx-course-list', class: 'aamx-el' });
    panel.appendChild(list);
    target.insertBefore(panel, target.firstChild);

    let courses = [];
    let terms = [];
    let confirmedTitles = {};
    let confirmedTitlesReady = false;
    let selected = null;
    // One tile per course: tapping it opens the course in the Sakai frame.
    function courseTile(c) {
      // Without a known title the tile already shows "code · section"; don't repeat it underneath.
      const meta = [c.code, c.section].filter(Boolean).join(' · ');
      const sub = meta === c.display ? '' : meta;
      const tile = mk('button', { type: 'button', class: 'aamx-tile aamx-el', 'data-site': c.siteId,
        'aria-label': sub ? c.display + ', ' + sub : c.display });
      tile.appendChild(mk('span', { class: 'aamx-tile-title aamx-el' }, c.display));
      if (sub) tile.appendChild(mk('span', { class: 'aamx-tile-meta aamx-el' }, sub));
      tile.addEventListener('click', () => openSite(c.siteId));
      if (!confirmedTitlesReady || !c.code || (c.title && c.titleSource !== 'confirmed')) return tile;
      const wrap = mk('div', { class: 'aamx-course-tile-wrap', 'data-site': c.siteId });
      const label = c.title ? 'Edit title' : 'Verify title';
      const verify = mk('button', { type: 'button', class: 'aamx-verify-title', 'aria-label': label + ' for ' + meta }, label);
      verify.addEventListener('click', () => verifyCourseTitle(c, verify, (saved) => {
        if (!panel.isConnected) return;
        const before = confirmedTitles[c.siteId];
        confirmedTitles[c.siteId] = saved;
        courses = Core.buildCourses(entries, portalTitles, confirmedTitles);
        // Only this course's tile changes, and only when its title did; the rest of the list stays as it is.
        const updated = courses.find((x) => x.siteId === c.siteId);
        if (before && before.title === saved.title) { verify.focus(); return; }
        // Under a search the new title can change whether the course matches: redraw the filtered list.
        if (input.value.trim()) { draw(); input.focus(); return; }
        const next = updated ? courseTile(updated) : null;
        if (next && wrap.isConnected) wrap.replaceWith(next);
        const refreshedTile = next && (next.matches('.aamx-tile') ? next : next.querySelector('.aamx-tile'));
        (refreshedTile || input).focus();
      }));
      wrap.append(tile, verify);
      return wrap;
    }
    // One chip per semester, hidden when there is only one. A search ignores the selection: no chip is selected and
    // every match shows under its term header.
    function drawChips(searching) {
      chips.textContent = '';
      chips.hidden = terms.length < 2;
      for (const term of terms) {
        const on = !searching && term === selected;
        const b = mk('button', { type: 'button', role: 'tab', class: 'aamx-chip-term aamx-el' + (searching ? ' aamx-chip-dim' : ''),
          'aria-label': term || 'Courses', 'aria-selected': on ? 'true' : 'false' }, Core.termChipLabel(term) || 'Courses');
        // Picking a semester ends a search, so the chip's courses show straight away.
        b.addEventListener('click', () => { setSearch(''); selected = term; savedTerm = term; storeSet('aumsTerm', term); draw(); });
        chips.appendChild(b);
      }
    }
    function draw() {
      const searching = input.value.trim() !== '';
      drawChips(searching);
      list.textContent = '';
      if (!courses.length) { list.appendChild(mk('p', { class: 'aamx-empty aamx-el' }, 'No courses found.')); return; }
      const shown = Core.filterCourses(courses, input.value);
      if (!shown.length) { list.appendChild(mk('p', { class: 'aamx-empty aamx-el' }, 'No courses match')); return; }
      const groups = new Map();
      for (const c of shown) {
        if (!groups.has(c.term)) groups.set(c.term, []);
        groups.get(c.term).push(c);
      }
      for (const [term, items] of groups) {
        const sec = mk('div', { class: 'aamx-term aamx-el' });
        // The other semesters stay in the DOM, hidden, so a chip tap only toggles them.
        sec.hidden = !searching && term !== selected;
        sec.appendChild(mk('h3', { class: 'aamx-term-h aamx-el' }, term || 'Courses'));
        const grid = mk('div', { class: 'aamx-grid aamx-el' });
        items.forEach((c) => grid.appendChild(courseTile(c)));
        sec.appendChild(grid);
        list.appendChild(sec);
      }
    }
    // The search text and, after Back, the list's scroll position survive leaving the list for a course.
    try { input.value = sessionStorage.getItem('aamx-search') || ''; } catch (e) { /* storage blocked */ }
    function setSearch(v) {
      input.value = v;
      try { sessionStorage.setItem('aamx-search', v); } catch (e) { /* storage blocked */ }
    }
    input.addEventListener('input', () => { setSearch(input.value); draw(); });
    if (!globalThis.__aamxHomeY) {
      globalThis.__aamxHomeY = true;
      addEventListener('pagehide', () => {
        if (!document.getElementById('aamx-courses')) return;
        try { sessionStorage.setItem('aamx-home-y', String(Math.round(scrollY))); } catch (e) { /* blocked */ }
      });
    }    courses = Core.buildCourses(entries, portalTitles);
    terms = [...new Set(courses.map((c) => c.term))];
    selected = Core.pickDefaultTerm(courses, savedTerm);
    draw();
    // After Back, the list's scroll position returns once the list is complete (after saved titles are drawn).
    let restoreY = 0;
    try {
      const nav = performance.getEntriesByType('navigation')[0];
      if (nav && nav.type === 'back_forward') restoreY = Number(sessionStorage.getItem('aamx-home-y')) || 0;
    } catch (e) { /* no history information */ }
    storeGetMany(courses.map(c => confirmedTitleKey(c.siteId))).then((titles) => {
      if (!panel.isConnected) return;
      confirmedTitles = Object.fromEntries(courses.map(c => [c.siteId, titles[confirmedTitleKey(c.siteId)]]));
      confirmedTitlesReady = true;
      courses = Core.buildCourses(entries, portalTitles, confirmedTitles);
      draw();
      if (restoreY > 0) requestAnimationFrame(() => scrollTo(0, restoreY));
    });
  }

  // ---------- course home: header card, chips, pending Resources hop ----------
  function toolLinks() { return Array.from(document.querySelectorAll('a.Mrphs-toolsNav__menuitem--link')); }

  // Sakai truncates the site header ("B.Tech..2025.R.CYS.1. ..."), so the site's own entry in the sites menu, whose
  // title attribute holds the whole class id, is the second source.
  function readClassInfo(siteId) {
    const info = document.querySelector('.Mrphs-classInfo');
    if (info) {
      for (const token of info.innerText.split(/\s+/)) {
        const parsed = Core.parseClassId(token);
        if (parsed) return parsed;
      }
    }
    if (!siteId) return null;
    // A site entry holds several links to the site (name, favourite star...); only one carries the class id.
    for (const a of document.querySelectorAll('#selectSiteModal li.fav-sites-entry a[title][href], ul#topnav a[title][href]')) {
      if (siteIdFromHref(a.getAttribute('href')) !== siteId) continue;
      const parsed = Core.parseClassId(a.getAttribute('title'));
      if (parsed) return parsed;
    }
    return null;
  }
  // A tool link's visible name, without Sakai's screen-reader additions such as "Opens in a new window".
  function linkLabel(a) {
    const c = a.cloneNode(true);
    c.querySelectorAll('.sr-only, .skip, .Mrphs-itemTitle--newWindow').forEach((n) => n.remove());
    return txt(c) || txt(a);
  }

  function renderCourse() {
    if (document.getElementById('aamx-course')) return;
    const nav = document.querySelector('.Mrphs-toolsNav');
    if (nav) nav.classList.add('aamx-hide');
    const links = toolLinks();
    if (!links.length) return;
    const siteId = siteIdFromHref(location.href);
    const info = readClassInfo(siteId);
    const t = info ? Core.courseTitle(info.code, portalTitles) : null;
    const head = mk('section', { id: 'aamx-course', class: 'aamx-el', 'aria-label': 'Course', lang: 'en' });
    const title = t ? t.title : (info ? info.code + (info.section ? ' · ' + info.section : '') : 'Course');
    const heading = mk('h2', { class: 'aamx-el' }, title);
    head.appendChild(heading);
    if (info && siteId && t?.source !== 'portal') {
      storeGet(confirmedTitleKey(siteId)).then((confirmed) => {
        const updated = Core.courseTitle(info.code, portalTitles, null, confirmed);
        if (updated && head.isConnected) heading.textContent = updated.title;
      });
    }
    if (info) head.appendChild(mk('p', { class: 'aamx-card-meta aamx-el' }, [info.code, info.section].filter(Boolean).join(' · ')));
    const chips = mk('div', { id: 'aamx-chips', class: 'aamx-el' });
    // Resources goes first and is the accent-filled chip; the other tools are white boxes.
    const ordered = links.slice().sort((a, b) => (linkLabel(b) === 'Resources') - (linkLabel(a) === 'Resources'));
    for (const a of ordered) {
      const label = linkLabel(a);
      const isRes = label === 'Resources';
      const chip = mk('button', { type: 'button', class: 'aamx-el aamx-chip' + (isRes ? ' aamx-primary' : '') }, label);
      chip.addEventListener('click', () => a.click());
      chips.appendChild(chip);
    }
    head.appendChild(chips);
    const target = document.getElementById('content') || document.body;
    target.insertBefore(head, target.firstChild);
  }

  // ---------- Resources page: cards above the original table ----------
  function rowInfo(tr) {
    const td = tr.querySelector('td.specialLink');
    const icon = td.querySelector('span[class*="fa-"], a:empty');
    const anchors = Array.from(td.querySelectorAll('a')).filter((a) => txt(a) || a.getAttribute('onclick'));
    const nameA = anchors.find((a) => txt(a)) || anchors[0] || null;
    const sr = td.querySelector('.sr-only');
    const nameEl = td.querySelector('.resource-name');
    const ti = parseFloat(td.style.textIndent);
    return {
      info: {
        iconClasses: icon ? (icon.getAttribute('class') || '') : '',
        srText: txt(sr),
        anchorHref: nameA ? nameA.getAttribute('href') : null,
        anchorOnclick: nameA ? (nameA.getAttribute('onclick') || '') : '',
        anchorTitle: nameA ? (nameA.getAttribute('title') || '') : '',
        indentEm: Number.isFinite(ti) ? ti : 0,
        hasPs3: td.classList.contains('ps-3') || !!tr.querySelector('.ps-3'),
        emptyTitle: !!td.querySelector('[title="Empty folder"]'),
        inactive: tr.classList.contains('inactive'),
        name: txt(nameEl) || txt(nameA) || txt(td)
      },
      nameA
    };
  }

  function saveFile(href, name) {
    const a = document.createElement('a');
    a.href = href;
    a.setAttribute('download', name || '');
    a.style.display = 'none';
    document.body.appendChild(a);
    a.click();
    setTimeout(() => a.remove(), 0);
  }

  function renderResources() {
    if (document.getElementById('aamx-res')) return;
    const form = document.getElementById('showForm') || document.querySelector('form#showForm');
    const table = form && form.querySelector('table.table') || document.querySelector('table.table.table-striped');
    if (!table) return; // nothing to replace; the original page stays visible
    const current = form.querySelector('input[name="collectionId"]');
    const currentId = current ? current.value : null;
    table.classList.add('aamx-hide');
    const origCrumbs = document.querySelector('ol.breadcrumb');
    if (origCrumbs) origCrumbs.classList.add('aamx-hide');

    const res = mk('section', { id: 'aamx-res', class: 'aamx-el', 'aria-label': 'Resources', lang: 'en' });
    // Live Sakai nests its "All site files" tree panel (Collapse All, Expand All, Search) inside the first crumb, so a
    // crumb counts only through its doNavigate link (an ancestor folder) or, for the current folder, its own text.
    const navLink = (li) => Array.from(li.querySelectorAll(':scope > a')).find((a) =>
      /doNavigate/.test(a.getAttribute('onclick') || '')) || null;
    const crumbItems = origCrumbs ? Array.from(origCrumbs.querySelectorAll(':scope > li')) : [];
    const crumbs = crumbItems.map((li) => {
      const a = navLink(li);
      if (a) return { a, label: txt(a) };
      const own = Array.from(li.childNodes).filter((n) => n.nodeType === 3).map((n) => n.textContent).join(' ').trim();
      return li.classList.contains('active') && own ? { a: null, label: own } : null;
    }).filter(Boolean);
    const parent = crumbs.map((c) => c.a).filter(Boolean).pop() || null;
    const trail = mk('nav', { id: 'aamx-crumbs', class: 'aamx-el', 'aria-label': 'Folder path' });
    if (parent) {
      const up = mk('button', { type: 'button', class: 'aamx-el aamx-up' }, 'Up');
      up.addEventListener('click', () => parent.click());
      trail.appendChild(up);
    }
    trail.appendChild(mk('span', { class: 'aamx-el aamx-trail' }, crumbs.map((c) => c.label).filter(Boolean).join(' › ')));
    res.appendChild(trail);

    const list = mk('ul', { id: 'aamx-list', class: 'aamx-el' });
    const rows = [];
    table.querySelectorAll('tr').forEach((tr) => {
      if (!tr.querySelector('td.specialLink')) return;
      const { info, nameA } = rowInfo(tr);
      const r = Core.classifyResourceRow(info);
      if (!r) return;
      if ((r.kind === 'folder' || r.kind === 'empty-folder') && currentId && r.collectionId === currentId) return;
      rows.push({ r, nameA });
    });
    if (!rows.length) {
      res.appendChild(mk('p', { class: 'aamx-empty aamx-el' }, 'This folder is empty.'));
    }
    for (const { r, nameA } of rows) {
      const card = mk('li', { class: 'aamx-row aamx-el', 'data-kind': r.kind });
      if (r.depth) card.style.marginInlineStart = Math.min(r.depth, 3) * 16 + 'px';
      card.appendChild(mk('span', { class: 'aamx-glyph aamx-el', 'aria-hidden': 'true' }, GLYPH[r.kind]));
      const body = mk('div', { class: 'aamx-row-body aamx-el' });
      body.appendChild(mk('p', { class: 'aamx-row-name aamx-el' }, r.name || '(unnamed)'));
      const label = KIND_LABEL[r.kind] + (r.hidden ? ' (hidden)' : '');
      body.appendChild(mk('p', { class: 'aamx-row-meta aamx-el' }, label));
      const actions = mk('div', { class: 'aamx-actions aamx-el' });
      const open = (text, fn) => {
        const b = mk('button', { type: 'button', class: 'aamx-el' }, text);
        b.addEventListener('click', fn);
        actions.appendChild(b);
      };
      if (r.kind === 'folder' || r.kind === 'empty-folder') {
        if (nameA) open(r.kind === 'folder' ? 'Open folder' : 'Open', () => nameA.click());
      } else if (r.kind === 'file') {
        if (nameA) open('Open', () => nameA.click());
        if (r.href) open('Save', () => saveFile(r.href, r.name));
      } else if (r.kind === 'link') {
        if (nameA) open('Open link', () => nameA.click());
      }
      body.appendChild(actions);
      card.appendChild(body);
      list.appendChild(card);
    }
    if (rows.length) res.appendChild(list);
    table.parentNode.insertBefore(res, table);
  }

  // ---------- session expiry ----------
  function renderExpired(kind) {
    const loginLink = document.getElementById('loginLink1');
    const portalOut = !!loginLink && (loginLink.getAttribute('href') || '').includes('/portal/login');
    const casOut = !IS_TOP && kind === 'cas';
    const existing = document.getElementById('aamx-expired');
    if (!(portalOut || casOut)) { if (existing) existing.remove(); return; }
    if (existing) return;
    const box = mk('section', { id: 'aamx-expired', class: 'aamx-el', role: 'alert' });
    box.appendChild(mk('h2', { class: 'aamx-el' }, 'Your AUMS session has ended.'));
    box.appendChild(mk('p', { class: 'aamx-el' }, 'Sign in again to continue.'));
    const b = mk('button', { type: 'button', class: 'aamx-el' }, 'Sign in again');
    b.addEventListener('click', () => { window.top.location.href = LOGIN_URL; });
    box.appendChild(b);
    (document.getElementById('content') || document.body).insertBefore(box, (document.getElementById('content') || document.body).firstChild);
  }

  // ---------- main loop ----------
  // Reloads a same-origin iframe that Back left showing "Document Expired". A frame this page cannot read (see
  // Core.shouldReloadFrame: document.domain differs between AUMS's frames) is pinged first; a live page answers.
  function frameStateOf(f) {
    let st = frameState.get(f);
    if (!st) {
      // probe: id of the ping sent to the current document; a reply counts only if it echoes it. A load invalidates it.
      st = { lastReloadAt: null, reloadCount: 0, gen: 0, aliveGen: -1, pingedAt: null, probe: null };
      frameState.set(f, st);
      f.addEventListener('load', () => { st.gen += 1; st.pingedAt = null; st.probe = null; });
    }
    return st;
  }
  function guardFrames() {
    const pageOrigin = location.origin;
    for (const f of document.querySelectorAll('iframe')) {
      const srcAttr = f.getAttribute('src');
      if (!srcAttr) continue;
      let accessible = true;
      let documentURI = null;
      try {
        const d = f.contentDocument;
        if (!d) accessible = false;
        else documentURI = d.documentURI;
      } catch (e) { accessible = false; }
      const st = frameStateOf(f);
      const now = Date.now();
      if (st.aliveAt && now - st.aliveAt > Core.ALIVE_TTL_MS) { st.aliveGen = -1; st.aliveAt = 0; st.pingedAt = null; st.probe = null; }
      const alive = st.aliveGen === st.gen;
      if (!accessible && !alive && st.pingedAt == null) {
        st.pingedAt = now;
        st.probe = Math.random().toString(36).slice(2);
        try { f.contentWindow.postMessage({ aamx: 'ping', probe: st.probe }, pageOrigin); } catch (e) { /* no window yet */ }
        continue;
      }
      if (!Core.shouldReloadFrame({ srcAttr, pageOrigin, accessible, documentURI, alive, pingedAt: st.pingedAt,
        lastReloadAt: st.lastReloadAt, reloadCount: st.reloadCount, now })) continue;
      st.lastReloadAt = now;
      st.reloadCount += 1;
      T('guardFrameReload', (f.id || '?') + ' accessible=' + accessible + ' uri=' + String(documentURI).slice(0, 14));
      f.src = new URL(srcAttr, location.href).href;
    }
  }

  // Frame-to-frame messages. Only same-origin senders count; the payload is a tag, never page data.
  function frameOf(win) {
    for (const f of document.querySelectorAll('iframe')) { if (f.contentWindow === win) return f; }
    return null;
  }
  function eachFrame(win, fn) {
    let n = 0;
    try { n = win.frames.length; } catch (e) { return; }
    for (let i = 0; i < n; i++) {
      let w = null;
      try { w = win.frames[i]; } catch (e) { w = null; }
      if (!w) continue;
      fn(w);
      eachFrame(w, fn);
    }
  }
  function workspaceLink() {
    return document.querySelector('li.Mrphs-sitesNav__menuitem--myworkspace a.link-container');
  }
  // Only the Sakai portal page acts: it is already on the course list, or opens it with one click.
  function goHomeHere() {
    const link = workspaceLink();
    if (!link) return false;
    let pending = false;
    try { pending = sessionStorage.getItem(HOME_KEY) != null; sessionStorage.removeItem(HOME_KEY); } catch (e) { pending = true; }
    if (!pending) return false; // another frame already handled this request
    try { window.top.postMessage({ aamx: 'homed' }, location.origin); } catch (err) { /* top gone */ }
    if (Core.pageKind(location, {}) === 'portal-home') scrollTo(0, 0);
    else link.click();
    return true;
  }
  function pendingHome() {
    try {
      const at = Number(sessionStorage.getItem(HOME_KEY));
      if (at && Date.now() - at < HOME_WAIT_MS) goHomeHere();
    } catch (e) { /* storage blocked */ }
  }
  function onFrameMessage(e) {
    if (e.origin !== location.origin || !e.data || typeof e.data !== 'object') return;
    const tag = e.data.aamx;
    if (tag === 'ping') {
      try { e.source.postMessage({ aamx: 'alive', probe: String(e.data.probe || '') }, location.origin); } catch (err) { /* sender gone */ }
    } else if (tag === 'alive') {
      const f = frameOf(e.source);
      const st = f && frameState.get(f);
      if (st && st.probe && e.data.probe === st.probe) { st.aliveGen = st.gen; st.aliveAt = Date.now(); }
    } else if (tag === 'home') {
      goHomeHere();
    } else if (tag === 'homed' && IS_TOP) {
      homeAnswered = true;
    }
  }

  function run() {
    if (mode !== 'mobile' || !document.body) return;
    fitFrames();
    takeIntent();
    const f = { hasShowForm: !!document.querySelector('form#showForm'), hasCollectionInput: !!document.querySelector('form#showForm input[name="collectionId"]') };
    const kind = Core.pageKind(location, f);
    if (kind === 'portal-home' && courseDataReady) renderPortal();
    else if (kind === 'course' && courseDataReady) renderCourse();
    else if (kind === 'resources') renderResources();
    renderExpired(kind);
  }

  function start() {
    Core.startAccent(globalThis, (hex) => Core.applyAccent(document.documentElement, hex));
    if (IS_TOP) {
      const m = document.getElementById('maincontentframe');
      mainSrc0 = m ? m.getAttribute('src') : null;
    }
    addEventListener('message', onFrameMessage);
    if (!frameTimer) frameTimer = setInterval(guardFrames, 1000);
    if (!IS_TOP) pendingHome();
    // The site-home Calendar's "Full details..." is a GET link (target=_parent) to the Schedule tool, but the calendar
    // frame's own history is no-store JSF postbacks: coming back through it shows "Document Expired". Open the full
    // details as their own page instead (the app gives it a new page with its own Back), leaving this page as it was.
    document.addEventListener('click', (e) => {
      const a = e.target && e.target.closest && e.target.closest('a[href*="/directtool/"][href*="sakai_action=doDescription"]');
      if (!a || !Core.isAumsHost(new URL(a.href, location.href))) return;
      e.preventDefault();
      e.stopPropagation();
      window.open(a.href, '_blank');
    }, true);
    storeWatch('aumsLayout', (v) => setMode(v === 'original' ? 'original' : 'mobile'));
    Promise.all([storeGet('aumsTitles'), storeGet('aumsTerm'), PATH.startsWith('/portal') && Core.loadCatalog()]).then(([t, term]) => {
      portalTitles = t && typeof t === 'object' ? t : {};
      savedTerm = typeof term === 'string' ? term : null;
      courseDataReady = true;
      if (mode === 'mobile') run();
    });
    storeGet('aumsLayout').then((v) => setMode(v === 'original' ? 'original' : 'mobile'));
  }

  const CSS = `
:root {
  --ec-base: #faf9f7; --ec-card: #fff; --ec-control: #f3f0ef; --ec-edge: #ded9d8;
  --ec-ink: #19171a; --ec-muted: #5f585c; --ec-scheme: light;
  --ec-link: var(--aamx-accent, #8e1f3d);
}
@media (prefers-color-scheme: dark) {
  :root {
    --ec-base: #0b0b0c; --ec-card: #19181a; --ec-control: #252326; --ec-edge: #403b40;
    --ec-ink: #faf9f7; --ec-muted: #c0b9be; --ec-scheme: dark;
    --ec-link: color-mix(in srgb, var(--aamx-accent, #8e1f3d) 36%, white);
  }
}

.aamx-hide { display: none !important; }
html.aamx-fit, html.aamx-fit > body { overflow: hidden !important; }
html.aamx-fit #maincontentframe { height: calc(100vh - var(--aamx-top-maincontentframe, 0px)) !important; min-height: 0 !important; }
html.aamx-fit #Iframe1 { height: calc(100vh - var(--aamx-top-Iframe1, 0px)) !important; min-height: 0 !important; }
html.aamx-fit #sakaiframeId { height: calc(100vh - var(--aamx-top-sakaiframeId, 0px)) !important; min-height: 0 !important; }
.page-header, .page-sidebar-wrapper, .page-sidebar { display: none !important; }
#maincontentframe, #Iframe1, #sakaiframeId { display: block !important; width: 100% !important; max-width: 100% !important; min-width: 0 !important; min-height: 0 !important; border: 0 !important; }
/* AUMS (Metronic) keeps 46px (92px under 480px wide, !important) above .page-container for its fixed header, which is hidden here, and pads .page-content with
   a more specific !important rule; both left empty bands under the app bar. */
html body .page-container .page-content-wrapper .page-content, .page-content { padding: 0 !important; margin: 0 !important; min-height: 0 !important; background: transparent !important; }
html body .page-container, html body.page-header-fixed.page-header-fixed-mobile div.page-container, .page-content-wrapper { margin: 0 !important; padding: 0 !important; min-width: 0 !important; background: transparent !important; }
/* The home page frame wraps the Sakai frame in .row > .col-md-12 > .reg > .portlet (padding, a bordered box). */
html.aamx-aums .row, html.aamx-aums .col-md-12, html.aamx-aums .reg { padding: 0 !important; margin: 0 !important; }
html.aamx-aums .portlet { padding: 0 !important; margin: 0 !important; border: 0 !important; background: transparent !important; box-shadow: none !important; }
html.aamx-aums .portlet-body { margin: 0 !important; padding: 0 !important; }
/* Sakai's own header (site tabs, favourites, user menu) is replaced by the app bar and the course tiles; its links stay in
   the page, so Courses still works by clicking them. The breadcrumb and the phone-width skip bar ("Tools / Overview") go on
   the home page only: course and tool pages keep Sakai's Tools button. */
.Mrphs-mainHeader { display: none !important; }
body.workspace .Mrphs-siteHierarchy, body.workspace .Mrphs-skipNav { display: none !important; }
/* Resources: Sakai's Copy toolbar and the line break under it sit above the phone list; the list replaces them. */
#showForm > .container-fluid, #showForm > br { display: none !important; }
.grid-stack, .grid-stack-item, .grid-stack-item-content { position: static !important; left: auto !important; top: auto !important; width: auto !important; height: auto !important; min-height: 0 !important; }
fieldset#fieldset-Iframe1 { margin: 0 !important; padding: 0 !important; border: 0 !important; }
body { margin: 0 !important; }
body.Mrphs-portal, body:has(#aamx-bar, #aamx-res, #aamx-course, #aamx-courses, #aamx-expired) {
  background-color: var(--ec-base) !important; color: var(--ec-ink); font-family: system-ui, sans-serif;
}
.Mrphs-portal > .Mrphs-sitesNav, #content > .Mrphs-toolsNav { padding: 0 16px; background: var(--ec-base); }
.Mrphs-portal > .Mrphs-sitesNav a, #content > .Mrphs-toolsNav a, #content > .portal-main a {
  color: var(--ec-link); display: inline-flex; align-items: center; min-height: 48px; padding: 0 8px;
}
.Mrphs-portal > .Mrphs-sitesNav { display: flex; align-items: center; gap: 8px; }
.Mrphs-portal > .Mrphs-sitesNav > a { flex: none; }
.Mrphs-portal > .Mrphs-sitesNav > ul, #content > .Mrphs-toolsNav > ul {
  display: flex; overflow-x: auto; gap: 8px; list-style: none; margin: 0; padding: 0; min-width: 0;
}
.Mrphs-portal > .Mrphs-sitesNav li, #content > .Mrphs-toolsNav li { flex: none; }
.Mrphs-portal #content > h1 { font: 600 1.65rem/1.2 Georgia, serif; margin: 16px; color: var(--ec-ink); }
.Mrphs-portal #content > :is(.portal-main, .Mrphs-classInfo) {
  color: var(--ec-ink); margin: 16px; padding: 16px; background: var(--ec-card);
  border: 1px solid var(--ec-edge); border-radius: 18px; overflow-wrap: anywhere;
}
.Mrphs-portal #content > .portal-main h2 { font: 600 1.125rem/1.3 system-ui, sans-serif; margin: 8px 0; color: var(--ec-ink); }
/* Sakai's main#content is a flex container: without this, Gecko can shrink our panels below their content and the next
   portlet column draws over the last course tiles. */
#aamx-courses, #aamx-course, #aamx-banner, #aamx-expired { flex: 0 0 auto !important; width: 100% !important; min-height: min-content !important; box-sizing: border-box; }
.Mrphs-portalWrapper, .Mrphs-mainContent, .Mrphs-pageColumns, .Mrphs-pagebody, .Mrphs-container--main, #content, .Mrphs-toolBody { background: transparent !important; }
#aamx-bar { position: sticky; top: 0; z-index: 2147483000; margin: 8px 8px 0; padding: 8px; box-sizing: border-box; border-radius: 18px; background: var(--ec-card); box-shadow: inset 0 0 0 1px var(--ec-edge); color-scheme: var(--ec-scheme); font: 14px/1.3 system-ui, -apple-system, "Segoe UI", sans-serif; }
#aamx-bar-row { display: grid; grid-template-columns: repeat(auto-fill, minmax(96px, 1fr)); gap: 8px; }
#aamx-courses, #aamx-course, #aamx-res, #aamx-expired, #aamx-bar { font-family: system-ui, -apple-system, "Segoe UI", sans-serif; font-size: 16px; line-height: 1.4; color-scheme: var(--ec-scheme); }
#aamx-courses, #aamx-res { box-sizing: border-box; margin: 0; padding: 16px; color: var(--ec-ink); background: transparent; }
#aamx-course, #aamx-expired { box-sizing: border-box; margin: 0 0 12px; padding: 16px; border-radius: 18px; background: var(--ec-card); color: var(--ec-ink); box-shadow: inset 0 0 0 1px var(--ec-edge); }
#aamx-courses *, #aamx-course *, #aamx-res *, #aamx-expired *, #aamx-bar * { box-sizing: border-box; max-width: 100%; overflow-wrap: break-word; word-break: normal; hyphens: auto; }
#aamx-courses h2, #aamx-course h2, #aamx-expired h2 { font-size: 22px; font-weight: 500; color: var(--ec-link); margin: 0 0 8px; }
#aamx-courses p, #aamx-course p, #aamx-res p, #aamx-expired p { margin: 0; }
#aamx-courses h2 { margin-bottom: 12px; }
.aamx-term-h { font-size: 12px; font-weight: 600; text-transform: uppercase; letter-spacing: .06em; color: var(--ec-muted); margin: 16px 0 8px; }
.aamx-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(104px, 1fr)); gap: 8px; }
.aamx-tile { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px; width: 100%; min-width: 0; min-height: 56px; padding: 12px 6px !important; margin: 0 !important; border: 0 !important; border-radius: 18px !important; background: var(--ec-card) !important; box-shadow: inset 0 0 0 1px var(--ec-edge) !important; color: var(--ec-link) !important; font: 14px/1.3 system-ui, -apple-system, "Segoe UI", sans-serif !important; text-transform: none !important; letter-spacing: .02em; text-align: center; cursor: pointer; color-scheme: var(--ec-scheme); }
.aamx-tile:active { background: var(--ec-control) !important; }
.aamx-course-tile-wrap { display: flex; flex-direction: column; min-width: 0; gap: 2px; }
.aamx-course-tile-wrap .aamx-tile { flex: 1 1 auto; }
.aamx-verify-title { min-height: 48px; padding: 4px; border: 0; border-radius: 12px; background: transparent; color: var(--ec-link); font: 13px system-ui, sans-serif; text-decoration: underline; cursor: pointer; }
#aamx-title-dialog { box-sizing: border-box; width: min(390px, calc(100% - 24px)); max-height: calc(100% - 24px); padding: 18px; border: 0; border-radius: 18px; background: var(--ec-card); color: var(--ec-ink); color-scheme: var(--ec-scheme); }
#aamx-title-dialog::backdrop { background: rgba(15, 20, 35, .45); }
.aamx-title-form { display: grid; min-width: 0; gap: 10px; font: 14px/1.4 system-ui, sans-serif; }
.aamx-title-form h2 { margin: 0; color: var(--ec-link); font-size: 19px; }
.aamx-title-form p { margin: 0; overflow-wrap: anywhere; }
.aamx-title-form p:empty { display: none; }
.aamx-title-form label { display: grid; gap: 4px; min-width: 0; }
.aamx-title-form input, .aamx-title-form select { box-sizing: border-box; width: 100%; min-width: 0; min-height: 48px; padding: 6px; border: 1px solid var(--ec-edge); border-radius: 8px; background: var(--ec-card); color: var(--ec-ink); font: 16px system-ui, sans-serif; }
.aamx-title-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }

.aamx-tile-title { display: block; color: var(--ec-link); font-size: 14px; }
.aamx-tile-meta { display: block; color: var(--ec-muted); font-size: 12px; }
.aamx-card-meta, .aamx-row-meta, .aamx-trail { color: var(--ec-muted); font-size: 14px; margin: 2px 0 8px !important; }
.aamx-empty { color: var(--ec-muted); padding: 8px 0; }
#aamx-search { display: block; width: 100%; min-height: 48px; margin: 0; border: 0; border-radius: 12px; padding: 10px 14px; font: 16px system-ui, sans-serif; background: var(--ec-card); color: var(--ec-ink); box-shadow: inset 0 0 0 1px var(--ec-edge); color-scheme: var(--ec-scheme); }
#aamx-search::placeholder { color: var(--ec-muted); opacity: 1; }
#aamx-terms { display: flex; flex-wrap: wrap; gap: 8px; margin: 12px 0 0; }
#aamx-courses [hidden] { display: none !important; }
.aamx-chip-term { min-height: 48px; padding: 8px 14px !important; margin: 0 !important; border: 0 !important; border-radius: 999px !important; background: var(--ec-card) !important; color: var(--ec-link) !important; box-shadow: inset 0 0 0 1px var(--ec-edge) !important; font: 14px/1.3 system-ui, -apple-system, "Segoe UI", sans-serif; cursor: pointer; color-scheme: var(--ec-scheme); }
.aamx-chip-term:active { background: var(--ec-control) !important; }
/* !important: Sakai's button styles otherwise put a teal border and white fill on the chips. */
.aamx-chip-term[aria-selected="true"] { background: var(--aamx-accent) !important; color: var(--aamx-on-accent) !important; }
.aamx-chip-term.aamx-chip-dim { border-style: dashed !important; border-width: 1px !important; }
#aamx-course-list p { padding: 8px 0; }
#aamx-course .aamx-card-meta { margin-bottom: 0 !important; }
#aamx-chips { display: grid; grid-template-columns: repeat(auto-fill, minmax(104px, 1fr)); gap: 8px; margin-top: 12px; }
#aamx-chips .aamx-chip { font-size: 13px; padding: 8px 6px; overflow-wrap: anywhere; }
#aamx-course button, #aamx-expired button, #aamx-res button, #aamx-bar button {
  min-height: 48px; min-width: 48px; padding: 8px 12px; margin: 0; border: 1px solid var(--ec-edge); border-radius: 18px;
  background: var(--ec-card); color: var(--ec-link); box-shadow: inset 0 0 0 1px var(--ec-edge); font: 500 14px system-ui, -apple-system, sans-serif; cursor: pointer; color-scheme: var(--ec-scheme); }
#aamx-bar button { min-height: 48px; font-size: 13px; }
#aamx-course button:active, #aamx-expired button:active, #aamx-res button:active, #aamx-bar button:active { background: var(--ec-control); }
.aamx-primary, #aamx-course .aamx-primary { background: var(--aamx-accent) !important; color: var(--aamx-on-accent) !important; border-color: transparent !important; }
#aamx-res ul { list-style: none; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 8px; }
#aamx-crumbs { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 0 0 12px; }
#aamx-crumbs .aamx-up { min-height: 48px; }
.aamx-row { display: flex; gap: 12px; align-items: flex-start; list-style: none; padding: 12px; border-radius: 18px; background: var(--ec-card); box-shadow: inset 0 0 0 1px var(--ec-edge); color: var(--ec-ink); }
.aamx-glyph { font-size: 20px; line-height: 1.4; flex: 0 0 auto; }
.aamx-row-body { min-width: 0; flex: 1 1 auto; }
.aamx-row-name { font-size: 16px; color: var(--ec-ink); font-weight: 500; }
.aamx-row-meta { margin: 2px 0 0 !important; }
.aamx-row .aamx-actions button { min-height: 48px; }
.aamx-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }

#aamx-courses h2, #aamx-course h2, #aamx-expired h2 {
  font: 600 1.7rem/1.18 Georgia, serif; color: var(--ec-ink); letter-spacing: -.02em;
}
#aamx-title-dialog h2 { font: 600 1.125rem/1.3 system-ui, sans-serif; color: var(--ec-ink); }
@media (prefers-reduced-motion: no-preference) {
  :is(#aamx-bar, #aamx-course, #aamx-res, #aamx-courses, #aamx-title-dialog) button {
    transition: transform 160ms ease-out;
  }
  :is(#aamx-bar, #aamx-course, #aamx-res, #aamx-courses, #aamx-title-dialog) button:active {
    transform: scale(.985); transition-duration: 80ms;
  }
}
.aamx-tile { padding: 16px 12px !important; align-items: flex-start; text-align: start; }
.aamx-tile-title { font-size: 1rem; font-weight: 600; }
#aamx-title-dialog button, #aamx-restore, #aamx-banner {
  min-height: 48px; border: 1px solid var(--ec-edge); border-radius: 12px;
  background: var(--ec-card) !important; color: var(--ec-link) !important;
  box-shadow: none !important; padding: 8px 14px;
}
#aamx-title-dialog button.aamx-primary {
  background: var(--aamx-accent) !important; color: var(--aamx-on-accent) !important;
}
#aamx-title-dialog option:checked { background: var(--aamx-accent); color: var(--aamx-on-accent); }
:is(#aamx-bar, #aamx-course, #aamx-res, #aamx-courses, #aamx-title-dialog) :focus-visible {
  outline: 2px solid var(--ec-link) !important; outline-offset: 2px;
}
/* The records script owns its markup. Keep phone-only overrides inside this removable sheet. */
html.aamr-phone.aamx-aums body { background: var(--ec-base) !important; }
html.aamr-phone.aamx-aums #htmlPageTopContainer_selectStep#htmlPageTopContainer_selectStep,
html.aamr-phone #aamr-view .aamr-box, html.aamr-phone #aamr-fetch-all {
  color-scheme: var(--ec-scheme); color: var(--ec-ink) !important; background: var(--ec-card) !important;
  border: 1px solid var(--ec-edge) !important; box-shadow: none !important; border-radius: 18px !important;
  height: auto !important; min-height: 48px;
}
html.aamr-phone #aamr-view, html.aamr-phone #aamr-view .aamr-grade { color: var(--ec-ink); }
html.aamr-phone #aamr-view .aamr-h { font: 600 1.125rem/1.3 system-ui, sans-serif; color: var(--ec-link); }
html.aamr-phone #aamr-view .aamr-name { color: var(--ec-link); }
html.aamr-phone.aamx-aums .aamr-field, #aamr-view :is(.aamr-meta,.aamr-note,.aamr-np) { color: var(--ec-muted) !important; }
html.aamr-phone #aamr-fetch-all:disabled { opacity: 1; color: var(--ec-muted) !important; }
@media (max-height: 440px) { #aamx-bar { position: static; } }
`;

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
  return true;
  }

  // A frame created as about:blank can keep its script realm when it navigates to the AUMS page, so a script
  // that started on about:blank waits for the real URL before it boots.
  if (!boot() && location.href === 'about:blank') {
    const started = Date.now();
    const timer = setInterval(() => {
      if (location.href !== 'about:blank' || Date.now() - started > 10000) {
        clearInterval(timer);
        boot();
      }
    }, 50);
  }
})();
