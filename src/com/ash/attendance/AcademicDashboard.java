package com.ash.attendance;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ash.attendance.MainActivity.*;

/** Native offline view. A registration ID and a Sakai site ID are independent identities, even for the same code. */
final class AcademicDashboard {
    private final MainActivity a;
    private final Map<String, Course> courses = new LinkedHashMap<>();
    private final LinearLayout body;
    final ScrollView scroll;
    private List<AcademicStudy.Item> items;
    private String selected = "";
    private int homeScroll;
    private boolean allDue;

    static void show(MainActivity a) { new AcademicDashboard(a).open(); }
    private boolean direct;
    private int tab, filter;

    static void showRecord(MainActivity a, String id) {
        AcademicDashboard dashboard = new AcademicDashboard(a);
        dashboard.direct = true;
        dashboard.open();
        Course course = dashboard.courses.get(id);
        if (course == null) dashboard.home();
        else dashboard.detail(course);
    }

    static void resources(MainActivity a) {
        AcademicDashboard dashboard = new AcademicDashboard(a);
        dashboard.direct = true;
        dashboard.open();
        dashboard.library(null);
    }

    static void showAttendance(MainActivity a, JSONObject row, String term) {
        AcademicDashboard dashboard = new AcademicDashboard(a);
        dashboard.direct = true;
        dashboard.open();
        String code = row.optString("code");
        Course course = new Course("attendance:" + term + ":" + code, code, term);
        course.attendance = row;
        course.sourceTitle = row.optString("name");
        course.title = a.campus.courseName(course.id, code, course.sourceTitle);
        dashboard.courses.put(course.id, course);
        dashboard.detail(course);
    }
    static void showItem(MainActivity a, String id) {
        AcademicDashboard dashboard = new AcademicDashboard(a);
        dashboard.open();
        for (AcademicStudy.Item item : dashboard.items) {
            Course course = dashboard.courses.get(item.courseId);
            if (id.equals(item.id) && course != null) { dashboard.detail(course); return; }
        }
    }

    private AcademicDashboard(MainActivity activity) {
        a = activity;
        body = column();
        scroll = new ScrollView(a);
        Glass.Column column = new Glass.Column(a, Glass.PAGE_WIDTH);
        column.addView(body);
        scroll.addView(column);
        scroll.setVerticalScrollBarEnabled(false);
    }

    private void open() {
        load();
        a.showDashboard(this);
        if (!direct) home();
    }

    // The browser may have saved records, sites or files while this page was covered.
    void reload() {
        int offset = scroll.getScrollY();
        Course current = courses.get(selected);
        load();
        if (current != null && current.attendance != null) courses.put(current.id, current);
        if ("library".equals(selected)) library(null);
        else if (courses.containsKey(selected)) coursePage(courses.get(selected));
        else home();
        scroll.post(() -> scroll.scrollTo(0, offset));
    }

    void back() {
        if (direct || selected.isEmpty()) a.showDashboard(null);
        else home();
    }

    private void page(String title, Course course) {
        body.removeAllViews();
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        View back = Glass.iconButton(a, Glass.IC_BACK, TXT, "Back", v -> back());
        back.setBackground(null);
        bar.addView(back, new LinearLayout.LayoutParams(a.dp(Glass.TARGET), a.dp(Glass.TARGET)));
        TextView label = a.text(course == null ? title : course.code, Glass.LEAD, ACCENT, true);
        if (course == null) {
            Glass.heading(label, Glass.PAGE_TITLE);
            label.setTextColor(TXT);
        }
        bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(bar);
        if (course != null) {
            if (!course.credits.isEmpty()) {
                TextView credits = a.pill(course.credits + " credits", ACCENT, 0);
                int space = pageWidth() - a.dp(Glass.TARGET + Glass.GAP);
                credits.measure(0, 0);
                label.measure(0, 0);
                (label.getMeasuredWidth() + credits.getMeasuredWidth() > space ? body : bar).addView(credits);
            }
            TextView name = a.text(title, Glass.DISPLAY, TXT, true);
            Glass.heading(name, Glass.narrow(a) ? Glass.PAGE_TITLE : Glass.DISPLAY);
            body.addView(name);
            note(course.group);
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) scroll.setAccessibilityPaneTitle(title);
        Glass.enter(body);
    }

    private void portal(Course c) {
        String url = c == null || c.site == null ? "" : c.site.optString("course");
        body.addView(a.link(Glass.IC_LINK, "Open in AUMS", "", v ->
                a.openCampusBrowser(StudyRules.allowed(url) ? url : CampusTab.AUMS_ENTRY)));
    }

    private static final class Course {
        final String id, code, group;
        String title = "", grade = "", credits = "", type = "", category = "", enrollment = "";
        String summary = "";
        long saved;
        JSONObject site, attendance;
        String sourceTitle = "";
        final List<String> marks = new ArrayList<>();

        Course(String key, String code, String group) { id = key; this.code = code; this.group = AcademicFormat.term(group); }

        String stats() {
            return join(code, credits.isEmpty() ? "" : credits + " credits",
                    grade.isEmpty() ? "" : "Grade " + grade, type);
        }
    }

    private void load() {
        courses.clear();
        items = AcademicStudy.items(a);
        JSONObject semesters = AumsStore.load(a).optJSONObject("sems");
        List<String> ids = new ArrayList<>();
        if (semesters != null) {
            for (Iterator<String> it = semesters.keys(); it.hasNext();) {
                String id = it.next();
                if (AumsRecords.validSemValue(id) && semesters.optJSONObject(id) != null) ids.add(id);
            }
            ids.sort(Comparator.comparingInt((String k) -> semesters.optJSONObject(k).optInt("label", 0))
                    .reversed().thenComparing(Comparator.reverseOrder()));
            for (String id : ids) loadSemester(id, semesters.optJSONObject(id));
        }
        for (JSONObject site : AcademicStudy.sites(a)) {
            String id = "site:" + site.optString("site"), code = site.optString("code");
            Course c = new Course(id, code, join("Course sites", site.optString("term")));
            c.site = site;
            c.type = join(site.optString("section"), "Site " + site.optString("site"));
            c.saved = site.optLong("savedAt");
            courses.put(id, c);
        }
        // A deleted portal snapshot must not make the user's notes inaccessible.
        for (AcademicStudy.Item i : items) if (!courses.containsKey(i.courseId))
            courses.put(i.courseId, new Course(i.courseId, i.code, "Saved work"));
        for (Course c : courses.values()) {
            c.sourceTitle = c.title;
            c.title = a.campus.courseName(c.id, c.code, c.sourceTitle);
        }
    }

    private void loadSemester(String id, JSONObject sem) {
        JSONObject grades = sem.optJSONObject("grades"), reg = sem.optJSONObject("registration");
        String group = "Semester " + sem.optString("label", id);
        String sgpa = grades == null ? "" : grades.optString("sgpa");
        String total = reg == null ? "" : reg.optString("totalCredits");
        String summary = join(sgpa.isEmpty() ? "" : "SGPA " + sgpa, total.isEmpty() ? "" : total + " registered credits");
        for (String kind : new String[]{"registration", "grades", "marks"}) {
            JSONObject data = sem.optJSONObject(kind);
            JSONArray rows = data == null ? null : data.optJSONArray("courses");
            if (rows == null) continue;
            for (int n = 0; n < rows.length(); n++) {
                JSONObject r = rows.optJSONObject(n);
                String code = r == null ? rows.optString(n) : r.optString("code");
                if (!AumsRecords.validCode(code)) continue;
                String key = "semester:" + id + ":" + code;
                Course c = courses.computeIfAbsent(key, k -> new Course(k, code, group));
                c.saved = sem.optLong("savedAt");
                c.summary = summary;
                if (r != null) {
                    if (c.title.isEmpty() || c.title.equals(code)) c.title = r.optString("name");
                    if (c.type.isEmpty()) c.type = r.optString("type");
                    if ("grades".equals(kind)) c.grade = r.optString("grade");
                    else {
                        c.credits = r.optString("credits");
                        c.category = r.optString("category");
                        c.enrollment = r.optString("addToClass");
                    }
                } else {
                    JSONArray exams = data.optJSONArray("exams");
                    if (exams == null) continue;
                    for (int e = 0; e < exams.length(); e++) {
                        JSONObject exam = exams.optJSONObject(e);
                        JSONObject scores = exam == null ? null : exam.optJSONObject("marks");
                        if (scores == null || !scores.has(code)) continue;
                        String score = scores.optString(code);
                        c.marks.add(join(exam.optString("name"), exam.optString("type"), exam.optString("period"),
                                score.equals("NP") ? "Not published" : AcademicFormat.mark(score)));
                    }
                }
            }
        }
    }

    private void home() {
        selected = "";
        page("Academics", null);
        LinearLayout overview = a.hero("Upcoming & overdue");
        overview.addView(a.text(AcademicProfile.online(a) ? "Saved on this phone · open AUMS to refresh"
                : "Offline · saved on this phone", Glass.CAPTION, ON_SEL, false));
        body.addView(overview);
        int count = 0;
        for (AcademicStudy.Item i : items) {
            if (i.dueAt <= 0 || StudyRules.complete(i.status)) continue;
            if (++count > 4 && !allDue) continue;
            card(i.title, join(i.code, i.dueAt < System.currentTimeMillis() ? "Overdue" : "Due",
                    i.due + " IST", i.status), () -> detail(courses.get(i.courseId)));
        }
        overview.addView(a.text(count == 0 ? "No pending deadlines with a saved date and time."
                : count + (count == 1 ? " deadline" : " deadlines"), Glass.LEAD, ON_SEL, true));
        if (count > 4) action(body, allDue ? "Show fewer" : "Show all " + count, () -> { allDue = !allDue; home(); });
        List<AcademicStudy.Item> recent = new ArrayList<>(items);
        recent.removeIf(item -> "Assignment".equals(item.kind));
        recent.sort(Comparator.comparingLong((AcademicStudy.Item item) -> item.savedAt).reversed());
        if (!recent.isEmpty()) heading("Recent notes and resources");
        for (int i = 0; i < Math.min(4, recent.size()); i++) {
            AcademicStudy.Item item = recent.get(i);
            card(item.title, join(item.code, item.kind), () -> detail(courses.get(item.courseId)));
        }
        action(body, "Notes & Resources", () -> { filter = 0; library(null); });
        action(body, "Offline files", () -> OfflineFiles.show(a));
        attendance();
        if (courses.isEmpty()) {
            heading("Save your courses");
            note("Open AUMS and visit Registration, Grades, Marks or your course sites. Saved details are available here offline.");
        } else {
            String previous = "";
            for (Course c : courses.values()) {
                if (!previous.equals(c.group)) {
                    heading(c.group);
                    if (!c.summary.isEmpty()) note(c.summary);
                    previous = c.group;
                }
                card(c.title, c.stats(), () -> detail(c));
            }
        }
        portal(null);
        scroll.post(() -> scroll.scrollTo(0, homeScroll));
    }

    private void attendance() {
        String term = a.prefs.getString("attendance.term.id", "");
        String key = term.isEmpty() ? "data" : "attendance.data." + term;
        String json = a.prefs.getString(key, null);
        if (json == null) return;
        try {
            JSONObject saved = new JSONObject(json);
            if (term.isEmpty() ? !MainActivity.currentTermName().equals(saved.optString("term").trim())
                    : !term.equals(AttendanceRefresh.selectedTermId(saved))) return;
            JSONArray rows = MainActivity.parse(saved.getJSONArray("rows"));
            boolean first = true;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                int risk = AlertRules.risk(row.getInt("attended"), row.getInt("total"), MainActivity.TARGET);
                if (risk == 0) continue;
                if (first) heading("Attendance · " + AcademicFormat.term(saved.optString("term")));
                first = false;
                card(row.optString("name"), risk == 3 ? "Below " + AcademicFormat.percent(MainActivity.TARGET) : "One absence from shortage",
                        () -> a.setTab(POS_ATTENDANCE));
            }
        } catch (Exception malformed) { note("Could not read saved attendance."); }
    }

    private void detail(Course c) {
        tab = c.attendance == null ? 1 : 0;
        filter = 0;
        coursePage(c);
    }

    private void coursePage(Course c) {
        if (selected.isEmpty()) homeScroll = scroll.getScrollY();
        selected = c.id;
        page(c.title, c);
        tabs(c);
        if (tab == 0) {
            JSONObject row = c.attendance;
            if (row != null) {
                body.addView(a.attendanceHero("Attendance", row.optInt("attended"), row.optInt("total"),
                        row.optInt("absent"), row.optInt("leave")));
            } else {
                note("Attendance is saved separately by semester. Check the term on Home.");
                action(body, "View attendance", () -> a.setTab(POS_ATTENDANCE));
            }
        } else if (tab == 1) {
            LinearLayout info = a.card();
            fact(info, "Source", c.attendance != null ? "Class attendance" : c.site != null ? "AUMS course site"
                    : c.id.startsWith("semester:") ? "AUMS records" : "Saved work");
            if (c.attendance != null) fact(info, "Faculty", c.attendance.optString("faculty"));
            fact(info, "Course type", c.type);
            fact(info, "Category", c.category);
            fact(info, "Added to class", c.enrollment);
            fact(info, "Grade", c.grade);
            if (c.saved > 0) fact(info, "Updated", CampusTab.ago(c.saved));
            body.addView(info);
            if (!c.marks.isEmpty()) {
                heading("Exam marks");
                for (String mark : c.marks) note(mark);
            }
            for (Course other : courses.values()) {
                if (other == c || !other.code.equals(c.code)) continue;
                card(other.group, other.stats(), () -> detail(other));
            }
        } else {
            library(c);
        }
        if (tab != 2) {
            body.addView(a.link(Glass.IC_BOOK, "Verify Title", c.title, v -> verify(c)));
        }
        if (tab == 0) {
            int shown = 0;
            for (AcademicStudy.Item item : items) {
                if (!item.courseId.equals(c.id) || "Assignment".equals(item.kind)) continue;
                if (shown++ == 0) heading("Saved materials");
                resourceRow(c, item, false);
                if (shown == 2) break;
            }
        }
        portal(c);
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void fact(LinearLayout panel, String label, String value) {
        if (value.isEmpty()) return;
        TextView key = a.text(label, Glass.CAPTION, DIM, false);
        if (panel.getChildCount() > 0) key.setPadding(0, a.dp(Glass.PAD), 0, 0);
        panel.addView(key);
        panel.addView(a.text(value, Glass.LEAD, TXT, true));
    }

    private void verify(Course c) {
        String key = "verified.title." + c.id;
        java.util.LinkedHashSet<String> choices = new java.util.LinkedHashSet<>();
        choices.add("Use original title");
        for (Course source : courses.values()) {
            if (source.code.equals(c.code) && !source.sourceTitle.trim().isEmpty()
                    && !source.sourceTitle.equals(c.code)) choices.add(source.sourceTitle);
        }
        String catalog = a.campus.catalogTitle(c.code);
        if (!catalog.isEmpty()) choices.add(catalog);
        try (var input = a.getAssets().open("geckoview-feedback/course-title-choices.json");
             var reader = new java.io.BufferedReader(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder json = new StringBuilder();
            for (String line; (line = reader.readLine()) != null;) json.append(line);
            JSONArray titles = new JSONObject(json.toString()).optJSONArray(c.code);
            for (int i = 0; titles != null && i < titles.length(); i++) choices.add(titles.getString(i));
        } catch (java.io.IOException | org.json.JSONException ignored) { /* Keep portal and catalog options. */ }
        String saved = a.prefs.getString(key, "");
        if (!saved.isEmpty()) choices.add(saved);
        String[] labels = choices.toArray(new String[0]);
        int checked = saved.isEmpty() ? 0 : java.util.Arrays.asList(labels).indexOf(saved);
        GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Verify Title")
                .setAdapter(GlassDialog.choices(a, labels, checked), (d, i) -> {
                    a.prefs.edit().putString(key, i == 0 ? null : labels[i]).apply();
                    c.title = a.campus.courseName(c.id, c.code, c.sourceTitle);
                    if (a.onHome()) a.showSaved();
                    else if (a.campusMode) a.campus.render();
                    coursePage(c);
                }).setNegativeButton("Cancel", null));
    }

    private int pageWidth() {
        return a.dp(Math.min(Glass.PAGE_WIDTH, a.getResources().getConfiguration().screenWidthDp) - 2 * Glass.GUTTER);
    }

    private void tabs(Course c) {
        LinearLayout row = new LinearLayout(a);
        boolean stack = pageWidth() < a.dp(260) * a.getResources().getConfiguration().fontScale;
        if (stack) row.setOrientation(LinearLayout.VERTICAL);
        String[] labels = {"Attendance", "Course Info", "Resources"};
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            TextView item = a.text(labels[i], Glass.LABEL, i == tab ? ACCENT : DIM, true);
            item.setGravity(Gravity.CENTER);
            item.setPadding(a.dp(Glass.XS), 0, a.dp(Glass.XS), 0);
            item.setSelected(i == tab);
            item.setOnClickListener(v -> {
                if (index != tab) {
                    tab = index;
                    coursePage(c);
                }
            });
            Glass.pressable(item);
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.addView(item, new LinearLayout.LayoutParams(-1, -2));
            View line = new View(a);
            line.setBackgroundColor(i == tab ? ACCENT : Glass.palette.edge());
            cell.addView(line, new LinearLayout.LayoutParams(-1, a.dp(Glass.RULE)));
            row.addView(cell, stack ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = a.dp(Glass.PAD);
        body.addView(row, lp);
    }

    private void chips(String[] names, int current, java.util.function.IntConsumer choose) {
        LinearLayout row = null;
        int remaining = 0;
        for (int i = 0; i < names.length; i++) {
            int index = i;
            TextView chip = a.chip(names[i], i == current);
            chip.setOnClickListener(v -> { if (index != current) choose.accept(index); });
            chip.measure(0, 0);
            int gap = a.dp(Glass.XS);
            if (row == null || remaining < gap + chip.getMeasuredWidth()) {
                row = new LinearLayout(a);
                row.setPadding(0, gap, 0, gap);
                body.addView(row);
                remaining = pageWidth();
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (row.getChildCount() > 0) lp.setMarginStart(gap);
            row.addView(chip, lp);
            remaining -= lp.getMarginStart() + chip.getMeasuredWidth();
        }
    }

    private void library(Course c) {
        if (c == null) {
            if (selected.isEmpty()) homeScroll = scroll.getScrollY();
            selected = "library";
            page("Notes & Resources", null);
        } else {
            if (c.site != null) for (String key : new String[]{"resources", "assignments"}) {
                String url = c.site.optString(key);
                if (StudyRules.allowed(url)) action(body, "Open " + key + " in AUMS", () -> openLink(url));
            }
        }
        List<AcademicStudy.Item> available = new ArrayList<>();
        for (AcademicStudy.Item item : items) {
            if (c != null && !item.courseId.equals(c.id) && (c.site != null || !item.code.equals(c.code))) continue;
            if (c == null && "Assignment".equals(item.kind)) continue;
            if (courses.containsKey(item.courseId)) available.add(item);
        }
        if (available.isEmpty()) {
            note(c == null ? "No saved materials yet. Open a course in AUMS to save its resources."
                    : "Nothing saved for this course yet. Add a note, assignment or resource on this device.");
        }
        if (c != null) {
            String[] options = {"Assignment", "Note", "Resource"};
            action(body, "Add to this course", () -> GlassDialog.show(a, new AlertDialog.Builder(a)
                    .setTitle("Save on this device").setAdapter(GlassDialog.choices(a, options, -1),
                            (d, w) -> edit(c, null, options[w]))));
        }
        if (!available.isEmpty()) {
            chips(new String[]{"All", "Notes", "Slides", "Labs", "Links"}, filter, index -> {
                filter = index;
                if (c == null) library(null); else coursePage(c);
            });
            int count = 0;
            for (AcademicStudy.Item item : available) {
                if (!StudyRules.matchesFilter(filter, item.kind, item.title, item.url)) continue;
                Course owner = courses.get(item.courseId);
                resourceRow(owner, item, c == null || owner != c);
                count++;
            }
            if (count == 0) note("No matching items. Choose All to see every saved item.");
        }
        note("Portal entries reflect pages you visited. Downloads require a connection.");
        action(body, "Offline files", () -> OfflineFiles.show(a));
        if (c == null) portal(null);
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void resourceRow(Course owner, AcademicStudy.Item item, boolean showSource) {
        boolean file = item.url.startsWith(StudyRules.ORIGIN + "/access/content/group/");
        boolean linked = !item.url.isEmpty();
        int icon = file ? Glass.IC_FILE : linked ? Glass.IC_LINK
                : "Assignment".equals(item.kind) ? Glass.IC_CLOCK : Glass.IC_BOOK;
        String kind = item.kind;
        if (file) {
            String extension = item.url.substring(item.url.lastIndexOf('.') + 1);
            if (extension.matches("[A-Za-z0-9]{1,8}")) kind = extension.toUpperCase(java.util.Locale.ROOT);
        }
        LinearLayout row = a.card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(Glass.INSET), a.dp(Glass.GAP), a.dp(Glass.GAP), a.dp(Glass.GAP));
        row.addView(new Glass.IconView(a, icon, ACCENT), new LinearLayout.LayoutParams(a.dp(Glass.ROOM), a.dp(Glass.ROOM)));
        LinearLayout copy = new LinearLayout(a);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(a.dp(Glass.PAD), a.dp(Glass.XS), a.dp(Glass.GAP), a.dp(Glass.XS));
        copy.addView(a.text(item.title, Glass.LEAD, TXT, true));
        String due = item.due.isEmpty() ? "" : "Due " + item.due;
        copy.addView(a.text(join(kind, showSource ? item.code : "", item.status, due), Glass.CAPTION, DIM, false));
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        Runnable inspect = () -> {
            String source = join(item.code, owner.group, owner.site == null ? "" : owner.type,
                    item.local ? "Personal" : "AUMS", item.status, due);
            AlertDialog.Builder info = new AlertDialog.Builder(a).setTitle(item.title)
                    .setMessage(item.detail.isEmpty() ? source : source + "\n\n" + item.detail)
                    .setNegativeButton("Close", null);
            if (item.local) info.setNeutralButton("Edit", (d, w) -> edit(owner, item, item.kind));
            if (linked) info.setPositiveButton(file ? "Download" : "Open", (d, w) -> openLink(item.url));
            GlassDialog.show(a, info);
        };
        row.setOnClickListener(v -> inspect.run());
        if (item.local) row.setOnLongClickListener(v -> {
            edit(owner, item, item.kind);
            return true;
        });
        Glass.pressable(row);
        String action = file ? "Download " : "Open ";
        row.addView(Glass.iconButton(a, file ? Glass.IC_DOWNLOAD : linked ? Glass.IC_LINK : Glass.IC_CHEVRON_RIGHT,
                ACCENT, action + item.title, v -> {
                    if (linked) openLink(item.url);
                    else inspect.run();
                }), new LinearLayout.LayoutParams(a.dp(Glass.TARGET), a.dp(Glass.TARGET)));
        body.addView(row);
    }

    private void openLink(String url) {
        if (!StudyRules.allowed(url)) return;
        a.openCampusBrowser(url);
    }

    private void refreshLibrary(Course owner) {
        filter = 0;
        if ("library".equals(selected)) library(null);
        else coursePage(courses.getOrDefault(selected, owner));
    }

    private void edit(Course c, AcademicStudy.Item old, String kind) {
        LinearLayout fields = column();
        EditText title = field(fields, "Title", old == null ? "" : old.title, 160);
        EditText detail = field(fields, "Notes", old == null ? "" : old.detail, 5000);
        detail.setSingleLine(false);
        detail.setMinLines(3);
        boolean assignment = kind.equals("Assignment");
        EditText due = assignment ? field(fields, "Due in IST · YYYY-MM-DD HH:mm", old == null ? "" : old.due, 32) : null;
        EditText link = kind.equals("Resource") ? field(fields, "AUMS file or course URL", old == null ? "" : old.url, 1600) : null;
        CheckBox done = new CheckBox(a);
        if (assignment) {
            done.setText("Done on this device");
            done.setTextColor(TXT);
            done.setMinHeight(a.dp(Glass.TARGET));
            done.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            done.setChecked(old != null && StudyRules.complete(old.status));
            fields.addView(done);
        }
        ScrollView view = new ScrollView(a);
        view.addView(fields);
        AlertDialog.Builder builder = new AlertDialog.Builder(a).setTitle(kind).setView(view)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null);
        if (old != null) builder.setNeutralButton("Delete", null);
        AlertDialog editor = GlassDialog.show(a, builder);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = value(title), when = value(due), url = value(link);
            if (name.isEmpty()) { title.setError("Enter a title"); return; }
            if (!when.isEmpty() && StudyRules.deadline(when) <= 0) { due.setError("Use YYYY-MM-DD HH:mm in IST"); return; }
            if (!url.isEmpty() && !StudyRules.allowed(url)) { link.setError("Use a direct AUMS course or file URL without query parameters"); return; }
            if (AcademicStudy.saveLocal(a, old, c.id, c.code, kind, name, value(detail), when, url, done.isChecked())) {
                editor.dismiss();
                items = AcademicStudy.items(a);
                refreshLibrary(c);
            } else title.setError("Couldn’t save this entry");
        });
        if (old != null) editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Delete this entry?")
                        .setNegativeButton("Cancel", null).setPositiveButton("Delete", (d, which) -> {
                            if (!AcademicStudy.delete(a, old)) { title.setError("Could not delete this entry"); return; }
                            editor.dismiss();
                            items = AcademicStudy.items(a);
                            refreshLibrary(c);
                        })));
    }

    private EditText field(LinearLayout parent, String label, String value, int limit) {
        EditText t = new EditText(a);
        t.setInputType(InputType.TYPE_CLASS_TEXT);
        t.setSingleLine(true);
        t.setMinHeight(a.dp(Glass.TARGET));
        t.setContentDescription(label);
        t.setTextColor(TXT);
        t.setHintTextColor(DIM);
        t.setTextSize(Glass.BODY);
        t.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        t.setHint(label);
        t.setText(value);
        t.setBackground(Glass.input(a));
        t.setPadding(a.dp(Glass.GAP), a.dp(Glass.PAD), a.dp(Glass.GAP), a.dp(Glass.PAD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(Glass.GAP);
        parent.addView(t, lp);
        return t;
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(a.dp(Glass.GUTTER), a.dp(Glass.TRACK), a.dp(Glass.GUTTER), a.dp(Glass.PAD));
        return v;
    }

    private void heading(String s) {
        TextView t = a.text(s, Glass.LEAD, TXT, true);
        Glass.section(t);
        t.setPadding(0, a.dp(Glass.INSET), 0, a.dp(Glass.XS));
        body.addView(t);
    }

    private void note(String s) {
        TextView t = a.text(s, Glass.LABEL, DIM, false);
        t.setPadding(0, a.dp(Glass.XS), 0, a.dp(Glass.TRACK));
        body.addView(t);
    }

    private LinearLayout card(String title, String text, Runnable click) {
        LinearLayout panel = a.card();
        panel.addView(a.text(title, Glass.BODY, click == null ? TXT : ACCENT, true));
        TextView sub = a.text(text, Glass.CAPTION, DIM, false);
        sub.setPadding(0, a.dp(Glass.XS), 0, 0);
        panel.addView(sub);
        if (click != null) {
            panel.setOnClickListener(v -> click.run());
            Glass.pressable(panel);
        }
        body.addView(panel);
        return panel;
    }

    private void action(LinearLayout parent, String title, Runnable click) {
        TextView t = a.action(title, false);
        t.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(Glass.GAP);
        parent.addView(t, lp);
    }

    private static String value(EditText t) { return t == null ? "" : t.getText().toString().trim(); }

    private static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String s : parts) if (s != null && !s.isEmpty()) {
            if (out.length() > 0) out.append(" · ");
            out.append(s);
        }
        return out.toString();
    }
}
