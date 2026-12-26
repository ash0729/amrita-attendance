// Reads the semester results on the three AUMS result pages (grades, marks, registration) and sends the semester the
// user picked to the app over native messaging. In the phone layout it also shows that semester as a list of white
// boxes in place of the original table. Runs only in the AUMS frame, only on those three exact paths. The semester
// picker stays the page's own form submit; the only requests this script makes itself are the parallel, same-origin
// registration fetches that read every semester's course credits in one pass without reloading the page. (AUMS
// serves Registration only after its own menu opened it, so the pass runs on that page, not from Grades or Marks.)
(function () {
  'use strict';

  const KINDS = {
    '/aums/Jsp/StudentGrade/StudentPerformanceWithSurvey.jsp': 'grades',
    '/aums/Jsp/Marks/ViewPublishedMark.jsp': 'marks',
    '/aums/Jsp/StudentCourseRegistration/RegisteredStudentsReports.jsp': 'registration'
  };
  const REQUIRED = { grades: ['Course Code', 'Grade'], marks: ['Exam Name'], registration: ['Course Code', 'Credits'] };
  const SEL_ID = 'htmlPageTopContainer_selectStep';
  const MAX_JSON = 60000;
  const MAX_NAME = 120;
  // One registration pass reads every semester; already-saved semesters are skipped for a month, the chip forces.
  const REG_CACHE_KEY = 'aamrRegistrationSaved';
  const REG_CACHE_MS = 30 * 24 * 60 * 60 * 1000;
  // One at a time: the JSP keeps per-session screen state, and parallel posts lost a semester on the real portal.
  const ALL_CONCURRENCY = 1;
  // A semester with no course list is asked again after a day.
  const REG_EMPTY_KEY = 'aamrRegistrationEmpty';
  const REG_EMPTY_MS = 24 * 60 * 60 * 1000;
  const Core = typeof module !== 'undefined' && module.exports ? require('./aums-core.js') : globalThis.AumsCore;
  const NUM = /^\d{1,3}(\.\d{1,2})?$/;
  const MARK = /^(\d{1,3}(\.\d{1,2})?|NP)$/;
  const GRADE = /^[A-Z][+-]?$|^(P|F|FA|AB|I|W|NP)$/;

  function clean(s) { return String(s == null ? '' : s).replace(/\s+/g, ' ').trim(); }
  function nameOf(s) { return clean(s).slice(0, MAX_NAME); }

  /** Table rows as trimmed strings; anything that is not an array of rows becomes no rows. */
  function normalize(rows) {
    return Array.isArray(rows) ? rows.map(r => (Array.isArray(r) ? r.map(clean) : [])) : [];
  }

  function findHeader(rows, names) {
    for (let r = 0; r < rows.length; r++) {
      if (names.every(n => rows[r].indexOf(n) >= 0)) return { row: r, cells: rows[r] };
    }
    return null;
  }

  function cell(row, i) { return i >= 0 ? (row[i] || '') : ''; }
  function dataRows(rows, h) { return rows.slice(h.row + 1); }
  function lastNumber(row) {
    for (let i = row.length - 1; i >= 0; i--) if (NUM.test(row[i])) return row[i];
    return null;
  }

  // ---------------------------------------------------------------- pure parsers (node tests call these)

  function parseGrades(rows, cgpaText) {
    const out = { kind: 'grades', courses: [], sgpa: null, cgpa: null };
    const n = normalize(rows);
    const h = findHeader(n, REQUIRED.grades);
    if (h) {
      const code = h.cells.indexOf('Course Code'), grade = h.cells.indexOf('Grade');
      const name = h.cells.indexOf('Course Name'), term = h.cells.indexOf('Academic Term Period');
      const type = h.cells.indexOf('Type');
      for (const row of dataRows(n, h)) {
        const courseCode = Core.normalizeCode(cell(row, code));
        if (courseCode) {
          const g = cell(row, grade);
          out.courses.push({
            code: courseCode, name: nameOf(cell(row, name)), term: nameOf(cell(row, term)),
            type: nameOf(cell(row, type)), grade: GRADE.test(g) ? g : ''
          });
        } else if (out.sgpa === null && row.indexOf('SGPA') >= 0) {
          out.sgpa = NUM.test(cell(row, grade)) ? cell(row, grade) : lastNumber(row);
        }
      }
    }
    const cg = clean(cgpaText);
    // AUMS shows "0.0" until the Registrar publishes the term; that is "not published", not a CGPA of zero.
    out.cgpa = NUM.test(cg) && parseFloat(cg) > 0 ? cg : null;
    return out;
  }

  function parseMarks(rows) {
    const out = { kind: 'marks', courses: [], exams: [] };
    const n = normalize(rows);
    const h = findHeader(n, REQUIRED.marks);
    if (!h) return out;
    const codeCols = [];
    h.cells.forEach((name, j) => {
      const code = Core.normalizeCode(name);
      if (code) codeCols.push({ j, code });
    });
    out.courses = codeCols.map(c => c.code);
    const nameCol = h.cells.indexOf('Exam Name');
    const periodCol = h.cells.indexOf('Academic Period');
    const typeCol = h.cells.indexOf('Exam Type');
    for (const row of dataRows(n, h)) {
      const name = nameOf(cell(row, nameCol));
      if (!name) continue;
      const marks = {};
      codeCols.forEach(c => { const v = cell(row, c.j); if (MARK.test(v)) marks[c.code] = v; });
      out.exams.push({ name, period: nameOf(cell(row, periodCol)), type: nameOf(cell(row, typeCol)), marks });
    }
    return out;
  }

  function parseRegistration(rows) {
    const out = { kind: 'registration', courses: [], totalCredits: null };
    const n = normalize(rows);
    const h = findHeader(n, REQUIRED.registration);
    if (!h) return out;
    const code = h.cells.indexOf('Course Code'), credits = h.cells.indexOf('Credits');
    const name = h.cells.indexOf('Course Name'), type = h.cells.indexOf('Type');
    const category = h.cells.indexOf('Registration Category'), add = h.cells.indexOf('Add To Class');
    for (const row of dataRows(n, h)) {
      const courseCode = Core.normalizeCode(cell(row, code));
      if (courseCode) {
        const c = cell(row, credits);
        out.courses.push({
          code: courseCode, name: nameOf(cell(row, name)), type: nameOf(cell(row, type)),
          category: nameOf(cell(row, category)), addToClass: nameOf(cell(row, add)),
          credits: NUM.test(c) ? c : ''
        });
      } else if (row.indexOf('Total Credits') >= 0) {
        const t = cell(row, credits);
        out.totalCredits = NUM.test(t) ? t : lastNumber(row);
      }
    }
    return out;
  }

  const api = { KINDS, parseGrades, parseMarks, parseRegistration };
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = api;
    return;
  }

  // ---------------------------------------------------------------- page side

  const LAYOUT_KEY = 'aumsLayout';
  const SAVED_FADE_MS = 3000;
  const CHAIN = 'aamr-chain';
  let phone = true;        // 'mobile' is the default; in 'original' nothing this script adds stays on the page
  let fadeTimer = 0;
  let collecting = false;

  function isAumsFrame() {
    if (globalThis.AumsCore && typeof globalThis.AumsCore.isAumsHost === 'function') {
      return globalThis.AumsCore.isAumsHost(location);
    }
    const tests = Array.isArray(globalThis.__AUMS_TEST_HOSTS) ? globalThis.__AUMS_TEST_HOSTS : [];
    if (tests.indexOf(location.host) >= 0) return true;
    return location.protocol === 'https:' && location.hostname === 'aumscb.amrita.edu' && location.port === '';
  }

  if (!Object.prototype.hasOwnProperty.call(KINDS, location.pathname)) return;
  const kind = KINDS[location.pathname];
  if (!isAumsFrame() || globalThis.__aamrLoaded) return;
  globalThis.__aamrLoaded = true;

  function selectEl() {
    return document.getElementById(SEL_ID) || document.querySelector('select[name="' + SEL_ID + '"]');
  }

  function tableRows(t) {
    return normalize(Array.from(t.rows, tr => Array.from(tr.cells, c => c.textContent)));
  }

  /** The result table for this page kind (the one with the expected header), or null. */
  function resultTable() {
    for (const t of document.querySelectorAll('table[border="1"]')) {
      if (findHeader(tableRows(t), REQUIRED[kind])) return t;
    }
    return null;
  }

  function resultRows() {
    const t = resultTable();
    return t ? tableRows(t) : null;
  }

  function findCgpa(root) {
    const doc = root || document;
    const span = Array.from(doc.querySelectorAll('span')).find(s => clean(s.textContent) === 'Current CGPA');
    const label = span && span.closest('label');
    if (!label) return null;
    const labels = Array.from(doc.querySelectorAll('label'));
    const next = labels[labels.indexOf(label) + 1];
    return next ? clean(next.textContent) : null;
  }

  function parse(rows) {
    if (kind === 'grades') return parseGrades(rows, findCgpa());
    if (kind === 'marks') return parseMarks(rows);
    return parseRegistration(rows);
  }

  function hasData(d) {
    if (d.kind === 'grades') return d.courses.length > 0 || d.sgpa !== null;
    if (d.kind === 'marks') return d.exams.length > 0;
    return d.courses.length > 0;
  }

  /** The semester the user picked: value and label of the selected option, valid only for numeric steps. */
  function selection() {
    const sel = selectEl();
    const opt = sel && sel.selectedIndex >= 0 ? sel.options[sel.selectedIndex] : null;
    const semValue = opt ? opt.value : '';
    const label = opt ? clean(opt.textContent) : '';
    return { semValue, label, valid: /^\d{1,4}$/.test(semValue) && /^\d{1,2}$/.test(label) };
  }

  // browser.storage.local, or localStorage when the page runs outside the extension (tests).
  function storeGet(key) {
    try {
      if (typeof browser !== 'undefined' && browser && browser.storage) {
        return Promise.resolve(browser.storage.local.get(key)).then((r) => (r ? r[key] : undefined)).catch(() => undefined);
      }
      return Promise.resolve(JSON.parse(localStorage.getItem(key) || 'null') || undefined);
    } catch (e) { return Promise.resolve(undefined); }
  }

  async function send(message) {
    try {
      const reply = await browser.runtime.sendNativeMessage('browser', message);
      return reply === 'saved' ? 'saved' : clean(reply) || 'no reply from the app';
    } catch (e) {
      return clean(e && e.message) || 'the app did not answer';
    }
  }

  /** Keeps the official course titles for the Campus tab and the Marks view. Optional: any failure is ignored. */
  async function rememberTitles(courses, label) {
    try {
      const store = browser.storage.local;
      const got = await store.get('aumsTitles');
      const titles = Object.assign({}, got && got.aumsTitles);
      courses.forEach(c => {
        const title = Core.portalTitle(c.code, c.name);
        if (title) titles[c.code] = { title, sem: label };
      });
      await store.set({ aumsTitles: titles });
    } catch (e) { /* storage unavailable */ }
  }

  /** Sends the result shown for the selected semester. Returns {state: none|empty|saved|failed, label, reason}. */
  async function captureSelected() {
    const s = selection();
    if (!s.valid) return { state: 'none' };
    const rows = resultRows();
    if (!rows) return { state: 'empty', label: s.label };
    const data = parse(rows);
    if (!hasData(data)) return { state: 'empty', label: s.label };
    if (kind === 'registration') await rememberTitles(data.courses, s.label);
    const message = { type: 'aumsRecord', kind, semValue: s.semValue, semLabel: s.label, data };
    if (JSON.stringify(message).length > MAX_JSON) return { state: 'failed', label: s.label, reason: 'too much data' };
    const reply = await send(message);
    if (reply === 'saved' && kind === 'registration') rememberRegistration(s.semValue);
    return reply === 'saved' ? { state: 'saved', label: s.label } : { state: 'failed', label: s.label, reason: reply };
  }

  /** Every numeric semester in the picker, in display order. */
  function semesterOptions() {
    const sel = selectEl();
    if (!sel) return [];
    return Array.from(sel.options)
      .map(o => ({ value: o.value, label: clean(o.textContent) }))
      .filter(o => /^\d{1,4}$/.test(o.value) && /^\d{1,2}$/.test(o.label));
  }

  /** Parses a fetched copy of a result page like the live one; null when that semester has no table. */
  function parseFetched(html, k) {
    const as = k || kind;
    const doc = new DOMParser().parseFromString(html, 'text/html');
    for (const t of doc.querySelectorAll('table[border="1"]')) {
      const rows = normalize(Array.from(t.rows, tr => Array.from(tr.cells, c => c.textContent)));
      if (!findHeader(rows, REQUIRED[as])) continue;
      const data = as === 'grades' ? parseGrades(rows, findCgpa(doc))
        : as === 'marks' ? parseMarks(rows) : parseRegistration(rows);
      return hasData(data) ? data : null;
    }
    return null;
  }

  /**
   * The same request the semester picker makes: AUMS's picker calls formSubmit('<screen action>'), which writes that
   * action into the form's hidden "…_action" field before submitting. Without it the JSP answers with its empty start
   * screen, so the action is read from the picker's own onchange.
   */
  async function postSemester(sel, value, url) {
    const form = sel && (sel.form || sel.closest('form'));
    if (!form) return null;
    // The page submits urlencoded; FormData would go multipart and the JSP ignores it.
    const body = new URLSearchParams();
    for (const [k, v] of new FormData(form)) if (typeof v === 'string') body.append(k, v);
    body.set(sel.name || SEL_ID, value);
    const step = /formSubmit\(\s*['"]([^'"]+)['"]/.exec(sel.getAttribute('onchange') || '');
    const actionField = Array.from(form.elements).find(x => x.name && /(^|_)action$/.test(x.name) && x.type === 'hidden');
    if (step && actionField) body.set(actionField.name, step[1]);
    // Absolute: Gecko content scripts resolve relative fetch URLs against the extension, not the page.
    const res = await fetch(new URL(url, location.href).href, {
      method: 'POST', body: body.toString(), credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' }
    });
    if (!res.ok) return null;
    return res.text();
  }

  function fetchSemester(value) {
    const sel = selectEl();
    const form = sel && (sel.form || sel.closest('form'));
    return postSemester(sel, value, (form && form.getAttribute('action')) || location.pathname);
  }

  function registrationKnown(value) {
    try {
      const saved = JSON.parse(localStorage.getItem(REG_CACHE_KEY) || '{}')[value] || 0;
      return Date.now() - saved < REG_CACHE_MS;
    } catch (e) { return false; }
  }

  function rememberRegistration(value) {
    try {
      const saved = JSON.parse(localStorage.getItem(REG_CACHE_KEY) || '{}');
      saved[value] = Date.now();
      localStorage.setItem(REG_CACHE_KEY, JSON.stringify(saved));
    } catch (e) { /* storage full or blocked */ }
  }

  function stamp(key, value, ms) {
    try {
      const all = JSON.parse(localStorage.getItem(key) || '{}');
      if (ms === undefined) { all[value] = Date.now(); localStorage.setItem(key, JSON.stringify(all)); return true; }
      return Date.now() - (all[value] || 0) < ms;
    } catch (e) { return false; }
  }

  /**
   * Course credits for every semester in one pass: the registration pages are fetched in parallel from this one page
   * with this session's own form, so the app gets every semester without the user opening each of them.
   */
  async function collectRegistration(force) {
    if (!phone || kind !== 'registration' || collecting) return;
    const options = semesterOptions();
    if (options.length < 2) return;
    const current = selection();
    const todo = options.filter(o => !(current.valid && o.value === current.semValue)
      && (force || (!registrationKnown(o.value) && !stamp(REG_EMPTY_KEY, o.value, REG_EMPTY_MS))));
    if (!todo.length) return;
    collecting = true;
    const total = todo.length;
    let done = 0, saved = 0;
    const progress = () => say(`Reading every semester… ${done}/${total}`, total > 1);
    progress();
    const worker = async () => {
      while (todo.length) {
        const option = todo.shift();
        try {
          const html = await fetchSemester(option.value);
          const data = html && parseFetched(html);
          if (!data && html) stamp(REG_EMPTY_KEY, option.value);
          if (data) {
            await rememberTitles(data.courses, option.label);
            const message = { type: 'aumsRecord', kind, semValue: option.value, semLabel: option.label, data };
            if (JSON.stringify(message).length <= MAX_JSON && await send(message) === 'saved') {
              rememberRegistration(option.value);
              saved++;
            }
          }
        } catch (e) { /* one semester failing must not stop the rest */ }
        done++;
        progress();
      }
    };
    try {
      await Promise.all(Array.from({ length: Math.min(ALL_CONCURRENCY, total) }, worker));
    } finally { collecting = false; }
    if (saved) say(`Saved ${saved} more semester${saved === 1 ? '' : 's'} with course credits`, true);
    else if (total) say('No other semester had a course list', true);
  }

  // ---------------------------------------------------------------- phone view

  const CSS = `
html.aamr-phone body { background: var(--ec-base, #ffffff) !important; }
html.aamr-phone .aamr-hide { display: none !important; }
/* No empty bands above the semester box: AUMS wraps the form in .row > .col-md-12 > .reg > .portlet (padding, margins,
   a white bordered box). In the phone view those wrappers are flat; the cards below are the boxes. */
html.aamr-phone .row.aamr-chain, html.aamr-phone .col-md-12.aamr-chain, html.aamr-phone .reg.aamr-chain { padding: 0 !important; margin: 0 !important; }
html.aamr-phone .portlet { padding: 4px 12px 8px !important; margin: 0 !important; border: 0 !important; background: transparent !important; box-shadow: none !important; }
html.aamr-phone .portlet-body { margin: 0 !important; }
html.aamr-phone .aamr-chain { position: static !important; left: auto !important; top: auto !important; right: auto !important;
  bottom: auto !important; width: 100% !important; max-width: 100% !important; height: auto !important; min-height: 0 !important;
  float: none !important; margin-left: 0 !important; }
html.aamr-phone fieldset.aamr-chain { margin: 0 !important; padding: 0 !important; border: 0 !important; min-width: 0 !important; }
html.aamr-phone .aamr-field { display: block !important; position: static !important; top: auto !important; left: auto !important;
  margin: 4px 0 6px !important; padding: 0 !important; background: transparent !important; color: #6b6f80 !important; font-size: 14px !important; }
/* AUMS draws this select with Select2: the real <select> is shrunk to ~1px (select2-hidden-accessible) and a span.select2-container
   sits next to it. In the phone view the real select is shown as a full-width box (Android's own picker, and the page's
   onchange="formSubmit(...)" still runs) and the Select2 box is hidden. The doubled id outranks Select2's !important rules. */
html.aamr-phone #htmlPageTopContainer_selectStep#htmlPageTopContainer_selectStep { display: block !important; position: static !important;
  box-sizing: border-box !important; width: 100% !important; height: 48px !important; min-height: 48px !important;
  clip: auto !important; clip-path: none !important; overflow: visible !important; opacity: 1 !important;
  margin: 0 !important; padding: 10px 12px !important; font: 16px system-ui, -apple-system, "Segoe UI", sans-serif !important;
  color: var(--ec-ink, #1d1f2b) !important; background: var(--ec-card, #ffffff) !important; border: 1px solid var(--ec-edge, #e6e8f0) !important; border-radius: 8px !important;
  box-shadow: 0 1px 4px rgba(30,40,90,.07) !important; color-scheme: light; }
html.aamr-phone #htmlPageTopContainer_selectStep + .select2-container { display: none !important; }
#aamr-view { box-sizing: border-box; max-width: 100%; margin: 0; padding: 0 0 16px; font: 16px/1.4 system-ui, -apple-system, "Segoe UI", sans-serif;
  color: var(--ec-ink, #1d1f2b); color-scheme: var(--ec-scheme, light); overflow-wrap: break-word; }
#aamr-view * { box-sizing: border-box; max-width: 100%; overflow-wrap: break-word; hyphens: auto; }
#aamr-view p { margin: 0; }
#aamr-view .aamr-h { margin: 16px 0 10px; font-size: 20px; font-weight: 600; color: var(--aamx-accent); }
#aamr-view .aamr-box { margin: 0 0 10px; padding: 14px 0; border-radius: 0; background: transparent; color: var(--ec-ink, #1d1f2b);
  border-bottom: 1px solid var(--ec-edge, #e6e8f0); box-shadow: none; }
#aamr-view .aamr-note { color: #6b6f80; }
#aamr-view .aamr-name { font-size: 16px; font-weight: 600; color: var(--aamx-accent); }
#aamr-view .aamr-meta { margin-top: 4px; font-size: 14px; color: #6b6f80; }
#aamr-view .aamr-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
#aamr-view .aamr-main { min-width: 0; flex: 1 1 auto; }
#aamr-view .aamr-grade { flex: 0 0 auto; font-size: 22px; font-weight: 600; color: var(--ec-ink, #1d1f2b); }
#aamr-view .aamr-sum, #aamr-view .aamr-total { font-size: 16px; font-weight: 600; }
#aamr-view .aamr-exam { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; margin-top: 8px; font-size: 15px; }
#aamr-view .aamr-exam-value { flex: 0 0 auto; text-align: right; font-weight: 600; }
#aamr-view .aamr-exam-value.aamr-np { color: #6b6f80; font-weight: 500; }
#aamr-fetch-all { display: block; margin: 10px auto 0; padding: 10px 18px; border: 0; border-radius: 16px;
  background: var(--ec-card, #ffffff); color: var(--aamx-accent, #b0103f); color-scheme: var(--ec-scheme, light); cursor: pointer;
  font: 600 14px system-ui, -apple-system, "Segoe UI", sans-serif; box-shadow: 0 1px 4px rgba(30,40,90,.07); }
#aamr-fetch-all:disabled { opacity: .55; cursor: default; }
`;

  function ensureStyle() {
    if (document.getElementById('aamr-style')) return;
    const s = document.createElement('style');
    s.id = 'aamr-style';
    s.textContent = CSS;
    (document.head || document.documentElement).appendChild(s);
  }

  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function note(text) { return [el('div', 'aamr-box aamr-note', text)]; }

  function registrationNodes(d, label, titles) {
    const out = [el('h2', 'aamr-h', `Semester ${label} courses`)];
    for (const c of d.courses) {
      const box = el('div', 'aamr-box');
      box.appendChild(el('p', 'aamr-name', Core.courseTitle(c.code, titles, c.name)?.title || c.code));
      let meta = [c.code, c.credits ? `${c.credits} credits` : '', c.type].filter(Boolean).join(' · ');
      if (c.addToClass === 'No') meta += ' · Not added to class';
      box.appendChild(el('p', 'aamr-meta', meta));
      out.push(box);
    }
    if (d.totalCredits !== null) out.push(el('div', 'aamr-box aamr-total', `Total credits: ${d.totalCredits}`));
    return out;
  }

  function gradesNodes(d, label, titles) {
    const out = [el('h2', 'aamr-h', `Semester ${label} grades`)];
    for (const c of d.courses) {
      const box = el('div', 'aamr-box aamr-row');
      const main = el('div', 'aamr-main');
      main.appendChild(el('p', 'aamr-name', Core.courseTitle(c.code, titles, c.name)?.title || c.code));
      main.appendChild(el('p', 'aamr-meta', c.code));
      box.appendChild(main);
      box.appendChild(el('span', 'aamr-grade', c.grade || '–'));
      out.push(box);
    }
    if (d.sgpa !== null) out.push(el('div', 'aamr-box aamr-sum', `SGPA ${d.sgpa}`));
    if (d.cgpa !== null) out.push(el('div', 'aamr-box aamr-sum', `CGPA ${d.cgpa}`));
    return out;
  }

  function marksNodes(d, label, titles) {
    const out = [el('h2', 'aamr-h', `Semester ${label} marks`)];
    for (const code of d.courses) {
      const known = Core.courseTitle(code, titles)?.title;
      const box = el('div', 'aamr-box');
      box.appendChild(el('p', 'aamr-name', known || code));
      if (known) box.appendChild(el('p', 'aamr-meta', code));
      const exams = d.exams.filter(e => Object.prototype.hasOwnProperty.call(e.marks, code));
      if (!exams.length) box.appendChild(el('p', 'aamr-meta', 'No marks published yet.'));
      for (const e of exams) {
        const v = e.marks[code];
        const row = el('div', 'aamr-exam');
        row.appendChild(el('span', 'aamr-exam-name', e.name));
        row.appendChild(el('span', v === 'NP' ? 'aamr-exam-value aamr-np' : 'aamr-exam-value', v === 'NP' ? 'Not published' : v));
        box.appendChild(row);
      }
      out.push(box);
    }
    return out;
  }

  async function renderView(view) {
    let nodes;
    const s = selection();
    if (!s.valid) nodes = note('Pick a semester to see its courses.');
    else {
      const rows = resultRows();
      const data = rows ? parse(rows) : null;
      if (!data || !hasData(data)) nodes = note('Nothing published for this semester yet.');
      else {
        const [titles] = await Promise.all([storeGet('aumsTitles'), Core.loadCatalog()]);
        if (kind === 'registration') nodes = registrationNodes(data, s.label, titles);
        else if (kind === 'grades') nodes = gradesNodes(data, s.label, titles);
        else nodes = marksNodes(data, s.label, titles);
      }
    }
    view.textContent = '';
    nodes.forEach(n => view.appendChild(n));
  }

  /** Removes everything this script adds to the page (phone view, status line, styles and classes). */
  function clearPhone() {
    clearTimeout(fadeTimer);
    document.documentElement.classList.remove('aamr-phone');
    const style = document.getElementById('aamr-style');
    if (style) style.remove();
    document.querySelectorAll('.' + CHAIN).forEach(n => n.classList.remove(CHAIN));
    document.querySelectorAll('.aamr-field').forEach(n => n.classList.remove('aamr-field'));
    document.querySelectorAll('.aamr-hide').forEach(n => n.classList.remove('aamr-hide'));
    ['aamr-view', 'aamr-status', 'aamr-fetch-all'].forEach(id => { const n = document.getElementById(id); if (n) n.remove(); });
  }

  // The phone view repeats what the page shows, so the page's own banner, the student details (grid items holding
  // Roll No, Name, Program and Current CGPA), the CGPA note and Print Report are hidden. Only the class is added:
  // nothing is removed, clicked or re-parsed, and clearPhone() restores them. The semester picker and the view stay.
  const DETAIL_LABELS = ['Roll No', 'Name', 'Academic Program & Branch', 'Current CGPA'];
  const NOTE_START = 'NOTE: CGPA value';

  function hidePageDetails(sel, view) {
    const own = sel.closest('.grid-stack-item');
    const keep = (item) => !!item && (item === own || (!!view && item.contains(view)));
    const portlet = sel.closest('.portlet');
    const banner = portlet && portlet.querySelector(':scope > .portlet-title');
    if (banner) banner.classList.add('aamr-hide');
    const grid = document.getElementById('generated-grid');
    if (grid) {
      grid.querySelectorAll('.grid-stack-item').forEach(item => { if (!keep(item)) item.classList.add('aamr-hide'); });
    } else {
      // No grid on this page: hide each detail label, the value item after it, and the note (labels only, by exact text).
      document.querySelectorAll('label, span, div').forEach(e => {
        if (e.closest('table') || e.contains(sel) || !DETAIL_LABELS.includes(clean(e.textContent))) return;
        const target = e.closest('label') || e;
        target.classList.add('aamr-hide');
        if (target.nextElementSibling && !target.nextElementSibling.contains(sel)) target.nextElementSibling.classList.add('aamr-hide');
      });
      document.querySelectorAll('p').forEach(p => { if (clean(p.textContent).startsWith(NOTE_START)) p.classList.add('aamr-hide'); });
    }
    const print = document.getElementById('htmlPageTopContainer_submitSave');
    if (print && !keep(print.closest('.grid-stack-item'))) print.classList.add('aamr-hide');
  }

  function enterPhone() {
    const sel = selectEl();
    if (!sel) return;
    clearPhone();
    document.documentElement.classList.add('aamr-phone');
    ensureStyle();
    // The live page absolutely positions the select inside AUMS grid items; the phone layout takes those out of flow.
    // The label wraps the select in simple pages; on live AUMS it is a sibling label[for] floated over the box's border.
    const field = sel.parentElement && sel.parentElement.tagName === 'LABEL' ? sel.parentElement
      : document.querySelector('label[for="' + SEL_ID + '"]');
    if (field) field.classList.add('aamr-field');
    for (let e = sel.parentElement; e && e !== document.body && e !== document.documentElement; e = e.parentElement) {
      e.classList.add(CHAIN);
    }
    const table = resultTable();
    if (table) table.classList.add('aamr-hide');
    const view = el('section', null);
    view.id = 'aamr-view';
    view.lang = 'en';
    view.setAttribute('aria-live', 'polite');
    // After the select (or the label wrapping it, or Select2's box that follows it), never between label and select.
    const s2 = sel.nextElementSibling && sel.nextElementSibling.classList.contains('select2-container') ? sel.nextElementSibling : null;
    const anchor = field && field.contains(sel) ? field : (s2 || sel);
    anchor.insertAdjacentElement('afterend', view);
    if (kind === 'registration') view.insertAdjacentElement('afterend', fetchAllChip());
    hidePageDetails(sel, view);
    renderView(view).catch(() => { view.textContent = ''; view.appendChild(note('Could not show this page.')[0]); });
  }

  /** Re-runs the all-semester pass on demand, for when a semester changed after the cached pass. */
  function fetchAllChip() {
    const b = el('button', null, 'Fetch every semester');
    b.id = 'aamr-fetch-all';
    b.type = 'button';
    b.setAttribute('aria-label', 'Read the course credits of every semester again');
    b.addEventListener('click', () => {
      if (b.disabled) return;
      b.disabled = true;
      collectRegistration(true).finally(() => { b.disabled = false; });
    });
    return b;
  }

  function setLayout(v) {
    phone = v !== 'original';
    if (phone) enterPhone();
    else clearPhone();
  }

  function watchLayout() {
    if (typeof browser !== 'undefined' && browser && browser.storage && browser.storage.onChanged) {
      browser.storage.onChanged.addListener((changes, area) => {
        if (area === 'local' && changes[LAYOUT_KEY]) setLayout(changes[LAYOUT_KEY].newValue);
      });
    } else {
      addEventListener('storage', (e) => {
        if (e.key !== LAYOUT_KEY) return;
        let v;
        try { v = JSON.parse(e.newValue); } catch (err) { v = undefined; }
        setLayout(v);
      });
    }
  }

  /** Status line. Saved notices fade after a few seconds; errors stay until the next message. Phone layout only. */
  function say(text, fade) {
    if (!phone) return;
    let node = document.getElementById('aamr-status');
    if (!node) {
      node = el('div', null, '');
      node.id = 'aamr-status';
      node.setAttribute('role', 'status');
      node.style.cssText = 'position:fixed;left:50%;bottom:8px;transform:translateX(-50%);z-index:2147483647;max-width:calc(100% - 16px);'
        + 'box-sizing:border-box;margin:0;padding:6px 12px;border-radius:16px;font:14px/1.3 system-ui,sans-serif;'
        + 'background:var(--ec-card,#ffffff);color:var(--ec-ink,#1d1f2b);color-scheme:var(--ec-scheme,light);box-shadow:none;border:1px solid var(--ec-edge,#e6e8f0);'
        + 'overflow-wrap:anywhere;pointer-events:none;transition:opacity .4s;';
      (document.body || document.documentElement).appendChild(node);
    }
    node.textContent = text;
    node.style.opacity = '1';
    clearTimeout(fadeTimer);
    if (fade) fadeTimer = setTimeout(() => { node.style.opacity = '0'; }, SAVED_FADE_MS);
  }

  async function autoCapture() {
    const r = await captureSelected();
    if (r.state === 'saved') say('Saved to the app', true);
    else if (r.state === 'failed') say(`Couldn't save: ${r.reason}`, false);
  }

  function start() {
    if (globalThis.AumsCore) globalThis.AumsCore.startAccent(globalThis, (hex) => globalThis.AumsCore.applyAccent(document.documentElement, hex));
    if (!selectEl()) return;
    watchLayout();
    storeGet(LAYOUT_KEY)
      .then((v) => { setLayout(v); return autoCapture(); })
      .then(() => collectRegistration(false))
      .catch(e => say("Couldn't save: " + clean(e && e.message), false));
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start, { once: true });
  else start();
})();
