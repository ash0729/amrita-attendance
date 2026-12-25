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
    static final String ATTENDANCE_PAGE = "https://" + MainActivity.HOST + "/client/class-attendance";
    static final String HOSTEL_PAGE = "https://" + MainActivity.HOST + "/hostel/index";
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
    }

    void show(boolean records) {
        aumsView = records;
        render();
    }

    void render() {
        LinearLayout list = a.list;
        list.removeAllViews();
        a.setTitle(aumsView ? "AUMS" : "Campus Hub");
        String offline = AcademicProfile.online(a) ? "" : "Offline · ";
        a.status.setText(offline + (aumsView ? "Coimbatore · " + AcademicProfile.label(a) : "Student services and saved pages"));
        if (aumsView) aums(list);
        else hub(list);
    }

    void refresh() { a.openCampusBrowser(aumsView ? AUMS_ENTRY : PORTAL); }

    private void hub(LinearLayout list) {
        list.addView(a.heroLink("Open student portal", "Tap “Use this page” in the browser to keep a copy here.",
                v -> a.openCampusBrowser(PORTAL)));
        LinearLayout classes = section(), hostel = section(), pages = section();
        classAttendance(classes);
        hostel(hostel);
        generic(pages);
        boolean savedDays = hasSavedClassAttendance();
        boolean savedHostel = hasSavedHostel();
        tilePair(list, tile("Attendance", Glass.IC_ATTENDANCE, v -> {
                    if (savedDays) jump(classes);
                    else a.openCampusBrowser(ATTENDANCE_PAGE);
                }),
                tile("Hostel & passes", Glass.IC_HOME, v -> {
                    if (savedHostel) jump(hostel);
                    else a.openCampusBrowser(HOSTEL_PAGE);
                }));
        tilePair(list, tile("Timetable", Glass.IC_CLOCK, v -> a.openCampusBrowser(MainActivity.TIMETABLE_URL)),
                tile("Marks", Glass.IC_GRAPH, v -> a.openCampusBrowser(MainActivity.MARKS_URL)));
        tilePair(list, tile("Saved pages", Glass.IC_FILE, v -> jump(pages)),
                tile("Offline files", Glass.IC_DOWNLOAD, v -> OfflineFiles.show(a)));
        tilePair(list, tile("Academics", Glass.IC_BOOK, v -> AcademicDashboard.show(a)),
                tile("Feedback", Glass.IC_FEEDBACK, v -> a.setTab(MainActivity.POS_FEEDBACK)));
        list.addView(classes);
        list.addView(hostel);
        filePass(list);
        list.addView(pages);
    }

    private LinearLayout section() {
        LinearLayout section = new LinearLayout(a);
        section.setOrientation(LinearLayout.VERTICAL);
        return section;
    }

    private void jump(View section) {
        android.graphics.Rect area = new android.graphics.Rect();
        section.getDrawingRect(area);
        a.scroll.offsetDescendantRectToMyCoords(section, area);
        a.scroll.scrollTo(0, area.top);
        section.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    private LinearLayout tile(String label, int icon, View.OnClickListener click) {
        LinearLayout tile = a.card();
        tile.addView(new Glass.IconView(a, icon, MainActivity.ACCENT), new LinearLayout.LayoutParams(a.dp(Glass.TILE_ICON), a.dp(Glass.TILE_ICON)));
        tile.addView(a.text(label, Glass.BODY, MainActivity.TXT, true), gap(Glass.PAD));
        Glass.pressable(tile);
        tile.setOnClickListener(click);
        return tile;
    }

    private void tilePair(LinearLayout list, View first, View second) {
        if (a.getResources().getConfiguration().screenWidthDp / a.getResources().getConfiguration().fontScale < 260) {
            list.addView(first);
            list.addView(second);
            return;
        }
        LinearLayout row = new LinearLayout(a);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.setMarginEnd(a.dp(Glass.GAP));
        row.addView(first, lp);
        row.addView(second, new LinearLayout.LayoutParams(0, -1, 1));
        list.addView(row, gap(Glass.GAP));
    }

    private void aums(LinearLayout list) {
        JSONObject records = AumsStore.load(a);
        list.addView(aumsCgpa(records));
        LinearLayout history = section();
        history.addView(header("Saved records", null));
        aumsRecords(history, records);
        String chosen = p.getString("attendance.term.name", "");
        list.addView(a.link(Glass.IC_ATTENDANCE, chosen.isEmpty() ? "Current Semester" : "Selected Semester",
                chosen.isEmpty() ? "Attendance and semester selection" : AcademicFormat.term(chosen),
                v -> a.setTab(MainActivity.POS_ATTENDANCE)));
        list.addView(a.link(Glass.IC_CLOCK, "Academic History", "Saved registrations and semesters", v -> jump(history)));
        list.addView(a.link(Glass.IC_GRAPH, "Grades & Results", "View saved marks and course details", v -> AcademicDashboard.show(a)));
        list.addView(a.link(Glass.IC_PERSON, "Student profile", AcademicProfile.label(a), v -> AcademicProfile.choose(a)));
        list.addView(a.link(Glass.IC_FILE, "Notes & Resources", "Study materials and personal notes", v -> AcademicDashboard.resources(a)));
        list.addView(button("Open Coimbatore AUMS", true, v -> refresh()), gap(Glass.PAD));
        list.addView(secondaryCompact("Academic dashboard", v -> AcademicDashboard.show(a)), gap(Glass.GAP));
        list.addView(secondaryCompact("Course catalog", v -> showCourseCatalog()), gap(Glass.GAP));
        list.addView(secondaryCompact("External browser", v -> openInBrowser(AUMS_ENTRY)), gap(Glass.GAP));
        list.addView(secondaryCompact("Other campuses", v -> a.openCampusBrowser(AUMS_DIRECTORY)), gap(Glass.GAP));
        list.addView(history);
        if (LoginVault.has(a)) list.addView(forgetLogin());
    }

    private TextView secondaryCompact(String label, View.OnClickListener l) {
        return button(label, false, l);
    }

    private View forgetLogin() {
        LinearLayout c = a.card();
        c.addView(a.text("Saved AUMS sign-in is encrypted on this device and filled when signing in.",
                Glass.CAPTION, MainActivity.DIM, false));
        TextView forget = a.text("Forget saved sign-in", Glass.CAPTION, MainActivity.BAD, true);
        forget.setGravity(Gravity.CENTER);
        forget.setMinHeight(a.dp(Glass.TARGET));
        forget.setPadding(a.dp(Glass.GAP), a.dp(Glass.GAP), a.dp(Glass.GAP), a.dp(Glass.XS));
        Glass.pressable(forget);
        forget.setOnClickListener(v -> confirmForgetLogin());
        c.addView(forget, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private void confirmForgetLogin() {
        GlassDialog.show(a, new AlertDialog.Builder(a)
                .setTitle("Forget AUMS sign-in?")
                .setMessage("The saved username and password are removed from this phone.")
                .setPositiveButton("Forget", (d, w) -> { LoginVault.clear(a); render(); })
                .setNegativeButton("Cancel", null));
    }

    // ------------------------------------------------------------------------------------------ AUMS records

    private void aumsRecords(LinearLayout list, JSONObject root) {
        JSONObject sems = root.optJSONObject("sems");
        List<String> keys = new ArrayList<>();
        if (sems != null) {
            Iterator<String> it = sems.keys();
            while (it.hasNext()) keys.add(it.next());
        }
        Collections.sort(keys, (x, y) -> Integer.compare(order(y), order(x)));
        if (keys.isEmpty()) {
            LinearLayout empty = a.card();
            empty.addView(a.text("No AUMS records saved yet", Glass.BODY, MainActivity.TXT, true));
            TextView sub = a.text("Open Grades, Marks or Registration inside AUMS to save semesters locally.",
                    Glass.CAPTION, MainActivity.DIM, false);
            sub.setPadding(0, a.dp(Glass.XS), 0, 0);
            empty.addView(sub);
            empty.addView(button("Open CGPA calculator", false, v -> CgpaDialog.show(a)), gap(Glass.PAD));
            list.addView(empty);
        } else {
            for (String k : keys) {
                JSONObject sem = sems.optJSONObject(k);
                if (sem != null) list.addView(aumsSemester(k, sem));
            }
        }
        list.addView(aumsUpdate(!keys.isEmpty()));
    }

    private View aumsCgpa(JSONObject root) {
        LinearLayout c = a.hero("Current CGPA");
        String value = root.optString("cgpa", "");
        boolean published = root.optDouble("cgpa", 0) > 0;
        TextView score = Glass.tnum(a.text(published ? value : "No saved result", published ? Glass.NUMBER : Glass.LEAD,
                MainActivity.ON_SEL, true));
        if (published) score.setTypeface(Glass.display(a));
        c.addView(score, gap(Glass.XS));
        long at = root.optLong("cgpaAt", 0);
        if (published && at > 0) c.addView(a.text("Updated " + ago(at), Glass.CAPTION, MainActivity.ON_SEL, false));
        else if (!published) c.addView(a.text("Open Grades in AUMS to save a published result.", Glass.CAPTION, MainActivity.ON_SEL, false));
        TextView calc = button("Estimate CGPA", false, v -> CgpaDialog.show(a));
        calc.setBackground(Glass.paper(a));
        calc.setTextColor(Glass.fill);
        c.addView(calc, gap(Glass.PAD));
        return c;
    }

    private static boolean hasPortalTitle(String code, String title) {
        if (title == null || title.trim().isEmpty() || title.trim().matches("(?i)(?:[–—-]+|n/a|null|unknown|not available)")) return false;
        String normalized = Normalizer.normalize(title, Normalizer.Form.NFKC)
                .replaceAll("[\\s\\u200B-\\u200D\\u2060\\uFEFF]", "").replaceAll("[*#†∗□]+$", "");
        return !code.equalsIgnoreCase(normalized);
    }

    String courseName(String id, String code, String portalName) {
        String choice = p.getString("verified.title." + id, "");
        if (!choice.isEmpty()) return choice;
        return hasPortalTitle(code, portalName) ? portalName.trim() : courseCatalog().optString(code, code);
    }

    String catalogTitle(String code) { return courseCatalog().optString(code); }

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
        content.setPadding(a.dp(Glass.GUTTER), a.dp(Glass.TRACK), a.dp(Glass.GUTTER), a.dp(Glass.GAP));

        EditText search = new EditText(a);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setHint("Search by course code or title");
        search.setTextSize(Glass.BODY);
        search.setTextColor(MainActivity.TXT);
        search.setHintTextColor(MainActivity.DIM);
        search.setBackground(Glass.input(a));
        search.setMinHeight(a.dp(Glass.TARGET));
        search.setPadding(a.dp(Glass.PAD), a.dp(Glass.GAP), a.dp(Glass.PAD), a.dp(Glass.GAP));
        content.addView(search);

        TextView status = a.text("", Glass.META, MainActivity.DIM, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status, gap(Glass.GAP));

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
        d.setLayoutParams(new LinearLayout.LayoutParams(-1, 1));
        return d;
    }

    private View aumsCourseRow(String name, String details, String grade) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, a.dp(Glass.GAP), 0, a.dp(Glass.GAP));

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(a.text(name, Glass.LABEL, MainActivity.TXT, true));
        if (!details.isEmpty()) {
            TextView det = Glass.tnum(a.text(details, Glass.META, MainActivity.DIM, false));
            det.setPadding(0, a.dp(Glass.RULE), 0, 0);
            left.addView(det);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        if (grade != null && !grade.isEmpty()) {
            int col = "F".equalsIgnoreCase(grade) || "FA".equalsIgnoreCase(grade)
                    ? MainActivity.BAD : MainActivity.ACCENT;
            TextView badge = a.text(grade, Glass.META, col, true);
            badge.setTypeface(Glass.semibold());
            badge.setPadding(a.dp(Glass.GAP), a.dp(Glass.XS), a.dp(Glass.GAP), a.dp(Glass.XS));
            badge.setBackground(Glass.tag(a, col, Glass.RADIUS_TAG));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.setMarginStart(a.dp(Glass.GAP));
            row.addView(badge, bp);
        }
        return row;
    }

    private View aumsSemester(String key, JSONObject sem) {
        String label = AcademicFormat.term(sem.optString("label", key));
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
        TextView title = a.text("Semester " + label, Glass.LEAD, MainActivity.TXT, true);
        title.setTypeface(Glass.semibold());
        info.addView(title);

        List<String> facts = new ArrayList<>();
        if (grades != null && !grades.isNull("sgpa")) facts.add("SGPA " + grades.optString("sgpa"));
        if (registration != null && !registration.isNull("totalCredits")) facts.add(registration.optString("totalCredits") + " credits");
        if (!facts.isEmpty()) {
            TextView t = Glass.tnum(a.text(String.join(" · ", facts), Glass.CAPTION, MainActivity.DIM, false));
            t.setPadding(0, a.dp(Glass.RULE), 0, 0);
            info.addView(t);
        }
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        Glass.IconView chev = new Glass.IconView(a, open ? Glass.IC_CHEVRON_DOWN : Glass.IC_CHEVRON_RIGHT,
                MainActivity.ACCENT, 18);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(a.dp(Glass.ICON), a.dp(Glass.ICON));
        cp.setMarginStart(a.dp(Glass.GAP));
        head.addView(chev, cp);
        head.setContentDescription("Semester " + label + ", " + String.join(", ", facts) + (open ? ", collapse" : ", expand"));
        head.setOnClickListener(v -> { if (!openSems.remove(key)) openSems.add(key); render(); });
        Glass.pressable(head);
        c.addView(head);

        if (!open) return c;

        View div = rowDivider();
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, 1);
        dlp.topMargin = a.dp(Glass.GAP);
        dlp.bottomMargin = a.dp(Glass.RULE);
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
                addSavedCourse(c, key, code, nameOf.get(code), r.optString("credits"), gradeOf.get(code));
            }
        }
        for (Map.Entry<String, String> entry : gradeOf.entrySet()) {
            String code = entry.getKey();
            if (!registered.contains(code)) {
                if (courseIndex++ > 0) c.addView(rowDivider());
                addSavedCourse(c, key, code, nameOf.get(code), "", entry.getValue());
            }
        }
        if (marks != null) {
            JSONArray mc = marks.optJSONArray("courses");
            JSONArray exams = marks.optJSONArray("exams");
            for (int i = 0; mc != null && i < mc.length(); i++) {
                String code = mc.optString(i);
                String name = courseName("semester:" + key + ":" + code, code, nameOf.get(code));
                TextView h = a.text(code.equals(name) ? code : code + " · " + name, Glass.CAPTION, MainActivity.TXT, true);
                h.setPadding(0, a.dp(Glass.PAD), 0, a.dp(Glass.RULE));
                c.addView(h);
                for (int j = 0; exams != null && j < exams.length(); j++) {
                    JSONObject e = exams.optJSONObject(j);
                    JSONObject values = e == null ? null : e.optJSONObject("marks");
                    if (values == null || !values.has(code)) continue;
                    LinearLayout row = new LinearLayout(a);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(a.text(e.optString("name"), Glass.CAPTION, MainActivity.DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
                    row.addView(Glass.tnum(a.text(values.optString(code), Glass.CAPTION, MainActivity.TXT, true)));
                    c.addView(row, gap(Glass.XS));
                }
            }
        }
        return c;
    }

    private void addSavedCourse(LinearLayout card, String key, String code, String portalName, String credits, String grade) {
        String name = courseName("semester:" + key + ":" + code, code, portalName);
        List<String> details = new ArrayList<>();
        if (!name.equals(code)) details.add(code);
        if (!credits.isEmpty()) details.add(credits + " cr");
        View row = aumsCourseRow(name, String.join(" · ", details), grade);
        row.setOnClickListener(v -> AcademicDashboard.showRecord(a, "semester:" + key + ":" + code));
        Glass.pressable(row);
        card.addView(row);
    }

    private View aumsUpdate(boolean any) {
        LinearLayout c = a.card();
        TextView t = a.text("Open Grades, Marks or Registration in AUMS and select a semester to update saved records.",
                Glass.CAPTION, MainActivity.DIM, false);
        c.addView(t);
        c.addView(button("Update records", false, v -> a.openCampusBrowser(AUMS_ENTRY)), gap(Glass.PAD));
        if (any) {
            TextView del = a.text("Delete saved AUMS records", Glass.CAPTION, MainActivity.BAD, true);
            del.setGravity(Gravity.CENTER);
            del.setMinHeight(a.dp(Glass.TARGET));
            del.setPadding(a.dp(Glass.GAP), a.dp(Glass.GAP), a.dp(Glass.GAP), a.dp(Glass.RULE));
            Glass.pressable(del);
            del.setOnClickListener(v -> confirmDelete());
            c.addView(del, gap(Glass.XS));
        }
        return c;
    }

    private void confirmDelete() {
        GlassDialog.show(a, new AlertDialog.Builder(a)
                .setTitle("Delete AUMS records?")
                .setMessage("The grades, marks and registration saved from AUMS are removed from this phone.")
                .setPositiveButton("Delete", (d, w) -> { AumsStore.clear(a); render(); })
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
        TextView h = a.text("File a pass or leave", Glass.LEAD, MainActivity.TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        TextView t = a.text("Passes are submitted through the official form so the warden can trace them.",
                Glass.CAPTION, MainActivity.DIM, false);
        t.setPadding(0, a.dp(Glass.XS), 0, 0);
        c.addView(t);
        boolean app = officialInstalled();
        c.addView(button(app ? "Open myAmrita" : "Open portal in browser", false,
                v -> { if (app) a.openOfficial(); else a.openCampusBrowser(PORTAL); }), gap(Glass.PAD));
        list.addView(c);
    }

    // ------------------------------------------------------------------------------------------ class attendance

    private boolean hasSavedClassAttendance() {
        String scope = CampusStore.scope(p);
        return !CampusStore.records(p.getString("campus_day" + scope, null)).isEmpty()
                || !CampusStore.records(p.getString("campus_monthly" + scope, null)).isEmpty()
                || p.contains(DAY_MONTH + scope);
    }

    private boolean hasSavedHostel() {
        try {
            JSONObject h = new JSONObject(p.getString("campus_hostel", "{}"));
            if (h.optJSONObject("info") != null && h.optJSONObject("info").length() > 0) return true;
            if (!h.optString("homePass", "").isEmpty()) return true;
        } catch (Exception ignored) { }
        return !CampusStore.records(p.getString("campus_hostel_att", null)).isEmpty()
                || !CampusStore.records(p.getString("campus_passes", null)).isEmpty();
    }

    private void classAttendance(LinearLayout list) {
        String scope = CampusStore.scope(p);
        String term = AcademicFormat.term(p.getString("attendance.term.name", MainActivity.currentTermName()));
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
                    render();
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
            TextView c = a.chip(monthName(m), sel);
            if (sel) c.post(() -> sv.scrollTo(Math.max(0, c.getLeft() - (sv.getWidth() - c.getWidth()) / 2), 0));
            c.setOnClickListener(v -> {
                p.edit().putString(DAY_MONTH + CampusStore.scope(p), m).apply();
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, a.dp(Glass.RULE), a.dp(Glass.GAP), a.dp(Glass.TRACK));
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
        TextView big = Glass.tnum(a.text("", Glass.HERO, MainActivity.TXT, true));
        big.setTypeface(Glass.semibold());
        if (pr + od == 0 && ab > 0) { big.setText(String.valueOf(ab)); big.setTextColor(MainActivity.BAD); }
        else Glass.countUp(big, pct, MainActivity.colorFor(pct));
        c.addView(big, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout side = new LinearLayout(a);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(a.dp(Glass.INSET), 0, 0, 0);
        side.addView(a.text(monthName(month), Glass.BODY, MainActivity.TXT, true));
        side.addView(Glass.tnum(a.text(pr + od == 0 && ab > 0 ? (ab == 1 ? "class missed" : "classes missed")
                : pr + " present · " + ab + " absent · " + od + " OD", Glass.CAPTION, MainActivity.DIM, false)));
        if (Glass.narrow(a)) {
            c.setOrientation(LinearLayout.VERTICAL);
            side.setPadding(0, a.dp(Glass.GAP), 0, 0);
            c.addView(side);
        } else c.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
        list.addView(c);
    }

    private View dayCard(String date, List<Map<String, String>> recs) {
        LinearLayout c = a.card();
        TextView h = a.text(dayName(date), Glass.BODY, MainActivity.TXT, true);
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
            TextView t = a.text(label, Glass.LABEL, MainActivity.TXT, false);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(smallPill(statusWord(m.get("status")), statusColor(m.get("status"))));
            c.addView(row, gap(Glass.GAP));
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
        c.addView(a.text("Missed", Glass.BODY, MainActivity.TXT, true));
        if (byCourse.isEmpty()) {
            TextView t = a.text("No missed classes in " + monthName(month) + ".", Glass.CAPTION, MainActivity.DIM, false);
            t.setPadding(0, a.dp(Glass.XS), 0, 0);
            c.addView(t);
        }
        for (Map.Entry<String, List<String>> e : byCourse.entrySet()) {
            TextView name = a.text(e.getKey() + " · " + e.getValue().size(), Glass.LABEL, MainActivity.TXT, true);
            name.setPadding(0, a.dp(Glass.GAP), 0, 0);
            c.addView(name);
            c.addView(a.text(String.join(", ", e.getValue()), Glass.CAPTION, MainActivity.BAD, false));
        }
        list.addView(c);
    }

    private View monthlyCard(String key, List<Map<String, String>> recs) {
        LinearLayout c = a.card();
        c.addView(a.text(monthName(key), Glass.BODY, MainActivity.TXT, true));
        for (Map<String, String> m : recs) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            String course = m.get("course").isEmpty() ? "All courses" : m.get("course");
            String tot = m.get("total").isEmpty() ? "" : " of " + m.get("total");
            String att = m.get("attended").isEmpty() ? "" : m.get("attended") + tot;
            row.addView(a.text(att.isEmpty() ? course : course + " · " + att, Glass.LABEL, MainActivity.TXT, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            if (!m.get("pct").isEmpty()) {
                double pct = Double.parseDouble(m.get("pct"));
                row.addView(smallPill(AcademicFormat.percent(pct), MainActivity.colorFor(pct)));
            }
            c.addView(row, gap(Glass.GAP));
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
            c.addView(a.text("Hostel", Glass.LEAD, MainActivity.TXT, true));
            for (Map.Entry<String, String> e : info.entrySet()) {
                TextView l = a.text(e.getKey(), Glass.META, MainActivity.DIM, false);
                l.setPadding(0, a.dp(Glass.GAP), 0, 0);
                c.addView(l);
                c.addView(a.text(e.getValue(), Glass.BODY, MainActivity.TXT, false));
            }
            c.addView(imported(p.getLong("campus_hostel_time", 0)));
            list.addView(c);
        }
        if (!homePass.isEmpty()) {
            LinearLayout c = a.card();
            c.setOrientation(LinearLayout.HORIZONTAL);
            c.setGravity(Gravity.CENTER_VERTICAL);
            TextView big = Glass.tnum(a.text(homePass, Glass.NUMBER, MainActivity.TXT, true));
            big.setTypeface(Glass.semibold());
            c.addView(big);
            LinearLayout side = new LinearLayout(a);
            side.setOrientation(LinearLayout.VERTICAL);
            side.setPadding(a.dp(Glass.INSET), 0, 0, 0);
            side.addView(a.text("home passes this month", Glass.BODY, MainActivity.TXT, true));
            side.addView(imported(p.getLong("campus_hostel_time", 0)));
            if (Glass.narrow(a)) {
                c.setOrientation(LinearLayout.VERTICAL);
                side.setPadding(0, a.dp(Glass.GAP), 0, 0);
                c.addView(side);
            } else c.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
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
        c.addView(a.text("Hostel attendance · " + monthName(mo), Glass.LEAD, MainActivity.TXT, true));
        TextView t = Glass.tnum(a.text(pr + " present · " + ab + " absent · " + lv + " leave · " + ps + " pass",
                Glass.CAPTION, MainActivity.DIM, false));
        t.setPadding(0, a.dp(Glass.XS), 0, 0);
        c.addView(t);
        for (Map.Entry<String, String> e : odd.entrySet()) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(a.text(shortDate(e.getKey()), Glass.LABEL, MainActivity.TXT, false), new LinearLayout.LayoutParams(0, -2, 1));
            String s = e.getValue();
            row.addView(smallPill(s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT),
                    "ABSENT".equals(s) ? MainActivity.BAD : MainActivity.WARN));
            c.addView(row, gap(Glass.GAP));
        }
        c.addView(imported(p.getLong("campus_hostel_att_time", 0)));
        list.addView(c);
    }

    private View passCard(Map<String, String> m) {
        LinearLayout c = a.card();
        String type = m.get("type").isEmpty() ? "Pass" : m.get("type");
        c.addView(a.text(type, Glass.LEAD, MainActivity.TXT, true));
        String from = m.get("from"), to = m.get("to");
        String when = from.isEmpty() ? to : to.isEmpty() ? from : from + "  →  " + to;
        if (!when.isEmpty()) c.addView(a.text(when, Glass.CAPTION, MainActivity.DIM, false));
        if (!m.get("reason").isEmpty()) c.addView(a.text(m.get("reason"), Glass.CAPTION, MainActivity.DIM, false));
        String st = m.get("status");
        if (!st.isEmpty()) {
            TextView pill = smallPill(st, passColor(st));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pill.getLayoutParams();
            lp.topMargin = a.dp(Glass.GAP);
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
            names.addView(a.text(title, Glass.BODY, MainActivity.TXT, true));
            names.addView(a.text(n + (n == 1 ? " row" : " rows") + " · imported " + ago(t.optLong("time")), Glass.META, MainActivity.DIM, false));
            head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(new Glass.IconView(a, isOpen ? Glass.IC_CHEVRON_DOWN : Glass.IC_CHEVRON_RIGHT,
                    MainActivity.DIM, 18), new LinearLayout.LayoutParams(a.dp(Glass.ICON), a.dp(Glass.ICON)));
            c.addView(head);
            if (isOpen && rows != null) {
                JSONArray headers = t.optJSONArray("headers");
                boolean full = all.contains(key);
                for (int r = 0; r < n && (full || r < 10); r++) c.addView(genericRow(headers, rows.optJSONArray(r)));
                if (n > 10) {
                    TextView more = a.text(full ? "Show fewer" : "Show all " + n + " rows", Glass.CAPTION, MainActivity.ACCENT, true);
                    more.setPadding(0, a.dp(Glass.PAD), 0, 0);
                    Glass.pressable(more);
                    more.setOnClickListener(v -> { if (!all.remove(key)) all.add(key); render(); });
                    c.addView(more);
                }
            }
            Glass.pressable(c);
            c.setOnClickListener(v -> { if (!open.remove(key)) open.add(key); render(); });
            list.addView(c);
        }
    }

    private View genericRow(JSONArray headers, JSONArray row) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, a.dp(Glass.GAP), 0, 0);
        if (row == null) return r;
        boolean named = headers != null && headers.length() == row.length();
        String first = row.optString(0);
        r.addView(a.text(first.isEmpty() ? "—" : first, Glass.LABEL, MainActivity.TXT, true));
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < row.length(); i++) {
            String v = row.optString(i);
            if (v.isEmpty()) continue;
            if (sb.length() > 0) sb.append(named ? "\n" : " · ");
            sb.append(named && !headers.optString(i).isEmpty() ? headers.optString(i) + ": " : "").append(v);
        }
        if (sb.length() > 0) r.addView(a.text(sb.toString(), Glass.CAPTION, MainActivity.DIM, false));
        return r;
    }

    // ------------------------------------------------------------------------------------------ pieces

    private TextView header(String title, Long time) {
        String text = title + (time != null && time > 0 ? " · Imported " + ago(time) : "");
        TextView t = a.text(text, Glass.CAPTION, MainActivity.DIM, true);
        Glass.section(t);
        t.setTextColor(MainActivity.TXT);
        t.setPadding(a.dp(Glass.XS), a.dp(Glass.INSET), 0, a.dp(Glass.XS));
        return t;
    }

    private TextView hint(String s) {
        TextView t = a.text(s, Glass.CAPTION, MainActivity.DIM, false);
        t.setPadding(a.dp(Glass.PAD), a.dp(Glass.PAD), a.dp(Glass.PAD), a.dp(Glass.PAD));
        t.setBackground(Glass.surface(a, Glass.RADIUS_CONTROL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, a.dp(Glass.XS), 0, a.dp(Glass.XS));
        t.setLayoutParams(lp);
        return t;
    }

    private TextView imported(long time) {
        TextView t = a.text(time > 0 ? "Imported " + ago(time) : "", Glass.META, MainActivity.TER, false);
        t.setPadding(0, a.dp(Glass.GAP), 0, 0);
        return t;
    }

    private TextView toggle(String key, int n) {
        boolean full = all.contains(key);
        TextView t = a.text(full ? "Show fewer" : "Show all " + n, Glass.CAPTION, MainActivity.ACCENT, true);
        t.setPadding(a.dp(Glass.XS), a.dp(Glass.GAP), 0, a.dp(Glass.XS));
        Glass.pressable(t);
        t.setOnClickListener(v -> { if (!all.remove(key)) all.add(key); render(); });
        return t;
    }

    private TextView button(String label, boolean primary, View.OnClickListener l) {
        TextView t = a.action(label, primary);
        t.setOnClickListener(l);
        return t;
    }

    private TextView smallPill(String s, int color) {
        TextView t = Glass.tnum(a.text(s, Glass.META, color, true));
        t.setPadding(a.dp(Glass.GAP), a.dp(Glass.XS), a.dp(Glass.GAP), a.dp(Glass.XS));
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
