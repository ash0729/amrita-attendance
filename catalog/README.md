# Amrita course-code lookup for AUMS

Version 2, corrected on 5 December 2026. Replace the original JSON and ZIP with this version. Compiled from Amrita's published B.Tech and M.Tech curriculum pages and PDFs. It includes current and older material, electives, labs, projects and common courses where a code and title were published and could be extracted. It does not come from a signed-in AUMS account.

## What to use

- **course-lookup.json**: a flat `{ "24CYS202": "User Interface Design" }` object. Keys are normalized exact codes. This is the fallback to ship.
- **course-lookup.csv**: the same fallback dictionary for Excel or Sheets.
- **course-lookup.mjs**: a plain JavaScript helper. It requires no network calls and never guesses an ambiguous code.
- **conflicts.json**: different titles tied to the same code, with source locations. This includes actual curriculum differences and unresolved extraction/formatting discrepancies. Do not silently pick the first title.
- **courses-by-source.csv**: the long-form source table. Use it to inspect degree, program, explicit curriculum edition when stated, source URL and PDF page or HTML table/row. Repeated codes across sources and programs are intentional.
- **branch-coverage.csv**: admissions listings and counts of codes from relevant curricula. Listed campuses are admissions data, not proof that every campus uses the same edition. Counts overlap (especially the three Electrical Engineering tracks) and should not be added together.
- **coverage.csv**: source-by-source status, including failed downloads and sources that did not yield reliable rows. Multiple catalog entries may lead to the same URL. `summary.json` counts unique source URLs.
- **code-corrections.csv**: the removed keys, replacement code where known, and links to the source evidence. The correction includes malformed joined PDF headings and a typo in an official syllabus heading which the course table resolves. Valid suffixes, four-digit course numbers, and older codes remain supported.
- **review-only.json**: low-confidence extractions, not safe to ship as a fallback.
- **test-lookup.mjs**: run `node test-lookup.mjs` to test the helper and check that the lookup and review sets are disjoint.

## Integration

Bundle the JSON with your extension or app; do not fetch an external lookup for each AUMS page. Use officially supplied AUMS titles first, then the fallback. Keep the code visible if the catalog has no reliable match.

```js
import { courseLabel } from "./course-lookup.mjs";

// lookup is the parsed course-lookup.json object loaded from your app bundle.
courseButton.textContent = courseLabel(row.courseCode, row.courseTitle, lookup);
```

For a batch-specific override, use an exact match on campus, program, curriculum edition, and code only after finding an official source for that combination. The year printed in a course code is not a student's admission year. Never infer a name from a similar code or split a compound code cell unless AUMS identifies which course was selected.

## Scope and accuracy

Admissions anchors: [B.Tech branches and campuses](https://aeee.amrita.edu/) and [2026 M.Tech handbook, specializations](https://webfiles.amrita.edu/2025/12/mtech-admission-2026-handbook.pdf#page=10). Curriculum anchors: [central curriculum index](https://www.amrita.edu/academics/curriculum/), [undergraduate index](https://intranet.cb.amrita.edu/academics/undergraduate), and [postgraduate index](https://intranet.cb.amrita.edu/academics/postgraduate).

This is an automated extraction with spot-checks, not an official AUMS export. “One catalog title” means the parser did not detect competing substantive titles in its usable evidence; it does not prove global uniqueness or manual verification. Minor differences in punctuation, capitalization and a short list of standard spelling variants are grouped. Scanned or unusual tables, campus-specific revisions, electives, and AUMS-only aliases can be missing. Some official programmes publish only part of a new batch's curriculum. Rows without a published code are deliberately omitted. The JS helper leaves unknown or conflicting codes unchanged.
