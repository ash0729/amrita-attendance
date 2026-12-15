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

import java.math.BigDecimal;
import java.util.function.Consumer;
import java.util.HashMap;

import static com.ash.attendance.CgpaCalculator.*;

final class CgpaDialog {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final LinearLayout content;
    private final ScrollView scroll;
    private final TextView result;
    private final HashMap<Term, TextView> summaries = new HashMap<>();
    private final JSONArray saved;
    private final JSONObject records;
    private AlertDialog dialog;
    private CgpaPlan plan;
    private int active = -1;
    private TextView need;
    private EditText remaining;
    private boolean dirty;

    static void show(Activity activity) { new CgpaDialog(activity).open(); }

    private CgpaDialog(Activity activity) {
        this.activity = activity;
        prefs = AcademicProfile.prefs(activity, "cgpa_calculator");
        records = AumsStore.load(activity);
        saved = array(prefs.getString("scenarios", "[]"));
        // Preserve pre-upgrade edits as a separate snapshot. Old guesses never enter a fresh import.
        if (!prefs.contains("scenarios")) {
            JSONArray legacy = array(prefs.getString("draft_v3", "[]"));
            if (legacy.length() > 0) try {
                CgpaPlan previous = CgpaPlan.read(new JSONObject().put("terms", legacy));
                saved.put(previous.save().put("name", "Previous draft"));
            } catch (JSONException ignored) { }
        }
        active = prefs.getInt("active", -1);
        JSONObject state = active < 0 ? null : saved.optJSONObject(active);
        if (state != null) plan = CgpaPlan.read(state);
        else {
            active = -1;
            plan = currentDraft();
        }
        if (plan.fillCredits(records)) dirty = true;
        content = column();
        content.setPadding(dp(Glass.GUTTER), dp(Glass.TRACK), dp(Glass.GUTTER), dp(Glass.GAP));
        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        result = Glass.tnum(label("", Glass.LABEL));
        result.setTypeface(Glass.semibold());
        result.setTextColor(MainActivity.ON_SEL);
        result.setBackground(Glass.selected(activity, Glass.RADIUS_CARD));
        result.setPadding(dp(Glass.PAD), dp(Glass.GAP), dp(Glass.PAD), dp(Glass.GAP));
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private static JSONArray array(String text) {
        try { return new JSONArray(text); }
        catch (JSONException ignored) { return new JSONArray(); }
    }

    private CgpaPlan fresh(boolean numeric) {
        CgpaPlan next = CgpaPlan.fromAums(records, numeric);
        if (next.terms.isEmpty()) next.add(false);
        return next;
    }

    private void open() {
        LinearLayout container = column();
        container.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(dp(Glass.GUTTER), dp(Glass.TRACK), dp(Glass.GUTTER), dp(Glass.XS));
        if (!Glass.narrow(activity)) container.addView(result, rlp);
        render();
        dialog = new AlertDialog.Builder(activity)
                .setTitle("CGPA calculator").setView(container)
                .setNegativeButton("Close", null).setPositiveButton("Scenarios", null).create();
        dialog.setOnDismissListener(d -> persist());
        dialog.show();
        GlassDialog.style(activity, dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(.75f);
            dialog.getWindow().setLayout(-1, Math.round(activity.getResources().getDisplayMetrics().heightPixels * .86f));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> scenarios());
    }

    private void persist() {
        SharedPreferences.Editor writer = prefs.edit();
        if (active < 0) {
            if (dirty) writer.putString("draft_v4", plan.save().toString());
        } else {
            try { saved.put(active, plan.save().put("name", name(active))); }
            catch (JSONException e) { throw new IllegalStateException(e); }
        }
        writer.putString("scenarios", saved.toString()).putInt("active", active).apply();
        dirty = false;
    }

    private String name(int i) { return saved.optJSONObject(i).optString("name"); }

    private void activate(int index, CgpaPlan next) {
        next.fillCredits(records);
        active = index;
        plan = next;
        dirty = true;
        persist();
        render();
        scroll.scrollTo(0, 0);
    }

    private void scenarios() {
        persist();
        ArrayList<String> actions = new ArrayList<>();
        actions.add("New from AUMS");
        actions.add("Duplicate current");
        actions.add("Compare scenarios");
        if (active >= 0) {
            actions.add("Rename current");
            actions.add("Delete current");
            actions.add("Return to draft");
        }
        int first = actions.size();
        for (int i = 0; i < saved.length(); i++) actions.add("Open · " + name(i));
        choose("Local scenarios", actions.toArray(new String[0]), -1, i -> {
            if (i >= first) activate(i - first, CgpaPlan.read(saved.optJSONObject(i - first)));
            else if (i == 0 || i == 1 || i == 3) namePlan(i);
            else if (i == 2) {
                StringBuilder comparison = new StringBuilder();
                if (active < 0) comparison.append("Draft\n").append(plan.summary()).append("\n\n");
                for (int j = 0; j < saved.length(); j++) comparison.append(name(j)).append("\n")
                        .append(CgpaPlan.read(saved.optJSONObject(j)).summary()).append("\n\n");
                GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle("Scenario comparison")
                        .setMessage(comparison.toString().trim()).setPositiveButton("Done", null));
            } else if (i == 4) {
                confirm("Delete “" + name(active) + "” from this device?", () -> {
                    saved.remove(active);
                    restoreDraft();
                });
            } else restoreDraft();
        });
    }

    private CgpaPlan currentDraft() {
        try {
            CgpaPlan old = CgpaPlan.read(new JSONObject(prefs.getString("draft_v4", "")));
            CgpaPlan next = CgpaPlan.fromAums(records, old.numeric);
            next.target = old.target;
            next.remaining = old.remaining;
            for (Term local : old.terms) {
                if (!local.id.isEmpty() && !local.edited) continue;
                if (local.id.isEmpty() && !local.edited && !local.future && !next.terms.isEmpty()) continue;
                next.terms.removeIf(t -> !local.id.isEmpty() && local.id.equals(t.id));
                next.terms.add(local);
            }
            next.terms.sort(java.util.Comparator.comparingInt(t -> semesterNumber(t.label)));
            if (next.terms.isEmpty()) next.add(false);
            return next;
        } catch (JSONException ignored) { return fresh(false); }
    }

    private void restoreDraft() { activate(-1, currentDraft()); }

    private void namePlan(int action) {
        EditText input = entry("Name", "Scenario name", false, action == 3 ? name(active) : "", text -> {});
        AlertDialog d = GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle("Scenario name")
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", null));
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = value(input);
            if (title.isEmpty()) { input.setError("Enter a name"); return; }
            for (int i = 0; i < saved.length(); i++) {
                if (title.equalsIgnoreCase(name(i)) && !(action == 3 && i == active)) {
                    input.setError("Choose another name");
                    return;
                }
            }
            CgpaPlan next = action == 0 ? fresh(plan.numeric) : CgpaPlan.read(plan.save());
            int index = action == 3 ? active : saved.length();
            try { saved.put(index, next.save().put("name", title)); }
            catch (JSONException e) { throw new IllegalStateException(e); }
            d.dismiss();
            activate(index, next);
        });
    }

    private void render() {
        content.removeAllViews();
        if (Glass.narrow(activity)) content.addView(result);
        summaries.clear();
        content.addView(button((active < 0 ? "Local draft" : name(active)) + "  ▾", this::scenarios));
        String published = records.isNull("cgpa") ? "" : records.optString("cgpa");
        content.addView(dim((published.isEmpty() ? "" : "AUMS CGPA " + published + " · ")
                + "Edits save locally. AUMS results stay unchanged."));
        content.addView(button(plan.numeric ? "Numeric points · 0–10  ▾" : "B.Tech 2023 · R.16, R.20–21  ▾",
                () -> choose("Grade scale", new String[]{"B.Tech 2023 · letter grades", "Other · numeric points (0–10)"},
                        plan.numeric ? 1 : 0, i -> {
                            plan.numeric = i == 1;
                            for (Term t : plan.terms) if (!t.edited) t.chooseMode(plan.numeric);
                            dirty = true;
                            render();
                        })));
        content.addView(dim(plan.numeric ? "Use your programme’s published points. Letters are excluded."
                : "Failed courses count. Omit non-GPA courses. Rounded SGPA inputs can affect the estimate."));
        int missing = plan.missingCredits();
        if (missing > 0) {
            LinearLayout credits = card();
            credits.addView(label("Credits missing", Glass.BODY));
            credits.addView(dim((missing == 1 ? "1 AUMS semester has" : missing + " AUMS semesters have")
                    + " no course credits yet. AUMS lists them on its Registration page: the app opens it, reads every"
                    + " semester and fills the credits in here."));
            credits.addView(button("Get credits from AUMS", this::getCredits));
            content.addView(credits);
        }
        LinearLayout goal = card();
        goal.addView(label("Target CGPA", Glass.BODY));
        LinearLayout fields = line();
        field(fields, "Goal", entry("0–10", "Target CGPA", true, plan.target, s -> { plan.target = s; changed(); }));
        remaining = entry("Credits", "Remaining credits", true, plan.remaining, s -> { plan.remaining = s; changed(); });
        field(fields, "Remaining credits", remaining);
        goal.addView(fields);
        need = dim("");
        goal.addView(need);
        content.addView(goal);
        for (Term t : plan.terms) content.addView(semester(t));
        LinearLayout more = line();
        weighted(more, button("+ Semester", () -> addTerm(false)), 1);
        weighted(more, button("+ Future", () -> addTerm(true)), 1);
        content.addView(more);
        content.addView(button("Reload saved AUMS data", () -> confirm("Replace this estimate with saved AUMS records?",
                () -> activate(active, fresh(plan.numeric)))));
        update();
    }

    /** Opens AUMS straight at Registration (after sign-in); its page saves every semester's credits. */
    private void getCredits() {
        if (dialog != null) dialog.dismiss();
        activity.startActivity(BrowserActivity.intent(activity, CampusTab.AUMS_ENTRY)
                .putExtra(BrowserActivity.EXTRA_AUMS_OPEN, "registration"));
    }

    private void addTerm(boolean future) {
        plan.add(future).edited = true;
        dirty = true;
        render();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void changed() { dirty = true; update(); }
    private void edit(Term t) { t.edited = true; changed(); }

    private void update() {
        for (Term t : plan.terms) {
            Totals sum = t.total(plan.numeric);
            boolean predicted = t.future || !t.courses && !t.id.isEmpty() && t.published.isEmpty() && !t.sgpa.isEmpty();
            String source = predicted ? "Prediction" : t.id.isEmpty() ? "Local" : t.edited ? "Local edits" : "AUMS";
            String message = source + " · SGPA " + sum.average() + " · " + sum.counted() + " cr";
            if (sum.pending > 0) message += " · " + sum.pending + " pending";
            if (sum.mismatch) message += "\nCheck registered credits (" + t.registered + ").";
            if (!sum.error.isEmpty()) message += "\n" + sum.error;
            summaries.get(t).setText(message);
        }
        Totals total = plan.total();
        remaining.setHint(total.remaining().isEmpty() ? "Credits" : total.remaining());
        String left = plan.remaining.isEmpty() ? total.remaining() : plan.remaining;
        String advice = "Use credits beyond those counted below.";
        if (!plan.target.isEmpty()) {
            if (total.mismatch && plan.remaining.isEmpty()) advice = "Confirm all remaining graded credits, including missing semesters.";
            else if (!total.error.isEmpty()) advice = "Correct invalid grades or credits first.";
            else if (left.isEmpty()) advice = "Enter remaining credits.";
            else try {
                BigDecimal required = total.required(plan.target, left);
                advice = required.compareTo(BigDecimal.TEN) > 0
                        ? "Unreachable · maximum CGPA " + total.maximum(left)
                        : "Required average SGPA " + required + " over " + left + " credits";
                if (total.partial()) advice += "\nBased only on counted results and the stated remaining credits.";
            } catch (IllegalArgumentException e) { advice = e.getMessage(); }
        }
        need.setText(advice);
        result.setText(plan.summary() + (total.mismatch ? "\nCheck semester gaps or credit totals." : ""));
    }

    private LinearLayout semester(Term t) {
        LinearLayout panel = card(), head = line(), modes = line();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(AcademicFormat.term(t.label), Glass.SECTION);
        Glass.section(heading);
        weighted(head, heading, 1);
        TextView bySgpa = segTab("SGPA"), byCourse = segTab("Courses");
        modes.setBackground(Glass.surface(activity, Glass.RADIUS_CONTROL));
        modes.setPadding(dp(Glass.XS), dp(Glass.XS), dp(Glass.XS), dp(Glass.XS));
        modes.addView(bySgpa, new LinearLayout.LayoutParams(-2, -2));
        modes.addView(byCourse, new LinearLayout.LayoutParams(-2, -2));
        head.addView(modes);
        panel.addView(head);
        styleSeg(bySgpa, !t.courses);
        styleSeg(byCourse, t.courses);
        bySgpa.setOnClickListener(v -> mode(t, false));
        byCourse.setOnClickListener(v -> mode(t, true));
        TextView summary = dim("");
        summaries.put(t, summary);
        panel.addView(summary);
        if (!t.id.isEmpty()) panel.addView(dim("AUMS · " + (t.published.isEmpty() ? "No SGPA" : "SGPA " + t.published)
                + (t.registered.isEmpty() ? " · Credits missing" : " · " + t.registered + " registered credits")));
        if (!t.courses) {
            LinearLayout pair = line();
            field(pair, "Quick SGPA", entry("0–10", AcademicFormat.term(t.label) + " SGPA", true, t.sgpa, s -> { t.sgpa = s; edit(t); }));
            field(pair, "Graded credits", entry("Credits", AcademicFormat.term(t.label) + " credits", true, t.credits,
                    s -> { t.credits = s; edit(t); }));
            panel.addView(pair);
        } else {
            for (int i = 0; i < t.rows.size(); i++) course(panel, t, t.rows.get(i), i + 1);
            panel.addView(button("+ Add course", () -> { t.rows.add(new Course()); rebuild(t); }));
        }
        if (t.id.isEmpty()) panel.addView(button("Remove semester", () -> confirm("Remove " + AcademicFormat.term(t.label) + "?",
                () -> { plan.terms.remove(t); dirty = true; render(); })));
        return panel;
    }

    private void mode(Term t, boolean courses) {
        if (t.courses == courses) return;
        t.courses = courses;
        if (courses && t.rows.isEmpty()) t.rows.add(new Course());
        rebuild(t);
    }

    private void rebuild(Term t) { t.edited = true; dirty = true; render(); }

    private void course(LinearLayout panel, Term t, Course r, int index) {
        String name = r.name.isEmpty() ? "Course " + index : r.name;
        String origin = r.imported ? "AUMS · " + (r.originalGrade.isEmpty() ? "pending" : r.originalGrade)
                + " · " + (r.originalCredits.isEmpty() ? "missing credits" : r.originalCredits + " cr") : "Local";
        String kind = r.changed() && !r.grade.isEmpty() ? " · Predicted" : "";
        TextView caption = dim(name + " · " + origin + kind);
        caption.setTextSize(Glass.META);
        caption.setPadding(0, dp(Glass.GAP), 0, dp(Glass.XS));
        panel.addView(caption);
        LinearLayout fields = line();
        fields.setGravity(Gravity.CENTER_VERTICAL);
        String description = AcademicFormat.term(t.label) + " " + name;
        if (plan.numeric) {
            String initial = r.grade;
            try { gpa(initial); } catch (IllegalArgumentException e) { initial = ""; }
            weighted(fields, entry("Points", description + " points", true, initial, s -> {
                r.grade = s;
                caption.setText(name + " · " + origin + (s.isEmpty() ? "" : " · Predicted"));
                edit(t);
            }), 2);
        } else {
            String choice = r.grade.isEmpty() ? "Predict" : gradeText(r.grade);
            TextView pick = button(choice + " ▾", () -> selectGrade(t, r, name));
            pick.setContentDescription(description + " grade " + choice);
            weighted(fields, pick, 2);
        }
        weighted(fields, entry("Cr", description + " credits", true, r.credits, s -> { r.credits = s; edit(t); }), 1);
        FrameLayout remove = Glass.iconButton(activity, Glass.IC_CLOSE, MainActivity.DIM, "Remove " + name, null);
        remove.setOnClickListener(v -> { t.rows.remove(r); rebuild(t); });
        fields.addView(remove, new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET)));
        panel.addView(fields);
    }

    private String gradeText(String g) {
        try { return g + " · " + format(points(g)); }
        catch (IllegalArgumentException e) { return g + " · pending"; }
    }

    private void selectGrade(Term t, Course r, String name) {
        boolean restore = r.imported && !r.grade.equals(r.originalGrade);
        String[] labels = new String[GRADES.length + (restore ? 2 : 1)];
        if (restore) labels[labels.length - 1] = "Restore AUMS grade";
        labels[0] = "Pending";
        int selected = 0;
        for (int i = 0; i < GRADES.length; i++) {
            labels[i + 1] = gradeText(GRADES[i]);
            if (GRADES[i].equals(r.grade)) selected = i + 1;
        }
        choose(name, labels, selected, i -> { r.grade = i == 0 ? "" : i > GRADES.length ? r.originalGrade : GRADES[i - 1]; rebuild(t); });
    }

    private void choose(String title, String[] labels, int selected, Consumer<Integer> onSelect) {
        GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle(title)
                .setAdapter(GlassDialog.choices(activity, labels, selected), (d, i) -> onSelect.accept(i))
                .setNegativeButton("Cancel", null));
    }

    private void confirm(String title, Runnable action) {
        GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle(title)
                .setNegativeButton("Cancel", null).setPositiveButton("Confirm", (d, i) -> action.run()));
    }

    private LinearLayout card() {
        LinearLayout panel = column();
        Glass.cardLayout(panel);
        return panel;
    }

    private void field(LinearLayout pair, String title, EditText edit) {
        LinearLayout col = column();
        col.setPadding(0, dp(Glass.GAP), 0, dp(Glass.TRACK));
        col.addView(fieldLabel(title));
        col.addView(edit);
        weighted(pair, col, 1);
    }

    private void weighted(LinearLayout parent, View child, int weight) {
        LinearLayout.LayoutParams lp = parent.getOrientation() == LinearLayout.VERTICAL
                ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, weight);
        lp.setMarginEnd(dp(Glass.XS));
        parent.addView(child, lp);
    }

    private TextView button(String title, Runnable action) {
        TextView v = tonalButton(title);
        v.setOnClickListener(view -> action.run());
        return v;
    }

    private EditText entry(String hint, String name, boolean decimal, String initial, Consumer<String> change) {
        EditText view = new EditText(activity);
        view.setHint(hint);
        view.setContentDescription(name);
        view.setSingleLine(true);
        view.setTextColor(MainActivity.TXT);
        view.setHintTextColor(MainActivity.TER);
        view.setTextSize(Glass.BODY);
        view.setFontFeatureSettings("tnum");
        view.setBackground(Glass.input(activity));
        view.setMinHeight(dp(Glass.TARGET));
        view.setPadding(dp(Glass.PAD), dp(Glass.GAP), dp(Glass.PAD), dp(Glass.GAP));
        view.setInputType(decimal ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        view.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(decimal ? 15 : 48)});
        view.setText(initial);
        view.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { change.accept(s.toString().trim()); }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        return view;
    }

    private TextView fieldLabel(String text) {
        TextView v = dim(text);
        v.setTextSize(Glass.META);
        v.setPadding(dp(Glass.RULE), 0, 0, dp(Glass.XS));
        return v;
    }

    private String value(EditText input) { return input.getText().toString().trim(); }
    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(activity); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout line() {
        return Glass.narrow(activity) ? column() : new LinearLayout(activity);
    }

    private TextView segTab(String title) {
        TextView v = new TextView(activity);
        v.setText(title);
        v.setTextSize(Glass.META);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(Glass.PAD), 0, dp(Glass.PAD), 0);
        Glass.pressable(v);
        return v;
    }

    private void styleSeg(TextView v, boolean lit) {
        v.setBackground(lit ? Glass.selected(activity, Glass.RADIUS_CONTROL) : null);
        v.setSelected(lit);
        v.setTextColor(lit ? MainActivity.ON_SEL : MainActivity.DIM);
        v.setTypeface(lit ? Glass.semibold() : Glass.medium());
    }

    private TextView tonalButton(String title) {
        TextView v = new TextView(activity);
        v.setText(title);
        Glass.control(v, false, false);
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
        TextView v = label(text, Glass.CAPTION);
        v.setTextColor(MainActivity.DIM);
        return v;
    }
}
