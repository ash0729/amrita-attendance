// Read only the official course index and the named tool currently open. No fetch, post, clicks or form data.
(function () {
  'use strict';
  const origin = 'https://aumscb.amrita.edu';
  const sitePage = /^\/portal\/site\/([a-zA-Z0-9_-]{1,80})(?:\/(?:page|tool)\/[a-zA-Z0-9_-]{1,80})?\/?$/;
  const home = /^\/portal\/?$|^\/portal\/site\/(?:~|%7[eE])[^/]+\/?$/;
  const clean = s => String(s || '').replace(/\s+/g, ' ').trim();
  const txt = el => clean(el && el.textContent);
  const visible = el => el.getClientRects().length && !el.closest('[hidden],[aria-hidden="true"],.inactive')
    && getComputedStyle(el).visibility === 'visible';

  function safePath(href, site, file) {
    try {
      const u = new URL(href, origin);
      if (u.origin !== origin || u.username || u.password || u.search || u.hash || u.pathname.length > 1500) return '';
      if (!file) {
        const m = sitePage.exec(u.pathname);
        return m && (!site || m[1] === site) ? u.pathname : '';
      }
      return site && u.pathname.startsWith('/access/content/group/' + site + '/')
        && !u.pathname.endsWith('/') && !/[;]|%(?:2f|5c|25|00|0a|0d|3b)/i.test(u.pathname) ? u.pathname : '';
    } catch (_) { return ''; }
  }

  // Accept only a named table with explicit labels. A missing, ambiguous or unfamiliar column means no import.
  function assignmentSnapshot(headers, rows, path) {
    const labels = headers.map(s => clean(s).toLowerCase());
    const column = options => {
      const found = labels.map((s, i) => options.includes(s) ? i : -1).filter(i => i >= 0);
      return found.length === 1 ? found[0] : -1;
    };
    const title = column(['title', 'assignment', 'assignment title']);
    const due = column(['due', 'due date']);
    const status = column(['status', 'submission status']);
    if (Math.min(title, due, status) < 0) return null;
    const items = rows.filter(r => r.length === labels.length && clean(r[title])).map(r => ({
      kind: 'Assignment', path, title: clean(r[title]), due: clean(r[due]), status: clean(r[status])
    }));
    // Without an official per-assignment ID, identical titles cannot be distinguished safely.
    const seen = new Set(), duplicate = new Set();
    for (const i of items) { if (seen.has(i.title)) duplicate.add(i.title); seen.add(i.title); }
    return { items: items.filter(i => !duplicate.has(i.title)),
      valid: items.length === rows.length && !duplicate.size };
  }

  function assignments(headers, rows, path) {
    return assignmentSnapshot(headers, rows, path)?.items || [];
  }

  // A page of visible rows is not by itself proof that the entire course list was shown.
  // Require an explicit total from the table, counting the single header in aria-rowcount.
  function confirmsTotal(caption, ariaCount, count) {
    const match = /^assignments\s*\((\d+)\)$/i.exec(clean(caption));
    if (!match && !ariaCount) return false;
    return (!match || Number(match[1]) === count)
      && (!ariaCount || /^\d+$/.test(ariaCount) && Number(ariaCount) === count + 1);
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = { safePath, assignments, confirmsTotal };
    return;
  }
  if (location.origin !== origin || !globalThis.AumsCore) return;
  const path = location.pathname;
  const match = sitePage.exec(path);
  if (!home.test(path) && !match) return;
  const index = new Map();
  for (const a of document.querySelectorAll('#selectSiteModal li.fav-sites-entry a[title][href], ul#topnav a.link-container[title][href]')) {
    const course = safePath(a.href);
    if (!/^\/portal\/site\/[A-Za-z0-9_-]+\/?$/.test(course)) continue;
    const site = sitePage.exec(course)[1];
    const info = AumsCore.parseClassId(a.title);
    if (!info) continue;
    const group = a.closest('.fav-sites-term');
    const term = txt(group && group.querySelector('h3.favorites-term-header'));
    if (term || !index.has(site)) index.set(site, { site, course, code: info.code, section: info.section, term });
  }

  function send(sites) {
    const m = { type: 'aumsStudy', sites };
    if (!sites.length || JSON.stringify(m).length > 60000) return;
    try { browser.runtime.sendNativeMessage('browser', m).catch(() => {}); } catch (_) { /* Optional cache. */ }
  }
  if (!match) {
    const sites = Array.from(index.values());
    for (let i = 0; i < sites.length; i += 50) send(sites.slice(i, i + 50));
    return;
  }
  const site = match[1];
  const current = index.get(site) || { site };
  const info = txt(document.querySelector('.Mrphs-classInfo')).split(/\s+/).map(AumsCore.parseClassId).find(Boolean);
  if (info) {
    if (current.code && current.code !== info.code) return;
    current.code = info.code;
    current.section = info.section;
    if (!current.course) current.course = path;
  }
  for (const a of document.querySelectorAll('a.Mrphs-toolsNav__menuitem--link[href]')) {
    const label = txt(a).toLowerCase();
    const link = safePath(a.href, site);
    if (link && (label === 'resources' || label === 'assignments')) current[label] = link;
  }
  const items = [];
  if (current.resources === path) {
    for (const row of document.querySelectorAll('form#showForm table.table tbody tr')) {
      if (!visible(row)) continue;
      const a = row.querySelector('td.specialLink a[href] .resource-name')?.closest('a');
      if (!a) continue;
      const link = safePath(a.href, site, true);
      const title = txt(a.querySelector('.resource-name'));
      if (!link || !title) continue;
      const folder = link.split('/').slice(5, -1).map(s => {
        try { return decodeURIComponent(s); } catch (_) { return s; }
      }).join(' / ');
      items.push({ kind: 'Resource', path: link, title, detail: folder });
    }
  } else if (current.assignments === path) {
    const tables = [];
    for (const table of document.querySelectorAll('table')) {
      if (!visible(table) || !table.tHead || table.tHead.rows.length !== 1) continue;
      const all = Array.from(table.tBodies).flatMap(b => Array.from(b.rows));
      const rows = all.filter(visible).map(r => Array.from(r.cells, c => clean(c.innerText)));
      const snapshot = assignmentSnapshot(Array.from(table.tHead.rows[0].cells, txt), rows, path);
      if (!snapshot) continue;
      const count = rows.length;
      const full = snapshot.valid && table.tBodies.length === 1 && !table.tFoot && count === all.length
        && count < 200 && confirmsTotal(txt(table.caption), table.getAttribute('aria-rowcount'), count)
        && !location.search && !location.hash
        && !document.querySelector('[aria-busy="true"], [rel="next"], [rel="prev"], [role="progressbar"], .pagination');
      tables.push({ items: snapshot.items, full });
    }
    if (tables.length === 1) {
      const snapshot = tables[0];
      const complete = { ...current, items: snapshot.items, assignmentCount: snapshot.items.length };
      if (snapshot.full && JSON.stringify({ type: 'aumsStudy', sites: [complete] }).length <= 60000) {
        send([complete]);
        return;
      }
      items.push(...snapshot.items);
    }
  }
  if (!items.length) send([current]);
  for (let i = 0; i < items.length; i += 20) send([{ ...current, items: items.slice(i, i + 20) }]);
})();
