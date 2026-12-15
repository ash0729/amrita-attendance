package com.ash.attendance;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

/**
 * Debug-only navigation trace (logcat tag AumsTrace). Records host and path only, with Sakai's per-user "~id" path
 * segment removed: never queries, fragments, cookies, form data or page text. Release builds are not debuggable, so
 * nothing is written there.
 */
final class AumsTrace {
    private AumsTrace() { }

    static final String TAG = "AumsTrace";
    private static volatile Boolean enabled;
    private static final long T0 = SystemClock.elapsedRealtime();

    static void init(Context c) {
        if (enabled == null) enabled = (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    static boolean on() { return Boolean.TRUE.equals(enabled); }

    /** host + path, nothing else. */
    static String where(String url) {
        if (url == null) return "-";
        try {
            Uri u = Uri.parse(url);
            if (u.getHost() == null) return u.getScheme() == null ? "?" : u.getScheme() + ":";
            // Sakai's My Workspace path carries the user id (/portal/site/~id): keep only the "~".
            String path = u.getPath() == null ? "" : u.getPath().replaceAll("/(~|%7[eE])[^/]*", "/~");
            return u.getHost() + path;
        } catch (RuntimeException e) { return "?"; }
    }

    static void event(String event, String url, String detail) {
        if (!on()) return;
        Log.i(TAG, (SystemClock.elapsedRealtime() - T0) + "ms " + event + " " + where(url)
                + (detail == null || detail.isEmpty() ? "" : " " + detail));
    }
}
