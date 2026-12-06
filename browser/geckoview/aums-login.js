// CAS sign-in page helper. It only improves what the browser already does: marks the two fields so the saved
// sign-in is recognised, and puts the caret in the first empty field so the suggestion is one tap away.
// It never reads a value, never stores one, and never submits the form: the page's own Sign in button does that.
(function () {
  'use strict';

  function mark(input, token) {
    if (!input) return;
    if (!input.getAttribute('autocomplete')) input.setAttribute('autocomplete', token);
    if (!input.getAttribute('autocapitalize')) input.setAttribute('autocapitalize', 'none');
    input.setAttribute('autocorrect', 'off');
    input.setAttribute('spellcheck', 'false');
  }

  function focusFirstEmpty(user, pass) {
    var target = user && !user.value ? user : (pass && !pass.value ? pass : null);
    if (!target || target.disabled || document.activeElement === target) return;
    try { target.focus({ preventScroll: true }); } catch (e) { target.focus(); }
  }

  function ready() {
    var user = document.querySelector('input[name="username"], input#username, input[name="userid"], input#userid');
    var pass = document.querySelector('input[name="password"], input#password, input[type="password"]');
    if (!user && !pass) return false;
    mark(user, 'username');
    mark(pass, 'current-password');
    focusFirstEmpty(user, pass);
    return true;
  }

  // The page sometimes paints the form after document_idle; poll briefly, then stop.
  var tries = 0;
  (function poll() {
    if (!ready() && ++tries < 20) setTimeout(poll, 150);
  })();
})();
