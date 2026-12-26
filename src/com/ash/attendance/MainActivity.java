package com.ash.attendance;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Shows attendance from https://students.amrita.edu/client/class-attendance.
 * The app reads attendance in its in-app Firefox browser and renders the saved table natively.
 * No password is ever seen or stored by the app.
 */
public class MainActivity extends Activity {
    static final String URL = "https://students.amrita.edu/client/class-attendance";
    static final String HOST = "students.amrita.edu";
    static final String TIMETABLE_URL = "https://students.amrita.edu/client/timetable";
    static final String MARKS_URL = "https://students.amrita.edu/client/mark";
    static final String ABSENT_URL = "https://students.amrita.edu/client/absent-report";
    static final String[] FEEDBACK_URLS = {
            "https://students.amrita.edu/client/course-feedback-list",
            "https://students.amrita.edu/client/class-feedback"
    };
    static int TARGET = 75; // minimum attendance percentage
    static final String THEME_PREFS = "theme"; // key "accent" holds a ThemeColors preset id
    static final int PICK_ATTENDANCE = 41;
    static final int PICK_CAMPUS = 42;
    static final int PICK_TIMETABLE = 43;
    int planner; // 0 none, 1 timetable, 2 marks list, 3 one course
    static final long AUTO_REFRESH_MS = 5 * 60 * 1000; // avoid spamming every resume/focus flicker
    // Bottom bar positions, left to right.
    static final int POS_ATTENDANCE = 0, POS_CAMPUS = 1, POS_AUMS = 2, POS_MORE = 3, POS_FEEDBACK = 4;
    private int tab;
    private int courseFilter = AttendanceHome.FILTER_ALL;
    private String courseQuery = "";
    private boolean attendanceStale;
    private FrameLayout refreshButton;
    private EditText courseSearch;
    static String portalTerm = "";

    // Palette, filled in by applyTheme() from the phone's light/dark setting.
    static int BG, TXT, DIM, TER, ACCENT, GOOD, WARN, BAD, ON_SEL;
    static boolean dark = true;

    LinearLayout list;
    ScrollView scroll;
    private SwipeRefreshLayout pull;
    TextView titleView, status;
    SharedPreferences prefs;
    boolean feedbackMode;
    boolean campusMode;
    CampusTab campus;
    Glass.NavBar nav;
    private FrameLayout root;
    private LinearLayout shell;
    private AcademicDashboard dashboard;
    private int insetTop, insetBottom;

    void showDashboard(AcademicDashboard next) {
        if (dashboard != null) root.removeView(dashboard.scroll);
        dashboard = next;
        shell.setVisibility(next == null ? View.VISIBLE : View.INVISIBLE);
        if (next == null) {
            Glass.enter(shell);
        } else {
            next.scroll.setPadding(0, insetTop, 0, insetBottom);
            root.addView(next.scroll, new FrameLayout.LayoutParams(-1, -1));
        }
    }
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
        restorePortalTerm();
        TARGET = AcademicAlerts.prefs(this).getInt("target", 75);
        AcademicStudy.warm(this);
        updater = new AppUpdater(this);
        applyTheme(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (!dark) { // dark icons on the light bars
            int f = getWindow().getDecorView().getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(f);
        }

        root = new FrameLayout(this);
        Glass.Backdrop backdrop = new Glass.Backdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));

        // Header: clean title + concise status on the left, compact tonal icon buttons on the right.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(Glass.GUTTER), dp(Glass.PAD), dp(Glass.GUTTER), dp(Glass.GAP));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = text("", Glass.DISPLAY, TXT, true);
        Glass.heading(titleView, Glass.DISPLAY);
        status = text("", Glass.META, DIM, false);
        status.setPadding(0, dp(Glass.RULE), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        titles.addView(titleView);
        titles.addView(status);
        boolean largeText = getResources().getConfiguration().fontScale >= 1.5f;
        if (!largeText) bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        else bar.setGravity(Gravity.END);

        refreshButton = Glass.iconButton(this, Glass.IC_REFRESH, TXT,
                "Fetch from the in-app Firefox browser", v -> {
                    refresh();
                });
        bar.addView(refreshButton, new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET)));

        FrameLayout menu = Glass.iconButton(this, Glass.IC_MORE, TXT,
                getString(R.string.app_menu), anchor -> GlassDialog.menu(this,
                        new String[]{"CGPA calculator", "Theme colour", "Student profile · " + AcademicProfile.label(this), "Offline files", "Notifications", "How it works", getString(R.string.update_check)},
                        (d, i) -> {
                            if (i == 0) CgpaDialog.show(this);
                            else if (i == 1) pickThemeColour();
                            else if (i == 2) AcademicProfile.choose(this);
                            else if (i == 3) OfflineFiles.show(this);
                            else if (i == 4) AcademicAlerts.settings(this);
                            else if (i == 5) Intro.show(this, null);
                            else updater.check();
                        }));
        LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET));
        menuParams.setMarginStart(dp(Glass.GAP));
        bar.addView(menu, menuParams);


        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(Glass.INSET), dp(Glass.XS), dp(Glass.INSET), dp(Glass.ROOM + Glass.PAD));
        Glass.Column column = new Glass.Column(this, Glass.PAGE_WIDTH);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(bar);
        if (largeText) {
            titles.setPadding(dp(Glass.GUTTER), 0, dp(Glass.GUTTER), dp(Glass.GAP));
            page.addView(titles);
        }
        page.addView(list);
        column.addView(page, new FrameLayout.LayoutParams(-1, -2));
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        pull = new SwipeRefreshLayout(this);
        pull.setColorSchemeColors(ACCENT);
        pull.setProgressBackgroundColorSchemeColor(Glass.palette.card());
        pull.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        pull.setOnRefreshListener(this::refreshAttendance);
        shell.addView(pull, new LinearLayout.LayoutParams(-1, 0, 1));

        nav = new Glass.NavBar(this);
        String[] names = {"Home", "Campus", "AUMS", "More"};
        int[] icons = {Glass.IC_HOME, Glass.IC_CAMPUS, Glass.IC_BOOK, Glass.IC_MORE};
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            nav.add(names[i], icons[i], v -> setTab(which));
        }
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            bar.setPadding(dp(Glass.GUTTER), dp(Glass.PAD) + ins.getSystemWindowInsetTop(), dp(Glass.GUTTER), dp(Glass.GAP));
            insetTop = ins.getSystemWindowInsetTop();
            insetBottom = ins.getSystemWindowInsetBottom();
            nav.setBottomInset(insetBottom);
            if (dashboard != null) dashboard.scroll.setPadding(0, insetTop, 0, insetBottom);
            return ins.consumeSystemWindowInsets();
        });
        updateNav();
        setContentView(root);

        campus = new CampusTab(this);
        if (b != null) {
            kind = b.getInt("kind");
            courseFilter = b.getInt("courseFilter");
            courseQuery = b.getString("courseQuery", "");
        }
        setTab(b == null ? POS_ATTENDANCE : b.getInt("tab"));
        Intro.showIfNeeded(this, () -> updater.checkQuiet());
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
            setStatus("This alert belongs to another student profile");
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
        out.putInt("tab", tab);
        out.putInt("courseFilter", courseFilter);
        out.putString("courseQuery", courseQuery);
        out.putInt("kind", kind);
    }

    /** The accent the user chose in Theme colour; Editorial Contrast when none is saved. */
    static ThemeColors.Preset currentPreset(Context c) {
        return ThemeColors.byId(c.getSharedPreferences(THEME_PREFS, MODE_PRIVATE).getString("accent", null));
    }

    /** Obsidian dark surfaces or crisp light paper, with the chosen accent. Used by every activity. */
    static void applyTheme(Context c) {
        dark = (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        ThemeColors.Palette colors = Glass.palette = dark ? ThemeColors.NIGHT : ThemeColors.DAY;
        ThemeColors.Preset accent = currentPreset(c);
        BG = colors.base();
        TXT = colors.ink();
        DIM = TER = colors.muted();
        GOOD = colors.good();
        WARN = colors.warn();
        BAD = colors.bad();
        ACCENT = dark ? accent.darkAccent : accent.lightAccent;
        Glass.fill = accent.lightAccent;
        ON_SEL = ThemeColors.PAPER;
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
        nav.select(feedbackMode ? POS_MORE : tab);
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
        if (dashboard != null) showDashboard(null);
        scrollTop();
        this.tab = tab;
        planner = 0;
        campusMode = tab == POS_CAMPUS || tab == POS_AUMS;
        feedbackMode = tab == POS_FEEDBACK;
        pull.setEnabled(onHome());
        pull.setRefreshing(onHome() && attendanceRefresh != null);
        status.setMinimumHeight(0);
        refreshButton.setVisibility(tab == POS_MORE ? View.GONE : View.VISIBLE);
        Glass.setIcon(refreshButton, campusMode || feedbackMode ? Glass.IC_LINK : Glass.IC_REFRESH, TXT,
                tab == POS_AUMS ? "Open AUMS" : campusMode ? "Open student portal"
                        : feedbackMode ? "Open feedback" : "Refresh attendance");
        updateNav();
        if (campusMode) campus.show(tab == POS_AUMS);
        else if (feedbackMode) {
            setTitle("Feedback");
            showFeedbackHome();
        } else if (tab == POS_MORE) more();
        else if (!showSaved()) {
            if (attendanceRefresh == null) showAttendanceHome();
            else loadingAttendance();
        }
        Glass.enter(scroll);
    }

    boolean onHome() { return tab == POS_ATTENDANCE; }

    @Override public void onBackPressed() {
        if (Intro.showing()) {
            getSharedPreferences("theme", 0).edit().putBoolean("intro.seen", true).apply();
            Intro.dismiss();
            updater.checkQuiet();
        }
        else if (dashboard != null) dashboard.back();
        else if (planner == 3) PlannerPages.marks(this);
        else if (planner != 0) { planner = 0; setTab(tab); }
        else if (feedbackMode) setTab(POS_MORE);
        else if (!onHome()) setTab(POS_ATTENDANCE);
        else super.onBackPressed();
    }

    private void more() {
        list.removeAllViews();
        setTitle("More");
        setStatus("");
        list.addView(link(Glass.IC_PERSON, "Student profile", AcademicProfile.label(this), v -> AcademicProfile.choose(this)));
        list.addView(link(Glass.IC_FEEDBACK, "Feedback", "", v -> setTab(POS_FEEDBACK)));
        list.addView(link(Glass.IC_GRAPH, "CGPA calculator", "", v -> CgpaDialog.show(this)));
        list.addView(link(Glass.IC_DOWNLOAD, "Offline files", "", v -> OfflineFiles.show(this)));
        list.addView(link(Glass.IC_PALETTE, "Theme colour", currentPreset(this).name, v -> pickThemeColour()));
        list.addView(link(Glass.IC_CLOCK, "Notifications", "", v -> AcademicAlerts.settings(this)));
        list.addView(link(Glass.IC_BOOK, "How it works", "", v -> Intro.show(this, null)));
        list.addView(link(Glass.IC_REFRESH, getString(R.string.update_check), "", v -> updater.check()));
    }

    void setStatus(String s) {
        String text = s == null ? "" : s;
        status.setText(text);
        status.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    void setTitle(String s) {
        titleView.setOnTouchListener(null);
        titleView.setOnClickListener(null);
        titleView.setClickable(false);
        titleView.setContentDescription(null);
        titleView.setMinHeight(0);
        titleView.setText(s);
    }

    void refresh() {
        if (campusMode) campus.refresh();
        else if (feedbackMode) openFeedback(kind);
        else refreshAttendance();
    }

    private void refreshAttendance() {
        if (attendanceRefresh != null) return;
        if (!AcademicProfile.online(this)) {
            pull.setRefreshing(false);
            status.setMinimumHeight(status.getHeight());
            setStatus("Offline · Reconnect to refresh");
        } else if (!showingCurrentAttendance() || displayedAttendanceTerm == null) {
            pull.setRefreshing(false);
            openAttendanceBrowser(URL);
        } else {
            maybeAutoRefresh(true);
        }
    }

    // Reserve the first result's footprint without presenting placeholder academic values.
    void loadingAttendance() {
        setStatus("Updating…");
        list.removeAllViews();
        try {
            addAttendanceTermPicker(new JSONArray(prefs.getString("attendance.term.names", "[]")),
                    new JSONArray(prefs.getString("attendance.term.ids", "[]")),
                    prefs.getString("attendance.term.name", "Current semester (automatic)"));
        } catch (org.json.JSONException ignored) { }
        list.addView(attendanceHero("Overall attendance", 0, 0, 0, 0, true));
        TextView heading = text("My Courses", Glass.SECTION, TXT, true);
        Glass.section(heading);
        heading.setMinimumHeight(dp(Glass.TARGET));
        heading.setGravity(Gravity.CENTER_VERTICAL);
        list.addView(heading);
        for (int i = 0; i < 4; i++) {
            LinearLayout row = card();
            row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            for (int width : new int[]{Glass.TARGET * 3, Glass.TARGET * 2}) {
                View line = new View(this);
                line.setBackground(Glass.surface(this, Glass.RADIUS_TAG));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(Glass.PAD));
                lp.topMargin = dp(Glass.XS);
                row.addView(line, lp);
            }
            list.addView(row);
        }
    }

    void showAttendanceHome() {
        setTitle("Attendance");
        list.removeAllViews();
        String preferred = prefs.getString("attendance.term.name", "");
        displayedAttendanceTerm = null;
        displayedAttendanceId = null;
        setStatus(preferred.isEmpty() ? "" : AcademicFormat.term(preferred));
        try {
            addAttendanceTermPicker(new JSONArray(prefs.getString("attendance.term.names", "[]")),
                    new JSONArray(prefs.getString("attendance.term.ids", "[]")),
                    preferred.isEmpty() ? "Current semester (automatic)" : preferred);
        } catch (org.json.JSONException ignored) { }
        boolean online = AcademicProfile.online(this);
        list.addView(hero(online ? "Sign in" : "You’re offline"));
        if (online) {
            TextView start = action("Sign in", true);
            start.setOnClickListener(v -> openAttendanceBrowser(URL));
            LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(-1, -2);
            startLp.topMargin = dp(Glass.GAP);
            list.addView(start, startLp);
            addSignInFallbacks();
        }
        addHomeShortcuts();
        list.addView(link(Glass.IC_PERSON, "Student profile", AcademicProfile.label(this), v -> AcademicProfile.choose(this)));
    }

    void showFeedbackHome() {
        list.removeAllViews();
        setStatus("");
        list.addView(link(Glass.IC_FEEDBACK, "Course feedback", "", v -> openFeedback(0)));
        list.addView(link(Glass.IC_FEEDBACK, "Class TLP feedback", "", v -> openFeedback(1)));
    }

    LinearLayout heroLink(String title, String description, View.OnClickListener click) {
        LinearLayout c = hero(title);
        TextView body = text(description, Glass.BODY, ON_SEL, false);
        body.setPadding(0, dp(Glass.GAP), dp(Glass.GAP), 0);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new Glass.IconView(this, Glass.IC_CHEVRON_RIGHT, ON_SEL),
                new LinearLayout.LayoutParams(dp(Glass.ROOM), dp(Glass.ROOM)));
        c.addView(row);
        c.setOnClickListener(click);
        Glass.pressable(c);
        return c;
    }

    LinearLayout hero(String title) {
        LinearLayout c = card();
        c.setPadding(dp(Glass.GUTTER), dp(Glass.GUTTER), dp(Glass.GUTTER), dp(Glass.GUTTER));
        c.setBackground(Glass.selected(this, Glass.RADIUS_SHEET));
        TextView heading = text(title, Glass.HERO, ON_SEL, true);
        Glass.heading(heading, Glass.HERO);
        c.addView(heading);
        return c;
    }

    LinearLayout link(int icon, String title, String description, View.OnClickListener click) {
        LinearLayout c = card();
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        if (icon >= 0) c.addView(new Glass.IconView(this, icon, ACCENT), new LinearLayout.LayoutParams(dp(Glass.ROOM), dp(Glass.ROOM)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(icon < 0 ? 0 : dp(Glass.PAD), 0, dp(Glass.GAP), 0);
        copy.addView(text(title, Glass.LEAD, TXT, true));
        if (!description.isEmpty()) copy.addView(text(description, Glass.CAPTION, DIM, false));
        c.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(new Glass.IconView(this, Glass.IC_CHEVRON_RIGHT, DIM), new LinearLayout.LayoutParams(dp(Glass.ICON), dp(Glass.ICON)));
        c.setOnClickListener(click);
        Glass.pressable(c);
        return c;
    }

    void openFeedback(int which) {
        kind = which;
        startActivity(BrowserActivity.intent(this, FEEDBACK_URLS[which]));
    }

    static String calendarTermName() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int y = c.get(java.util.Calendar.YEAR), m = c.get(java.util.Calendar.MONTH) + 1;
        int start = m >= 7 ? y : y - 1;                       // Jul-Dec: odd semester, Jan-Jun: even
        return start + "-" + String.format(java.util.Locale.ROOT, "%02d", (start + 1) % 100) + (m >= 7 ? " Odd Sem" : " Even Sem");
    }

    /** Prefer the portal’s last reported current term. The calendar guess is only a first-run fallback. */
    static String currentTermName() {
        return portalTerm.isEmpty() ? calendarTermName() : portalTerm;
    }

    private void restorePortalTerm() {
        portalTerm = prefs.getString("attendance.portal.current", "").trim();
        if (!portalTerm.isEmpty()) return;
        try {
            String json = prefs.getString("data", null);
            if (json != null) portalTerm = new JSONObject(json).optString("term").trim();
        } catch (Exception ignored) { }
    }

    void rememberPortalTerm(String term) {
        if (term == null || term.trim().isEmpty()) return;
        portalTerm = term.trim();
        prefs.edit().putString("attendance.portal.current", portalTerm).apply();
    }



    private String preferredAttendanceId() { return prefs.getString("attendance.term.id", ""); }

    boolean showSaved() {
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
            render(j, prefs.getLong(timeKey, 0));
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
        String[] captions = labels.stream().map(AcademicFormat::term).toArray(String[]::new);
        GlassDialog.show(this, new android.app.AlertDialog.Builder(this).setTitle("Default semester")
                .setAdapter(GlassDialog.choices(this, captions, choices.indexOf(preferredAttendanceId())), (d, i) -> {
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
        t.setPadding(dp(Glass.PAD), dp(Glass.GAP), dp(Glass.PAD), dp(Glass.GAP));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(Glass.RULE), 0, dp(Glass.GAP));
        t.setLayoutParams(lp);

        TextView cap = text("Semester", Glass.META, DIM, true);
        t.addView(cap);

        TextView value = text(AcademicFormat.term(caption), Glass.LABEL, TXT, true);
        value.setGravity(Gravity.END);

        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, -2, 1);
        vp.setMarginStart(dp(Glass.PAD));
        t.addView(value, vp);

        Glass.IconView chevron = new Glass.IconView(this, Glass.IC_CHEVRON_DOWN, ACCENT, 16);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(Glass.GUTTER), dp(Glass.GUTTER));
        cp.setMarginStart(dp(Glass.TRACK));
        t.addView(chevron, cp);

        t.setContentDescription("Semester, " + AcademicFormat.term(term) + ", change default");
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
                o.put("leave", dl);
                o.put("pct", pct);
                out.put(o);
            } catch (Exception skip) { /* not a data row */ }
        }
        return out;
    }

    void render(JSONObject data, long time) {
        if (!onHome()) return;
        try {
            JSONArray courses = parse(data.getJSONArray("rows"));
            list.removeAllViews();
            int T = 0, A = 0, absent = 0, leave = 0;
            for (int i = 0; i < courses.length(); i++) {
                T += courses.getJSONObject(i).getInt("total");
                A += courses.getJSONObject(i).getInt("attended");
                absent += courses.getJSONObject(i).getInt("absent");
                leave += courses.getJSONObject(i).getInt("leave");
            }
            String term = data.optString("term", "").trim();
            displayedAttendanceTerm = term;
            displayedAttendanceId = AttendanceRefresh.selectedTermId(data);
            setTitle("Attendance");
            String bits = AcademicProfile.online(this) ? "" : "Offline";
            if (!term.isEmpty()) bits += (bits.isEmpty() ? "" : " · ") + AcademicFormat.term(term);
            if (time > 0) bits += (bits.isEmpty() ? "" : " · ") + CampusTab.ago(time);
            setStatus(bits);

            final JSONArray tn = data.optJSONArray("terms"), ti = data.optJSONArray("ids");
            addAttendanceTermPicker(tn, ti, term);
            if (courses.length() == 0) {
                setStatus(term.isEmpty() ? "" : AcademicFormat.term(term));
                LinearLayout none = card();
                none.addView(text("No attendance yet", Glass.LABEL, DIM, false));
                String termFetch = displayedAttendanceId.isEmpty() ? URL : AttendanceRefresh.termUrl(displayedAttendanceId);
                TextView fetch = action("Fetch attendance in browser", true);
                fetch.setOnClickListener(v -> openAttendanceBrowser(termFetch));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(Glass.PAD);
                none.addView(fetch, lp);
                list.addView(none);
                addSignInFallbacks();
                return;
            }

            if (attendanceStale) list.addView(refreshRecovery());
            list.addView(attendanceHero("Overall attendance", A, T, absent, leave));
            LinearLayout skip = PlannerPages.skipCard(this);
            if (skip != null) list.addView(skip);

            java.util.ArrayList<JSONObject> items = new java.util.ArrayList<>();
            int below = 0;
            for (int i = 0; i < courses.length(); i++) {
                JSONObject c = courses.getJSONObject(i);
                items.add(c);
                if (AttendanceHome.belowTarget(c.getDouble("pct"), c.getInt("total"), TARGET)) below++;
            }
            items.sort((left, right) -> {
                try {
                    String leftTitle = campus.courseName("attendance:" + term + ":" + left.getString("code"),
                            left.getString("code"), left.getString("name"));
                    String rightTitle = campus.courseName("attendance:" + term + ":" + right.getString("code"),
                            right.getString("code"), right.getString("name"));
                    return AttendanceHome.compare(left.getDouble("pct"), left.getInt("total"), leftTitle,
                            right.getDouble("pct"), right.getInt("total"), rightTitle, TARGET);
                } catch (org.json.JSONException e) {
                    return 0;
                }
            });

            LinearLayout section = new LinearLayout(this);
            section.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = text("My Courses", Glass.SECTION, TXT, true);
            Glass.section(title);
            section.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView count = text(courses.length() + (courses.length() == 1 ? " course" : " courses"), Glass.CAPTION, DIM, false);
            section.addView(count);
            section.setMinimumHeight(dp(Glass.TARGET));
            list.addView(section);

            if (courses.length() > 4) addCourseSearch();
            addCourseFilters(below);

            int shown = 0;
            for (JSONObject c : items) {
                String code = c.getString("code");
                String name = c.getString("name");
                String courseTitle = campus.courseName("attendance:" + term + ":" + code, code, name);
                int t = c.getInt("total"), attended = c.getInt("attended");
                double pct = c.getDouble("pct");
                if (!AttendanceHome.matches(code, name, courseTitle, pct, t, courseFilter, courseQuery, TARGET)) continue;
                shown++;
                String detail = t == 0 ? code + " · No classes yet" : code + " · " + attended + "/" + t + " · " + cardAdvice(attended, t);
                LinearLayout row = link(-1, courseTitle, detail, v -> AcademicDashboard.showAttendance(this, c, term));
                LinearLayout copy = (LinearLayout) row.getChildAt(0);
                TextView value = Glass.tnum(text(t == 0 ? "—" : AcademicFormat.percent(pct),
                        Glass.LEAD, t == 0 ? DIM : colorFor(pct), true));
                if (Glass.narrow(this)) copy.addView(value);
                else row.addView(value, 1);
                list.addView(row);
            }
            if (shown == 0) {
                LinearLayout empty = card();
                empty.addView(text(courseFilter == AttendanceHome.FILTER_BELOW
                        ? "No course is below your attendance target."
                        : "No course matches that search.", Glass.LABEL, DIM, false));
                list.addView(empty);
            }
            addHomeShortcuts();
            TextView fetch = action("Update from portal", false);
            fetch.setOnClickListener(v -> openAttendanceBrowser(URL));
            LinearLayout.LayoutParams fetchParams = new LinearLayout.LayoutParams(-1, -2);
            fetchParams.topMargin = dp(Glass.GAP);
            list.addView(fetch, fetchParams);
        } catch (Exception e) {
            setStatus("Could not display this attendance record");
        }
    }

    LinearLayout attendanceHero(String title, int attended, int total, int absent, int leave) {
        return attendanceHero(title, attended, total, absent, leave, false);
    }

    private LinearLayout attendanceHero(String title, int attended, int total, int absent, int leave, boolean loading) {
        LinearLayout panel = hero(title);
        TextView eyebrow = (TextView) panel.getChildAt(0);
        eyebrow.setTypeface(Glass.semibold());
        eyebrow.setTextSize(Glass.META);
        eyebrow.setLetterSpacing(.09f);
        eyebrow.setAllCaps(true);
        double ratio = total == 0 ? 0 : 100.0 * attended / total;
        TextView value = Glass.tnum(text(total == 0 ? "—" : AcademicFormat.percent(ratio), Glass.NUMBER, ON_SEL, true));
        value.setTypeface(Glass.display(this));
        LinearLayout metric = new LinearLayout(this);
        android.content.res.Configuration config = getResources().getConfiguration();
        boolean stacked = config.screenWidthDp / config.fontScale < 390;
        metric.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        metric.setGravity(Gravity.CENTER_VERTICAL);
        metric.addView(value, stacked ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(metric);
        if (loading || total > 0) {
            String state = ratio >= TARGET ? "Target met" : "Below target";
            TextView badge = text((loading ? "Target" : state) + " · " + AcademicFormat.percent(TARGET), Glass.META, Glass.fill, true);
            badge.setBackground(Glass.paper(this));
            badge.setPadding(dp(Glass.GAP), dp(Glass.XS), dp(Glass.GAP), dp(Glass.XS));
            metric.addView(badge, new LinearLayout.LayoutParams(-2, -2));
            Glass.Bar progress = new Glass.Bar(this, TARGET);
            progress.set(ratio, ON_SEL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(Glass.TRACK));
            lp.setMargins(0, dp(Glass.INSET), 0, dp(Glass.PAD));
            panel.addView(progress, lp);
        }
        LinearLayout stats = new LinearLayout(this);
        if (Glass.narrow(this)) stats.setOrientation(LinearLayout.VERTICAL);
        for (String label : new String[]{"Present", "Absent", "Total"}) {
            int number = label.equals("Present") ? attended : label.equals("Absent") ? absent : total;
            boolean stack = stats.getOrientation() == LinearLayout.VERTICAL;
            TextView stat = Glass.tnum(text(label + (stack ? "  " : "\n") + (loading ? "—" : number), Glass.LABEL, ON_SEL, true));
            stats.addView(stat, stack ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1));
        }
        panel.addView(stats);
        TextView hint = text(loading ? "Waiting for the student portal…" : (leave > 0 ? "Includes " + leave + " duty leave · " : "") + advice(attended, total), Glass.CAPTION, ON_SEL, false);
        hint.setPadding(0, dp(Glass.GAP), 0, 0);
        panel.addView(hint);
        return panel;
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
        return "Attend next " + x + " class" + (x == 1 ? "" : "es") + " to reach " + AcademicFormat.percent(TARGET);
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
        TextView t = text(label, Glass.LABEL, primary ? ON_SEL : TXT, true);
        Glass.control(t, primary, false);
        return t;
    }

    TextView chip(String label, boolean selected) {
        TextView chip = text(label, Glass.LABEL, selected ? ACCENT : DIM, selected);
        chip.setPadding(dp(Glass.XS), dp(Glass.GAP), dp(Glass.PAD), dp(Glass.GAP));
        chip.setMinHeight(dp(Glass.TARGET));
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(null);
        if (selected) chip.setPaintFlags(chip.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        Glass.pressable(chip);
        return chip;
    }

    private void addHomeShortcuts() {
        list.addView(link(Glass.IC_CLOCK, "Timetable", "", v -> PlannerPages.timetable(this)));
        list.addView(link(Glass.IC_GRAPH, "Marks", "", v -> PlannerPages.marks(this)));
        list.addView(link(Glass.IC_BOOK, "AUMS", "", v -> setTab(POS_AUMS)));
    }

    JSONArray attendanceCourses() {
        try {
            String preferred = preferredAttendanceId();
            String key = preferred.isEmpty() ? "data" : "attendance.data." + preferred;
            String json = prefs.getString(key, null);
            if (json == null) json = prefs.getString("data", null);
            if (json == null) return new JSONArray();
            return parse(new JSONObject(json).getJSONArray("rows"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    void pickTimetableImage() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        try { startActivityForResult(pick, PICK_TIMETABLE); }
        catch (ActivityNotFoundException e) { setStatus("No image picker is available on this phone"); }
    }

    private void addSignInFallbacks() {
        TextView chrome = action("Open in Chrome or Edge", false);
        chrome.setOnClickListener(v -> openPortalExternally(URL));
        LinearLayout.LayoutParams chromeLp = new LinearLayout.LayoutParams(-1, -2);
        chromeLp.topMargin = dp(Glass.GAP);
        list.addView(chrome, chromeLp);
        if (getPackageManager().getLaunchIntentForPackage("com.myamrita.studentportal") != null) {
            TextView official = action("Open official myAmrita", false);
            official.setOnClickListener(v -> openOfficial());
            LinearLayout.LayoutParams officialLp = new LinearLayout.LayoutParams(-1, -2);
            officialLp.topMargin = dp(Glass.GAP);
            list.addView(official, officialLp);
        }
    }

    private LinearLayout refreshRecovery() {
        LinearLayout card = card();
        card.addView(text("Could not refresh", Glass.LEAD, TXT, true));
        TextView retry = action("Try again", true);
        retry.setOnClickListener(v -> {
            attendanceStale = false;
            refreshAttendance();
        });
        card.addView(retry, gapTop(Glass.PAD));
        TextView chrome = action("Open in Chrome or Edge", false);
        chrome.setOnClickListener(v -> openPortalExternally(URL));
        card.addView(chrome, gapTop(Glass.GAP));
        return card;
    }

    private LinearLayout.LayoutParams gapTop(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        return lp;
    }

    private void addCourseSearch() {
        boolean restore = courseSearch != null && courseSearch.hasFocus();
        int start = restore ? courseSearch.getSelectionStart() : courseQuery.length();
        int end = restore ? courseSearch.getSelectionEnd() : courseQuery.length();
        courseSearch = new EditText(this);
        courseSearch.setSingleLine(true);
        courseSearch.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        courseSearch.setHint("Search courses");
        Glass.field(courseSearch, "Search courses");
        courseSearch.setText(courseQuery);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(Glass.GAP);
        list.addView(courseSearch, lp);
        courseSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                String next = s == null ? "" : s.toString();
                if (next.equals(courseQuery)) return;
                int cursor = courseSearch == null ? next.length() : courseSearch.getSelectionStart();
                courseQuery = next;
                if (showSaved() && courseSearch != null) {
                    courseSearch.requestFocus();
                    int length = courseSearch.getText().length();
                    courseSearch.setSelection(Math.min(Math.max(cursor, 0), length));
                }
            }
        });
        if (restore) {
            courseSearch.requestFocus();
            int length = courseSearch.getText().length();
            courseSearch.setSelection(Math.min(Math.max(start, 0), length), Math.min(Math.max(end, 0), length));
        }
    }

    private void addCourseFilters(int below) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView all = chip("All", courseFilter == AttendanceHome.FILTER_ALL);
        all.setOnClickListener(v -> {
            courseFilter = AttendanceHome.FILTER_ALL;
            showSaved();
        });
        TextView shortage = chip(below == 0 ? "Below target" : "Below target · " + below,
                courseFilter == AttendanceHome.FILTER_BELOW);
        shortage.setOnClickListener(v -> {
            courseFilter = AttendanceHome.FILTER_BELOW;
            showSaved();
        });
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
        chipLp.setMarginEnd(dp(Glass.GAP));
        chipLp.bottomMargin = dp(Glass.GAP);
        row.addView(all, chipLp);
        row.addView(shortage);
        list.addView(row);
    }

    void openPortalExternally(String url) {
        java.util.ArrayList<Intent> browsers = new java.util.ArrayList<>();
        Uri target = Uri.parse(url);
        for (String pkg : new String[]{"com.android.chrome", "com.microsoft.emmx"}) {
            Intent intent = new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
            if (intent.resolveActivity(getPackageManager()) != null) browsers.add(intent);
        }
        try {
            if (browsers.isEmpty()) {
                startActivity(new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE));
            } else if (browsers.size() == 1) {
                startActivity(browsers.get(0));
            } else {
                Intent chooser = Intent.createChooser(browsers.get(0), "Open Amrita");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{browsers.get(1)});
                startActivity(chooser);
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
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
            if (showingCurrentAttendance() && !showSaved()) showAttendanceHome();
            return;
        }
        autoAttempt = now;
        prefs.edit().putLong("attendance.lastAttempt", System.currentTimeMillis()).apply();
        if (showingCurrentAttendance()) {
            // Leave the cached list, timestamp and scroll offset intact while the request runs.
            status.setMinimumHeight(status.getHeight());
            if (displayedAttendanceTerm == null) loadingAttendance();
            else status.announceForAccessibility("Updating attendance");
            pull.setRefreshing(true);
        }
        attendanceRefresh = new AttendanceRefresh(preferredAttendanceId(), data -> {
            attendanceRefresh = null;
            pull.setRefreshing(false);
            if (data != null && saveAttendance(data, true)) {
                attendanceStale = false;
                if (showingCurrentAttendance()) showSaved();
            } else if (showingCurrentAttendance()) {
                if (displayedAttendanceTerm == null) {
                    showAttendanceHome();
                    setStatus("Sign in to refresh attendance");
                } else {
                    attendanceStale = true;
                    showSaved();
                    setStatus("Refresh failed · Showing saved attendance");
                }
            }
        });
        attendanceRefresh.start(this);
    }

    private boolean showingCurrentAttendance() {
        if (!onHome()) return false;
        if (displayedAttendanceTerm == null) return true; // Empty home can accept the first result.
        String preferred = preferredAttendanceId();
        return preferred.isEmpty() || preferred.equals(displayedAttendanceId);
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
        boolean savedDefault = preferred.isEmpty() || term.equals(currentTermName())
                || (!automatic && !prefs.contains("data"));
        if (savedDefault) {
            edit.putString("data", data.toString()).putLong("time", now);
            if (!term.isEmpty()) {
                portalTerm = term;
                edit.putString("attendance.portal.current", portalTerm);
            }
        }
        edit.apply();
        AcademicAlerts.attendance(this, data);
        return savedDefault || !preferred.isEmpty() || (!automatic && !id.isEmpty());
    }

    private void cancelAttendanceRefresh() {
        if (attendanceRefresh == null) return;
        pull.setRefreshing(false);
        attendanceRefresh.cancel();
        attendanceRefresh = null;
        if (showingCurrentAttendance()) {
            if (!showSaved()) showAttendanceHome();
        }
    }

    String attendanceTermId() {
        String preferred = preferredAttendanceId();
        if (!preferred.isEmpty()) return preferred;
        if (displayedAttendanceId != null && !displayedAttendanceId.isEmpty()) return displayedAttendanceId;
        try {
            String json = prefs.getString("data", null);
            if (json != null) return AttendanceRefresh.selectedTermId(new JSONObject(json));
        } catch (Exception ignored) { }
        return "";
    }

    String attendancePortalUrl() {
        String id = attendanceTermId();
        return id.isEmpty() ? URL : AttendanceRefresh.termUrl(id);
    }

    String absentPortalUrl() {
        String id = attendanceTermId();
        return id.isEmpty() ? ABSENT_URL : ABSENT_URL + "?academic_term_id=" + Uri.encode(id);
    }

    String marksPortalUrl() {
        String id = attendanceTermId();
        return id.isEmpty() ? MARKS_URL : MARKS_URL + "?academic_term_id=" + Uri.encode(id);
    }

    String timetablePortalUrl() {
        String id = attendanceTermId();
        return id.isEmpty() ? TIMETABLE_URL : TIMETABLE_URL + "?academic_term_id=" + Uri.encode(id);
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
                String seen = page.path.isEmpty() ? "the portal page" : page.path;
                GlassDialog.show(this, new android.app.AlertDialog.Builder(this)
                        .setTitle("Save attendance for " + AcademicFormat.term(term) + "?")
                        .setMessage("Opened " + seen + ".\n\nSave only if that page is " + AcademicFormat.term(term)
                                + " for " + AcademicProfile.label(this) + ".")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Save", (d, w) -> {
                            String saved = CampusStore.save(prefs, page, r, System.currentTimeMillis());
                            setTab(POS_CAMPUS);
                            setStatus(saved);
                        }));
                return;
            }
            note = CampusStore.save(prefs, page, r, System.currentTimeMillis());
        } catch (Exception e) {
            note = "Couldn't read that page";
        }
        setTab(POS_CAMPUS);
        setStatus(note);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (updater.onActivityResult(requestCode)) return;
        if (requestCode == PICK_TIMETABLE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                if (TimetableStore.saveImage(this, data.getData())) PlannerPages.timetable(this);
                else setStatus("Could not save that timetable image");
            }
            return;
        }
        if (requestCode == PICK_CAMPUS) {
            if (campusMode) campus.render();
            if (dashboard != null) dashboard.reload();
        }
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == PICK_ATTENDANCE && onHome()) {
                if (!showSaved()) showAttendanceHome();
                else setStatus((status.getText() == null ? "" : status.getText().toString()) + " · Saved");
            }
            return;
        }
        String page = data.getStringExtra(BrowserActivity.EXTRA_PAGE_JSON);
        if (page != null) { importPage(page); return; }
        if (data.getStringExtra(BrowserActivity.EXTRA_ATTENDANCE_JSON) == null) return;
        try {
            JSONObject attendance = new JSONObject(data.getStringExtra(BrowserActivity.EXTRA_ATTENDANCE_JSON));
            if (parse(attendance.getJSONArray("rows")).length() == 0) {
                setStatus("No attendance table found in the browser page");
                return;
            }
            String preferred = preferredAttendanceId();
            if (!AttendanceTerm.accepts(preferred, AttendanceRefresh.selectedTermId(attendance))) {
                setStatus("That page is not the default semester. Change it in Semester to import another term.");
                return;
            }
            String term = attendance.optString("term", "").trim();
            if (term.isEmpty()) attendance.put("term", term = currentTermName());
            if (!attendance.has("terms")) attendance.put("terms", new JSONArray().put(term));
            if (!attendance.has("ids")) attendance.put("ids", new JSONArray().put(""));
            long now = System.currentTimeMillis();
            boolean saved = saveAttendance(attendance, false);
            attendanceStale = false;
            if (!onHome()) setTab(POS_ATTENDANCE);
            render(attendance, now);
            setStatus((saved ? "Saved" : "Loaded") + " · " + AcademicFormat.term(term));
        } catch (Exception e) {
            setStatus("Couldn't read attendance from the browser page");
        }
    }

    LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        Glass.cardLayout(l);
        return l;
    }

    /** Compact tinted label for status and advice text. */
    TextView pill(String s, int color) { return pill(s, color, Glass.GAP); }

    TextView pill(String s, int color, int topMarginDp) {
        TextView t = text(s, Glass.META, color, true);
        t.setPadding(dp(Glass.GAP), dp(Glass.XS), dp(Glass.GAP), dp(Glass.XS));
        t.setBackground(Glass.pill(this, color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, dp(topMarginDp), 0, 0);
        t.setLayoutParams(lp);
        return t;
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
        if (!Intro.showing()) updater.checkQuiet();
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
