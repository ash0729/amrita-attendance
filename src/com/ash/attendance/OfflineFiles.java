package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.format.Formatter;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;

/** Profile-local references to documents the user saved via Android's file picker. */
final class OfflineFiles {
    private OfflineFiles() {}
    private static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;
    private static final int WRITE = Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    private record Entry(String key, Uri uri, String name, long size, long time, int grants) {}

    static SharedPreferences index(Context context) {
        return AcademicProfile.prefs(context, "offline_documents");
    }

    static boolean remember(ContentResolver resolver, SharedPreferences index, Uri uri,
                            int flags, String key, String name, long size) {
        int grants = flags & (READ | WRITE);
        if ((grants & READ) == 0) return false;
        try {
            resolver.takePersistableUriPermission(uri, grants);
        } catch (RuntimeException unavailable) {
            // Some providers offer persistent reads but only temporary writes.
            grants = READ;
            try { resolver.takePersistableUriPermission(uri, grants); }
            catch (RuntimeException denied) { return false; }
        }
        try {
            JSONObject item = new JSONObject().put("uri", uri.toString()).put("name", name)
                    .put("size", size).put("time", System.currentTimeMillis()).put("grants", grants);
            return index.edit().putString(key, item.toString()).commit();
        } catch (JSONException invalid) { return false; }
    }

    private static ArrayList<Entry> entries(SharedPreferences index) {
        ArrayList<Entry> items = new ArrayList<>();
        for (Map.Entry<String, ?> entry : index.getAll().entrySet()) {
            if (!(entry.getValue() instanceof String value)) continue;
            try {
                JSONObject json = new JSONObject(value);
                Uri uri = Uri.parse(json.getString("uri"));
                String name = json.getString("name");
                if (!"content".equals(uri.getScheme()) || DocumentRules.type(name).isEmpty()) continue;
                items.add(new Entry(entry.getKey(), uri, name, json.getLong("size"),
                        json.getLong("time"), json.getInt("grants")));
            } catch (JSONException ignored) { /* Ignore only the damaged entry. */ }
        }
        items.sort(Comparator.comparingLong(Entry::time).reversed());
        return items;
    }

    static void show(MainActivity activity) {
        show((Activity) activity);
    }

    static void show(Activity a) {
        SharedPreferences index = index(a);
        ArrayList<Entry> files = entries(index);
        AlertDialog.Builder dialog = new AlertDialog.Builder(a).setTitle("Offline files")
                .setNegativeButton("Close", null);
        if (files.isEmpty()) {
            dialog.setMessage("Save a file from the in-app browser to see it here. Choose device storage in the file picker for offline access.");
        } else {
            String[] labels = new String[files.size()];
            for (int i = 0; i < labels.length; ++i) {
                Entry f = files.get(i);
                String authority = f.uri.getAuthority();
                boolean local = "com.android.externalstorage.documents".equals(authority)
                        || "com.android.providers.downloads.documents".equals(authority);
                labels[i] = f.name + "\n" + Formatter.formatFileSize(a, f.size)
                        + (local ? " · On device" : " · May require internet");
            }
            dialog.setAdapter(GlassDialog.choices(a, labels, -1), (d, i) -> actions(a, index, files.get(i)));
        }
        GlassDialog.show(a, dialog);
    }

    private static void actions(Activity a, SharedPreferences index, Entry file) {
        String[] labels = {"Open with…", "Share…", "Remove from list", "Delete file"};
        GlassDialog.show(a, new AlertDialog.Builder(a).setTitle(file.name)
                .setAdapter(GlassDialog.choices(a, labels, -1), (d, i) -> {
                    if (i < 2) access(a, index, file, i);
                    else {
                        boolean remove = i == 2;
                        GlassDialog.show(a, new AlertDialog.Builder(a)
                                .setTitle(remove ? "Remove from saved files?" : "Delete the saved file?")
                                .setMessage(remove ? "The file stays in the location you chose."
                                        : "This deletes " + file.name + " from the location you chose, including any synced copy.")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton(remove ? "Remove" : "Delete", (confirm, which) -> access(a, index, file, i)));
                    }
                }).setNegativeButton("Back", (d, w) -> show(a)));
    }

    private static void access(Activity a, SharedPreferences index, Entry file, int action) {
        String profile = AcademicProfile.id(a);
        AlertDialog.Builder status = new AlertDialog.Builder(a).setTitle("Offline files")
                .setMessage(action == 2 ? "Removing from list…" : "Checking the saved file…");
        android.os.CancellationSignal cancel = new android.os.CancellationSignal();
        if (action < 2) status.setNegativeButton("Cancel", (d, w) -> cancel.cancel())
                .setOnCancelListener(d -> cancel.cancel());
        else status.setCancelable(false);
        AlertDialog wait = GlassDialog.show(a, status);
        ContentResolver resolver = a.getContentResolver();
        new Thread(() -> {
            String error = null;
            try {
                if (action != 2) {
                    try (android.content.res.AssetFileDescriptor resource =
                                 resolver.openAssetFileDescriptor(file.uri, "r", cancel);
                         InputStream in = resource == null ? null : resource.createInputStream()) {
                        if (in != null) cancel.setOnCancelListener(() -> BrowserDownloads.discard(in));
                        if (!DocumentRules.matches(in, file.size, file.key)) {
                            error = "The file has changed. Remove this entry and save the file again.";
                        }
                    }
                }
                if (error == null && action == 3 && !DocumentsContract.deleteDocument(resolver, file.uri))
                    error = "Delete the file in your Files app, then remove it from this list.";
                if (error == null && action >= 2) {
                    index.edit().remove(file.key).apply();
                    try { resolver.releasePersistableUriPermission(file.uri, file.grants); }
                    catch (RuntimeException ignored) { /* Already revoked or deleted. */ }
                }
            } catch (Exception unavailable) {
                error = action == 3 ? "Couldn’t delete this file. Check its location or use your Files app."
                        : "Can’t read this file. Check its location, connection and permissions.";
            }
            String message = error;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                wait.dismiss();
                if (cancel.isCanceled() || !profile.equals(AcademicProfile.id(a))) return;
                if (message != null) {
                    GlassDialog.show(a, new AlertDialog.Builder(a).setTitle("File unavailable").setMessage(message)
                            .setPositiveButton("Retry", (d, w) -> access(a, index, file, action))
                            .setNegativeButton("Back", (d, w) -> actions(a, index, file)));
                } else if (action >= 2) show(a);
                else launch(a, file, action == 1);
            });
        }, "saved-document").start();
    }

    private static void launch(Activity a, Entry file, boolean share) {
        String type = DocumentRules.type(file.name);
        Intent intent = share ? new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, file.uri)
                : new Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, type);
        intent.setClipData(ClipData.newRawUri(file.name, file.uri));
        intent.addFlags(READ);
        try { a.startActivity(Intent.createChooser(intent, share ? "Share file" : "Open file")); }
        catch (RuntimeException unavailable) {
            Toast.makeText(a, "No compatible app is available", Toast.LENGTH_LONG).show();
        }
    }
}
