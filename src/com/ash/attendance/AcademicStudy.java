package com.ash.attendance;

import android.content.Context;
import android.database.sqlite.SQLiteException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Account-local snapshots. Browser records and user-authored entries have disjoint keys. */
final class AcademicStudy {
    private AcademicStudy() { }

    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();

    static void warm(Context c) {
        Context app = c.getApplicationContext();
        IO.execute(() -> {
            try { StudyDatabase.get(app).getReadableDatabase(); }
            catch (SQLiteException e) { android.util.Log.w("Study", "Could not open academic cache"); }
        });
    }

    static org.mozilla.geckoview.GeckoResult<Object> capturePage(Context c, String url, JSONObject message) {
        String id = AcademicProfile.id(c);
        Context app = c.getApplicationContext();
        org.mozilla.geckoview.GeckoResult<Object> response = new org.mozilla.geckoview.GeckoResult<>();
        StudyDatabase db = StudyDatabase.get(c);
        IO.execute(() -> {
            try {
                String result = capture(db, url, message);
                if ("saved".equals(result) && id.equals(AcademicProfile.id(app))) AcademicAlerts.check(app);
                response.complete(result);
            } catch (SQLiteException error) { response.complete("unavailable"); }
        });
        return response;
    }

    static boolean delete(Context c, Item item) {
        if (!item.local) return false;
        try {
            StudyDatabase.get(c).write(java.util.Collections.singletonMap(item.id, null));
            return true;
        } catch (SQLiteException e) { return false; }
    }

    static final class Item {
        final String id, courseId, code, title, kind, detail, status, url, due;
        final long dueAt, savedAt;
        final boolean local;

        Item(String key, JSONObject o) {
            id = key;
            local = key.startsWith("local:");
            courseId = o.optString("courseId");
            code = o.optString("code");
            title = o.optString("title");
            kind = o.optString("kind");
            detail = o.optString("detail");
            status = o.optString("status");
            due = o.optString("due");
            dueAt = o.optLong("dueAt");
            savedAt = o.optLong("savedAt");
            String link = o.optString("url");
            url = StudyRules.allowed(link) ? link : "";
        }
    }

    static List<Item> items(Context c) {
        List<Item> result = new ArrayList<>();
        for (Map.Entry<String, String> e : StudyDatabase.get(c).rows(false).entrySet()) {
            String key = e.getKey();
            if (!key.startsWith("local:") && !key.startsWith("portal:")) continue;
            try {
                Item item = new Item(key, new JSONObject(String.valueOf(e.getValue())));
                if (!item.title.isEmpty() && !item.courseId.isEmpty()) result.add(item);
            } catch (JSONException ignored) { /* Keep other snapshots available. */ }
        }
        result.sort(Comparator.comparingLong((Item i) -> i.dueAt > 0 ? i.dueAt : Long.MAX_VALUE)
                .thenComparing(i -> i.title).thenComparing(i -> i.id));
        return result;
    }

    static List<Item> pending(Context c) {
        List<Item> result = items(c);
        result.removeIf(i -> i.dueAt <= 0 || StudyRules.complete(i.status));
        return result;
    }

    static List<Item> resources(Context c) {
        List<Item> result = items(c);
        result.removeIf(i -> !"Resource".equals(i.kind) || i.local);
        return result;
    }

    static boolean saveLocal(Context c, Item old, String courseId, String code, String kind, String title,
                             String detail, String due, String url, boolean done) {
        if (old != null && !old.local || title.isEmpty() || title.length() > 160 || detail.length() > 5000
                || !url.isEmpty() && !StudyRules.allowed(url) || !due.isEmpty() && StudyRules.deadline(due) <= 0)
            return false;
        try {
            JSONObject o = row(courseId, code, kind, title, detail, due, done ? "Done" : "", url);
            StudyDatabase.get(c).write(java.util.Collections.singletonMap(old == null ? "local:" + UUID.randomUUID() : old.id, o.toString()));
            return true;
        } catch (JSONException | SQLiteException e) { return false; }
    }

    private static JSONObject row(String courseId, String code, String kind, String title, String detail,
                                  String due, String status, String url) throws JSONException {
        return new JSONObject().put("courseId", courseId).put("code", code).put("kind", kind)
                .put("title", title).put("detail", detail).put("due", due).put("status", status)
                .put("url", url).put("dueAt", due.isEmpty() ? 0 : StudyRules.deadline(due))
                .put("savedAt", System.currentTimeMillis());
    }

    static List<JSONObject> sites(Context c) {
        List<JSONObject> sites = new ArrayList<>();
        for (Map.Entry<String, String> e : StudyDatabase.get(c).rows(true).entrySet()) {
            if (!e.getKey().startsWith("site:")) continue;
            try {
                JSONObject site = new JSONObject(String.valueOf(e.getValue()));
                if (StudyRules.site(site.optString("site")) && AumsRecords.validCode(site.optString("code")))
                    sites.add(site);
            } catch (JSONException ignored) { }
        }
        sites.sort(Comparator.comparing((JSONObject s) -> s.optString("term")).reversed()
                .thenComparing(s -> s.optString("code")).thenComparing(s -> s.optString("site")));
        return sites;
    }

    private static String field(JSONObject o, String key, int limit) throws JSONException {
        Object value = o.opt(key);
        if (value == null) return "";
        if (!(value instanceof String) || !AumsRecords.validText((String) value, limit))
            throw new JSONException("Invalid field");
        return ((String) value).trim();
    }

    /** The trusted browser delegate checks the session and sender origin, including Sakai child frames. No outbound requests. */
    static synchronized String capture(StudyDatabase storage, String url, JSONObject message) {
        if (url == null || message.toString().length() > AumsRecords.MAX_MESSAGE) return "invalid";
        try {
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || !AumsRecords.HOST.equals(uri.getRawAuthority())) return "invalid";
            String path = uri.getRawPath();
            boolean home = path.matches("/portal/?|/portal/site/(?:~|%7[Ee])[^/]+/?");
            JSONArray list = message.getJSONArray("sites");
            if (list.length() < 1 || list.length() > (home ? AumsRecords.MAX_ITEMS : 1)) return "invalid";
            Map<String, String> edit = new java.util.HashMap<>();
            for (int j = 0; j < list.length(); j++) {
                JSONObject data = list.getJSONObject(j);
                String site = field(data, "site", 80), code = field(data, "code", 24);
                if (!StudyRules.site(site) || !home && !StudyRules.page(path, site)) return "invalid";
                String key = "site:" + site;
                JSONObject saved = new JSONObject(storage.read(key));
                if (code.isEmpty()) code = saved.optString("code");
                if (!AumsRecords.validCode(code) || saved.has("code") && !code.equals(saved.optString("code")))
                    return "invalid";
                saved.put("site", site).put("code", code).put("savedAt", System.currentTimeMillis());
                for (String name : new String[]{"term", "section"}) {
                    String value = field(data, name, 120);
                    if (!value.isEmpty()) saved.put(name, value);
                }
                for (String name : new String[]{"course", "resources", "assignments"}) {
                    String link = field(data, name, 220);
                    if (link.isEmpty()) continue;
                    if (!StudyRules.page(link, site) || home && !"course".equals(name)) return "invalid";
                    saved.put(name, StudyRules.ORIGIN + link);
                }
                JSONArray rows = data.optJSONArray("items");
                boolean complete = data.has("assignmentCount");
                if (complete && (home || rows == null || rows.length() >= AumsRecords.MAX_ITEMS
                        || !(data.opt("assignmentCount") instanceof Number)
                        || data.optDouble("assignmentCount", -1) != rows.length()
                        || !path.equals(data.optString("assignments"))
                        || uri.getRawQuery() != null || uri.getRawFragment() != null)) return "invalid";
                if (rows != null) {
                    Set<String> received = new HashSet<>();
                    if (home || rows.length() > AumsRecords.MAX_ITEMS) return "invalid";
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject r = rows.getJSONObject(i);
                        String kind = field(r, "kind", 16), title = field(r, "title", 250);
                        String link = field(r, "path", 1500), detail = field(r, "detail", 600);
                        String due = field(r, "due", 80), status = field(r, "status", 80);
                        if (title.isEmpty()) return "invalid";
                        boolean file = "Resource".equals(kind);
                        if (file) {
                            if (complete || !path.equals(data.optString("resources")) || !StudyRules.file(link, site)
                                    || !due.isEmpty() || !status.isEmpty()) return "invalid";
                        } else if (!"Assignment".equals(kind) || !path.equals(data.optString("assignments"))
                                || !link.equals(path)) return "invalid";
                        String identity = key + "\n" + kind + "\n" + (file ? link : title);
                        String id = "portal:" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
                        if (!received.add(id) && complete) return "invalid";
                        JSONObject out = row(key, code, kind, title, detail, due, status, StudyRules.ORIGIN + link);
                        edit.put(id, out.toString());
                    }
                    // All fields have passed validation. Remove only portal assignments from this exact site.
                    // Empty confirmed lists also reconcile. Partial batches can only add or update.
                    if (complete) {
                        for (Map.Entry<String, String> entry : storage.rows(false).entrySet()) {
                            String oldKey = entry.getKey();
                            if (!oldKey.startsWith("portal:") || received.contains(oldKey)) continue;
                            JSONObject old = new JSONObject(String.valueOf(entry.getValue()));
                            if (key.equals(old.optString("courseId")) && "Assignment".equals(old.optString("kind")))
                                edit.put(oldKey, null);
                        }
                        saved.put("assignmentsAt", System.currentTimeMillis());
                    }
                }
                edit.put(key, saved.toString());
            }
            storage.write(edit);
            return "saved";
        } catch (IllegalArgumentException | JSONException e) { return "invalid"; }
    }
}
