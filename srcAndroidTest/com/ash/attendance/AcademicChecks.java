package com.ash.attendance;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.UUID;

/** Only synthetic records, in unique stores owned by this test run. */
public final class AcademicChecks extends Instrumentation {
    private final HashSet<String> files = new HashSet<>();
    private int checks;
    @Override public void onCreate(Bundle args) { start(); }

    private void require(boolean value) {
        if (!value) throw new AssertionError("check " + (checks + 1));
        checks++;
    }

    @Override public void onStart() {
        String prefix = "fixture_" + UUID.randomUUID() + "_";
        Context test = new ContextWrapper(getTargetContext()) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                files.add(prefix + name);
                return super.getSharedPreferences(prefix + name, mode);
            }
        };
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            AcademicProfile.registry(test).edit().putString("active", prefix).apply();
            SharedPreferences p = AcademicProfile.prefs(test, "att");
            String initial = CampusStore.scope(p);
            p.edit().putString("campus.day.month" + initial, "2025-02")
                    .putString("attendance.term.names", new JSONArray().put(MainActivity.currentTermName()).toString())
                    .putString("attendance.term.ids", "[\"42\"]").commit();
            String scope = CampusStore.scope(p);
            require(!scope.equals(initial));
            require("2025-02".equals(p.getString("campus.day.month" + scope, null)));
            p.edit().putString("attendance.term.id", "9").apply();
            require(!p.contains("campus.day.month" + CampusStore.scope(p)));
            p.edit().putString("campus.day.month" + CampusStore.scope(p), "2024-10").apply();
            p.edit().remove("attendance.term.id").apply();
            require("2025-02".equals(p.getString("campus.day.month" + CampusStore.scope(p), null)));
            JSONObject row = new JSONObject().put("code", "22CSE101").put("name", "Synthetic").put("credits", "4");
            JSONObject reg = new JSONObject().put("courses", new JSONArray().put(row)).put("totalCredits", "4");
            require(AumsStore.save(test, "registration", "1", "1", reg));
            row.put("grade", "A+");
            require(AumsStore.save(test, "grades", "1", "1", new JSONObject().put("courses", new JSONArray().put(row)).put("sgpa", "9.50")));
            CgpaPlan plan = CgpaPlan.fromAums(AumsStore.load(test), false);
            require(plan.terms.size() == 1 && plan.terms.get(0).courses);
            require("9.50".equals(plan.total().average()));
            CgpaCalculator.Term next = plan.add(true);
            next.credits = "8";
            next.sgpa = "8";
            require("8.50".equals(CgpaPlan.read(plan.save()).total().average()));
            require(!AumsStore.save(test, "registration", "1", "1", new JSONObject().put("courses", new JSONArray())));
            require(AumsStore.load(test).getJSONObject("sems").getJSONObject("1").getJSONObject("registration").getJSONArray("courses").length() == 1);
            AcademicProfile.registry(test).edit().putString("active", "second").apply();
            require(!AcademicProfile.prefs(test, "att").contains("campus.day.month" + scope));
            require(!AumsStore.load(test).has("sems"));
            AcademicProfile.registry(test).edit().putString("active", prefix).apply();
            require(AumsStore.load(test).has("sems"));
            JSONObject legacy = new JSONObject().put("courseId", "course").put("code", "22CSE101")
                    .put("kind", "Note").put("title", "Legacy note").put("detail", "")
                    .put("due", "").put("status", "").put("url", "").put("dueAt", 0).put("savedAt", 1);
            AcademicProfile.prefs(test, "academic_study").edit().putString("local:legacy", legacy.toString()).commit();
            require(AcademicStudy.saveLocal(test, null, "course", "22CSE101", "Assignment", "Example", "", "2026-12-20 10:00", "", false));
            boolean migrated = false;
            for (AcademicStudy.Item item : AcademicStudy.items(test)) migrated |= "local:legacy".equals(item.id);
            require(migrated);
            require(AcademicStudy.pending(test).size() == 1);
            require(AcademicStudy.capture(StudyDatabase.get(test), "https://example.org/", new JSONObject()).equals("invalid"));
            StudyDatabase.closeTestDatabase(test);
            boolean kept = false;
            for (AcademicStudy.Item item : AcademicStudy.items(test)) kept |= "local:legacy".equals(item.id);
            require(kept);
            require(AcademicStudy.pending(test).size() == 1);
            require(AcademicStudy.delete(test, AcademicStudy.pending(test).get(0)));
            require(AcademicStudy.pending(test).isEmpty());
            status = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("error", error.getClass().getSimpleName() + " at check " + (checks + 1));
        } finally {
            if (prefix.equals(AcademicProfile.id(test))) {
                StudyDatabase.closeTestDatabase(test);
                getTargetContext().deleteDatabase("study-" + prefix + ".db");
            }
            for (String file : files) getTargetContext().deleteSharedPreferences(file);
            result.putInt("passed", checks);
            finish(status, result);
        }
    }
}
