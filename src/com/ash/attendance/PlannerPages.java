package com.ash.attendance;

import android.content.Intent;
import android.graphics.Bitmap;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native timetable and manual marks. Portal pages stay one tap away. */
final class PlannerPages {
    private PlannerPages() { }

    static void timetable(MainActivity a) {
        a.planner = 1;
        a.scrollTop();
        a.list.removeAllViews();
        a.setTitle("Timetable");
        a.setStatus("");
        LinearLayout skip = skipCard(a);
        if (skip != null) a.list.addView(skip);
        if (TimetableStore.hasImage(a)) {
            Bitmap image = TimetableStore.image(a, 1600);
            if (image != null) {
                ImageView view = new ImageView(a);
                view.setImageBitmap(image);
                view.setAdjustViewBounds(true);
                view.setContentDescription("Saved timetable image");
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = a.dp(Glass.GAP);
                lp.bottomMargin = a.dp(Glass.GAP);
                a.list.addView(view, lp);
            }
        }
        a.list.addView(a.action(TimetableStore.hasImage(a) ? "Replace photo" : "Upload photo", true));
        ((TextView) a.list.getChildAt(a.list.getChildCount() - 1)).setOnClickListener(v -> a.pickTimetableImage());
        if (TimetableStore.hasImage(a)) {
            TextView clear = a.action("Remove image", false);
            clear.setOnClickListener(v -> { TimetableStore.clearImage(a); timetable(a); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = a.dp(Glass.GAP);
            a.list.addView(clear, lp);
        }

        heading(a, "This week");
        List<SkipAdvice.Slot> slots = TimetableStore.slots(a);
        String last = "";
        for (SkipAdvice.Slot s : slots) {
            if (!s.day.equals(last)) {
                heading(a, s.day);
                last = s.day;
            }
            a.list.addView(a.link(-1, "Period " + s.period + " · " + (s.name.isEmpty() ? s.code : s.name),
                    s.code, v -> editSlot(a, s)));
        }
        TextView add = a.action("Add a period", false);
        add.setOnClickListener(v -> editSlot(a, null));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, -2);
        addLp.topMargin = a.dp(Glass.PAD);
        a.list.addView(add, addLp);
        a.list.addView(a.link(Glass.IC_CLOCK, "Portal timetable", "",
                v -> a.openCampusBrowser(a.timetablePortalUrl())));
    }

    static void marks(MainActivity a) {
        a.planner = 2;
        a.scrollTop();
        a.list.removeAllViews();
        a.setTitle("Marks");
        a.setStatus("");
        JSONArray courses = a.attendanceCourses();
        if (courses.length() == 0) a.list.addView(note(a, "Save attendance first"));
        try {
            for (int i = 0; i < courses.length(); i++) {
                JSONObject c = courses.getJSONObject(i);
                String code = c.getString("code"), name = c.optString("name", code);
                String summary = courseSummary(a, code, name);
                a.list.addView(a.link(-1, name, summary, v -> courseMarks(a, code, name)));
            }
        } catch (Exception ignored) { }
        a.list.addView(a.link(Glass.IC_GRAPH, "Portal marks", "",
                v -> a.openCampusBrowser(a.marksPortalUrl())));
    }

    static void courseMarks(MainActivity a, String code, String name) {
        a.planner = 3;
        a.scrollTop();
        a.list.removeAllViews();
        a.setTitle(code);
        boolean lab = MarksBook.labCourse(code, name);
        JSONObject saved = loadCourse(a, code);
        if (saved != null && saved.has("kind")) lab = "lab".equals(saved.optString("kind"));
        final boolean labKind = lab;
        List<MarksBook.Component> components = MarksBook.fromJson(saved, lab);
        a.setStatus(name);
        TextView swap = a.action(lab ? "Use theory weightage" : "Use lab weightage", false);
        swap.setOnClickListener(v -> {
            saveCourse(a, code, labKind ? "theory" : "lab", MarksBook.defaults(!labKind));
            courseMarks(a, code, name);
        });
        a.list.addView(swap);

        for (int i = 0; i < components.size(); i++) {
            MarksBook.Component c = components.get(i);
            LinearLayout card = a.card();
            card.addView(a.text(c.name + " · weight " + MarksBook.format(c.weight), Glass.LEAD, MainActivity.TXT, true));
            TextView line = a.text("", Glass.CAPTION, MainActivity.DIM, false);
            Runnable refresh = () -> {
                line.setText(c.obtained == null ? ""
                        : MarksBook.format(c.percent()) + "% · " + MarksBook.format(c.converted())
                        + " / " + MarksBook.format(c.weight));
                saveCourse(a, code, labKind ? "lab" : "theory", components);
            };
            card.addView(field(a, "Obtained", c.obtained == null ? "" : MarksBook.format(c.obtained), value -> {
                c.obtained = value;
                refresh.run();
            }));
            card.addView(field(a, "Out of", MarksBook.format(c.max), value -> {
                if (value != null && value > 0) c.max = value;
                refresh.run();
            }));
            refresh.run();
            card.addView(line);
            a.list.addView(card);
        }

        double internal = MarksBook.earned(components, true);
        double internalOf = MarksBook.enteredWeight(components, true);
        double total = MarksBook.earned(components, false);
        LinearLayout sum = a.hero("Internal " + MarksBook.format(internal) + " / 60");
        if (internalOf > 0) sum.addView(a.text(MarksBook.format(internalOf) + " entered", Glass.BODY, MainActivity.ON_SEL, false));
        MarksBook.Component end = components.get(components.size() - 1);
        if (end.obtained != null) {
            TextView all = a.text("Total " + MarksBook.format(total) + " / 100", Glass.LEAD, MainActivity.ON_SEL, true);
            all.setPadding(0, a.dp(Glass.GAP), 0, 0);
            sum.addView(all);
        }
        a.list.addView(sum);
        TextView apply = a.action("Update totals", true);
        apply.setOnClickListener(v -> courseMarks(a, code, name));
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(-1, -2);
        applyLp.topMargin = a.dp(Glass.GAP);
        a.list.addView(apply, applyLp);
        TextView back = a.action("All courses", false);
        back.setOnClickListener(v -> marks(a));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(Glass.GAP);
        a.list.addView(back, lp);
    }

    static LinearLayout skipCard(MainActivity a) {
        List<SkipAdvice.Slot> slots = TimetableStore.slots(a);
        Map<String, SkipAdvice.Course> courses = attendanceMap(a);
        if (slots.isEmpty() || courses.isEmpty()) return null;
        String today = SkipAdvice.dayName(Calendar.getInstance().get(Calendar.DAY_OF_WEEK));
        String next = SkipAdvice.nextDay(today);
        LinearLayout card = a.hero("Skip");
        String text = SkipAdvice.plan(slots, SkipAdvice.copy(courses), today, MainActivity.TARGET)
                + "\n\n" + SkipAdvice.plan(slots, SkipAdvice.copy(courses), next, MainActivity.TARGET);
        TextView body = a.text(text, Glass.BODY, MainActivity.ON_SEL, false);
        body.setPadding(0, a.dp(Glass.GAP), 0, 0);
        card.addView(body);
        return card;
    }

    static Map<String, SkipAdvice.Course> attendanceMap(MainActivity a) {
        Map<String, SkipAdvice.Course> out = new LinkedHashMap<>();
        JSONArray courses = a.attendanceCourses();
        try {
            for (int i = 0; i < courses.length(); i++) {
                JSONObject c = courses.getJSONObject(i);
                out.put(c.getString("code"), new SkipAdvice.Course(c.getString("code"), c.optString("name"),
                        c.getInt("attended"), c.getInt("total")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void editSlot(MainActivity a, SkipAdvice.Slot existing) {
        final String[] day = {existing == null ? SkipAdvice.dayName(java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)) : existing.day};
        final int[] period = {existing == null ? 1 : existing.period};
        final String[] code = {existing == null ? "" : existing.code};
        final String[] name = {existing == null ? "" : existing.name};
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(a.dp(Glass.GUTTER), a.dp(Glass.GAP), a.dp(Glass.GUTTER), 0);
        TextView dayView = choice(a, "Day", day[0]);
        TextView periodView = choice(a, "Period", String.valueOf(period[0]));
        TextView courseView = choice(a, "Course", code[0].isEmpty() ? "Choose a course" : (name[0].isEmpty() ? code[0] : name[0]));
        dayView.setOnClickListener(v -> GlassDialog.show(a, new android.app.AlertDialog.Builder(a)
                .setTitle("Day")
                .setAdapter(GlassDialog.choices(a, SkipAdvice.DAYS, index(day[0])), (d, i) -> {
                    day[0] = SkipAdvice.DAYS[i];
                    dayView.setText("Day · " + day[0]);
                })));
        String[] periods = new String[12];
        for (int i = 0; i < 12; i++) periods[i] = "Period " + (i + 1);
        periodView.setOnClickListener(v -> GlassDialog.show(a, new android.app.AlertDialog.Builder(a)
                .setTitle("Period")
                .setAdapter(GlassDialog.choices(a, periods, period[0] - 1), (d, i) -> {
                    period[0] = i + 1;
                    periodView.setText("Period · " + period[0]);
                })));
        courseView.setOnClickListener(v -> pickCourse(a, code, name, courseView));
        form.addView(dayView); form.addView(periodView); form.addView(courseView);
        GlassDialog.show(a, new android.app.AlertDialog.Builder(a)
                .setTitle(existing == null ? "Add period" : "Edit period")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setNeutralButton(existing == null ? null : "Delete", (d, w) -> {
                    List<SkipAdvice.Slot> slots = new ArrayList<>(TimetableStore.slots(a));
                    slots.removeIf(s -> s.day.equals(existing.day) && s.period == existing.period && s.code.equals(existing.code));
                    TimetableStore.saveSlots(a, slots);
                    timetable(a);
                })
                .setPositiveButton("Save", (d, w) -> {
                    if (code[0].isEmpty()) {
                        a.setStatus("Choose a course");
                        return;
                    }
                    List<SkipAdvice.Slot> slots = new ArrayList<>(TimetableStore.slots(a));
                    if (existing != null) slots.removeIf(s -> s.day.equals(existing.day) && s.period == existing.period && s.code.equals(existing.code));
                    slots.add(new SkipAdvice.Slot(day[0], period[0], code[0], name[0]));
                    slots.sort((x, y) -> {
                        int dday = Integer.compare(index(x.day), index(y.day));
                        return dday != 0 ? dday : Integer.compare(x.period, y.period);
                    });
                    TimetableStore.saveSlots(a, slots);
                    timetable(a);
                }));
    }

    private static void pickCourse(MainActivity a, String[] code, String[] name, TextView courseView) {
        org.json.JSONArray courses = a.attendanceCourses();
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        java.util.ArrayList<String> codes = new java.util.ArrayList<>();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < courses.length(); i++) {
                org.json.JSONObject c = courses.getJSONObject(i);
                codes.add(c.getString("code"));
                names.add(c.optString("name", c.getString("code")));
                labels.add(c.optString("name", c.getString("code")));
            }
        } catch (Exception ignored) { }
        if (labels.isEmpty()) {
            a.setStatus("Save attendance first");
            return;
        }
        int selected = codes.indexOf(code[0]);
        GlassDialog.show(a, new android.app.AlertDialog.Builder(a)
                .setTitle("Course")
                .setAdapter(GlassDialog.choices(a, labels.toArray(new String[0]), selected), (d, i) -> {
                    code[0] = codes.get(i);
                    name[0] = names.get(i);
                    courseView.setText("Course · " + name[0]);
                }));
    }

    private static TextView choice(MainActivity a, String label, String value) {
        TextView t = a.text(label + " · " + value, Glass.LEAD, MainActivity.TXT, true);
        t.setMinHeight(a.dp(Glass.TARGET));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setPadding(0, a.dp(Glass.GAP), 0, a.dp(Glass.GAP));
        Glass.pressable(t);
        return t;
    }

    private static int index(String day) {
        for (int i = 0; i < SkipAdvice.DAYS.length; i++) if (SkipAdvice.DAYS[i].equals(day)) return i;
        return 9;
    }

    private static String courseSummary(MainActivity a, String code, String name) {
        JSONObject saved = loadCourse(a, code);
        boolean lab = saved != null && saved.has("kind") ? "lab".equals(saved.optString("kind")) : MarksBook.labCourse(code, name);
        List<MarksBook.Component> components = MarksBook.fromJson(saved, lab);
        double entered = MarksBook.enteredWeight(components, true);
        if (entered <= 0) return lab ? "Lab" : "Theory";
        return "Internal " + MarksBook.format(MarksBook.earned(components, true)) + " / 60 · entered "
                + MarksBook.format(entered);
    }

    private static JSONObject loadCourse(MainActivity a, String code) {
        try {
            JSONObject all = new JSONObject(AcademicProfile.prefs(a, "marks").getString("courses", "{}"));
            return all.optJSONObject(code);
        } catch (Exception e) { return null; }
    }

    private static void saveCourse(MainActivity a, String code, String kind, List<MarksBook.Component> components) {
        try {
            JSONObject all = new JSONObject(AcademicProfile.prefs(a, "marks").getString("courses", "{}"));
            all.put(code, MarksBook.toJson(kind, components));
            AcademicProfile.prefs(a, "marks").edit().putString("courses", all.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static LinearLayout field(MainActivity a, String label, String value, java.util.function.Consumer<Double> save) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, a.dp(Glass.GAP), 0, 0);
        row.addView(a.text(label, Glass.META, MainActivity.DIM, true));
        EditText input = input(a, label, value);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                String raw = s == null ? "" : s.toString().trim();
                if (raw.isEmpty()) { save.accept(null); return; }
                try { save.accept(Double.parseDouble(raw)); }
                catch (Exception ignored) { }
            }
        });
        row.addView(input);
        return row;
    }

    private static EditText input(MainActivity a, String hint, String value) {
        EditText input = new EditText(a);
        Glass.field(input, hint);
        input.setHint(hint);
        input.setText(value);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = a.dp(Glass.XS);
        input.setLayoutParams(lp);
        return input;
    }

    private static void heading(MainActivity a, String text) {
        TextView t = a.text(text, Glass.SECTION, MainActivity.TXT, true);
        Glass.section(t);
        t.setPadding(0, a.dp(Glass.PAD), 0, a.dp(Glass.XS));
        a.list.addView(t);
    }

    private static TextView note(MainActivity a, String text) {
        TextView t = a.text(text, Glass.BODY, MainActivity.DIM, false);
        t.setPadding(0, a.dp(Glass.XS), 0, a.dp(Glass.GAP));
        return t;
    }
}
