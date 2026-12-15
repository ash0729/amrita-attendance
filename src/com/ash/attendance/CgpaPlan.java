package com.ash.attendance;

import static com.ash.attendance.CgpaCalculator.*;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;

/** A detached estimate. Neither editing a term nor saving a plan writes back to the portal cache. */
final class CgpaPlan {
    final ArrayList<Term> terms = new ArrayList<>();
    String target = "", remaining = "";
    boolean numeric;

    static CgpaPlan fromAums(JSONObject root, boolean numeric) {
        CgpaPlan plan = new CgpaPlan();
        plan.numeric = numeric;
        JSONObject sems = root.optJSONObject("sems");
        if (sems != null) for (Iterator<String> keys = sems.keys(); keys.hasNext();) {
            String key = keys.next();
            JSONObject sem = sems.optJSONObject(key);
            if (sem == null) continue;
            JSONObject grades = sem.optJSONObject("grades"), registration = sem.optJSONObject("registration");
            if (grades == null && registration == null) continue;
            Term t = new Term();
            t.id = key;
            String label = sem.optString("label", key).trim();
            int n = semesterNumber(label);
            t.label = n == 0 ? label : "Semester " + n;
            String sgpa = field(grades, "sgpa");
            try { gpa(sgpa); t.sgpa = t.published = sgpa; }
            catch (IllegalArgumentException ignored) { }
            String total = field(registration, "totalCredits");
            try { credits(total); t.credits = t.registered = total; }
            catch (IllegalArgumentException ignored) { }
            merge(t, registration, grades);
            t.chooseMode(numeric);
            plan.terms.add(t);
        }
        plan.terms.sort(Comparator.comparingInt((Term t) -> {
            int n = semesterNumber(t.label);
            return n == 0 ? Integer.MAX_VALUE : n;
        }).thenComparing(t -> t.label).thenComparing(t -> t.id));
        return plan;
    }

    private static String field(JSONObject o, String k) {
        return o == null || o.isNull(k) ? "" : o.optString(k).trim();
    }

    private static void merge(Term t, JSONObject registration, JSONObject grades) {
        LinkedHashMap<String, Course> rows = new LinkedHashMap<>();
        HashSet<String> zero = new HashSet<>();
        JSONArray reg = registration == null ? null : registration.optJSONArray("courses");
        BigDecimal sum = BigDecimal.ZERO;
        boolean complete = reg != null;
        for (int i = 0; reg != null && i < reg.length(); i++) {
            JSONObject item = reg.optJSONObject(i);
            String code = field(item, "code").toUpperCase(Locale.ROOT);
            if (code.isEmpty() || rows.containsKey(code)) { complete = false; continue; }
            String c = field(item, "credits");
            if (c.matches("0+(?:[.]0+)?")) { zero.add(code); continue; }
            Course r = imported(code, item);
            try { sum = sum.add(credits(c)); r.credits = r.originalCredits = c; }
            catch (IllegalArgumentException e) { complete = false; }
            rows.put(code, r);
        }
        JSONArray gradesList = grades == null ? null : grades.optJSONArray("courses");
        HashSet<String> graded = new HashSet<>();
        for (int i = 0; gradesList != null && i < gradesList.length(); i++) {
            JSONObject item = gradesList.optJSONObject(i);
            String code = field(item, "code").toUpperCase(Locale.ROOT);
            if (code.isEmpty() || zero.contains(code)) continue;
            Course r = rows.get(code);
            if (r == null) {
                r = imported(code, item);
                rows.put(code, r);
                complete = false;
            }
            // Ambiguous attempts need review. Never silently pick a replacement grade.
            r.grade = r.originalGrade = graded.add(code) ? field(item, "grade") : "";
        }
        t.rows.addAll(rows.values());
        if (complete && t.registered.isEmpty() && sum.signum() > 0) t.credits = t.registered = format(sum);
    }

    private static Course imported(String code, JSONObject item) {
        Course r = new Course();
        String name = field(item, "name");
        r.name = name.isEmpty() ? code : code + " · " + name;
        r.imported = true;
        return r;
    }

    /**
     * Credits that reached the saved AUMS records after this plan was made (the student opened Registration later).
     * Fills only what is still empty: a registered total, a term's graded credits, an imported course's credits.
     * Never replaces a number the student typed. True when something was filled.
     */
    boolean fillCredits(JSONObject root) {
        CgpaPlan fresh = fromAums(root, numeric);
        boolean changed = false;
        for (Term t : terms) {
            if (t.id.isEmpty()) continue;
            Term f = null;
            for (Term x : fresh.terms) if (x.id.equals(t.id)) { f = x; break; }
            if (f == null) continue;
            if (t.registered.isEmpty() && !f.registered.isEmpty()) {
                t.registered = f.registered;
                if (t.credits.isEmpty()) t.credits = f.credits;
                changed = true;
            }
            for (Course r : t.rows) {
                if (!r.imported || !r.originalCredits.isEmpty()) continue;
                for (Course n : f.rows) {
                    if (n.originalCredits.isEmpty() || !codeOf(n).equals(codeOf(r))) continue;
                    r.originalCredits = n.originalCredits;
                    if (r.credits.isEmpty()) r.credits = n.originalCredits;
                    changed = true;
                    break;
                }
            }
        }
        return changed;
    }

    /** True when an AUMS semester in this plan still has no registered credits. */
    int missingCredits() {
        int n = 0;
        for (Term t : terms) if (!t.id.isEmpty() && t.registered.isEmpty()) n++;
        return n;
    }

    private static String codeOf(Course c) {
        int dot = c.name.indexOf(" · ");
        return (dot < 0 ? c.name : c.name.substring(0, dot)).trim().toUpperCase(Locale.ROOT);
    }

    Term add(boolean future) {
        int n = 1;
        for (Term t : terms) n = Math.max(n, semesterNumber(t.label) + 1);
        Term t = new Term();
        t.label = "Semester " + n;
        t.future = future;
        terms.add(t);
        return t;
    }

    Totals total() {
        Totals all = new Totals();
        HashSet<Integer> numbers = new HashSet<>();
        int last = 0;
        for (Term t : terms) {
            all.combine(t.total(numeric));
            int n = semesterNumber(t.label);
            if (n > 0 && !numbers.add(n)) all.mismatch = true;
            last = Math.max(last, n);
        }
        if (last > numbers.size()) all.mismatch = true;
        return all;
    }

    String summary() {
        Totals t = total();
        return (t.partial() ? "Partial CGPA " : "Estimated CGPA ") + t.average() + "  ·  " + t.counted() + " credits";
    }

    JSONObject save() {
        try {
            JSONArray items = new JSONArray();
            for (Term t : terms) {
                JSONArray rows = new JSONArray();
                for (Course r : t.rows) rows.put(new JSONObject().put("name", r.name)
                        .put("points", r.grade).put("credits", r.credits).put("imported", r.imported)
                        .put("originalGrade", r.originalGrade).put("originalCredits", r.originalCredits));
                items.put(new JSONObject().put("id", t.id).put("label", t.label).put("sgpa", t.sgpa)
                        .put("credits", t.credits).put("published", t.published).put("registered", t.registered)
                        .put("usingCourses", t.courses).put("future", t.future).put("edited", t.edited).put("courses", rows));
            }
            return new JSONObject().put("terms", items).put("numeric", numeric)
                    .put("target", target).put("remaining", remaining);
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static CgpaPlan read(JSONObject state) {
        CgpaPlan plan = new CgpaPlan();
        plan.numeric = state.optBoolean("numeric");
        plan.target = field(state, "target");
        plan.remaining = field(state, "remaining");
        JSONArray items = state.optJSONArray("terms");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            Term t = new Term();
            t.id = field(item, "id");
            t.label = item.optString("label", "Semester " + (i + 1));
            t.sgpa = field(item, "sgpa");
            t.credits = field(item, "credits");
            if (t.credits.equals(field(item, "assumedCredits"))) t.credits = "";
            t.published = field(item, "published");
            t.registered = field(item, "registered");
            t.courses = item.optBoolean("usingCourses");
            t.future = item.optBoolean("future");
            t.edited = item.optBoolean("edited");
            JSONArray rows = item.optJSONArray("courses");
            for (int j = 0; rows != null && j < rows.length(); j++) {
                JSONObject row = rows.optJSONObject(j);
                if (row == null) continue;
                Course r = new Course();
                r.name = field(row, "name");
                r.grade = field(row, "points");
                r.credits = field(row, "credits");
                r.imported = row.optBoolean("imported");
                r.originalGrade = field(row, "originalGrade");
                r.originalCredits = field(row, "originalCredits");
                t.rows.add(r);
            }
            plan.terms.add(t);
        }
        return plan;
    }
}
