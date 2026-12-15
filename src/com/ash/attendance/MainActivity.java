package com.ash.attendance;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/**
 * Shows attendance from https://students.amrita.edu/client/class-attendance.
 * The app reads attendance in its in-app Firefox browser and renders the saved table natively.
 * No password is ever seen or stored by the app.
 */
public class MainActivity extends Activity {
    static final String URL = "https://students.amrita.edu/client/class-attendance";
    static final String HOST = "students.amrita.edu";
    static final String[] FEEDBACK_URLS = {
            "https://students.amrita.edu/client/course-feedback-list",
            "https://students.amrita.edu/client/class-feedback"
    };
    static int TARGET = 75; // minimum attendance percentage
    static final String THEME_PREFS = "theme"; // key "accent" holds a ThemeColors preset id
    static final int PICK_ATTENDANCE = 41;
    static final int PICK_CAMPUS = 42;
    static final long AUTO_REFRESH_MS = 5 * 60 * 1000; // avoid spamming every resume/focus flicker
    // Bottom bar positions, left to right.
    static final int POS_ATTENDANCE = 0, POS_CAMPUS = 1, POS_FEEDBACK = 2;

    // Palette, filled in by applyTheme() from the phone's light/dark setting.
    static int BG, TXT, DIM, TER, ACCENT, GOOD, WARN, BAD, ON_GOOD, ON_SEL;
    static boolean dark = true;

    LinearLayout list;
    ScrollView scroll;
    TextView titleView, status;
    SharedPreferences prefs;
    boolean feedbackMode;
    boolean campusMode;
    CampusTab campus;
    Glass.NavBar nav;
    int kind; // 0 = course feedback, 1 = class TLP feedback
    private long autoAttempt = -AUTO_REFRESH_MS;
    private boolean refreshAfterOfficial;
    private AttendanceRefresh attendanceRefresh;
    private AppUpdater updater;
    private String displayedAttendanceTerm;
    private String displayedAttendanceId;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = AcademicProfile.prefs(this, "att");
        TARGET = AcademicAlerts.prefs(this).getInt("target", 75);
        AcademicStudy.warm(this);
        updater = new AppUpdater(this);
        applyTheme(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(dark ? 0xFF101218 : 0xFFFFFFFF);
        if (!dark) { // dark icons on the light bars
            int f = getWindow().getDecorView().getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(f);
        }

        FrameLayout root = new FrameLayout(this);
        Glass.Backdrop backdrop = new Glass.Backdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));

        // Header: clean title + concise status on the left, compact tonal icon buttons on the right.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(14), dp(18), dp(10));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = text("Attendance", 27, TXT, true);
        titleView.setTypeface(Glass.semibold());
        titleView.setLetterSpacing(-0.02f);
        titleView.setLineSpacing(0f, 1.02f);
        status = text("", 12, DIM, false);
        status.setPadding(0, dp(2), 0, 0);
        status.setMaxLines(2);
        titles.addView(titleView);
        titles.addView(status);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));

        final FrameLayout refresh = Glass.iconButton(this, Glass.IC_REFRESH, TXT,
                "Fetch from the in-app Firefox browser", v -> {
                    ((FrameLayout) v).getChildAt(0).animate().rotationBy(360f).setDuration(480).start();
                    if (campusMode) campus.refresh();
                    else if (feedbackMode) openFeedback(kind);
                    else refresh();
                });
        bar.addView(refresh, new LinearLayout.LayoutParams(dp(48), dp(48)));

        FrameLayout menu = Glass.iconButton(this, Glass.IC_MORE, TXT,
                getString(R.string.app_menu), anchor -> GlassDialog.menu(this,
                        new String[]{"CGPA calculator", "Theme colour", "Student profile · " + AcademicProfile.label(this), "Offline files", "Notifications", getString(R.string.update_check)},
                        (d, i) -> {
                            if (i == 0) CgpaDialog.show(this);
                            else if (i == 1) pickThemeColour();
                            else if (i == 2) AcademicProfile.choose(this);
                            else if (i == 3) OfflineFiles.show(this);
                            else if (i == 4) AcademicAlerts.settings(this);
                            else updater.check();
                        }));
        LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        menuParams.setMarginStart(dp(8));
        bar.addView(menu, menuParams);
        shell.addView(bar);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(4), dp(16), dp(24));
        Glass.Column column = new Glass.Column(this, 620);
        column.addView(list, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // Docked bottom bar: sits cleanly below the scroll viewport with a crisp top hairline.
        nav = new Glass.NavBar(this, 0);
        String[] names = {"Attendance", "Campus", "Feedback"};
        int[] icons = {Glass.IC_ATTENDANCE, Glass.IC_CAMPUS, Glass.IC_FEEDBACK};
        for (int i = 0; i < 3; i++) {
            final int which = i;
            nav.add(names[i], icons[i], v -> setTab(which));
        }
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            bar.setPadding(dp(18), dp(14) + ins.getSystemWindowInsetTop(), dp(18), dp(10));
            nav.setBottomInset(ins.getSystemWindowInsetBottom());
            return ins.consumeSystemWindowInsets();
        });
        updateNav();
        setContentView(root);

        if (b != null && b.getBoolean("campusMode")) enterCampus();
        else if (b != null && b.getBoolean("feedbackMode")) { kind = b.getInt("kind"); setTab(POS_FEEDBACK); }
        else if (!showSaved()) showAttendanceHome();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAlert();
    }

    private void handleAlert() {
        Intent intent = getIntent();
        String id = intent.getStringExtra("alertItem");
        if (id == null) return;
        intent.removeExtra("alertItem");
        if (!AcademicProfile.id(this).equals(intent.getStringExtra("alertProfile"))) {
            status.setText("This alert belongs to another student profile");
            return;
        }
        if (id.isEmpty()) setTab(POS_ATTENDANCE);
        else {
            setTab(POS_CAMPUS);
            AcademicDashboard.showItem(this, id);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("campusMode", campusMode);
        out.putBoolean("feedbackMode", feedbackMode);
        out.putInt("kind", kind);
    }

    /** The accent the user chose in Theme colour; Classic when none is saved. */
    static ThemeColors.Preset currentPreset(Context c) {
        return ThemeColors.byId(c.getSharedPreferences(THEME_PREFS, MODE_PRIVATE).getString("accent", null));
    }

    /** Obsidian dark surfaces or crisp light paper, with the chosen accent. Used by every activity. */
    static void applyTheme(Context c) {
        dark = (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        Glass.dark = dark;
        ThemeColors.Preset accent = currentPreset(c);
        if (dark) {
            BG = 0xFF0C0E13; TXT = 0xFFF3F4F6; DIM = 0xFF9CA3B4; TER = 0xFF6B7280; ACCENT = accent.darkAccent;
            GOOD = 0xFF22C55E; WARN = 0xFFF59E0B; BAD = 0xFFEF4444; ON_GOOD = 0xFF0C0E13;
            ON_SEL = 0xFF0C0E13; // dark accents are bright tints that read best with dark ink
        } else {
            BG = 0xFFF4F5F8; TXT = 0xFF111827; DIM = 0xFF5B6475; TER = 0xFF8A93A5; ACCENT = accent.lightAccent;
            GOOD = 0xFF16A34A; WARN = 0xFFD97706; BAD = 0xFFDC2626; ON_GOOD = Color.WHITE;
            ON_SEL = Color.WHITE;
        }
        Glass.BASE = BG;
    }

    /** Theme colour list in the menu. Saves the choice and rebuilds this screen with it. */
    void pickThemeColour() {
        final List<ThemeColors.Preset> presets = ThemeColors.all();
        String[] names = new String[presets.size()];
        int[] dots = new int[presets.size()];
        String current = currentPreset(this).id;
        int selected = -1;
        for (int i = 0; i < names.length; i++) {
            ThemeColors.Preset p = presets.get(i);
            names[i] = p.name;
            dots[i] = dark ? p.darkAccent : p.lightAccent;
            if (p.id.equals(current)) selected = i;
        }
        GlassDialog.show(this, new android.app.AlertDialog.Builder(this).setTitle("Theme colour")
                .setAdapter(GlassDialog.choices(this, names, selected, dots), (d, i) -> {
                    getSharedPreferences(THEME_PREFS, MODE_PRIVATE).edit().putString("accent", presets.get(i).id).apply();
                    applyTheme(this);
                    recreate();
                })
                .setNegativeButton("Cancel", null));
    }

    void updateNav() {
        nav.select(campusMode ? POS_CAMPUS : feedbackMode ? POS_FEEDBACK : POS_ATTENDANCE, true);
    }

    void changeProfile(String next) {
        cancelAttendanceRefresh();
        AcademicProfile.registry(this).edit().putString("active", next).apply();
        recreate();
    }

    void scrollTop() {
        if (scroll != null) scroll.scrollTo(0, 0);
    }

    /** Takes one of the POS_ constants. */
    void setTab(int tab) {
        if (nav != null) nav.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        scrollTop();
        if (tab == POS_CAMPUS) {
            if (!campusMode) enterCampus();
            return;
        }
        campusMode = false;
        feedbackMode = tab == POS_FEEDBACK;
        setTitle(feedbackMode ? "Feedback" : "Attendance");
        updateNav();
        if (feedbackMode) showFeedbackHome();
        else if (!showSaved()) showAttendanceHome();
    }

    void enterCampus() {
        feedbackMode = false;
        campusMode = true;
        updateNav();
        if (campus == null) campus = new CampusTab(this);
        campus.render(true);
    }

    void setTitle(String s) {
        titleView.setOnTouchListener(null);
        titleView.setOnClickListener(null);
        titleView.setContentDescription(null);
        titleView.setMinHeight(0);
        titleView.setText(s);
    }

    void refresh() {
        if (campusMode) campus.refresh();
        else if (feedbackMode) openFeedback(kind);
        else openAttendanceBrowser(URL);
    }

    void showAttendanceHome() {
        list.removeAllViews();
        String preferred = prefs.getString("attendance.term.name", "");
        displayedAttendanceTerm = null;
        displayedAttendanceId = null;
        status.setText(preferred.isEmpty() ? "No attendance saved yet" : preferred + " · no attendance saved");
        try {
            addAttendanceTermPicker(new JSONArray(prefs.getString("attendance.term.names", "[]")),
                    new JSONArray(prefs.getString("attendance.term.ids", "[]")),
                    preferred.isEmpty() ? "Current semester (automatic)" : preferred);
        } catch (org.json.JSONException ignored) { }
        TextView fetch = action("Fetch attendance in browser", true);
        fetch.setOnClickListener(v -> openAttendanceBrowser(URL));
        list.addView(introCard("Get your attendance",
                "Sign in to the student portal, then tap Use attendance to save this semester\u2019s classes.", fetch));
    }

    void showFeedbackHome() {
        list.removeAllViews();
        status.setText("Opens in the in-app browser with auto-fill");
        list.addView(feedbackCard("Course feedback",
                "End-semester course evaluations", true, v -> openFeedback(0)));
        list.addView(feedbackCard("Class TLP feedback",
                "Teaching-learning feedback per faculty member", false, v -> openFeedback(1)));

        TextView note = text("Select a rating in the browser\u2019s feedback panel to fill all questions. "
                + "You enter the email OTP and tap Finish yourself.", 12, DIM, false);
        note.setPadding(dp(4), dp(12), dp(4), 0);
        list.addView(note);
        Glass.enter(list);
    }

    private LinearLayout feedbackCard(String heading, String sub, boolean primary, View.OnClickListener onClick) {
        LinearLayout c = card();
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(18), dp(16), dp(14), dp(16));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView h = text(heading, 16, TXT, true);
        h.setTypeface(Glass.semibold());
        copy.addView(h);
        TextView s = text(sub, 13, DIM, false);
        s.setPadding(0, dp(3), 0, 0);
        copy.addView(s);
        c.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));

        Glass.IconView arrow = new Glass.IconView(this, Glass.IC_CHEVRON_RIGHT, primary ? ACCENT : DIM, 18);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(20), dp(20));
        ap.setMarginStart(dp(12));
        c.addView(arrow, ap);

        Glass.pressable(c);
        c.setOnClickListener(onClick);
        return c;
    }

    void openFeedback(int which) {
        kind = which;
        startActivity(BrowserActivity.intent(this, FEEDBACK_URLS[which]));
    }

    static String currentTermName() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int y = c.get(java.util.Calendar.YEAR), m = c.get(java.util.Calendar.MONTH) + 1;
        int start = m >= 7 ? y : y - 1;                       // Jul-Dec: odd semester, Jan-Jun: even
        return start + "-" + String.format(java.util.Locale.ROOT, "%02d", (start + 1) % 100) + (m >= 7 ? " Odd Sem" : " Even Sem");
    }

    boolean showSaved() { return showCached(); }

    private String preferredAttendanceId() { return prefs.getString("attendance.term.id", ""); }

    boolean showCached() {
        String preferred = preferredAttendanceId();
        String key = preferred.isEmpty() ? "data" : "attendance.data." + preferred;
        String timeKey = preferred.isEmpty() ? "time" : "attendance.time." + preferred;
        try {
            String json = prefs.getString(key, null);
            if (json == null && !preferred.isEmpty()) {
                json = prefs.getString("data", null);
                timeKey = "time";
            }
            if (json == null) return false;
            JSONObject j = new JSONObject(json);
            if (!j.has("terms") || !AttendanceTerm.accepts(preferred, AttendanceRefresh.selectedTermId(j))) return false;
            if (preferred.isEmpty() && !currentTermName().equals(j.optString("term").trim())) return false;
            render(j, prefs.getLong(timeKey, 0), true);
            return true;
        } catch (Exception e) { return false; }
    }

    void pickAttTerm(JSONArray names, JSONArray ids) {
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        java.util.ArrayList<String> choices = new java.util.ArrayList<>();
        labels.add("Current semester (automatic)");
        choices.add("");
        if (ids != null) for (int i = 0; i < names.length(); i++) {
            String name = names.optString(i).trim(), id = ids.optString(i).trim();
            if (!name.isEmpty() && !id.isEmpty() && !choices.contains(id)) {
                labels.add(name);
                choices.add(id);
            }
        }
        GlassDialog.show(this, new android.app.AlertDialog.Builder(this).setTitle("Default semester")
                .setAdapter(GlassDialog.choices(this, labels.toArray(new String[0]), choices.indexOf(preferredAttendanceId())), (d, i) -> {
                    String id = choices.get(i);
                    cancelAttendanceRefresh();
                    SharedPreferences.Editor edit = prefs.edit()
                            .putString("attendance.term.names", names.toString())
                            .putString("attendance.term.ids", ids == null ? "[]" : ids.toString());
                    if (id.isEmpty()) edit.remove("attendance.term.id").remove("attendance.term.name");
                    else edit.putString("attendance.term.id", id).putString("attendance.term.name", labels.get(i));
                    edit.apply();
                    if (!showSaved()) {
                        showAttendanceHome();
                        openAttendanceBrowser(URL);
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    private void addAttendanceTermPicker(JSONArray names, JSONArray ids, String term) {
        if (names == null) return;
        if (preferredAttendanceId().isEmpty() && (names.length() == 0 || ids == null
                || (names.length() == 1 && ids.optString(0).trim().isEmpty()))) return;
        String caption = displayedAttendanceTerm != null && preferredAttendanceId().isEmpty() && !currentTermName().equals(term)
                ? term + " (viewing)" : term;
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setBackground(Glass.surface(this, Glass.RADIUS_CONTROL));
        t.setPadding(dp(14), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(2), 0, dp(8));
        t.setLayoutParams(lp);

        TextView cap = text("Semester", 12, DIM, true);
        t.addView(cap);

        TextView value = text(caption, 14, TXT, true);
        value.setGravity(Gravity.END);
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, -2, 1);
        vp.setMarginStart(dp(12));
        t.addView(value, vp);

        Glass.IconView chevron = new Glass.IconView(this, Glass.IC_CHEVRON_DOWN, ACCENT, 16);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(18), dp(18));
        cp.setMarginStart(dp(6));
        t.addView(chevron, cp);

        t.setContentDescription("Semester, " + term + ", change default");
        Glass.pressable(t);
        t.setOnClickListener(v -> pickAttTerm(names, ids));
        list.addView(t);
    }

    static JSONArray parse(JSONArray rows) throws Exception {
        JSONArray out = new JSONArray();
        for (int i = 0; i < rows.length(); i++) {
            JSONArray r = rows.getJSONArray(i);
            int n = r.length();
            try {
                int total = Integer.parseInt(r.getString(n - 6).trim());
                int present = Integer.parseInt(r.getString(n - 5).trim());
                int dl = Integer.parseInt(r.getString(n - 4).trim());
                int absent = Integer.parseInt(r.getString(n - 3).trim());
                double pct = Double.parseDouble(r.getString(n - 2).trim());
                String[] course = r.getString(2).split("\\s*\\n\\s*", 2);
                String[] fac = r.getString(n - 7).split("\\s*\\n\\s*");
                JSONObject o = new JSONObject();
                o.put("code", course[0]);
                o.put("name", course.length > 1 ? course[1] : course[0]);
                o.put("faculty", android.text.TextUtils.join(", ", fac));
                o.put("total", total);
                o.put("attended", present + dl);
                o.put("absent", absent);
                o.put("pct", pct);
                out.put(o);
            } catch (Exception skip) { /* not a data row */ }
        }
        return out;
    }

    void render(JSONObject data, long time, boolean cached) {
        if (campusMode) return;
        try {
            JSONArray courses = parse(data.getJSONArray("rows"));
            list.removeAllViews();
            int T = 0, A = 0;
            for (int i = 0; i < courses.length(); i++) {
                T += courses.getJSONObject(i).getInt("total");
                A += courses.getJSONObject(i).getInt("attended");
            }
            String term = data.optString("term", "").trim();
            displayedAttendanceTerm = term;
            displayedAttendanceId = AttendanceRefresh.selectedTermId(data);
            String when = cached ? "Saved " : "Updated ";
            status.setText((term.isEmpty() ? "" : term + " · ") + when
                    + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(time)));

            final JSONArray tn = data.optJSONArray("terms"), ti = data.optJSONArray("ids");
            addAttendanceTermPicker(tn, ti, term);
            if (courses.length() == 0) {
                status.setText((term.isEmpty() ? "" : term + " \u00B7 ") + "No attendance recorded yet");
                LinearLayout none = card();
                none.addView(text("Nothing has been recorded for this semester yet.", 14, DIM, false));
                if (tn != null && tn.length() > 1) {
                    TextView hint = text("Pick another semester above.", 13, DIM, false);
                    hint.setPadding(0, dp(4), 0, 0);
                    none.addView(hint);
                }
                String termFetch = displayedAttendanceId.isEmpty() ? URL : AttendanceRefresh.termUrl(displayedAttendanceId);
                TextView fetch = action("Fetch attendance in browser", true);
                fetch.setOnClickListener(v -> openAttendanceBrowser(termFetch));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(14);
                none.addView(fetch, lp);
                list.addView(none);
                Glass.enter(list);
                return;
            }

            double overall = T == 0 ? 0 : 100.0 * A / T;
            int overallCol = colorFor(overall);

            // Hero summary card
            LinearLayout head = card();
            head.setPadding(dp(18), dp(18), dp(18), dp(14));
            LinearLayout hero = new LinearLayout(this);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            Glass.Ring ring = new Glass.Ring(this, 7, 20);
            hero.addView(ring, new LinearLayout.LayoutParams(dp(92), dp(92)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(18), 0, 0, 0);
            col.addView(text("Overall attendance", 12, DIM, true));
            TextView counts = Glass.tnum(text(A + " of " + T, 26, TXT, true));
            counts.setTypeface(Glass.semibold());
            counts.setLetterSpacing(-0.01f);
            counts.setPadding(0, dp(1), 0, 0);
            col.addView(counts);
            col.addView(text("classes attended this semester", 12, DIM, false));
            col.addView(pill(advice(A, T), overall >= 80 ? GOOD : overallCol));
            hero.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(hero);

            View line = new View(this);
            line.setBackground(Glass.divider(this));
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            lineParams.topMargin = dp(14);
            head.addView(line, lineParams);

            LinearLayout stats = new LinearLayout(this);
            stats.setPadding(0, dp(12), 0, 0);
            stats.addView(stat("Attended", String.valueOf(A), TXT));
            stats.addView(stat("Missed", String.valueOf(T - A), T - A > 0 ? TXT : GOOD));
            stats.addView(stat("Target", TARGET + "%", DIM));
            head.addView(stats);
            list.addView(head);
            ring.set(overall, overallCol);

            for (int i = 0; i < courses.length(); i++) {
                JSONObject c = courses.getJSONObject(i);
                int t = c.getInt("total"), a = c.getInt("attended");
                double p = c.getDouble("pct");
                int col2 = t == 0 ? TER : colorFor(p);

                LinearLayout card = card();
                card.setPadding(dp(16), dp(14), dp(16), dp(14));
                LinearLayout top = new LinearLayout(this);
                top.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = text(c.getString("name"), 15, TXT, true);
                name.setTypeface(Glass.semibold());
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));

                TextView pct = Glass.tnum(text("", 14, col2, true));
                pct.setTypeface(Glass.semibold());
                pct.setGravity(Gravity.CENTER);
                pct.setPadding(dp(9), dp(4), dp(9), dp(4));
                pct.setBackground(Glass.tag(this, col2, Glass.RADIUS_TAG));
                LinearLayout.LayoutParams pctParams = new LinearLayout.LayoutParams(-2, -2);
                pctParams.setMarginStart(dp(12));
                top.addView(pct, pctParams);
                Glass.countUp(pct, p, col2);
                card.addView(top);

                String faculty = c.getString("faculty");
                TextView meta = text(faculty.isEmpty() ? c.getString("code")
                        : c.getString("code") + " \u00B7 " + faculty, 12, DIM, false);
                meta.setSingleLine(true);
                meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                meta.setPadding(0, dp(3), 0, 0);
                card.addView(meta);

                Glass.Bar bar = new Glass.Bar(this, TARGET);
                LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, dp(6));
                barParams.topMargin = dp(11);
                card.addView(bar, barParams);
                bar.set(p, col2);

                LinearLayout footer = new LinearLayout(this);
                footer.setGravity(Gravity.CENTER_VERTICAL);
                footer.setPadding(0, dp(9), 0, 0);
                TextView details = Glass.tnum(text(a + "/" + t + " classes \u00B7 " + c.getInt("absent") + " absent", 12, DIM, false));
                details.setSingleLine(true);
                details.setEllipsize(android.text.TextUtils.TruncateAt.END);
                footer.addView(details, new LinearLayout.LayoutParams(0, -2, 1));

                TextView adv = text(cardAdvice(a, t), 12, p >= Math.min(100, TARGET + 5) ? GOOD : col2, true);
                adv.setPadding(dp(8), 0, 0, 0);
                footer.addView(adv);
                card.addView(footer);

                list.addView(card);
            }
            TextView fetch = action("Update from portal", false);
            fetch.setOnClickListener(v -> openAttendanceBrowser(URL));
            LinearLayout.LayoutParams fetchParams = new LinearLayout.LayoutParams(-1, -2);
            fetchParams.topMargin = dp(10);
            list.addView(fetch, fetchParams);
            Glass.enter(list);
        } catch (Exception e) {
            status.setText("Could not display this attendance record");
        }
    }

    /** Classes that can still be missed, or must be attended, to sit at TARGET%. */
    static String advice(int a, int t) {
        if (t <= 0) return "No classes recorded yet";
        int slack = 100 * a - TARGET * t;
        if (slack >= 0) {
            int n = slack / TARGET;
            return n == 0 ? "On the edge: don't miss the next class" : "Can miss " + n + " more class" + (n == 1 ? "" : "es");
        }
        int x = (int) Math.ceil((double) -slack / (100 - TARGET));
        return "Attend next " + x + " class" + (x == 1 ? "" : "es") + " to reach " + TARGET + "%";
    }

    /** The same advice in two or three words, for the tight footer of a course card. */
    static String cardAdvice(int a, int t) {
        if (t <= 0) return "No classes";
        int slack = 100 * a - TARGET * t;
        if (slack >= 0) {
            int n = slack / TARGET;
            return n == 0 ? "On the edge" : "Can miss " + n;
        }
        int x = (int) Math.ceil((double) -slack / (100 - TARGET));
        return "Attend " + x + " more";
    }

    static int colorFor(double p) { return p >= Math.min(100, TARGET + 5) ? GOOD : p >= TARGET ? WARN : BAD; }

    TextView action(String label, boolean primary) {
        TextView t = text(label, 14, primary ? ON_SEL : TXT, true);
        t.setTypeface(primary ? Glass.semibold() : Glass.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(16), dp(11), dp(16), dp(11));
        t.setBackground(primary ? Glass.selected(this, Glass.RADIUS_CONTROL, ACCENT)
                : Glass.surface(this, Glass.RADIUS_CONTROL));
        Glass.pressable(t);
        return t;
    }

    void openOfficial() {
        Intent i = getPackageManager().getLaunchIntentForPackage("com.myamrita.studentportal");
        if (i != null) {
            try {
                startActivity(i);
                refreshAfterOfficial = true;
                return;
            } catch (android.content.ActivityNotFoundException ignored) { }
        }
        openAttendanceBrowser(URL);
    }

    void openAttendanceBrowser(String url) {
        String preferred = preferredAttendanceId();
        if (URL.equals(url) && !preferred.isEmpty()) url = AttendanceRefresh.termUrl(preferred);
        startActivityForResult(BrowserActivity.intent(this, url), PICK_ATTENDANCE);
    }

    private void maybeAutoRefresh(boolean force) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (attendanceRefresh != null || (!force && now - autoAttempt < AUTO_REFRESH_MS)) return;
        if (!AcademicProfile.online(this)) {
            if (showingCurrentAttendance()) status.setText("Offline · showing saved attendance");
            return;
        }
        autoAttempt = now;
        prefs.edit().putLong("attendance.lastAttempt", System.currentTimeMillis()).apply();
        if (showingCurrentAttendance()) status.setText("Updating attendance…");
        attendanceRefresh = new AttendanceRefresh(preferredAttendanceId(), data -> {
            attendanceRefresh = null;
            if (data != null && saveAttendance(data, true)) {
                if (showingCurrentAttendance()) showSaved();
            } else if (showingCurrentAttendance()) {
                status.setText(showSaved() ? "Saved attendance · tap refresh to update" : "Tap refresh to sign in and fetch attendance");
            }
        });
        attendanceRefresh.start(this);
    }

    private boolean showingCurrentAttendance() {
        if (campusMode || feedbackMode) return false;
        if (displayedAttendanceTerm == null) return true; // Empty home can accept the first result.
        String preferred = preferredAttendanceId();
        return preferred.isEmpty() ? currentTermName().equals(displayedAttendanceTerm)
                : preferred.equals(displayedAttendanceId);
    }

    private boolean saveAttendance(JSONObject data, boolean automatic) {
        String term = data.optString("term").trim(), id = AttendanceRefresh.selectedTermId(data);
        String preferred = preferredAttendanceId();
        if (!AttendanceTerm.accepts(preferred, id)) return false;
        SharedPreferences.Editor edit = prefs.edit();
        if (!preferred.isEmpty()) edit.putString("attendance.term.name", term);
        JSONArray names = data.optJSONArray("terms"), ids = data.optJSONArray("ids");
        if (names != null && ids != null && names.length() == ids.length() && !id.isEmpty()) {
            edit.putString("attendance.term.names", names.toString()).putString("attendance.term.ids", ids.toString());
        }
        long now = System.currentTimeMillis();
        if (!id.isEmpty()) edit.putString("attendance.data." + id, data.toString()).putLong("attendance.time." + id, now);
        boolean savedDefault = term.equals(currentTermName()) || (preferred.isEmpty() && !automatic && !prefs.contains("data"));
        if (savedDefault) edit.putString("data", data.toString()).putLong("time", now);
        edit.apply();
        AcademicAlerts.attendance(this, data);
        return savedDefault || !preferred.isEmpty() || (!automatic && !id.isEmpty());
    }

    private void cancelAttendanceRefresh() {
        if (attendanceRefresh == null) return;
        attendanceRefresh.cancel();
        attendanceRefresh = null;
        if (showingCurrentAttendance()) {
            if (!showSaved()) showAttendanceHome();
        }
    }

    void openCampusBrowser(String url) {
        startActivityForResult(BrowserActivity.intent(this, url), PICK_CAMPUS);
    }

    /** A portal page the user chose in the app browser: classify it and keep what the Campus tab can show. */
    void importPage(String json) {
        String note;
        try {
            Campus.Page page = CampusStore.toPage(new JSONObject(json));
            Campus.Result r = Campus.classify(page);
            if (!r.day.isEmpty() || !r.monthly.isEmpty()) {
                String term = prefs.getString("attendance.term.name", currentTermName());
                GlassDialog.show(this, new android.app.AlertDialog.Builder(this)
                        .setTitle("Save attendance for " + term + "?")
                        .setMessage("Check that the portal page belongs to this semester and profile (" + AcademicProfile.label(this) + ").")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Save", (d, w) -> {
                            String saved = CampusStore.save(prefs, page, r, System.currentTimeMillis());
                            if (campusMode) campus.render(false); else setTab(POS_CAMPUS);
                            status.setText(saved);
                        }));
                return;
            }
            note = CampusStore.save(prefs, page, r, System.currentTimeMillis());
        } catch (Exception e) {
            note = "Couldn't read that page";
        }
        if (campusMode) campus.render(false);
        else setTab(POS_CAMPUS);
        status.setText(note);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (updater.onActivityResult(requestCode)) return;
        if (requestCode == PICK_CAMPUS && campusMode) campus.render(false);
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == PICK_ATTENDANCE && !feedbackMode && !campusMode) {
                if (!showSaved()) showAttendanceHome();
                else status.setText("Saved attendance · open browser to refresh");
            }
            return;
        }
        String page = data.getStringExtra(BrowserActivity.EXTRA_PAGE_JSON);
        if (page != null) { importPage(page); return; }
        if (data.getStringExtra(BrowserActivity.EXTRA_ATTENDANCE_JSON) == null) return;
        try {
            JSONObject attendance = new JSONObject(data.getStringExtra(BrowserActivity.EXTRA_ATTENDANCE_JSON));
            if (parse(attendance.getJSONArray("rows")).length() == 0) {
                status.setText("No attendance table found in the browser page");
                return;
            }
            String preferred = preferredAttendanceId();
            if (!AttendanceTerm.accepts(preferred, AttendanceRefresh.selectedTermId(attendance))) {
                status.setText("That page is not the default semester. Change it in Semester to import another term.");
                return;
            }
            String term = attendance.optString("term", "").trim();
            if (term.isEmpty()) attendance.put("term", term = currentTermName());
            if (!attendance.has("terms")) attendance.put("terms", new JSONArray().put(term));
            if (!attendance.has("ids")) attendance.put("ids", new JSONArray().put(""));
            long now = System.currentTimeMillis();
            boolean saved = saveAttendance(attendance, false);
            if (campusMode) {
                campusMode = false;
                setTitle("Attendance");
                updateNav();
            }
            feedbackMode = false;
            render(attendance, now, true);
            status.setText("Attendance " + (saved ? "saved" : "loaded") + " from Firefox \u00B7 " + term);
        } catch (Exception e) {
            status.setText("Couldn't read attendance from the browser page");
        }
    }

    LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(15), dp(16), dp(15));
        l.setBackground(Glass.card(this, Glass.RADIUS_CARD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        l.setLayoutParams(lp);
        return l;
    }

    /** Intro card shared by the tabs: heading, body, then actions. */
    LinearLayout introCard(String heading, String body, TextView... actions) {
        LinearLayout c = card();
        TextView h = text(heading, 16, TXT, true);
        h.setTypeface(Glass.semibold());
        c.addView(h);
        TextView t = text(body, 13, DIM, false);
        t.setPadding(0, dp(4), 0, 0);
        c.addView(t);
        for (int i = 0; i < actions.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(i == 0 ? 14 : 8);
            c.addView(actions[i], lp);
        }
        return c;
    }

    /** Compact tinted label for status and advice text. */
    TextView pill(String s, int color) { return pill(s, color, 8); }

    TextView pill(String s, int color, int topMarginDp) {
        TextView t = text(s, 12, color, true);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(Glass.pill(this, color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, dp(topMarginDp), 0, 0);
        t.setLayoutParams(lp);
        return t;
    }

    /** One number with a caption, used in the hero's stat row. */
    private LinearLayout stat(String label, String value, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = Glass.tnum(text(value, 17, color, true));
        v.setTypeface(Glass.semibold());
        c.addView(v);
        TextView l = text(label, 11, DIM, false);
        l.setPadding(0, dp(1), 0, 0);
        c.addView(l);
        return c;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setLineSpacing(0f, 1.15f);
        t.setTextColor(color);
        t.setTypeface(bold ? Glass.medium() : android.graphics.Typeface.DEFAULT);
        return t;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onResume() {
        super.onResume();
        updater.onResume();
        AcademicAlerts.check(this);
        if (refreshAfterOfficial || (prefs.contains("attendance.term.names") || prefs.contains("data"))
                && System.currentTimeMillis() - prefs.getLong("attendance.lastAttempt", 0) >= AUTO_REFRESH_MS)
            maybeAutoRefresh(refreshAfterOfficial);
        refreshAfterOfficial = false;
        if (getIntent().hasExtra("alertItem")) handleAlert();
    }

    @Override
    protected void onPause() {
        updater.onPause();
        cancelAttendanceRefresh();
        super.onPause();
    }

    @Override protected void onDestroy() {
        updater.onDestroy();
        super.onDestroy();
    }
}
