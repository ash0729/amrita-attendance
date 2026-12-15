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

    @Test @Config(qualifiers = "w320dp-h720dp-night-xhdpi")
    public void large() throws Exception {
        RuntimeEnvironment.setFontScale(2);
        screens("large");
    }

    private void screens(String mode) throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            View root = a.findViewById(android.R.id.content);
            shot(root, mode + "-welcome");
            JSONArray rows = new JSONArray();
            String[] names = {"Design Studio", "Applied Mathematics", "Introduction to Computing",
                    "Technical Communication", "Laboratory"};
            for (int i = 0; i < names.length; i++) {
                rows.put(new JSONArray().put("").put("").put("TEST" + (101 + i) + "\n" + names[i])
                        .put("").put(20).put(18 - i).put(0).put(2 + i).put(90 - i * 5).put(""));
            }
            String term = MainActivity.currentTermName();
            JSONObject data = new JSONObject().put("rows", rows).put("term", term).put("terms", new JSONArray().put(term));
            a.prefs.edit().putString("data", data.toString()).putLong("time", System.currentTimeMillis() - 10800000L).apply();
            assertTrue(a.showSaved());
            shot(root, mode + "-home");
            assertNotNull(find(root, "View all"));
            assertTrue(find(root, "View all").performClick());
            assertNotNull(find(root, "Laboratory"));
            assertTrue(find(root, "Show less").performClick());
            assertNull(find(root, "Laboratory"));
            String courseId = "attendance:" + term + ":TEST101";
            assertTrue(AcademicStudy.saveLocal(a, null, courseId, "TEST101", "Note",
                    "Studio notes", "Check layout and typography.", "", "", false));
            assertTrue(AcademicStudy.saveLocal(a, null, courseId, "TEST101", "Resource",
                    "Lab slides", "Practice files", "", StudyRules.ORIGIN + "/access/content/group/demo/week.pptx", false));
            AcademicProfile.prefs(a, "aums").edit().putString("records",
                    new JSONObject().put("cgpa", "7.65").put("cgpaAt", System.currentTimeMillis()).toString()).apply();
            for (int tab = 1; tab <= 3; tab++) {
                a.setTab(tab);
                shot(root, mode + "-" + new String[]{"home", "campus", "aums", "more"}[tab]);
            }
            a.setTab(MainActivity.POS_ATTENDANCE);
            click(root, "Design Studio");
            View sheet = root;
            shot(sheet, mode + "-course");
            click(sheet, "Verify Title");
            dialog(mode + "-picker");
            assertTrue(find(sheet, "Course Info").performClick());
            shot(root, mode + "-course-info");
            assertTrue(find(sheet, "Resources").performClick());
            shot(root, mode + "-course-resources");
            assertNotNull(find(sheet, "Studio notes"));
            a.onBackPressed();
            assertNotNull(find(root, "My Courses"));
            AcademicDashboard.resources(a);
            View content = root;
            shot(content, mode + "-resources");
            assertNotNull(find(root, "PPTX · TEST101"));
            click(root, "Studio notes");
            Dialog note = ShadowDialog.getLatestDialog();
            assertTrue(note.isShowing());
            assertNotNull(find(note.getWindow().getDecorView(), "Edit"));
            note.dismiss();
            assertTrue(find(content, "Slides").performClick());
            assertNotNull(find(content, "Lab slides"));
            assertNull(find(content, "Studio notes"));
            a.onBackPressed();
            a.pickThemeColour();
            dialog(mode + "-themes");
            AcademicAlerts.settings(a);
            dialog(mode + "-alerts");
            AcademicDashboard.show(a);
            shot(root, mode + "-academics");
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
