const own = (obj, key) => Object.prototype.hasOwnProperty.call(obj, key);

/**
 * Normalize a single course code. Reject compound cells rather than guessing
 * which course the student is registered for.
 */
export function normalizeCourseCode(value) {
  if (typeof value !== "string") return "";
  const code = value.normalize("NFKC").trim().toUpperCase()
    .replace(/[\u200B\u200C\u200D\u2060\uFEFF]/g, "")
    .replace(/\s+/g, "")
    .replace(/[*#†∗□]+$/u, "");
  return /^(?:\d{2}[A-Z]{2,6}\d{3,4}[A-Z]?|[A-Z]{2,6}\d{3,4})$/.test(code)
    ? code : "";
}

/** Use AUMS's own title when available; otherwise use an unambiguous lookup. */
export function resolveCourseTitle(rawCode, portalTitle, lookup) {
  const input = typeof rawCode === "string" ? rawCode.trim() : "";
  const code = normalizeCourseCode(input);
  const live = typeof portalTitle === "string" ? portalTitle.trim() : "";
  if (live && !/^(?:[–—-]+|n\/a|null|unknown|not available)$/i.test(live)
      && (!code || normalizeCourseCode(live) !== code)) {
    return live;
  }
  if (code && lookup && own(lookup, code) && typeof lookup[code] === "string"
      && lookup[code].trim()) {
    return lookup[code];
  }
  return input;
}

/** Keep the exact code visible, including when a title is unavailable. */
export function courseLabel(rawCode, portalTitle, lookup) {
  const code = typeof rawCode === "string" ? rawCode.trim() : "";
  const title = resolveCourseTitle(code, portalTitle, lookup);
  return title && code && title !== code ? title + " (" + code + ")" : title || code;
}
