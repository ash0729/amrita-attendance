package com.ash.attendance;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.FileOutputStream;
import java.time.Duration;

import static org.junit.Assert.*;

/** Opt-in native Android renders. Synthetic rows exist only in the isolated test application. */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w390dp-h844dp-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PreviewTest {
    @Test public void dark() throws Exception { screens("dark"); }

    @Test @Config(qualifiers = "w390dp-h844dp-notnight-xhdpi")
    public void light() throws Exception { screens("light"); }

    @Test @Config(qualifiers = "w320dp-h720dp-notnight-xhdpi")
    public void compact() throws Exception { screens("compact"); }

    @Test @Config(qualifiers = "w320dp-h720dp-night-xhdpi")
    public void large() throws Exception {
        RuntimeEnvironment.setFontScale(2);
        screens("large");
    }

    @Test public void nightPresets() throws Exception { presets("night"); }

    @Test @Config(qualifiers = "w390dp-h844dp-notnight-xhdpi")
    public void dayPresets() throws Exception { presets("day"); }

    private void presets(String mode) throws Exception {
        var prefs = RuntimeEnvironment.getApplication().getSharedPreferences(MainActivity.THEME_PREFS, 0);
        for (ThemeColors.Preset preset : ThemeColors.all()) {
            prefs.edit().putString("accent", preset.id).apply();
            try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
                MainActivity a = controller.get();
                View root = a.findViewById(android.R.id.content);
                assertEquals(preset.id, MainActivity.currentPreset(a).id);
                assertEquals(mode.equals("night"), MainActivity.dark);
                JSONObject row = new JSONObject().put("code", "TEST101").put("name", "Design Studio")
                        .put("attended", 20).put("total", 20);
                AcademicDashboard.showAttendance(a, row, "2026-2027 Even Semester");
                shot(root, "preset-" + mode + "-" + preset.id);
                assertNotNull(find(root, "2026-27 Even Sem"));
                TextView selected = find(root, "Attendance");
                assertTrue(selected.isSelected());
                assertEquals(MainActivity.dark ? preset.darkAccent : preset.lightAccent, selected.getCurrentTextColor());
                assertTrue(ThemeColors.contrast(selected.getCurrentTextColor(), MainActivity.BG) >= 4.5);
                checkFill(find(root, "100.0%"), preset);
                a.onBackPressed();
                assertEquals(MainActivity.dark ? preset.darkAccent : preset.lightAccent,
                        find(root, "Home").getCurrentTextColor());
                assertEquals(MainActivity.dark ? preset.darkAccent : preset.lightAccent,
                        a.chip("All", true).getCurrentTextColor());
                assertEquals(preset.id, prefs.getString("accent", null));
            }
        }
    }

    private void checkFill(TextView label, ThemeColors.Preset preset) {
        View panel = label;
        while (panel.getBackground() == null) panel = (View) panel.getParent();
        var shape = (android.graphics.drawable.GradientDrawable) panel.getBackground();
        int fill = shape.getColor().getDefaultColor();
        assertEquals(preset.lightAccent, fill);
        assertTrue(ThemeColors.contrast(label.getCurrentTextColor(), fill) >= 4.5);
    }

    private void screens(String mode) throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = a.findViewById(android.R.id.content);
            TextView skip = find(root, "Skip");
            if (skip != null) skip.performClick();
            shot(root, mode + "-welcome");
            assertNotNull(find(root, "Attendance"));
            assertTrue(find(root, "Sign in") != null || find(root, "You’re offline") != null);
            assertNotNull(find(root, "Timetable"));
            assertNotNull(find(root, "Marks"));
            a.loadingAttendance();
            shot(root, mode + "-loading");
            JSONArray rows = new JSONArray();
            String[] names = {"Design Studio", "Applied Mathematics", "Introduction to Computing",
                    "Technical Communication", "Laboratory"};
            for (int i = 0; i < names.length; i++) {
                rows.put(new JSONArray().put("").put("").put("TEST" + (101 + i) + "\n" + names[i])
                        .put("Studio faculty").put(20).put(18 - i).put(0).put(2 + i).put(90 - i * 5).put(""));
            }
            String term = MainActivity.currentTermName();
            JSONObject data = new JSONObject().put("rows", rows).put("term", term).put("terms", new JSONArray().put(term));
            a.prefs.edit().putString("data", data.toString()).putLong("time", System.currentTimeMillis() - 10800000L).apply();
            assertTrue(a.showSaved());
            shot(root, mode + "-home");
            androidx.swiperefreshlayout.widget.SwipeRefreshLayout pull =
                    (androidx.swiperefreshlayout.widget.SwipeRefreshLayout) a.scroll.getParent();
            assertTrue(pull.isEnabled());
            long start = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i <= 10; i++) {
                int action = i == 0 ? android.view.MotionEvent.ACTION_DOWN
                        : i == 10 ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_MOVE;
                android.view.MotionEvent event = android.view.MotionEvent.obtain(start, start + 16L * i, action,
                        pull.getWidth() / 2f, a.dp(100 + i * 24), 0);
                pull.dispatchTouchEvent(event);
                event.recycle();
            }
            // SwipeRefreshLayout dispatches its callback when the indicator's View animation finishes.
            assertTrue(pull.isRefreshing());
            Bitmap frame = Bitmap.createBitmap(pull.getWidth(), pull.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            // Offscreen draws share one drawing time. Advance the settle animation explicitly.
            for (int i = 0; i < pull.getChildCount(); i++) {
                View child = pull.getChildAt(i);
                if (child.getAnimation() != null) child.getAnimation().setStartTime(child.getDrawingTime() - 1000);
            }
            for (int i = 0; i < 3; i++) {
                pull.draw(canvas);
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
            }
            frame.recycle();
            assertFalse(pull.isRefreshing());
            assertNotNull(find(root, "Offline · Reconnect to refresh"));
            assertNotNull(find(root, "Laboratory"));
            assertNotNull(findHint(root, "Search courses"));
            click(root, "Below target · 1");
            assertNotNull(find(root, "Laboratory"));
            assertNull(find(root, "Design Studio"));
            click(root, "All");
            assertNotNull(find(root, "Design Studio"));
            assertNotNull(find(root, "90.0%"));
            AcademicDashboard.resources(a);
            assertNull(find(root, "All"));
            a.onBackPressed();
            click(root, "Design Studio");
            click(root, "Resources");
            shot(root, mode + "-empty-resources");
            assertNull(find(root, "All"));
            TextView empty = find(root, "Nothing saved yet");
            assertNotNull(empty);
            assertTrue(empty.getBottom() <= find(root, "Add to this course").getTop());
            click(root, "Add to this course");
            Dialog add = ShadowDialog.getLatestDialog();
            assertTrue(add.isShowing());
            add.dismiss();
            a.onBackPressed();
            String siteTerm = term.substring(0, 5) + (Integer.parseInt(term.substring(0, 4)) + 1)
                    + term.substring(7) + "ester";
            JSONObject site = new JSONObject().put("site", "studio").put("code", "TEST101").put("term", siteTerm);
            assertEquals("saved", AcademicStudy.capture(StudyDatabase.get(a), StudyRules.ORIGIN + "/portal/",
                    new JSONObject().put("sites", new JSONArray().put(site))));
            String courseId = "attendance:" + term + ":TEST101";
            assertTrue(AcademicStudy.saveLocal(a, null, courseId, "TEST101", "Note",
                    "Studio notes", "Check layout and typography.", "", "", false));
            assertTrue(AcademicStudy.saveLocal(a, null, courseId, "TEST101", "Resource",
                    "Lab slides", "Practice files", "", StudyRules.ORIGIN + "/access/content/group/demo/week.pptx", false));
            AcademicProfile.prefs(a, "aums").edit().putString("records",
                    new JSONObject().put("cgpa", "7.65").put("cgpaAt", System.currentTimeMillis()).toString()).apply();
            for (int tab = 1; tab <= 3; tab++) {
                a.setTab(tab);
                assertFalse(pull.isEnabled());
                shot(root, mode + "-" + new String[]{"home", "campus", "aums", "more"}[tab]);
            }
            a.setTab(MainActivity.POS_ATTENDANCE);
            click(root, "Design Studio");
            shot(root, mode + "-course");
            click(root, "Verify Title");
            android.app.AlertDialog picker = (android.app.AlertDialog) ShadowDialog.getLatestDialog();
            shot(picker.getWindow().getDecorView(), mode + "-picker");
            TextView heading = find(picker.getWindow().getDecorView(), "Verify Title");
            assertEquals(1, heading.getLineCount());
            android.widget.ListView choices = picker.getListView();
            assertTrue(choices.getChildAt(0).isSelected() || choices.getChildAt(0).getContentDescription().toString().contains("current"));
            for (int i = 0; i < choices.getChildCount(); i++)
                assertTrue(choices.getChildAt(i).getHeight() >= a.dp(Glass.TARGET));
            choices.performItemClick(choices.getChildAt(1), 1, 1);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("Design Studio", a.prefs.getString("verified.title." + courseId, ""));
            assertFalse(picker.isShowing());
            assertTrue(find(root, "Course Info").performClick());
            shot(root, mode + "-course-info");
            assertNotNull(find(root, "Course sites · " + term));
            assertEquals(siteTerm, AcademicStudy.sites(a).get(0).getString("term"));
            assertTrue(find(root, "Resources").performClick());
            shot(root, mode + "-course-resources");
            assertNotNull(find(root, "Studio notes"));
            a.onBackPressed();
            assertNotNull(find(root, "My Courses"));
            AcademicDashboard.resources(a);
            shot(root, mode + "-resources");
            assertNotNull(find(root, "PPTX · TEST101"));
            click(root, "Links");
            assertNotNull(find(root, "Nothing saved yet"));
            click(root, "All");
            click(root, "Studio notes");
            Dialog note = ShadowDialog.getLatestDialog();
            assertTrue(note.isShowing());
            assertNotNull(find(note.getWindow().getDecorView(), "Edit"));
            note.dismiss();
            assertTrue(find(root, "Slides").performClick());
            assertNotNull(find(root, "Lab slides"));
            assertNull(find(root, "Studio notes"));
            a.onBackPressed();
            JSONObject record = new JSONObject().put("code", "TEST201").put("name", "Communication Design")
                    .put("credits", "4").put("type", "Studio").put("category", "Core");
            assertTrue(AumsStore.save(a, "registration", "2", "2",
                    new JSONObject().put("courses", new JSONArray().put(record))));
            AcademicDashboard.showRecord(a, "semester:2:TEST201");
            shot(root, mode + "-record");
            assertNotNull(find(root, "4 credits"));
            assertNotNull(find(root, "Semester 2"));
            a.onBackPressed();
            a.pickThemeColour();
            dialog(mode + "-themes");
            AcademicAlerts.settings(a);
            dialog(mode + "-alerts");
            AcademicDashboard.show(a);
            shot(root, mode + "-academics");
            click(root, "Notes & Resources");
            a.onBackPressed();
            assertNotNull(find(root, "Academics"));
            a.onBackPressed();
            CgpaDialog.show(a);
            dialog(mode + "-calculator");
        }
    }

    private void click(View root, String label) {
        View target = find(root, label);
        assertNotNull(label, target);
        while (!target.isClickable()) target = (View) target.getParent();
        assertTrue(target.performClick());
    }

    private TextView find(View view, String text) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView t && t.getText().toString().equals(text)) return t;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            TextView result = find(group.getChildAt(i), text);
            if (result != null) return result;
        }
        return null;
    }

    private TextView findHint(View view, String hint) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView t && hint.equals(String.valueOf(t.getHint()))) return t;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            TextView result = findHint(group.getChildAt(i), hint);
            if (result != null) return result;
        }
        return null;
    }

    private void checkLayout(View view, String screen) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view.hasOnClickListeners() && view.isEnabled()) {
            int min = Glass.dp(view.getContext(), Glass.TARGET);
            assertTrue(screen + " small target " + view, view.getWidth() >= min && view.getHeight() >= min);
        }
        if (view instanceof TextView t && !(t instanceof android.widget.EditText) && t.getLayout() != null) {
            for (int i = 0; i < t.getLineCount(); i++)
                assertEquals(screen + " truncated " + t.getText(), 0, t.getLayout().getEllipsisCount(i));
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) checkLayout(group.getChildAt(i), screen);
    }

    private void dialog(String name) throws Exception {
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        shot(dialog.getWindow().getDecorView(), name);
        dialog.dismiss();
    }

    private void shot(View view, String name) throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        assertTrue(view.getWidth() > 0 && view.getHeight() > 0);
        checkLayout(view, name);
        Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        try (var out = new FileOutputStream("build/" + name + ".png")) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        image.recycle();
    }
}
