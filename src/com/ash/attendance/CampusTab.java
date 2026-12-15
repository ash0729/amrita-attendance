package com.ash.attendance;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The Campus tab: imported day attendance, hostel details, passes, and AUMS records. */
final class CampusTab {
    static final String PORTAL = "https://" + MainActivity.HOST + "/";
    static final String AUMS_ENTRY = "https://aumscb.amrita.edu/aums/Jsp/Core_Common/index.jsp?task=off";
    static final String AUMS_DIRECTORY = "https://www.amrita.edu/aums/";
    private static final String DAY_MONTH = "campus.day.month";
    private static final int SHOWN = 8;
    private static final int COURSE_RESULTS_LIMIT = 40;

    private final MainActivity a;
    private final SharedPreferences p;
    private JSONObject courseCatalog;
    private String month;
    private final Set<String> open = new HashSet<>();
    private final Set<String> all = new HashSet<>();
    private final Set<String> openSems = new HashSet<>();
    private boolean aumsView;

    CampusTab(MainActivity a) {
        this.a = a;
        this.p = a.prefs;
        aumsView = "aums".equals(p.getString("campusView", "campus"));
    }

    void render(boolean animate) {
        LinearLayout list = a.list;
        list.removeAllViews();
        a.setTitle(aumsView ? "AUMS" : "Campus");
        viewSwitch(list);
        if (aumsView) {
            aums(list);
            a.status.setText("Coimbatore courses, grades and marks");
        } else {
            top(list);
            classAttendance(list);
            hostel(list);
            generic(list);
            filePass(list);
            a.status.setText("Portal pages you saved");
        }
        if (animate) Glass.enter(list);
    }

    void refresh() {
        a.openCampusBrowser(aumsView ? AUMS_ENTRY : PORTAL);
    }

    private void toggleView() {
        aumsView = !aumsView;
        p.edit().putString("campusView", aumsView ? "aums" : "campus").apply();
        a.list.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        render(true);
        a.scrollTop();
    }

    /** Clean two-segment switch with concentric corners (12dp outer, 9dp inner). */
    private void viewSwitch(LinearLayout list) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        bar.setBackground(Glass.surface(a, Glass.RADIUS_CONTROL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, a.dp(2), 0, a.dp(8));
        bar.setLayoutParams(lp);
        bar.addView(seg("Campus", !aumsView), new LinearLayout.LayoutParams(0, a.dp(48), 1));
        bar.addView(seg("AUMS", aumsView), new LinearLayout.LayoutParams(0, a.dp(48), 1));
        list.addView(bar);
    }

    private TextView seg(String label, boolean on) {
        TextView t = a.text(label, 14, on ? MainActivity.TXT : MainActivity.DIM, true);
        t.setTypeface(on ? Glass.semibold() : Glass.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(a.dp(36));
        if (on) {
            t.setBackground(Glass.lift(a, 9));
            t.setContentDescription(label + ", selected");
        }
        Glass.pressable(t);
        t.setOnClickListener(v -> { if (!on) toggleView(); });
        return t;
    }

    // ------------------------------------------------------------------------------------------ cards

    private void top(LinearLayout list) {
        LinearLayout c = a.card();
        TextView h = a.text("Portal capture", 16, MainActivity.TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        TextView body = a.text("Open any portal page in the browser and tap \u201CUse this page\u201D to keep an offline copy here.",
                13, MainActivity.DIM, false);
        body.setPadding(0, a.dp(4), 0, 0);
        c.addView(body);

        TextView primary = button("Open portal in browser", true, v -> a.openCampusBrowser(PORTAL));
        c.addView(primary, gap(14));

        if (officialInstalled()) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView aumsBtn = secondaryCompact("AUMS records", v -> toggleView());
            TextView appBtn = secondaryCompact("Open myAmrita", v -> a.openOfficial());
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1);
            lp1.setMarginEnd(a.dp(4));
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1);
            lp2.setMarginStart(a.dp(4));
            row.addView(aumsBtn, lp1);
            row.addView(appBtn, lp2);
            c.addView(row, gap(8));
        } else {
            c.addView(button("AUMS courses & records", false, v -> toggleView()), gap(8));
        }
        list.addView(c);
    }

    private void aums(LinearLayout list) {
        LinearLayout c = a.card();
        TextView h = a.text("Coimbatore AUMS", 16, MainActivity.TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        TextView sub = a.text("Saved courses, grades and marks · " + AcademicProfile.label(a), 13, MainActivity.DIM, false);
        sub.setPadding(0, a.dp(4), 0, 0);
        c.addView(sub);

        c.addView(button("Academic dashboard", true, v -> AcademicDashboard.show(a)), gap(12));
        c.addView(button("Open Coimbatore AUMS", false, v -> a.openCampusBrowser(AUMS_ENTRY)), gap(14));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView catalog = secondaryCompact("Course catalog", v -> showCourseCatalog());
        TextView browser = secondaryCompact("External browser", v -> openInBrowser(AUMS_ENTRY));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1);
        lp1.setMarginEnd(a.dp(4));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1);
        lp2.setMarginStart(a.dp(4));
        row.addView(catalog, lp1);
        row.addView(browser, lp2);
        c.addView(row, gap(8));

        TextView other = a.text("Other campuses \u203A", 13, MainActivity.ACCENT, true);
        other.setGravity(Gravity.CENTER);
        other.setMinHeight(a.dp(48));
        other.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(2));
        other.setOnClickListener(v -> a.openCampusBrowser(AUMS_DIRECTORY));
        Glass.pressable(other);
        c.addView(other, gap(4));
        list.addView(c);

        list.addView(header("Saved records", null));
        aumsRecords(list);
        if (LoginVault.has(a)) list.addView(forgetLogin());
    }

    private TextView secondaryCompact(String label, View.OnClickListener l) {
        TextView t = a.text(label, 13, MainActivity.TXT, true);
        t.setTypeface(Glass.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(a.dp(48));
        t.setPadding(a.dp(10), a.dp(9), a.dp(10), a.dp(9));
        t.setBackground(Glass.surface(a, Glass.RADIUS_CONTROL));
        Glass.pressable(t);
        t.setOnClickListener(l);
        return t;
    }

    private View forgetLogin() {
        LinearLayout c = a.card();
        c.addView(a.text("Saved AUMS sign-in is encrypted on this device and filled when signing in.",
                13, MainActivity.DIM, false));
        TextView forget = a.text("Forget saved sign-in", 13, MainActivity.BAD, true);
        forget.setGravity(Gravity.CENTER);
        forget.setMinHeight(a.dp(48));
        forget.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(4));
        Glass.pressable(forget);
        forget.setOnClickListener(v -> confirmForgetLogin());
        c.addView(forget, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private void confirmForgetLogin() {
        GlassDialog.show(a, new AlertDialog.Builder(a)
                .setTitle("Forget AUMS sign-in?")
                .setMessage("The saved username and password are removed from this phone.")
                .setPositiveButton("Forget", (d, w) -> { LoginVault.clear(a); render(false); })
                .setNegativeButton("Cancel", null));
    }

    // ------------------------------------------------------------------------------------------ AUMS records

    private void aumsRecords(LinearLayout list) {
        JSONObject root = AumsStore.load(a);
        JSONObject sems = root.optJSONObject("sems");
        List<String> keys = new ArrayList<>();
        if (sems != null) {
            Iterator<String> it = sems.keys();
            while (it.hasNext()) keys.add(it.next());
        }
        Collections.sort(keys, (x, y) -> Integer.compare(order(y), order(x)));
        if (keys.isEmpty()) {
            LinearLayout empty = a.card();
            empty.addView(a.text("No AUMS records saved yet", 15, MainActivity.TXT, true));
            TextView sub = a.text("Open Grades, Marks or Registration inside AUMS to save semesters locally.",
                    13, MainActivity.DIM, false);
            sub.setPadding(0, a.dp(4), 0, 0);
            empty.addView(sub);
            empty.addView(button("Open CGPA calculator", false, v -> CgpaDialog.show(a)), gap(12));
            list.addView(empty);
        } else {
            list.addView(aumsCgpa(root));
            for (String k : keys) {
                JSONObject sem = sems.optJSONObject(k);
                if (sem != null) list.addView(aumsSemester(k, sem));
            }
        }
        list.addView(aumsUpdate(!keys.isEmpty()));
    }

    private View aumsCgpa(JSONObject root) {
        LinearLayout c = a.card();
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(a.text("Current CGPA", 12, MainActivity.DIM, true));

        String cgpa = root.isNull("cgpa") ? "" : root.optString("cgpa");
        try { if (Double.parseDouble(cgpa) <= 0) cgpa = ""; } catch (NumberFormatException e) { cgpa = ""; }
        if (cgpa.isEmpty()) {
            TextView t = a.text("Not published yet", 15, MainActivity.DIM, false);
            t.setPadding(0, a.dp(3), 0, 0);
            left.addView(t);
        } else {
            TextView big = Glass.tnum(a.text(cgpa, 30, MainActivity.TXT, true));
            big.setTypeface(Glass.semibold());
            big.setPadding(0, a.dp(1), 0, 0);
            left.addView(big);
        }
        long at = root.optLong("cgpaAt", 0);
        if (at > 0) {
            TextView t = a.text("Saved " + ago(at), 12, MainActivity.TER, false);
            t.setPadding(0, a.dp(2), 0, 0);
            left.addView(t);
        }
        top.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        TextView calc = a.text("Estimate CGPA", 13, MainActivity.ACCENT, true);
        calc.setTypeface(Glass.semibold());
        calc.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        calc.setBackground(Glass.surface(a, 10));
        Glass.pressable(calc);
        calc.setOnClickListener(v -> CgpaDialog.show(a));
        top.addView(calc);
        c.addView(top);
        return c;
    }

    private static boolean hasPortalTitle(String code, String title) {
        if (title == null || title.trim().isEmpty() || title.trim().matches("(?i)(?:[–—-]+|n/a|null|unknown|not available)")) return false;
        String normalized = Normalizer.normalize(title, Normalizer.Form.NFKC)
                .replaceAll("[\\s\\u200B-\\u200D\\u2060\\uFEFF]", "").replaceAll("[*#†∗□]+$", "");
        return !code.equalsIgnoreCase(normalized);
    }

    String courseName(String code, String portalName) {
        return hasPortalTitle(code, portalName) ? portalName.trim() : courseCatalog().optString(code, code);
    }

    private JSONObject courseCatalog() {
        if (courseCatalog == null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    a.getAssets().open("geckoview-feedback/course-lookup.json"), StandardCharsets.UTF_8))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) json.append(line);
                courseCatalog = new JSONObject(json.toString());
            } catch (IOException | JSONException e) {
                courseCatalog = new JSONObject();
            }
        }
        return courseCatalog;
    }

    private void showCourseCatalog() {
        JSONObject catalog = courseCatalog();
        Set<String> codes = new TreeSet<>();
        catalog.keys().forEachRemaining(codes::add);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.dp(18), a.dp(6), a.dp(18), a.dp(8));

        EditText search = new EditText(a);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setHint("Search by course code or title");
        search.setTextSize(15);
        search.setTextColor(MainActivity.TXT);
        search.setHintTextColor(MainActivity.DIM);
        search.setBackground(Glass.input(a));
        search.setMinHeight(a.dp(44));
        search.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
        content.addView(search);

        TextView status = a.text("", 12, MainActivity.DIM, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status, gap(8));

        LinearLayout results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(results);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        showCourseMatches("", catalog, codes, status, results);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                showCourseMatches(s.toString(), catalog, codes, status, results);
                scroll.scrollTo(0, 0);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        AlertDialog dialog = GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Offline course catalog")
                .setView(content).setNegativeButton("Close", null));
        int height = Math.round(a.getResources().getDisplayMetrics().heightPixels * .82f);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(-1, height);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
    }

    private void showCourseMatches(String input, JSONObject catalog, Set<String> codes, TextView status, LinearLayout results) {
        results.removeAllViews();
        String query = input.trim().toLowerCase(Locale.ROOT);
        if (codes.isEmpty()) {
            status.setText("Course catalog unavailable.");
            return;
        }
        if (query.isEmpty()) {
            status.setText("Search " + codes.size() + " courses offline.");
            return;
        }
        String codeQuery = Normalizer.normalize(query, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        List<String> shown = new ArrayList<>();
        int count = 0;
        for (String code : codes) {
            String title = catalog.optString(code);
            if (!code.contains(codeQuery) && !title.toLowerCase(Locale.ROOT).contains(query)) continue;
            count++;
            if (code.equals(codeQuery)) shown.add(0, code);
            else if (shown.size() < COURSE_RESULTS_LIMIT) shown.add(code);
        }
        if (count == 0) status.setText("No matching courses.");
        else if (count > COURSE_RESULTS_LIMIT) status.setText("Showing " + COURSE_RESULTS_LIMIT + " of " + count + " matches.");
        else status.setText(count == 1 ? "1 match" : count + " matches");
        List<String> slice = shown.subList(0, Math.min(shown.size(), COURSE_RESULTS_LIMIT));
        for (int i = 0; i < slice.size(); i++) {
            String code = slice.get(i);
            if (i > 0) results.addView(rowDivider());
            results.addView(aumsCourseRow(catalog.optString(code), code, null));
        }
    }

    private View rowDivider() {
        View d = new View(a);
        d.setBackground(Glass.divider(a));
        d.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, a.dp(1))));
        return d;
    }

    private View aumsCourseRow(String name, String details, String grade) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, a.dp(9), 0, a.dp(9));

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(a.text(name, 14, MainActivity.TXT, true));
        if (!details.isEmpty()) {
            TextView det = Glass.tnum(a.text(details, 12, MainActivity.DIM, false));
            det.setPadding(0, a.dp(2), 0, 0);
            left.addView(det);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        if (grade != null && !grade.isEmpty()) {
            int col = "F".equalsIgnoreCase(grade) || "FA".equalsIgnoreCase(grade)
                    ? MainActivity.BAD : MainActivity.ACCENT;
            TextView badge = a.text(grade, 12, col, true);
            badge.setTypeface(Glass.semibold());
            badge.setPadding(a.dp(9), a.dp(4), a.dp(9), a.dp(4));
            badge.setBackground(Glass.tag(a, col, Glass.RADIUS_TAG));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.setMarginStart(a.dp(10));
            row.addView(badge, bp);
        }
        return row;
    }

    private View aumsSemester(String key, JSONObject sem) {
        String label = sem.optString("label", key);
        JSONObject grades = sem.optJSONObject("grades");
        JSONObject marks = sem.optJSONObject("marks");
        JSONObject registration = sem.optJSONObject("registration");
        LinearLayout c = a.card();

        boolean open = openSems.contains(key);
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView title = a.text("Semester " + label, 16, MainActivity.TXT, true);
        title.setTypeface(Glass.semibold());
        info.addView(title);

        List<String> facts = new ArrayList<>();
        if (grades != null && !grades.isNull("sgpa")) facts.add("SGPA " + grades.optString("sgpa"));
        if (registration != null && !registration.isNull("totalCredits")) facts.add(registration.optString("totalCredits") + " credits");
        if (!facts.isEmpty()) {
            TextView t = Glass.tnum(a.text(String.join(" · ", facts), 13, MainActivity.DIM, false));
            t.setPadding(0, a.dp(2), 0, 0);
            info.addView(t);
        }
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        Glass.IconView chev = new Glass.IconView(a, open ? Glass.IC_CHEVRON_DOWN : Glass.IC_CHEVRON_RIGHT,
                MainActivity.ACCENT, 18);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(a.dp(20), a.dp(20));
        cp.setMarginStart(a.dp(10));
        head.addView(chev, cp);
        head.setOnClickListener(v -> { if (!openSems.remove(key)) openSems.add(key); render(false); });
        Glass.pressable(head);
        c.addView(head);

        if (!open) return c;

        View div = rowDivider();
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, a.dp(1)));
        dlp.topMargin = a.dp(10);
        dlp.bottomMargin = a.dp(2);
        c.addView(div, dlp);

        Map<String, String> nameOf = new HashMap<>();
        Map<String, String> gradeOf = new LinkedHashMap<>();
        Set<String> registered = new HashSet<>();
        if (grades != null) {
            JSONArray gc = grades.optJSONArray("courses");
            for (int i = 0; gc != null && i < gc.length(); i++) {
                JSONObject g = gc.optJSONObject(i);
                if (g == null) continue;
                String code = g.optString("code");
                String grade = g.optString("grade");
                if (grade.isEmpty()) gradeOf.putIfAbsent(code, grade);
                else gradeOf.put(code, grade);
                if (hasPortalTitle(code, g.optString("name"))) nameOf.put(code, g.optString("name"));
            }
        }
        int courseIndex = 0;
        if (registration != null) {
            JSONArray rc = registration.optJSONArray("courses");
            for (int i = 0; rc != null && i < rc.length(); i++) {
                JSONObject r = rc.optJSONObject(i);
                if (r == null) continue;
                String code = r.optString("code");
                if (hasPortalTitle(code, r.optString("name"))) nameOf.put(code, r.optString("name"));
                registered.add(code);
                if (courseIndex++ > 0) c.addView(rowDivider());
                addSavedCourse(c, code, nameOf.get(code), r.optString("credits"), gradeOf.get(code));
            }
        }
        for (Map.Entry<String, String> entry : gradeOf.entrySet()) {
            String code = entry.getKey();
            if (!registered.contains(code)) {
                if (courseIndex++ > 0) c.addView(rowDivider());
                addSavedCourse(c, code, nameOf.get(code), "", entry.getValue());
            }
        }
        if (marks != null) {
            JSONArray mc = marks.optJSONArray("courses");
            JSONArray exams = marks.optJSONArray("exams");
            for (int i = 0; mc != null && i < mc.length(); i++) {
                String code = mc.optString(i);
                String name = courseName(code, nameOf.get(code));
                TextView h = a.text(code.equals(name) ? code : code + " · " + name, 13, MainActivity.TXT, true);
                h.setPadding(0, a.dp(12), 0, a.dp(2));
                c.addView(h);
                for (int j = 0; exams != null && j < exams.length(); j++) {
                    JSONObject e = exams.optJSONObject(j);
                    JSONObject values = e == null ? null : e.optJSONObject("marks");
                    if (values == null || !values.has(code)) continue;
                    LinearLayout row = new LinearLayout(a);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(a.text(e.optString("name"), 13, MainActivity.DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
                    row.addView(Glass.tnum(a.text(values.optString(code), 13, MainActivity.TXT, true)));
                    c.addView(row, gap(5));
                }
            }
        }
        return c;
    }

    private void addSavedCourse(LinearLayout card, String code, String portalName, String credits, String grade) {
        String name = courseName(code, portalName);
        List<String> details = new ArrayList<>();
        if (!name.equals(code)) details.add(code);
        if (!credits.isEmpty()) details.add(credits + " cr");
        card.addView(aumsCourseRow(name, String.join(" · ", details), grade));
    }

    private View aumsUpdate(boolean any) {
        LinearLayout c = a.card();
        TextView t = a.text("Open Grades, Marks or Registration in AUMS and select a semester to update saved records.",
                13, MainActivity.DIM, false);
        c.addView(t);
        c.addView(button("Update records", false, v -> a.openCampusBrowser(AUMS_ENTRY)), gap(12));
        if (any) {
            TextView del = a.text("Delete saved AUMS records", 13, MainActivity.BAD, true);
            del.setGravity(Gravity.CENTER);
            del.setMinHeight(a.dp(48));
            del.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(2));
            Glass.pressable(del);
            del.setOnClickListener(v -> confirmDelete());
            c.addView(del, gap(4));
        }
        return c;
    }

    private void confirmDelete() {
        GlassDialog.show(a, new AlertDialog.Builder(a)
                .setTitle("Delete AUMS records?")
                .setMessage("The grades, marks and registration saved from AUMS are removed from this phone.")
                .setPositiveButton("Delete", (d, w) -> { AumsStore.clear(a); render(false); })
                .setNegativeButton("Cancel", null));
    }

    private void openInBrowser(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            a.startActivity(Intent.createChooser(i, "Open AUMS"));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, "No browser found", Toast.LENGTH_SHORT).show();
        }
    }

    private void filePass(LinearLayout list) {
        list.addView(header("Passes and leave", null));
        LinearLayout c = a.card();
        TextView h = a.text("File a pass or leave", 16, MainActivity.TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        TextView t = a.text("Passes are submitted through the official form so the warden can trace them.",
                13, MainActivity.DIM, false);
        t.setPadding(0, a.dp(4), 0, 0);
        c.addView(t);
        boolean app = officialInstalled();
        c.addView(button(app ? "Open myAmrita" : "Open portal in browser", false,
                v -> { if (app) a.openOfficial(); else a.openCampusBrowser(PORTAL); }), gap(12));
        list.addView(c);
    }

    // ------------------------------------------------------------------------------------------ class attendance

    private void classAttendance(LinearLayout list) {
        String scope = CampusStore.scope(p);
        String term = p.getString("attendance.term.name", MainActivity.currentTermName());
        if (p.contains("campus_day") || p.contains("campus_monthly")) {
            list.addView(button("Review earlier attendance", false, v -> reviewLegacy(scope, term)));
        }
        List<Map<String, String>> day = CampusStore.records(p.getString("campus_day" + scope, null));
        List<Map<String, String>> monthly = CampusStore.records(p.getString("campus_monthly" + scope, null));
        list.addView(header("Class attendance · " + term, day.isEmpty() ? null : p.getLong("campus_day_time" + scope, 0)));
        if (day.isEmpty() && !p.contains(DAY_MONTH + scope)) {
            list.addView(hint("No day-wise data yet. Open your day-wise or monthly attendance page and tap \u201CUse this page\u201D."));
        } else {
            TreeSet<String> months = new TreeSet<>(Collections.reverseOrder());
            for (Map<String, String> m : day) months.add(m.get("date").substring(0, 7));
            String now = new SimpleDateFormat("yyyy-MM", Locale.ROOT).format(new Date());
            month = AttendanceTerm.preferredMonth(p.getString(DAY_MONTH + scope, null), now);
            months.add(now);
            months.add(month);
            list.addView(monthChips(months));

            List<Map<String, String>> rows = new ArrayList<>();
            for (Map<String, String> m : day) if (m.get("date").startsWith(month)) rows.add(m);
            if (rows.isEmpty()) list.addView(hint("No attendance data available for " + monthName(month) + "."));
            else monthTotals(list, rows);
            TreeMap<String, List<Map<String, String>>> byDay = new TreeMap<>(Collections.reverseOrder());
            for (Map<String, String> m : rows) {
                List<Map<String, String>> l = byDay.get(m.get("date"));
                if (l == null) byDay.put(m.get("date"), l = new ArrayList<>());
                l.add(m);
            }
            for (Map.Entry<String, List<Map<String, String>>> e : byDay.entrySet()) list.addView(dayCard(e.getKey(), e.getValue()));
            if (!rows.isEmpty()) missed(list, rows);
        }
        if (!monthly.isEmpty()) {
            list.addView(header("Monthly totals", p.getLong("campus_monthly_time" + scope, 0)));
            TreeMap<String, List<Map<String, String>>> byMonth = new TreeMap<>(Collections.reverseOrder());
            for (Map<String, String> m : monthly) {
                List<Map<String, String>> l = byMonth.get(m.get("month"));
                if (l == null) byMonth.put(m.get("month"), l = new ArrayList<>());
                l.add(m);
            }
            for (Map.Entry<String, List<Map<String, String>>> e : byMonth.entrySet()) list.addView(monthlyCard(e.getKey(), e.getValue()));
        }
    }

    private void reviewLegacy(String scope, String term) {
        java.util.TreeSet<String> dates = new java.util.TreeSet<>();
        for (Map<String,String> row : CampusStore.records(p.getString("campus_day", null))) {
            String date = row.get("date");
            if (date != null && date.length() >= 7) dates.add(date.substring(0, 7));
        }
        GlassDialog.show(a, new android.app.AlertDialog.Builder(a).setTitle("Earlier attendance")
                .setMessage("Saved before semester tracking. Months: " + android.text.TextUtils.join(", ", dates)
                        + ". Only link these records if they all belong to " + term + ". Existing semester records are kept.")
                .setNegativeButton("Cancel", null).setPositiveButton("Link to semester", (d, w) -> {
                    SharedPreferences.Editor edit = p.edit();
                    for (String key : new String[]{"campus_day", "campus_monthly", DAY_MONTH}) {
                        if (!p.contains(key) || p.contains(key + scope)) continue;
                        edit.putString(key + scope, p.getString(key, null)).remove(key);
                        if (p.contains(key + "_time")) edit.putLong(key + "_time" + scope, p.getLong(key + "_time", 0));
                    }
                    edit.apply();
                    render(false);
                }));
    }

    private View monthChips(Set<String> months) {
        HorizontalScrollView sv = new HorizontalScrollView(a);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        LinearLayout row = new LinearLayout(a);
        row.setClipChildren(false);
        for (String m : months) {
            boolean sel = m.equals(month);
            TextView c = a.text(monthName(m), 13, sel ? MainActivity.ON_SEL : MainActivity.TXT, true);
            c.setGravity(Gravity.CENTER);
            c.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8));
            c.setBackground(sel ? Glass.selected(a, 10, MainActivity.ACCENT) : Glass.surface(a, 10));
            Glass.pressable(c);
            c.setSelected(sel);
            if (sel) c.post(() -> sv.scrollTo(Math.max(0, c.getLeft() - (sv.getWidth() - c.getWidth()) / 2), 0));
            c.setOnClickListener(v -> {
                p.edit().putString(DAY_MONTH + CampusStore.scope(p), m).apply();
                render(false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, a.dp(2), a.dp(8), a.dp(6));
            row.addView(c, lp);
        }
        sv.addView(row);
        return sv;
    }

    private void monthTotals(LinearLayout list, List<Map<String, String>> rows) {
        int pr = 0, ab = 0, od = 0;
        for (Map<String, String> m : rows) {
            String s = m.get("status");
            if ("PRESENT".equals(s)) pr++; else if ("ABSENT".equals(s)) ab++; else if ("OD".equals(s)) od++;
        }
        int counted = pr + ab + od;
        double pct = counted == 0 ? 0 : 100.0 * (pr + od) / counted;
        LinearLayout c = a.card();
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        TextView big = Glass.tnum(a.text("", 28, MainActivity.TXT, true));
        big.setTypeface(Glass.semibold());
        if (pr + od == 0 && ab > 0) { big.setText(String.valueOf(ab)); big.setTextColor(MainActivity.BAD); }
        else Glass.countUp(big, pct, MainActivity.colorFor(pct));
        c.addView(big, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(a.dp(16), 0, 0, 0);
        side.addView(a.text(monthName(month), 15, MainActivity.TXT, true));
        side.addView(Glass.tnum(a.text(pr + od == 0 && ab > 0 ? (ab == 1 ? "class missed" : "classes missed")
                : pr + " present · " + ab + " absent · " + od + " OD", 13, MainActivity.DIM, false)));
        c.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
        list.addView(c);
    }

    private View dayCard(String date, List<Map<String, String>> recs) {
        LinearLayout c = a.card();
        TextView h = a.text(dayName(date), 15, MainActivity.TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        List<Map<String, String>> sorted = new ArrayList<>(recs);
        Collections.sort(sorted, new Comparator<Map<String, String>>() {
            @Override public int compare(Map<String, String> x, Map<String, String> y) {
                return Integer.compare(order(x.get("hour")), order(y.get("hour")));
            }
        });
        for (Map<String, String> m : sorted) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            String course = m.get("course"), hour = m.get("hour");
            String label = course.isEmpty() ? (hour.isEmpty() ? "Class" : "Hour " + hour)
                    : hour.isEmpty() ? course : course + " · hour " + hour;
            TextView t = a.text(label, 14, MainActivity.TXT, false);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(smallPill(statusWord(m.get("status")), statusColor(m.get("status"))));
            c.addView(row, gap(8));
        }
        return c;
    }

    private void missed(LinearLayout list, List<Map<String, String>> rows) {
        TreeMap<String, List<String>> byCourse = new TreeMap<>();
        for (Map<String, String> m : rows) {
            if (!"ABSENT".equals(m.get("status"))) continue;
            String course = m.get("course").isEmpty() ? "Class" : m.get("course");
            List<String> l = byCourse.get(course);
            if (l == null) byCourse.put(course, l = new ArrayList<>());
            String d = shortDate(m.get("date"));
            if (!m.get("hour").isEmpty()) d += " (h" + m.get("hour") + ")";
            l.add(d);
        }
        LinearLayout c = a.card();
        c.addView(a.text("Missed", 15, MainActivity.TXT, true));
        if (byCourse.isEmpty()) {
            TextView t = a.text("No missed classes in " + monthName(month) + ".", 13, MainActivity.DIM, false);
            t.setPadding(0, a.dp(4), 0, 0);
            c.addView(t);
        }
        for (Map.Entry<String, List<String>> e : byCourse.entrySet()) {
            TextView name = a.text(e.getKey() + " · " + e.getValue().size(), 14, MainActivity.TXT, true);
            name.setPadding(0, a.dp(10), 0, 0);
            c.addView(name);
            c.addView(a.text(String.join(", ", e.getValue()), 13, MainActivity.BAD, false));
        }
        list.addView(c);
    }

    private View monthlyCard(String key, List<Map<String, String>> recs) {
        LinearLayout c = a.card();
        c.addView(a.text(monthName(key), 15, MainActivity.TXT, true));
        for (Map<String, String> m : recs) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            String course = m.get("course").isEmpty() ? "All courses" : m.get("course");
            String tot = m.get("total").isEmpty() ? "" : " of " + m.get("total");
            String att = m.get("attended").isEmpty() ? "" : m.get("attended") + tot;
            row.addView(a.text(att.isEmpty() ? course : course + " · " + att, 14, MainActivity.TXT, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            if (!m.get("pct").isEmpty()) {
                double pct = Double.parseDouble(m.get("pct"));
                row.addView(smallPill(String.format(Locale.US, "%.1f%%", pct), MainActivity.colorFor(pct)));
            }
            c.addView(row, gap(8));
        }
        return c;
    }

    // ------------------------------------------------------------------------------------------ hostel

    private void hostel(LinearLayout list) {
        JSONObject h;
        try { h = new JSONObject(p.getString("campus_hostel", "{}")); } catch (Exception e) { h = new JSONObject(); }
        Map<String, String> info = CampusStore.mapOf(h.optJSONObject("info"));
        String homePass = h.optString("homePass", "");
        List<Map<String, String>> att = CampusStore.records(p.getString("campus_hostel_att", null));
        List<Map<String, String>> passes = CampusStore.records(p.getString("campus_passes", null));

        list.addView(header("Hostel and passes", null));
        if (info.isEmpty() && homePass.isEmpty() && att.isEmpty() && passes.isEmpty()) {
            list.addView(hint("No hostel data yet. Open your hostel or pass page in the browser and tap \u201CUse this page\u201D."));
            return;
        }
        if (!info.isEmpty()) {
            LinearLayout c = a.card();
            c.addView(a.text("Hostel", 16, MainActivity.TXT, true));
            for (Map.Entry<String, String> e : info.entrySet()) {
                TextView l = a.text(e.getKey(), 12, MainActivity.DIM, false);
                l.setPadding(0, a.dp(9), 0, 0);
                c.addView(l);
                c.addView(a.text(e.getValue(), 15, MainActivity.TXT, false));
            }
            c.addView(imported(p.getLong("campus_hostel_time", 0)));
            list.addView(c);
        }
        if (!homePass.isEmpty()) {
            LinearLayout c = a.card();
            c.setOrientation(LinearLayout.HORIZONTAL);
            c.setGravity(Gravity.CENTER_VERTICAL);
            TextView big = Glass.tnum(a.text(homePass, 38, MainActivity.TXT, true));
            big.setTypeface(Glass.semibold());
            c.addView(big);
            LinearLayout side = new LinearLayout(a);
            side.setOrientation(LinearLayout.VERTICAL);
            side.setPadding(a.dp(16), 0, 0, 0);
            side.addView(a.text("home passes this month", 15, MainActivity.TXT, true));
            side.addView(imported(p.getLong("campus_hostel_time", 0)));
            c.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
            list.addView(c);
        }
        if (!att.isEmpty()) hostelAttendance(list, att);
        if (!passes.isEmpty()) {
            list.addView(header("Gate and home passes", p.getLong("campus_passes_time", 0)));
            boolean full = all.contains("passes");
            for (int i = 0; i < passes.size() && (full || i < SHOWN); i++) list.addView(passCard(passes.get(i)));
            if (passes.size() > SHOWN) list.addView(toggle("passes", passes.size()));
        }
    }

    private void hostelAttendance(LinearLayout list, List<Map<String, String>> att) {
        String now = new SimpleDateFormat("yyyy-MM", Locale.ROOT).format(new Date());
        TreeSet<String> months = new TreeSet<>(Collections.reverseOrder());
        for (Map<String, String> m : att) months.add(m.get("date").substring(0, 7));
        String mo = months.contains(now) ? now : months.first();
        int pr = 0, ab = 0, lv = 0, ps = 0;
        TreeMap<String, String> odd = new TreeMap<>();
        for (Map<String, String> m : att) {
            if (!m.get("date").startsWith(mo)) continue;
            String s = m.get("status");
            if ("PRESENT".equals(s)) pr++; else if ("ABSENT".equals(s)) ab++; else if ("LEAVE".equals(s)) lv++; else if ("PASS".equals(s)) ps++;
            if (!"PRESENT".equals(s)) odd.put(m.get("date"), s);
        }
        LinearLayout c = a.card();
        c.addView(a.text("Hostel attendance · " + monthName(mo), 16, MainActivity.TXT, true));
        TextView t = Glass.tnum(a.text(pr + " present · " + ab + " absent · " + lv + " leave · " + ps + " pass",
                13, MainActivity.DIM, false));
        t.setPadding(0, a.dp(4), 0, 0);
        c.addView(t);
        for (Map.Entry<String, String> e : odd.entrySet()) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(a.text(shortDate(e.getKey()), 14, MainActivity.TXT, false), new LinearLayout.LayoutParams(0, -2, 1));
            String s = e.getValue();
            row.addView(smallPill(s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT),
                    "ABSENT".equals(s) ? MainActivity.BAD : MainActivity.WARN));
            c.addView(row, gap(8));
        }
        c.addView(imported(p.getLong("campus_hostel_att_time", 0)));
        list.addView(c);
    }

    private View passCard(Map<String, String> m) {
        LinearLayout c = a.card();
        String type = m.get("type").isEmpty() ? "Pass" : m.get("type");
        c.addView(a.text(type, 16, MainActivity.TXT, true));
        String from = m.get("from"), to = m.get("to");
        String when = from.isEmpty() ? to : to.isEmpty() ? from : from + "  →  " + to;
        if (!when.isEmpty()) c.addView(a.text(when, 13, MainActivity.DIM, false));
        if (!m.get("reason").isEmpty()) c.addView(a.text(m.get("reason"), 13, MainActivity.DIM, false));
        String st = m.get("status");
        if (!st.isEmpty()) {
            TextView pill = smallPill(st, passColor(st));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pill.getLayoutParams();
            lp.topMargin = a.dp(8);
            c.addView(pill);
        }
        return c;
    }

    private int passColor(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        if (l.matches(".*(approv|accept|grant|allow|sanction).*")) return MainActivity.GOOD;
        if (l.matches(".*(pending|wait|applied|submit|process|await).*")) return MainActivity.WARN;
        if (l.matches(".*(reject|cancel|declin|denied|disapprov|revok).*")) return MainActivity.BAD;
        return MainActivity.DIM;
    }

    // ------------------------------------------------------------------------------------------ generic pages

    private void generic(LinearLayout list) {
        JSONArray tables;
        try { tables = new JSONArray(p.getString("campus_generic", "[]")); } catch (Exception e) { tables = new JSONArray(); }
        list.addView(header("Other saved pages", null));
        if (tables.length() == 0) {
            list.addView(hint("Any other portal table you save with \u201CUse this page\u201D appears here."));
            return;
        }
        for (int i = 0; i < tables.length(); i++) {
            final JSONObject t = tables.optJSONObject(i);
            if (t == null) continue;
            final String key = t.optString("key");
            boolean isOpen = open.contains(key);
            JSONArray rows = t.optJSONArray("rows");
            int n = rows == null ? 0 : rows.length();
            LinearLayout c = a.card();
            LinearLayout head = new LinearLayout(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout names = new LinearLayout(a);
            names.setOrientation(LinearLayout.VERTICAL);
            String title = t.optString("title", "").isEmpty() ? t.optString("path", "Page") : t.optString("title");
            names.addView(a.text(title, 15, MainActivity.TXT, true));
            names.addView(a.text(n + (n == 1 ? " row" : " rows") + " · imported " + ago(t.optLong("time")), 12, MainActivity.DIM, false));
            head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(new Glass.IconView(a, isOpen ? Glass.IC_CHEVRON_DOWN : Glass.IC_CHEVRON_RIGHT,
                    MainActivity.DIM, 18), new LinearLayout.LayoutParams(a.dp(20), a.dp(20)));
            c.addView(head);
            if (isOpen && rows != null) {
                JSONArray headers = t.optJSONArray("headers");
                boolean full = all.contains(key);
                for (int r = 0; r < n && (full || r < 10); r++) c.addView(genericRow(headers, rows.optJSONArray(r)));
                if (n > 10) {
                    TextView more = a.text(full ? "Show fewer" : "Show all " + n + " rows", 13, MainActivity.ACCENT, true);
                    more.setPadding(0, a.dp(12), 0, 0);
                    more.setOnClickListener(v -> { if (!all.remove(key)) all.add(key); render(false); });
                    c.addView(more);
                }
            }
            Glass.pressable(c);
            c.setOnClickListener(v -> { if (!open.remove(key)) open.add(key); render(false); });
            list.addView(c);
        }
    }

    private View genericRow(JSONArray headers, JSONArray row) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, a.dp(10), 0, 0);
        if (row == null) return r;
        boolean named = headers != null && headers.length() == row.length();
        String first = row.optString(0);
        r.addView(a.text(first.isEmpty() ? "—" : first, 14, MainActivity.TXT, true));
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < row.length(); i++) {
            String v = row.optString(i);
            if (v.isEmpty()) continue;
            if (sb.length() > 0) sb.append(named ? "\n" : " · ");
            sb.append(named && !headers.optString(i).isEmpty() ? headers.optString(i) + ": " : "").append(v);
        }
        if (sb.length() > 0) r.addView(a.text(sb.toString(), 13, MainActivity.DIM, false));
        return r;
    }

    // ------------------------------------------------------------------------------------------ pieces

    private TextView header(String title, Long time) {
        String text = title + (time != null && time > 0 ? " · Imported " + ago(time) : "");
        TextView t = a.text(text, 13, MainActivity.DIM, true);
        t.setTypeface(Glass.semibold());
        t.setPadding(a.dp(4), a.dp(16), 0, a.dp(4));
        return t;
    }

    private TextView hint(String s) {
        TextView t = a.text(s, 13, MainActivity.DIM, false);
        t.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        t.setBackground(Glass.surface(a, Glass.RADIUS_CONTROL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, a.dp(4), 0, a.dp(4));
        t.setLayoutParams(lp);
        return t;
    }

    private TextView imported(long time) {
        TextView t = a.text(time > 0 ? "Imported " + ago(time) : "", 12, MainActivity.TER, false);
        t.setPadding(0, a.dp(10), 0, 0);
        return t;
    }

    private TextView toggle(String key, int n) {
        boolean full = all.contains(key);
        TextView t = a.text(full ? "Show fewer" : "Show all " + n, 13, MainActivity.ACCENT, true);
        t.setPadding(a.dp(4), a.dp(8), 0, a.dp(4));
        t.setOnClickListener(v -> { if (!all.remove(key)) all.add(key); render(false); });
        return t;
    }

    private TextView button(String label, boolean primary, View.OnClickListener l) {
        TextView t = a.action(label, primary);
        t.setOnClickListener(l);
        return t;
    }

    private TextView smallPill(String s, int color) {
        TextView t = Glass.tnum(a.text(s, 12, color, true));
        t.setPadding(a.dp(9), a.dp(4), a.dp(9), a.dp(4));
        t.setBackground(Glass.tag(a, color, Glass.RADIUS_TAG));
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        return t;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(top);
        return lp;
    }

    private boolean officialInstalled() {
        return a.getPackageManager().getLaunchIntentForPackage("com.myamrita.studentportal") != null;
    }

    private static int order(String hour) {
        try { return Integer.parseInt(hour.replaceAll("\\D", "")); } catch (Exception e) { return 99; }
    }

    private static int statusColor(String s) {
        return "PRESENT".equals(s) ? MainActivity.GOOD : "ABSENT".equals(s) ? MainActivity.BAD
                : "OD".equals(s) ? MainActivity.WARN : MainActivity.DIM;
    }

    private static String statusWord(String s) {
        return "PRESENT".equals(s) ? "Present" : "ABSENT".equals(s) ? "Absent" : "OD".equals(s) ? "OD" : "Other";
    }

    private static String monthName(String ym) {
        try {
            return new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(new SimpleDateFormat("yyyy-MM", Locale.ROOT).parse(ym));
        } catch (Exception e) { return ym; }
    }

    private static String dayName(String iso) {
        try {
            return new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso));
        } catch (Exception e) { return iso; }
    }

    private static String shortDate(String iso) {
        try {
            return new SimpleDateFormat("d MMM", Locale.getDefault()).format(new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso));
        } catch (Exception e) { return iso; }
    }

    static String ago(long time) {
        long s = (System.currentTimeMillis() - time) / 1000;
        if (time <= 0) return "";
        if (s < 60) return "just now";
        if (s < 3600) return s / 60 + " min ago";
        if (s < 86400) return s / 3600 + " h ago";
        long d = s / 86400;
        return d + (d == 1 ? " day ago" : " days ago");
    }
}
