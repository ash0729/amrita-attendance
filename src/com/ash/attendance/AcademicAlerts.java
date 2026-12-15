package com.ash.attendance;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import android.widget.*;
import org.json.*;
import java.util.concurrent.Executors;

public final class AcademicAlerts extends JobService {
    private static final String[] NAMES = {"New assignments", "Due within 24 hours", "New resources", "Below attendance target", "One absence from shortage"};
    private static final java.util.concurrent.ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final int JOB = 2104;

    static SharedPreferences prefs(Context c) { return AcademicProfile.prefs(c, "alerts"); }

    static void settings(MainActivity a) {
        SharedPreferences p = prefs(a);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.dp(Glass.GUTTER), a.dp(Glass.GAP), a.dp(Glass.GUTTER), 0);
        CheckBox[] boxes = new CheckBox[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            CheckBox box = boxes[i] = new CheckBox(a);
            box.setText(NAMES[i]);
            box.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
            box.setTextColor(MainActivity.TXT);
            box.setMinHeight(a.dp(Glass.TARGET));
            box.setChecked(p.getBoolean("on" + i, false));
            content.addView(box);
        }
        content.addView(a.text("Attendance target (%)", Glass.LABEL, MainActivity.TXT, true));
        EditText target = new EditText(a);
        Glass.field(target, "Attendance target in percent");
        target.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        target.setText(String.valueOf(MainActivity.TARGET));
        content.addView(target);
        content.addView(a.text("Reminders use saved records. Open AUMS to refresh course materials.", Glass.CAPTION, MainActivity.DIM, false));
        ScrollView scroll = new ScrollView(a);
        scroll.addView(content);
        AlertDialog dialog = GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Notifications")
                .setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = target.getText().toString().trim();
            if (!n.matches("[1-9][0-9]?")) { target.setError("Enter 1–99"); return; }
            boolean any = false;
            SharedPreferences.Editor e = p.edit().putInt("target", Integer.parseInt(n));
            for (int i = 0; i < boxes.length; ++i) {
                any |= boxes[i].isChecked();
                e.putBoolean("on" + i, boxes[i].isChecked());
            }
            e.putBoolean("enabled", any).apply();
            dialog.dismiss();
            MainActivity.TARGET = Integer.parseInt(n);
            if (a.onHome()) a.showSaved();
            schedule(a);
            if (any && Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0)
                a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 304);
            else if (any && !a.getSystemService(NotificationManager.class).areNotificationsEnabled())
                Toast.makeText(a, "Notifications are disabled in Android settings", Toast.LENGTH_LONG).show();
            check(a);
        });
    }

    static void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (!prefs(c).getBoolean("enabled", false)) { jobs.cancel(JOB); return; }
        if (jobs.getPendingJob(JOB) == null) jobs.schedule(new JobInfo.Builder(JOB,
                new ComponentName(c, AcademicAlerts.class)).setPeriodic(60 * 60_000L).build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        WORK.execute(() -> {
            try { evaluate(this); } finally { jobFinished(params, false); }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { return false; }

    static void check(Context c) {
        Context app = c.getApplicationContext();
        schedule(app);
        if (prefs(app).getBoolean("enabled", false)) WORK.execute(() -> evaluate(app));
    }

    private static void evaluate(Context c) {
        String profile = AcademicProfile.id(c);
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("enabled", false)) return;
        long now = System.currentTimeMillis();
        SharedPreferences.Editor edit = p.edit();
        for (AcademicStudy.Item item : AcademicStudy.items(c)) {
            if (!profile.equals(AcademicProfile.id(c))) return;
            boolean assignment = "Assignment".equals(item.kind);
            if (!item.local && (assignment || "Resource".equals(item.kind))) {
                String key = "seen." + item.id;
                if (p.getBoolean("baseline." + item.courseId + item.kind, false) && !p.contains(key))
                    post(c, profile, p, assignment ? 0 : 2, key, item.id);
                edit.putBoolean(key, true).putBoolean("baseline." + item.courseId + item.kind, true);
            }
            if (assignment && (item.local || now - item.savedAt < 86_400_000L) && !StudyRules.complete(item.status) && AlertRules.due(item.dueAt, now)) {
                String key = "due." + item.id;
                if (p.getLong(key, 0) != item.dueAt && post(c, profile, p, 1, key, item.id))
                    edit.putLong(key, item.dueAt);
            }
        }
        edit.apply();
    }

    static void attendance(Context c, JSONObject data) {
        String profile = AcademicProfile.id(c);
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("enabled", false)) return;
        try {
            JSONArray rows = MainActivity.parse(data.getJSONArray("rows"));
            SharedPreferences.Editor edit = p.edit();
            for (int i = 0; i < rows.length(); ++i) {
                JSONObject row = rows.getJSONObject(i);
                String key = "risk." + AttendanceRefresh.selectedTermId(data) + "." + row.getString("code");
                int risk = AlertRules.risk(row.getInt("attended"), row.getInt("total"), p.getInt("target", 75));
                if (risk == 0) edit.remove(key);
                else if (p.getInt(key, 0) != risk && post(c, profile, p, risk, key, ""))
                    edit.putInt(key, risk);
            }
            edit.apply();
        } catch (Exception malformed) { android.util.Log.w("Attendance", "Skipped incomplete warning data"); }
    }

    private static boolean post(Context c, String profile, SharedPreferences p, int type, String key, String item) {
        if (!profile.equals(AcademicProfile.id(c)) || !p.getBoolean("on" + type, false)) return false;
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        String channel = "academic." + type;
        manager.createNotificationChannel(new NotificationChannel(channel, NAMES[type], NotificationManager.IMPORTANCE_DEFAULT));
        if (manager.getNotificationChannel(channel).getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        Intent intent = new Intent(c, MainActivity.class).putExtra("alertProfile", profile).putExtra("alertItem", item)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int id = (profile + key).hashCode();
        PendingIntent action = PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_alert)
                .setContentTitle(NAMES[type]).setContentText(item.isEmpty() ? "Review attendance" : "View saved course details")
                .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(action).build();
        try { manager.notify(id, n); return true; }
        catch (SecurityException denied) { return false; }
    }
}
