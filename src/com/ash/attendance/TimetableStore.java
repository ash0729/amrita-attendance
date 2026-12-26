package com.ash.attendance;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** On-device timetable image and weekly slots. Nothing is uploaded. */
final class TimetableStore {
    private TimetableStore() { }

    static SharedPreferences prefs(Context c) { return AcademicProfile.prefs(c, "plan"); }

    static File imageFile(Context c) { return new File(c.getFilesDir(), "timetable-" + AcademicProfile.id(c) + ".img"); }

    static boolean hasImage(Context c) { return imageFile(c).isFile() && imageFile(c).length() > 0; }

    static boolean saveImage(Context c, Uri uri) {
        File dest = imageFile(c);
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(dest)) {
            if (in == null) return false;
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            for (int n; (n = in.read(buf)) != -1; ) {
                total += n;
                if (total > 12L * 1024 * 1024) throw new IllegalStateException("too large");
                out.write(buf, 0, n);
            }
            return dest.length() > 0;
        } catch (Exception e) {
            dest.delete();
            return false;
        }
    }

    static Bitmap image(Context c, int maxPx) {
        File file = imageFile(c);
        if (!file.isFile()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        int sample = 1;
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        while (longest / sample > maxPx) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = Math.max(1, sample);
        return BitmapFactory.decodeFile(file.getPath(), opts);
    }

    static void clearImage(Context c) { imageFile(c).delete(); }

    static List<SkipAdvice.Slot> slots(Context c) {
        List<SkipAdvice.Slot> out = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(prefs(c).getString("slots", "[]"));
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                String day = SkipAdvice.normalizeDay(o.optString("day"));
                int period = o.optInt("period");
                String code = o.optString("code").trim();
                if (day.isEmpty() || period < 1 || period > 12 || code.isEmpty()) continue;
                out.add(new SkipAdvice.Slot(day, period, code, o.optString("name").trim()));
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void saveSlots(Context c, List<SkipAdvice.Slot> slots) {
        JSONArray rows = new JSONArray();
        try {
            for (SkipAdvice.Slot s : slots) {
                rows.put(new JSONObject().put("day", s.day).put("period", s.period)
                        .put("code", s.code).put("name", s.name));
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString("slots", rows.toString()).apply();
    }
}
