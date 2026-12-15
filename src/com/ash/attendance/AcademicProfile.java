package com.ash.attendance;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;
import java.util.UUID;

/** Profile zero retains the existing preferences and Gecko storage without a migration. */
final class AcademicProfile {
    private AcademicProfile() {}

    static SharedPreferences registry(Context c) {
        return c.getSharedPreferences("academic_profiles", Context.MODE_PRIVATE);
    }

    static String id(Context c) {
        return registry(c).getString("active", "");
    }

    static SharedPreferences prefs(Context c, String name) {
        return c.getSharedPreferences(name + id(c), Context.MODE_PRIVATE);
    }

    static boolean online(Context c) {
        android.net.ConnectivityManager manager = c.getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities caps = manager.getNetworkCapabilities(manager.getActiveNetwork());
        return caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    static String label(Context c) {
        return registry(c).getString("name" + id(c), "Default");
    }

    static void choose(MainActivity a) {
        SharedPreferences r = registry(a);
        String[] ids = r.getString("ids", "").split(",", -1);
        String[] names = new String[ids.length + 1];
        int selected = 0;
        for (int i = 0; i < ids.length; ++i) {
            names[i] = r.getString("name" + ids[i], "Default");
            if (ids[i].equals(id(a))) selected = i;
        }
        names[ids.length] = "Add student profile";
        GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("Student profile")
                .setAdapter(GlassDialog.choices(a, names, selected), (d, i) -> {
                    if (i < ids.length) {
                        if (!ids[i].equals(id(a))) a.changeProfile(ids[i]);
                        return;
                    }
                    EditText input = new EditText(a);
                    input.setSingleLine();
                    Glass.field(input, "Local nickname");
                    input.setHint("Local nickname");
                    input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
                    GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("New student profile")
                            .setMessage("Use a separate profile before signing in as another student. Each has its own browser and saved records.")
                            .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Create", (dialog, which) -> {
                                String label = input.getText().toString().trim();
                                if (label.isEmpty() || java.util.Arrays.stream(names).anyMatch(label::equalsIgnoreCase)) {
                                    android.widget.Toast.makeText(a, "Choose a unique nickname", android.widget.Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                String next = UUID.randomUUID().toString();
                                r.edit().putString("ids", r.getString("ids", "") + "," + next)
                                        .putString("name" + next, label).apply();
                                a.changeProfile(next);
                            }));
                }).setNegativeButton("Cancel", null));
    }
}
