package com.ash.attendance;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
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
    private final ScrollView scroll;
    private final AlertDialog dialog;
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
        scroll.addView(body);
        dialog = new AlertDialog.Builder(a).setTitle("Academics").setView(scroll)
                .setNegativeButton("Close", null).setPositiveButton("Open AUMS", (d, w) ->
                        a.openCampusBrowser(CampusTab.AUMS_ENTRY)).create();
    }

    private void open() {
        load();
        dialog.show();
        GlassDialog.style(a, dialog);
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1,
                Math.round(a.getResources().getDisplayMetrics().heightPixels * .88f));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            back();
        });
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != android.view.KeyEvent.KEYCODE_BACK || selected.isEmpty()) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) back();
            return true;
        });
        if (!direct) home();
    }

    private void back() {
        if (direct || selected.isEmpty()) dialog.dismiss();
        else home();
    }

    private static final class Course {
        final String id, code, group;
        String title = "", grade = "", credits = "", type = "", category = "", enrollment = "";
        String summary = "";
        long saved;
        JSONObject site, attendance;
        String sourceTitle = "";
        final List<String> marks = new ArrayList<>();

        Course(String key, String code, String group) { id = key; this.code = code; this.group = group; }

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
                                score.equals("NP") ? "Not published" : score));
                    }
                }
            }
        }
    }

    private void home() {
        selected = "";
        dialog.setTitle("Academics");
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("Close");
        body.removeAllViews();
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
                if (first) heading("Attendance · " + saved.optString("term"));
                first = false;
                card(row.optString("name"), risk == 3 ? "Below " + MainActivity.TARGET + "%" : "One absence from shortage",
                        () -> { dialog.dismiss(); a.setTab(MainActivity.POS_ATTENDANCE); });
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
        dialog.setTitle("Course Details");
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(direct ? "Close" : "Back");
        body.removeAllViews();
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Glass.iconButton(a, Glass.IC_BACK, TXT, "Back", v -> back()),
                new LinearLayout.LayoutParams(a.dp(Glass.TARGET), a.dp(Glass.TARGET)));
        TextView code = a.text(c.code, Glass.LABEL, ACCENT, true);
        code.setPadding(a.dp(Glass.PAD), 0, 0, 0);
        head.addView(code, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(head);
        heading(c.title);
        if (!c.credits.isEmpty()) body.addView(a.pill(c.credits + " credits", ACCENT));
        note(c.group);
        chips(new String[]{"Attendance", "Course Info", "Resources"}, tab, index -> {
            tab = index;
            coursePage(c);
        });
        if (tab == 0) {
            JSONObject row = c.attendance;
            if (row != null) {
                body.addView(a.attendanceHero("Attendance", row.optInt("attended"), row.optInt("total"),
                        row.optInt("absent"), row.optInt("leave")));
            } else {
                note("Attendance is saved separately by semester. Check the term on Home.");
                action(body, "View attendance", () -> { dialog.dismiss(); a.setTab(POS_ATTENDANCE); });
            }
        } else if (tab == 1) {
            if (c.attendance != null && !c.attendance.optString("faculty").isEmpty())
                note("Faculty · " + c.attendance.optString("faculty"));
            note(join(c.stats(), c.category, c.enrollment.isEmpty() ? "" : "Added to class · " + c.enrollment));
            if (c.saved > 0) note("Updated " + CampusTab.ago(c.saved));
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
        if (tab != 2) action(body, "Verify Title", () -> verify(c));
        scroll.post(() -> scroll.scrollTo(0, 0));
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
        GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Verify Title · " + c.code)
                .setAdapter(GlassDialog.choices(a, labels, checked), (d, i) -> {
                    a.prefs.edit().putString(key, i == 0 ? null : labels[i]).apply();
                    c.title = a.campus.courseName(c.id, c.code, c.sourceTitle);
                    if (a.onHome()) a.showSaved();
                    else if (a.campusMode) a.campus.render(false);
                    coursePage(c);
                }).setNegativeButton("Cancel", null));
    }

    private void chips(String[] names, int current, java.util.function.IntConsumer choose) {
        HorizontalScrollView viewport = new HorizontalScrollView(a);
        LinearLayout row = new LinearLayout(a);
        viewport.addView(row);
        row.setPadding(0, a.dp(Glass.GAP), 0, a.dp(Glass.GAP));
        for (int i = 0; i < names.length; i++) {
            int index = i;
            TextView chip = a.action(names[i], i == current);
            chip.setSelected(i == current);
            chip.setPadding(a.dp(Glass.PAD), 0, a.dp(Glass.PAD), 0);
            chip.setOnClickListener(v -> choose.accept(index));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(a.dp(Glass.XS));
            row.addView(chip, lp);
            if (i == current) viewport.post(() -> viewport.scrollTo(chip.getLeft() - (viewport.getWidth() - chip.getWidth()) / 2, 0));
        }
        body.addView(viewport);
    }

    private void library(Course c) {
        if (c == null) {
            if (selected.isEmpty()) homeScroll = scroll.getScrollY();
            selected = "library";
            dialog.setTitle("Notes & Resources");
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(direct ? "Close" : "Back");
            body.removeAllViews();
        } else {
            if (c.site != null) for (String key : new String[]{"course", "resources", "assignments"}) {
                String url = c.site.optString(key);
                if (StudyRules.allowed(url)) action(body, "Open " + key + " in AUMS", () -> openLink(url));
            }
            String[] options = {"Assignment", "Note", "Resource"};
            action(body, "Add to this course", () -> GlassDialog.show(a, new AlertDialog.Builder(a)
                    .setTitle("Save on this device").setAdapter(GlassDialog.choices(a, options, -1),
                            (d, w) -> edit(c, null, options[w]))));
        }
        chips(new String[]{"All", "Notes", "Slides", "Labs", "Links"}, filter, index -> {
            filter = index;
            if (c == null) library(null); else coursePage(c);
        });
        int count = 0;
        for (AcademicStudy.Item i : items) {
            if (c != null && !i.courseId.equals(c.id) && (c.site != null || !i.code.equals(c.code))) continue;
            if (c == null && "Assignment".equals(i.kind)) continue;
            if (!StudyRules.matchesFilter(filter, i.kind, i.title, i.url)) continue;
            Course owner = courses.get(i.courseId);
            if (owner == null) continue;
            count++;
            boolean file = i.url.startsWith(StudyRules.ORIGIN + "/access/content/group/");
            LinearLayout panel = card(i.title, join(i.code, owner.group,
                    owner.site == null ? "" : owner.type, i.kind, i.local ? "Personal" : "AUMS",
                    i.status, i.due.isEmpty() ? "" : "Due " + i.due, i.detail), null);
            int icon = file ? Glass.IC_FILE : i.url.isEmpty() ? Glass.IC_BOOK : Glass.IC_LINK;
            panel.addView(new Glass.IconView(a, icon, ACCENT), 0, new LinearLayout.LayoutParams(a.dp(Glass.ROOM), a.dp(Glass.ROOM)));
            if (i.local) action(panel, "Edit", () -> edit(owner, i, i.kind));
            if (!i.url.isEmpty()) action(panel, file ? "Download in AUMS" : "Open in AUMS", () -> openLink(i.url));
        }
        if (count == 0) note(filter == 0 ? "No saved materials yet. Open a course in AUMS to save its resources."
                : "No matching items. Choose All to see every saved item.");
        note("Portal entries reflect pages you visited. Downloads require a connection.");
        action(body, "Offline files", () -> OfflineFiles.show(a));
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void openLink(String url) {
        if (!StudyRules.allowed(url)) return;
        dialog.dismiss();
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
        t.setPadding(a.dp(10), a.dp(Glass.PAD), a.dp(10), a.dp(Glass.PAD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(Glass.GAP);
        parent.addView(t, lp);
        return t;
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(a.dp(Glass.GUTTER), a.dp(6), a.dp(Glass.GUTTER), a.dp(Glass.PAD));
        return v;
    }

    private void heading(String s) {
        TextView t = a.text(s, Glass.LEAD, TXT, true);
        Glass.heading(t, Glass.SECTION);
        t.setPadding(0, a.dp(15), 0, a.dp(Glass.XS));
        body.addView(t);
    }

    private void note(String s) {
        TextView t = a.text(s, Glass.LABEL, DIM, false);
        t.setPadding(0, a.dp(3), 0, a.dp(6));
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
        TextView t = a.text(title, Glass.LABEL, ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinimumHeight(a.dp(Glass.TARGET));
        t.setBackground(Glass.surface(a, Glass.RADIUS_CONTROL));
        t.setOnClickListener(v -> click.run());
        Glass.pressable(t);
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
