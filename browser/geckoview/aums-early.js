// Runs at document_start on AUMS pages: hides AUMS's and Sakai's own headers before the first paint, so the page does
// not flash the desktop chrome before aums-mobile.js (document_idle) builds the phone layout. The phone layout's own
// stylesheet hides the same elements; teardown (Original layout) removes every [id^="aamx-"] node, this one included.
(function () {
  'use strict';
  if (location.host !== 'aumscb.amrita.edu' && !globalThis.__AUMS_TEST_HOSTS) return;
  try { if (sessionStorage.getItem('aamx-layout') === 'original') return; } catch (e) { /* storage blocked */ }
  if (document.getElementById('aamx-early')) return;
  const s = document.createElement('style');
  s.id = 'aamx-early';
  s.textContent = '.page-header, .page-sidebar-wrapper, .page-sidebar, .Mrphs-mainHeader { display: none !important; }';
  (document.head || document.documentElement).appendChild(s);
})();
