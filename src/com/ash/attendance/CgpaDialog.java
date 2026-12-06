package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class CgpaDialog {
    private static final int MAX_COURSES = 40;
    // v3 also fills a semester's credits from the newest saved registration when that semester's own registration
    // was never saved, so bumping the key drops the older draft that predates it.
    private static final String DRAFT = "draft_v3";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Semester[] terms = new Semester[3];
    private final TextView result;
    /** Total credits of the newest saved AUMS registration; stand-in for semesters without one. */
    private String assumedCredits = "";

    static void show(Activity activity) { new CgpaDialog(activity).open(); }

    private CgpaDialog(Activity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("cgpa_calculator", Activity.MODE_PRIVATE);
        result = label("", 15);
        result.setTextColor(MainActivity.ACCENT);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        result.setVisibility(View.GONE);
    }

    private void open() {
        LinearLayout content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(8));
        content.addView(label("Enter each semester’s SGPA and graded credits, or add all its graded courses. Include failed courses; omit non-GPA courses. Use expected grades for a projection. Check that the credit totals match your graded credits.", 14));
        assumedCredits = newestRegistrationCredits();
        JSONArray drafts;
        try { drafts = new JSONArray(prefs.getString(DRAFT, "[]")); }
        catch (JSONException e) { drafts = new JSONArray(); }
        for (int i = 0; i < terms.length; i++) {
            JSONObject draft = drafts.optJSONObject(i);
            terms[i] = new Semester(i + 1, draft == null ? fromAums(i + 1) : draft);
            content.addView(terms[i].panel);
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        LinearLayout container = column();
        container.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        result.setPadding(dp(20), dp(8), dp(20), dp(8));
        container.addView(result);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("CGPA calculator · Semesters 1–3").setView(container)
                .setNegativeButton("Close", null).setPositiveButton("Calculate", null).create();
        dialog.setOnDismissListener(d -> saveDraft());
        dialog.show();
        GlassDialog.style(activity, dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(.85f);
            dialog.getWindow().setLayout(-1, Math.round(activity.getResources().getDisplayMetrics().heightPixels * .88f));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { calculate(scroll); saveDraft(); });
    }

    /** Total credits of the most recently saved AUMS registration page, or "" when none was ever saved. */
    private String newestRegistrationCredits() {
        JSONObject sems = AumsStore.load(activity).optJSONObject("sems");
        if (sems == null) return "";
        String best = "";
        long bestAt = Long.MIN_VALUE;
        for (java.util.Iterator<String> keys = sems.keys(); keys.hasNext();) {
            JSONObject sem = sems.optJSONObject(keys.next());
            JSONObject registration = sem == null ? null : sem.optJSONObject("registration");
            if (registration == null) continue;
            String total = registration.optString("totalCredits", "").trim();
            if (!countsTowardGpa(total)) continue;
            long at = sem.optLong("savedAt", 0L);
            if (at >= bestAt) { bestAt = at; best = total; }
        }
        return best;
    }

    private JSONObject fromAums(int number) {
        JSONObject sems = AumsStore.load(activity).optJSONObject("sems");
        JSONObject draft = new JSONObject();
        if (sems == null) return draft;
        for (java.util.Iterator<String> keys = sems.keys(); keys.hasNext();) {
            String key = keys.next();
            JSONObject sem = sems.optJSONObject(key);
            if (sem == null || !sem.optString("label", key).trim().matches("(?i)(?:semester\\s+)?0?" + number)) continue;
            JSONObject grades = sem.optJSONObject("grades"), registration = sem.optJSONObject("registration");
            try {
                boolean hasSgpa = false;
                if (grades != null) {
                    String published = grades.optString("sgpa", "");
                    try {
                        if (CgpaCalculator.gpa(published).signum() > 0) {
                            draft.put("sgpa", published);
                            hasSgpa = true;
                        }
                    } catch (IllegalArgumentException ignored) { }
                }
                if (registration != null) {
                    String registered = registration.optString("totalCredits", "");
                    try {
                        CgpaCalculator.credits(registered);
                        draft.put("credits", registered).put("prefilledCredits", registered);
                    } catch (IllegalArgumentException ignored) { }
                }
                // Typing only the SGPA is enough: without this semester's own registration, weigh it with the
                // newest saved one and say so on the row, so the credit box is never a blank wall.
                if (!draft.has("credits") && hasSgpa && !assumedCredits.isEmpty()) {
                    draft.put("credits", assumedCredits).put("prefilledCredits", assumedCredits)
                            .put("assumedCredits", assumedCredits);
                }
                JSONArray courses = mergedCourses(grades, registration);
                if (courses.length() > 0) {
                    draft.put("courses", courses);
                    // A semester without a published SGPA opens on the course rows: its credits are already
                    // filled, so the user only picks the expected grade instead of retyping every course.
                    draft.put("usingCourses", !hasSgpa);
                }
            } catch (JSONException e) { throw new IllegalStateException(e); }
            return draft;
        }
        return draft;
    }

    /** One row per graded course, merging the saved AUMS grade list with the saved registration credits by code. */
    private JSONArray mergedCourses(JSONObject grades, JSONObject registration) throws JSONException {
        java.util.LinkedHashMap<String, JSONObject> byCode = new java.util.LinkedHashMap<>();
        JSONArray registered = registration == null ? null : registration.optJSONArray("courses");
        if (registered != null) for (int i = 0; i < registered.length(); i++) {
            JSONObject c = registered.optJSONObject(i);
            if (c == null) continue;
            String code = c.optString("code").trim(), credits = c.optString("credits").trim();
            if (code.isEmpty() || !countsTowardGpa(credits)) continue;
            JSONObject row = courseRow(byCode, code);
            row.put("credits", credits);
            String name = c.optString("name").trim();
            if (!name.isEmpty()) row.put("name", name);
        }
        JSONArray graded = grades == null ? null : grades.optJSONArray("courses");
        if (graded != null) for (int i = 0; i < graded.length(); i++) {
            JSONObject c = graded.optJSONObject(i);
            if (c == null) continue;
            String code = c.optString("code").trim(), grade = c.optString("grade").trim();
            if (code.isEmpty() || !validGrade(grade)) continue;
            JSONObject row = courseRow(byCode, code);
            row.put("points", grade);
            String name = c.optString("name").trim();
            if (!name.isEmpty()) row.put("name", name);
        }
        JSONArray out = new JSONArray();
        for (JSONObject row : byCode.values()) {
            if (!row.has("credits")) continue; // a course without credits cannot be weighted
            String code = row.optString("code"), name = row.optString("name").trim();
            out.put(new JSONObject().put("points", row.optString("points"))
                    .put("credits", row.optString("credits"))
                    .put("name", name.isEmpty() ? code : code + " · " + name));
        }
        return out;
    }

    private JSONObject courseRow(java.util.LinkedHashMap<String, JSONObject> byCode, String code) throws JSONException {
        JSONObject row = byCode.get(code);
        if (row == null) {
            row = new JSONObject().put("code", code);
            byCode.put(code, row);
        }
        return row;
    }

    /** True when a saved AUMS credit string is a positive number the calculator can weight. */
    private boolean countsTowardGpa(String raw) {
        try { CgpaCalculator.credits(raw); return true; }
        catch (IllegalArgumentException e) { return false; }
    }

    private boolean validGrade(String raw) {
        try { CgpaCalculator.points(raw); return true; }
        catch (IllegalArgumentException e) { return false; }
    }

    private void calculate(ScrollView scroll) {
        CgpaCalculator.Totals all = new CgpaCalculator.Totals();
        StringBuilder breakdown = new StringBuilder();
        int through = 0;
        boolean gap = false;
        for (Semester term : terms) {
            try {
                CgpaCalculator.Totals totals = term.read();
                if (!totals.hasCredits()) continue;
                if (through != term.number - 1) gap = true;
                through = term.number;
                all.combine(totals);
                if (breakdown.length() > 0) breakdown.append("  •  ");
                breakdown.append("Sem ").append(term.number).append(": ").append(totals.average());
            } catch (IllegalArgumentException e) {
                showResult("Semester " + term.number + ": " + e.getMessage());
                scroll.smoothScrollTo(0, term.panel.getTop());
                return;
            }
        }
        if (!all.hasCredits()) { showResult("Enter at least Semester 1 to calculate."); return; }
        if (gap) { showResult("Fill every semester up to Semester " + through + " for a cumulative estimate.\n" + breakdown); return; }
        showResult("Estimated CGPA through Semester " + through + ": " + all.average() + " / 10\n" + breakdown);
    }

    private void showResult(String message) { result.setText(message); result.setVisibility(View.VISIBLE); }

    private void saveDraft() {
        JSONArray draft = new JSONArray();
        for (Semester term : terms) draft.put(term.save());
        prefs.edit().putString(DRAFT, draft.toString()).apply();
    }

    private final class Semester {
        final int number;
        final LinearLayout panel = column(), direct = column(), course = column(), rows = column();
        final EditText sgpa, credits;
        final String prefilledCredits, assumed;
        final ArrayList<Row> inputs = new ArrayList<>();
        final TextView bySgpa = pill("SGPA"), byCourse = pill("Course grades"), add = pill("Add course");
        boolean usingCourses;

        Semester(int number, JSONObject draft) {
            this.number = number;
            prefilledCredits = draft.optString("prefilledCredits");
            assumed = draft.optString("assumedCredits");
            panel.setPadding(0, dp(16), 0, 0);
            TextView heading = label("Semester " + number, 19);
            heading.setTypeface(Glass.medium());
            panel.addView(heading);
            LinearLayout modes = line();
            weighted(modes, bySgpa, 1);
            weighted(modes, byCourse, 1);
            panel.addView(modes);
            sgpa = entry("SGPA (0–10)", "Semester " + number + " SGPA", true, draft.optString("sgpa"));
            credits = entry("Graded credits", "Semester " + number + " graded credits", true, draft.optString("credits"));
            LinearLayout directRow = line();
            weighted(directRow, sgpa, 1);
            weighted(directRow, credits, 1);
            direct.addView(directRow);
            if (!assumed.isEmpty()) {
                TextView note = label("Credits " + assumed + " assumed from your saved registration. Tap the box to change.", 12);
                note.setTextColor(MainActivity.DIM);
                direct.addView(note);
            }
            panel.addView(direct);
            course.addView(dim("Enter the grade and credits for each course. A+ = 9.5."));
            course.addView(rows);
            course.addView(add);
            panel.addView(course);
            JSONArray stored = draft.optJSONArray("courses");
            if (stored != null) for (int j = 0; j < Math.min(MAX_COURSES, stored.length()); j++) {
                JSONObject item = stored.optJSONObject(j);
                if (item != null) addRow(item.optString("points"), item.optString("credits"), item.optString("name"));
            }
            if (inputs.isEmpty()) addRow("", "", "");
            add.setOnClickListener(v -> { if (inputs.size() < MAX_COURSES) addRow("", "", ""); });
            bySgpa.setOnClickListener(v -> setMode(false));
            byCourse.setOnClickListener(v -> setMode(true));
            bySgpa.setContentDescription("Semester " + number + ": SGPA and credits");
            byCourse.setContentDescription("Semester " + number + ": course grades");
            setMode(draft.optBoolean("usingCourses", number == 3));
        }

        void setMode(boolean byCourses) {
            usingCourses = byCourses;
            direct.setVisibility(byCourses ? View.GONE : View.VISIBLE);
            course.setVisibility(byCourses ? View.VISIBLE : View.GONE);
            // The lit half is the mode you are in; the dim half switches you to the other one.
            stylePill(bySgpa, !byCourses);
            stylePill(byCourse, byCourses);
            result.setVisibility(View.GONE);
        }

        void addRow(String points, String c, String name) {
            Row row = new Row(number, points, c, name);
            inputs.add(row);
            rows.addView(row.block);
            row.remove.setOnClickListener(v -> {
                inputs.remove(row);
                rows.removeView(row.block);
                if (inputs.isEmpty()) addRow("", "", "");
                else renameRows();
                result.setVisibility(View.GONE);
            });
            renameRows();
        }

        void renameRows() {
            for (int i = 0; i < inputs.size(); i++) {
                Row row = inputs.get(i);
                String name = "Semester " + number + ", course " + (i + 1);
                if (!row.name.isEmpty()) name += " (" + row.name + ")";
                row.grade.setContentDescription(name + " grade or points");
                row.credits.setContentDescription(name + " credits");
                row.remove.setContentDescription("Remove " + name);
            }
            boolean room = inputs.size() < MAX_COURSES;
            add.setEnabled(room);
            add.setAlpha(room ? 1f : .4f);
        }

        CgpaCalculator.Totals read() {
            CgpaCalculator.Totals t = new CgpaCalculator.Totals();
            if (!usingCourses) {
                String grade = value(sgpa), c = value(credits);
                if (grade.isEmpty() && (c.isEmpty() || prefilledCredits.equals(c))) return t;
                if (grade.isEmpty() || c.isEmpty()) throw new IllegalArgumentException("Enter both SGPA and graded credits.");
                t.add(CgpaCalculator.gpa(grade), CgpaCalculator.credits(c));
                return t;
            }
            // Credits alone are not a grade: a term that is registered but not graded yet must not block the
            // semesters behind it, so it reads as empty and the CGPA covers the graded terms only.
            if (!anyGrade()) return t;
            for (int i = 0; i < inputs.size(); i++) {
                Row row = inputs.get(i);
                String grade = value(row.grade), c = value(row.credits);
                if (grade.isEmpty() && c.isEmpty()) continue;
                try { t.add(CgpaCalculator.points(grade), CgpaCalculator.credits(c)); }
                catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Course " + (i + 1) + ": " + e.getMessage());
                }
            }
            return t;
        }

        /** True when at least one course row carries a grade. */
        boolean anyGrade() {
            for (Row row : inputs) if (!value(row.grade).isEmpty()) return true;
            return false;
        }

        JSONObject save() {
            JSONObject state = new JSONObject();
            JSONArray courses = new JSONArray();
            try {
                state.put("usingCourses", usingCourses).put("sgpa", value(sgpa)).put("credits", value(credits))
                        .put("prefilledCredits", prefilledCredits).put("assumedCredits", assumed);
                for (Row row : inputs) {
                    courses.put(new JSONObject().put("points", value(row.grade))
                            .put("credits", value(row.credits)).put("name", row.name));
                }
                state.put("courses", courses);
            } catch (JSONException e) { throw new IllegalStateException(e); }
            return state;
        }
    }

    private final class Row {
        final String name;
        final LinearLayout block = column();
        final LinearLayout line = line();
        final TextView caption;
        final EditText grade, credits;
        final TextView remove = pill("×");

        Row(int semester, String g, String c, String name) {
            this.name = name == null ? "" : name.trim();
            grade = entry("Grade or points", "Semester " + semester + " course grade", false, g);
            credits = entry("Credits", "Course credits", true, c);
            if (this.name.isEmpty()) {
                caption = null;
            } else {
                caption = dim(this.name);
                block.addView(caption);
            }
            weighted(line, grade, 2);
            weighted(line, credits, 1);
            remove.setTextSize(18);
            remove.setGravity(Gravity.CENTER);
            line.addView(remove, new LinearLayout.LayoutParams(dp(44), dp(44)));
            block.addView(line);
        }
    }

    private EditText entry(String hint, String name, boolean decimal, String initial) {
        EditText view = new EditText(activity);
        view.setHint(hint);
        view.setContentDescription(name);
        view.setSingleLine(true);
        view.setTextColor(MainActivity.TXT);
        view.setHintTextColor(MainActivity.DIM);
        view.setTextSize(16);
        view.setInputType(decimal ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        view.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(15)});
        view.setText(initial);
        view.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { result.setVisibility(View.GONE); }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        return view;
    }

    private String value(EditText input) { return input.getText().toString().trim(); }
    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(activity); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout line() { return new LinearLayout(activity); }
    private void weighted(LinearLayout parent, View child, int weight) { parent.addView(child, new LinearLayout.LayoutParams(0, -2, weight)); }

    /** A glass segment: the mode buttons, Add course and the row delete key. */
    private TextView pill(String title) {
        TextView v = new TextView(activity);
        v.setText(title);
        v.setTextSize(13);
        v.setTypeface(Glass.medium());
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(44));
        v.setPadding(dp(10), dp(11), dp(10), dp(11));
        stylePill(v, false);
        Glass.pressable(v);
        return v;
    }

    private void stylePill(TextView v, boolean lit) {
        v.setBackground(lit ? Glass.selected(activity, 99, MainActivity.ACCENT) : Glass.surface(activity, 99));
        v.setTextColor(lit ? MainActivity.ON_SEL : MainActivity.DIM);
    }

    private TextView label(String text, int size) {
        TextView v = new TextView(activity);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(MainActivity.TXT);
        return v;
    }

    private TextView dim(String text) {
        TextView v = label(text, 13);
        v.setTextColor(MainActivity.DIM);
        return v;
    }
}
