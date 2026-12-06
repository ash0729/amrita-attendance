package com.ash.attendance;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Keeps the original browser response private until the user chooses a save location. */
final class BrowserDownloads {
    static final int SAVE_REQUEST = 73;
    private static final Pattern DISPOSITION = Pattern.compile(
            "(?:^|;)\\s*filename(\\*)?\\s*=\\s*(?:\"([^\"]*)\"|([^;]*))", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIME = Pattern.compile("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+");
    private final Activity activity;
    private boolean busy;
    private File ready;

    BrowserDownloads(Activity activity) { this.activity = activity; }

    void receive(WebResponse response) {
        if (response == null || response.body == null) return;
        if (response.statusCode >= 400) {
            discard(response.body);
            notifyUser("The website refused this download");
            return;
        }
        String mime = contentType(response);
        receive(response.body, fileName(response, mime), mime);
    }

    void receive(InputStream stream, String name, String mime) {
        if (stream == null) return;
        if (busy || activity.isFinishing() || activity.isDestroyed()) {
            discard(stream);
            if (busy) notifyUser("Finish the current download first");
            return;
        }
        busy = true;
        notifyUser("Preparing download…");
        new Thread(() -> {
            File file = null;
            try (InputStream in = stream) {
                file = File.createTempFile("portal-download-", ".tmp", activity.getCacheDir());
                try (OutputStream out = new FileOutputStream(file)) { copy(in, out); }
            } catch (IOException e) {
                if (file != null) file.delete();
                file = null;
            }
            File finished = file;
            activity.runOnUiThread(() -> chooseDestination(finished, name, mime));
        }, "receive-download").start();
    }

    private void chooseDestination(File file, String name, String mime) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            if (file != null) file.delete();
            return;
        }
        if (file == null) {
            busy = false;
            notifyUser("Couldn’t download the file");
            return;
        }
        ready = file;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name);
        try {
            activity.startActivityForResult(intent, SAVE_REQUEST);
        } catch (ActivityNotFoundException e) {
            clear();
            notifyUser("No file picker available");
        }
    }

    void onResult(int result, Intent data) {
        File file = ready;
        ready = null;
        if (file == null) return;
        Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            file.delete();
            busy = false;
            return;
        }
        new Thread(() -> {
            boolean saved = false;
            try (InputStream in = new FileInputStream(file);
                    OutputStream out = activity.getContentResolver().openOutputStream(uri, "w")) {
                if (out == null) throw new IOException("No output stream");
                copy(in, out);
                out.flush();
                saved = true;
            } catch (IOException | SecurityException ignored) {
                saved = false;
                try { android.provider.DocumentsContract.deleteDocument(activity.getContentResolver(), uri); }
                catch (Exception ignoredDelete) { }
            } finally {
                file.delete();
            }
            boolean success = saved;
            activity.runOnUiThread(() -> {
                busy = false;
                notifyUser(success ? "File saved" : "Couldn’t save the file");
            });
        }, "save-download").start();
    }

    void clear() {
        if (ready != null) ready.delete();
        ready = null;
        busy = false;
    }

    private void notifyUser(String message) {
        if (!activity.isDestroyed()) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    static void discard(InputStream in) {
        new Thread(() -> {
            try { in.close(); } catch (IOException ignored) { }
        }, "discard-download").start();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
    }

    private static String header(Map<String, String> headers, String key) {
        return headers.entrySet().stream().filter(e -> key.equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse("");
    }

    private static String contentType(WebResponse response) {
        String type = header(response.headers, "Content-Type").split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return MIME.matcher(type).matches() ? type : "application/octet-stream";
    }

    static String fileName(WebResponse response, String mime) {
        String name = "";
        Matcher matcher = DISPOSITION.matcher(header(response.headers, "Content-Disposition"));
        while (matcher.find()) {
            String value = (matcher.group(2) != null ? matcher.group(2) : matcher.group(3)).trim();
            if (matcher.group(1) != null) {
                if (value.regionMatches(true, 0, "UTF-8'", 0, 6)) {
                    int start = value.indexOf('\'', 6);
                    if (start != -1) { name = Uri.decode(value.substring(start + 1)); break; }
                }
            } else if (name.isEmpty()) {
                name = value;
            }
        }
        if (name.isEmpty()) name = Uri.parse(response.uri).getLastPathSegment();
        if (name == null) name = "";
        name = name.replaceAll("[\\p{Cntrl}\\p{Cf}\\\\/:*?\"<>|]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "download";
        if (!name.contains(".")) {
            String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            if (ext != null) name += "." + ext;
        }
        return name;
    }
}
