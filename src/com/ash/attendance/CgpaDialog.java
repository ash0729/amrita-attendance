package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class CgpaDialog {
    private static final int MAX_COURSES = 40;
    private static final String DRAFT = "draft_v3";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Semester[] terms = new Semester[3];
    private final TextView result;
    private String assumedCredits = "";

    static void show(Activity activity) { new CgpaDialog(activity).open(); }

    private CgpaDialog(Activity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("cgpa_calculator", Activity.MODE_PRIVATE);
        result = Glass.tnum(label("", 14));
        result.setTypeface(Glass.semibold());
        result.setTextColor(MainActivity.ACCENT);
        result.setBackground(Glass.tag(activity, MainActivity.ACCENT, 12));
        result.setPadding(dp(14), dp(10), dp(14), dp(10));
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        result.setVisibility(View.GONE);
    }

    private void open() {
        LinearLayout content = column();
        content.setPadding(dp(18), dp(6), dp(18), dp(10));
        TextView intro = dim("Enter SGPA and graded credits, or switch a semester to course grades.");
        intro.setPadding(0, 0, 0, dp(8));
        content.addView(intro);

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
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);

        LinearLayout container = column();
        container.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(dp(18), dp(6), dp(18), dp(4));
        container.addView(result, rlp);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("CGPA calculator").setView(container)
                .setNegativeButton("Close", null).setPositiveButton("Calculate", null).create();
        dialog.setOnDismissListener(d -> saveDraft());
        dialog.show();
        GlassDialog.style(activity, dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(.75f);
            dialog.getWindow().setLayout(-1, Math.round(activity.getResources().getDisplayMetrics().heightPixels * .86f));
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
                if (!draft.has("credits") && hasSgpa && !assumedCredits.isEmpty()) {
                    draft.put("credits", assumedCredits).put("prefilledCredits", assumedCredits)
                            .put("assumedCredits", assumedCredits);
                }
                JSONArray courses = mergedCourses(grades, registration);
                if (courses.length() > 0) {
                    draft.put("courses", courses);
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
            if (!row.has("credits")) continue;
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
                if (breakdown.length() > 0) breakdown.append("  \u00B7  ");
                breakdown.append("Sem ").append(term.number).append(" ").append(totals.average());
            } catch (IllegalArgumentException e) {
                showResult("Semester " + term.number + ": " + e.getMessage());
                scroll.smoothScrollTo(0, term.panel.getTop());
                return;
            }
        }
        if (!all.hasCredits()) { showResult("Enter at least Semester 1 to calculate."); return; }
        if (gap) { showResult("Fill every semester up to Semester " + through + " for a cumulative estimate.\n" + breakdown); return; }
        showResult("Estimated CGPA (Sem 1\u2013" + through + "): " + all.average() + " / 10\n" + breakdown);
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
        final TextView bySgpa = segTab("SGPA"), byCourse = segTab("Courses"), add = tonalButton("+ Add course");
        boolean usingCourses;

        Semester(int number, JSONObject draft) {
            this.number = number;
            prefilledCredits = draft.optString("prefilledCredits");
            assumed = draft.optString("assumedCredits");

            panel.setBackground(Glass.card(activity, 14));
            panel.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
            plp.setMargins(0, dp(5), 0, dp(5));
            panel.setLayoutParams(plp);

            // Header row: "Semester N" on left, compact segmented toggle on right.
            LinearLayout head = line();
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView heading = label("Semester " + number, 15);
            heading.setTypeface(Glass.semibold());
            head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

            LinearLayout modes = line();
            modes.setBackground(Glass.surface(activity, 9));
            modes.setPadding(dp(3), dp(3), dp(3), dp(3));
            modes.addView(bySgpa, new LinearLayout.LayoutParams(-2, dp(30)));
            modes.addView(byCourse, new LinearLayout.LayoutParams(-2, dp(30)));
            head.addView(modes);
            panel.addView(head);

            // SGPA mode: labelled boxed inputs side by side.
            sgpa = entry("0.00 – 10", "Semester " + number + " SGPA", true, draft.optString("sgpa"));
            credits = entry("20", "Semester " + number + " graded credits", true, draft.optString("credits"));
            LinearLayout directRow = line();
            directRow.setPadding(0, dp(10), 0, 0);

            LinearLayout leftCol = column();
            leftCol.addView(fieldLabel("SGPA"));
            leftCol.addView(sgpa);
            LinearLayout.LayoutParams lcp = new LinearLayout.LayoutParams(0, -2, 1);
            lcp.setMarginEnd(dp(4));
            directRow.addView(leftCol, lcp);

            LinearLayout rightCol = column();
            rightCol.addView(fieldLabel("Graded credits"));
            rightCol.addView(credits);
            LinearLayout.LayoutParams rcp = new LinearLayout.LayoutParams(0, -2, 1);
            rcp.setMarginStart(dp(4));
            directRow.addView(rightCol, rcp);

            direct.addView(directRow);
            if (!assumed.isEmpty()) {
                TextView note = dim("Credits (" + assumed + ") assumed from newest saved registration.");
                note.setTextSize(11);
                note.setPadding(0, dp(6), 0, 0);
                direct.addView(note);
            }
            panel.addView(direct);

            // Course grades mode
            TextView chint = dim("Grade (O, A+, A… or points) & credits. A+ = 9.5.");
            chint.setTextSize(12);
            chint.setPadding(0, dp(8), 0, dp(4));
            course.addView(chint);
            course.addView(rows);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
            alp.topMargin = dp(8);
            course.addView(add, alp);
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
            styleSeg(bySgpa, !byCourses);
            styleSeg(byCourse, byCourses);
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
        final EditText grade, credits;
        final FrameLayout remove;

        Row(int semester, String g, String c, String name) {
            this.name = name == null ? "" : name.trim();
            block.setPadding(0, dp(6), 0, dp(2));
            grade = entry("Grade", "Semester " + semester + " course grade", false, g);
            credits = entry("Cr", "Course credits", true, c);
            if (!this.name.isEmpty()) {
                TextView caption = dim(this.name);
                caption.setTextSize(12);
                caption.setPadding(0, 0, 0, dp(3));
                block.addView(caption);
            }
            line.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, -2, 2);
            gp.setMarginEnd(dp(6));
            line.addView(grade, gp);

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
            cp.setMarginEnd(dp(6));
            line.addView(credits, cp);

            remove = Glass.iconButton(activity, Glass.IC_CLOSE, MainActivity.DIM, "Remove course", null);
            line.addView(remove, new LinearLayout.LayoutParams(dp(40), dp(40)));
            block.addView(line);
        }
    }

    private EditText entry(String hint, String name, boolean decimal, String initial) {
        EditText view = new EditText(activity);
        view.setHint(hint);
        view.setContentDescription(name);
        view.setSingleLine(true);
        view.setTextColor(MainActivity.TXT);
        view.setHintTextColor(MainActivity.TER);
        view.setTextSize(15);
        view.setFontFeatureSettings("tnum");
        view.setBackground(Glass.input(activity));
        view.setMinHeight(dp(42));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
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

    private TextView fieldLabel(String text) {
        TextView v = dim(text);
        v.setTextSize(11);
        v.setPadding(dp(2), 0, 0, dp(4));
        return v;
    }

    private String value(EditText input) { return input.getText().toString().trim(); }
    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(activity); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout line() { return new LinearLayout(activity); }

    private TextView segTab(String title) {
        TextView v = new TextView(activity);
        v.setText(title);
        v.setTextSize(12);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(12), 0, dp(12), 0);
        Glass.pressable(v);
        return v;
    }

    private void styleSeg(TextView v, boolean lit) {
        v.setBackground(lit ? Glass.lift(activity, 7) : null);
        v.setTextColor(lit ? MainActivity.TXT : MainActivity.DIM);
        v.setTypeface(lit ? Glass.semibold() : Glass.medium());
    }

    private TextView tonalButton(String title) {
        TextView v = new TextView(activity);
        v.setText(title);
        v.setTextSize(13);
        v.setTypeface(Glass.medium());
        v.setTextColor(MainActivity.ACCENT);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(40));
        v.setPadding(dp(12), dp(8), dp(12), dp(8));
        v.setBackground(Glass.surface(activity, 10));
        Glass.pressable(v);
        return v;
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
