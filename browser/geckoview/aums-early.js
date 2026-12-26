// Runs at document_start on AUMS pages: hides AUMS's and Sakai's own headers before the first paint, so the page does
// not flash the desktop chrome before aums-mobile.js (document_idle) builds the phone layout. The phone layout's own
// stylesheet hides the same elements; teardown (Original layout) removes every [id^="aamx-"] node, this one included.
(function () {
  'use strict';
  if (location.host !== 'aumscb.amrita.edu' && !globalThis.__AUMS_TEST_HOSTS) return;
  try { if (sessionStorage.getItem('aamx-layout') === 'original') return; } catch (e) { /* storage blocked */ }
  if (document.getElementById('aamx-early')) return;
  let dark = true;
  try {
    const cached = sessionStorage.getItem('aamx-appearance');
    if (cached === 'light') dark = false;
    else if (cached === 'dark') dark = true;
    else dark = matchMedia('(prefers-color-scheme: dark)').matches;
  } catch (e) {
    try { dark = matchMedia('(prefers-color-scheme: dark)').matches; } catch (err) { dark = true; }
  }
  const bg = dark ? '#000000' : '#ffffff';
  document.documentElement.setAttribute('data-aamx-theme', dark ? 'dark' : 'light');
  document.documentElement.style.setProperty('background', bg, 'important');
  const s = document.createElement('style');
  s.id = 'aamx-early';
  s.textContent = '.page-header, .page-sidebar-wrapper, .page-sidebar, .Mrphs-mainHeader { display: none !important; }'
    + 'html, body, iframe, #maincontentframe, #Iframe1, #sakaiframeId { background: ' + bg + ' !important; }'
    + 'html.aamx-fit > body::after { background: ' + bg + ' !important; }';
  (document.head || document.documentElement).appendChild(s);
})();
