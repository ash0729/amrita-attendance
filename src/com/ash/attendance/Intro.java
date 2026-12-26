package com.ash.attendance;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** First-run walkthrough. Screens stay quiet; this is where the features are shown. */
final class Intro {
    private static final String PREFS = "theme";
    private static final String SEEN = "intro.seen";
    private static final String[] TITLES = {"Attendance", "Timetable", "Marks", "AUMS"};
    private static final String[] LINES = {
            "Sign in once. Numbers stay on this phone.",
            "Add a photo and periods. Skip advice uses both.",
            "Type a score. Conversion happens as you type.",
            "Open a page. Grades and files stay saved."
    };
    private static View overlay;

    private Intro() { }

    static boolean showing() { return overlay != null && overlay.getParent() != null; }

    static void showIfNeeded(MainActivity a, Runnable after) {
        if (a.getSharedPreferences(PREFS, 0).getBoolean(SEEN, false)) {
            if (after != null) after.run();
            return;
        }
        show(a, after);
    }

    static void show(MainActivity a, Runnable after) {
        dismiss();
        FrameLayout root = a.findViewById(android.R.id.content);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setBackgroundColor(MainActivity.BG);
        page.setPadding(a.dp(Glass.GUTTER), a.dp(Glass.ROOM * 2), a.dp(Glass.GUTTER), a.dp(Glass.ROOM));
        page.setClickable(true);

        TextView skip = a.text("Skip", Glass.LABEL, MainActivity.DIM, true);
        skip.setGravity(Gravity.END);
        skip.setMinHeight(a.dp(Glass.TARGET));
        skip.setPadding(0, a.dp(Glass.GAP), 0, a.dp(Glass.GAP));
        Glass.pressable(skip);
        page.addView(skip, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView title = a.text("", Glass.DISPLAY, MainActivity.TXT, true);
        Glass.heading(title, Glass.DISPLAY);
        title.setGravity(Gravity.CENTER);
        body.addView(title);

        TextView line = a.text("", Glass.LEAD, MainActivity.DIM, false);
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, a.dp(Glass.PAD), 0, 0);
        body.addView(line);

        LinearLayout dots = new LinearLayout(a);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, a.dp(Glass.ROOM), 0, a.dp(Glass.ROOM));
        View[] marks = new View[TITLES.length];
        for (int i = 0; i < marks.length; i++) {
            View dot = new View(a);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(Glass.GAP), a.dp(Glass.GAP));
            lp.setMargins(a.dp(Glass.XS), 0, a.dp(Glass.XS), 0);
            dots.addView(dot, lp);
            marks[i] = dot;
        }
        page.addView(dots);

        TextView next = a.action("Next", true);
        page.addView(next, new LinearLayout.LayoutParams(-1, -2));

        final int[] step = {0};
        Runnable paint = () -> {
            title.setText(TITLES[step[0]]);
            line.setText(LINES[step[0]]);
            next.setText(step[0] == TITLES.length - 1 ? "Start" : "Next");
            for (int i = 0; i < marks.length; i++) {
                marks[i].setBackground(Glass.dot(a, i == step[0] ? MainActivity.ACCENT : MainActivity.DIM, Glass.GAP));
            }
            Glass.enter(body);
        };
        Runnable finish = () -> {
            a.getSharedPreferences(PREFS, 0).edit().putBoolean(SEEN, true).apply();
            dismiss();
            if (after != null) after.run();
        };
        skip.setOnClickListener(v -> finish.run());
        next.setOnClickListener(v -> {
            if (step[0] >= TITLES.length - 1) finish.run();
            else { step[0]++; paint.run(); }
        });
        paint.run();
        overlay = page;
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        page.setAlpha(0f);
        page.animate().alpha(1f).setDuration(Glass.ENTER_MS).start();
    }

    static void dismiss() {
        if (overlay != null && overlay.getParent() instanceof FrameLayout parent) parent.removeView(overlay);
        overlay = null;
    }
}
