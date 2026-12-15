package com.ash.attendance;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * AUMS semester records in private app storage (SharedPreferences "aums", MODE_PRIVATE, never backed up).
 * One JSON document under "records": {"sems": {"<semValue>": {"label", "savedAt", "grades"?, "marks"?,
 * "registration"?}}, "cgpa": "8.9" or null, "cgpaAt": millis}. A message is stored only if every field passes
 * AumsRecords; otherwise nothing is written.
 */
final class AumsStore {
    private AumsStore() { }

    private static final String PREFS = "aums";
    private static final String KEY = "records";

    private static SharedPreferences prefs(Context c) {
        return AcademicProfile.prefs(c, PREFS);
    }

    /** Validates one message from an AUMS result page and stores it. Returns false, and stores nothing, on any bad field. */
    static synchronized boolean save(Context c, String kind, String semValue, String semLabel, JSONObject data) {
        if (data == null || !AumsRecords.validKind(kind) || !AumsRecords.validSemValue(semValue)
                || !AumsRecords.validSemLabel(semLabel)) return false;
        try {
            JSONObject body;
            if ("grades".equals(kind)) body = grades(data);
            else if ("marks".equals(kind)) body = marks(data);
            else body = registration(data);
            if (body == null) return false;
            String cgpa = str(data, "cgpa");
            if ("grades".equals(kind) && !cgpa.isEmpty() && !AumsRecords.validNumber(cgpa)) return false;

            long now = System.currentTimeMillis();
            JSONObject root = new JSONObject(prefs(c).getString(KEY, "{}"));
            if (root.has("sems") && root.optJSONObject("sems") == null) return false;
            JSONObject sems = root.optJSONObject("sems");
            if (sems == null) sems = new JSONObject();
            JSONObject sem = sems.optJSONObject(semValue);
            if (sem == null && sems.has(semValue)) return false;
            if (sem == null) sem = new JSONObject();
            JSONObject old = sem.optJSONObject(kind);
            if (old != null) {
                for (String key : new String[]{"courses", "exams"}) {
                    JSONArray previous = old.optJSONArray(key), incoming = body.optJSONArray(key);
                    if (previous != null && previous.length() > 0 && (incoming == null || incoming.length() == 0)) return false;
                }
                if (old.has("sgpa") && !body.has("sgpa")) return false;
                if (old.has("totalCredits") && !body.has("totalCredits")) return false;
            }
            sem.put("label", semLabel);
            sem.put(kind, body);
            sem.put("savedAt", now);
            sems.put(semValue, sem);
            root.put("sems", sems);
            if ("grades".equals(kind)) {
                // The portal shows the CGPA only once every course is published (0.0 until then, which the page
                // script sends as blank). A blank one keeps the last published CGPA instead of erasing it.
                if (!cgpa.isEmpty()) {
                    root.put("cgpa", cgpa);
                    root.put("cgpaAt", now);
                } else if (!root.has("cgpa")) {
                    root.put("cgpa", JSONObject.NULL);
                }
            }
            prefs(c).edit().putString(KEY, root.toString()).apply();
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    static JSONObject load(Context c) {
        try {
            return new JSONObject(prefs(c).getString(KEY, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static synchronized void clear(Context c) {
        prefs(c).edit().remove(KEY).apply();
    }

    // ------------------------------------------------------------------ per-kind copies, validated

    private static JSONObject grades(JSONObject d) throws JSONException {
        JSONArray in = items(d, "courses");
        if (in == null) return null;
        JSONArray courses = new JSONArray();
        for (int i = 0; i < in.length(); i++) {
            JSONObject c = in.optJSONObject(i);
            if (c == null) return null;
            String code = str(c, "code"), name = str(c, "name"), term = str(c, "term"), type = str(c, "type"),
                    grade = str(c, "grade");
            if (!AumsRecords.validCode(code) || !AumsRecords.validName(name)
                    || !AumsRecords.validText(term, AumsRecords.MAX_TEXT)
                    || !AumsRecords.validText(type, AumsRecords.MAX_TEXT) || !AumsRecords.validGrade(grade)) return null;
            courses.put(new JSONObject().put("code", code).put("name", name).put("term", term)
                    .put("type", type).put("grade", grade));
        }
        JSONObject out = new JSONObject().put("courses", courses);
        String sgpa = str(d, "sgpa");
        if (!sgpa.isEmpty()) {
            if (!AumsRecords.validNumber(sgpa)) return null;
            out.put("sgpa", sgpa);
        }
        return out;
    }

    private static JSONObject marks(JSONObject d) throws JSONException {
        JSONArray in = items(d, "courses");
        JSONArray exams = items(d, "exams");
        if (in == null || exams == null) return null;
        JSONArray courses = new JSONArray();
        for (int i = 0; i < in.length(); i++) {
            String code = in.optString(i);
            if (!AumsRecords.validCode(code)) return null;
            courses.put(code);
        }
        JSONArray kept = new JSONArray();
        for (int i = 0; i < exams.length(); i++) {
            JSONObject e = exams.optJSONObject(i);
            if (e == null) return null;
            String name = str(e, "name"), period = str(e, "period"), type = str(e, "type");
            if (name.isEmpty() || !AumsRecords.validName(name) || !AumsRecords.validText(period, AumsRecords.MAX_TEXT)
                    || !AumsRecords.validText(type, AumsRecords.MAX_TEXT)) return null;
            JSONObject values = e.optJSONObject("marks");
            if (values == null) return null;
            JSONObject marks = new JSONObject();
            Iterator<String> codes = values.keys();
            while (codes.hasNext()) {
                String code = codes.next(), mark = str(values, code);
                if (!AumsRecords.validCode(code) || !AumsRecords.validNumber(mark)) return null;
                marks.put(code, mark);
            }
            kept.put(new JSONObject().put("name", name).put("period", period).put("type", type).put("marks", marks));
        }
        return new JSONObject().put("courses", courses).put("exams", kept);
    }

    private static JSONObject registration(JSONObject d) throws JSONException {
        JSONArray in = items(d, "courses");
        if (in == null) return null;
        JSONArray courses = new JSONArray();
        for (int i = 0; i < in.length(); i++) {
            JSONObject c = in.optJSONObject(i);
            if (c == null) return null;
            String code = str(c, "code"), name = str(c, "name"), type = str(c, "type"),
                    category = str(c, "category"), add = str(c, "addToClass"), credits = str(c, "credits");
            if (!AumsRecords.validCode(code) || !AumsRecords.validName(name)
                    || !AumsRecords.validText(type, AumsRecords.MAX_TEXT)
                    || !AumsRecords.validText(category, AumsRecords.MAX_TEXT)
                    || !AumsRecords.validText(add, AumsRecords.MAX_TEXT)
                    || !(credits.isEmpty() || AumsRecords.validNumber(credits))) return null;
            courses.put(new JSONObject().put("code", code).put("name", name).put("type", type)
                    .put("category", category).put("addToClass", add).put("credits", credits));
        }
        JSONObject out = new JSONObject().put("courses", courses);
        String total = str(d, "totalCredits");
        if (!total.isEmpty()) {
            if (!AumsRecords.validNumber(total)) return null;
            out.put("totalCredits", total);
        }
        return out;
    }

    private static JSONArray items(JSONObject o, String key) {
        JSONArray a = o.optJSONArray(key);
        return a == null || a.length() > AumsRecords.MAX_ITEMS ? null : a;
    }

    /** A string field; missing and null both read as empty. */
    private static String str(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key);
    }
}
