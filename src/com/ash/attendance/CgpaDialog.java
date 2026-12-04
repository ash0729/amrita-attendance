package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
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
    private static final String DRAFT = "draft_v1";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Semester[] terms = new Semester[3];
    private final TextView result;

    static void show(Activity activity) { new CgpaDialog(activity).open(); }

    private CgpaDialog(Activity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("cgpa_calculator", Activity.MODE_PRIVATE);
        result = label("", 16);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        result.setVisibility(View.GONE);
    }

    private void open() {
        LinearLayout content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(8));
        content.addView(label("Enter each semester’s SGPA and graded credits, or add all its graded courses. Include failed courses; omit non-GPA courses. Use expected grades for a projection. Check that the credit totals match your graded credits.", 14));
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
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(-1, Math.round(activity.getResources().getDisplayMetrics().heightPixels * .88f));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { calculate(scroll); saveDraft(); });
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
                if (grades != null) {
                    String published = grades.optString("sgpa", "");
                    try {
                        if (CgpaCalculator.gpa(published).signum() > 0) draft.put("sgpa", published);
                    } catch (IllegalArgumentException ignored) { }
                }
                if (registration != null) {
                    String registered = registration.optString("totalCredits", "");
                    try {
                        CgpaCalculator.credits(registered);
                        draft.put("credits", registered).put("prefilledCredits", registered);
                    } catch (IllegalArgumentException ignored) { }
                }
            } catch (JSONException e) { throw new IllegalStateException(e); }
            return draft;
        }
        return draft;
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
        final String prefilledCredits;
        final ArrayList<Row> inputs = new ArrayList<>();
        final Button bySgpa = button("SGPA"), byCourse = button("Course grades"), add = button("Add course");
        boolean usingCourses;

        Semester(int number, JSONObject draft) {
            this.number = number;
            prefilledCredits = draft.optString("prefilledCredits");
            panel.setPadding(0, dp(16), 0, 0);
            TextView heading = label("Semester " + number, 19);
            heading.setTypeface(null, android.graphics.Typeface.BOLD);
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
            panel.addView(direct);
            course.addView(label("Enter the grade and credits for each course. A+ = 9.5.", 13));
            course.addView(rows);
            course.addView(add);
            panel.addView(course);
            JSONArray stored = draft.optJSONArray("courses");
            if (stored != null) for (int j = 0; j < Math.min(MAX_COURSES, stored.length()); j++) {
                JSONObject item = stored.optJSONObject(j);
                if (item != null) addRow(item.optString("points"), item.optString("credits"));
            }
            if (inputs.isEmpty()) addRow("", "");
            add.setOnClickListener(v -> { if (inputs.size() < MAX_COURSES) addRow("", ""); });
            bySgpa.setOnClickListener(v -> setMode(false));
            byCourse.setOnClickListener(v -> setMode(true));
            setMode(draft.optBoolean("usingCourses", number == 3));
        }

        void setMode(boolean byCourses) {
            usingCourses = byCourses;
            direct.setVisibility(byCourses ? View.GONE : View.VISIBLE);
            course.setVisibility(byCourses ? View.VISIBLE : View.GONE);
            bySgpa.setEnabled(byCourses);
            byCourse.setEnabled(!byCourses);
            result.setVisibility(View.GONE);
        }

        void addRow(String points, String c) {
            Row row = new Row(number, points, c);
            inputs.add(row);
            rows.addView(row.line);
            row.remove.setOnClickListener(v -> {
                inputs.remove(row);
                rows.removeView(row.line);
                if (inputs.isEmpty()) addRow("", "");
                else renameRows();
                result.setVisibility(View.GONE);
            });
            renameRows();
        }

        void renameRows() {
            for (int i = 0; i < inputs.size(); i++) {
                Row row = inputs.get(i);
                String name = "Semester " + number + ", course " + (i + 1);
                row.grade.setContentDescription(name + " grade or points");
                row.credits.setContentDescription(name + " credits");
                row.remove.setContentDescription("Remove " + name);
            }
            add.setEnabled(inputs.size() < MAX_COURSES);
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

        JSONObject save() {
            JSONObject state = new JSONObject();
            JSONArray courses = new JSONArray();
            try {
                state.put("usingCourses", usingCourses).put("sgpa", value(sgpa)).put("credits", value(credits))
                        .put("prefilledCredits", prefilledCredits);
                for (Row row : inputs) {
                    courses.put(new JSONObject().put("points", value(row.grade)).put("credits", value(row.credits)));
                }
                state.put("courses", courses);
            } catch (JSONException e) { throw new IllegalStateException(e); }
            return state;
        }
    }

    private final class Row {
        final LinearLayout line = line();
        final EditText grade, credits;
        final Button remove = button("×");

        Row(int semester, String g, String c) {
            grade = entry("Grade or points", "Semester " + semester + " course grade", false, g);
            credits = entry("Credits", "Course credits", true, c);
            weighted(line, grade, 2);
            weighted(line, credits, 1);
            remove.setMinWidth(dp(48));
            remove.setMinimumWidth(dp(48));
            line.addView(remove, new LinearLayout.LayoutParams(dp(48), -2));
        }
    }

    private EditText entry(String hint, String name, boolean decimal, String initial) {
        EditText view = new EditText(activity);
        view.setHint(hint);
        view.setContentDescription(name);
        view.setSingleLine(true);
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
    private Button button(String title) { Button v = new Button(activity); v.setText(title); return v; }
    private TextView label(String text, int size) { TextView v = new TextView(activity); v.setText(text); v.setTextSize(size); return v; }
}
