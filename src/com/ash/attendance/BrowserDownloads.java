package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import org.mozilla.geckoview.WebResponse;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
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
    private Transfer current;

    BrowserDownloads(Activity activity) { this.activity = activity; }

    void receive(WebResponse response) {
        if (response == null || response.body == null) return;
        if (response.statusCode < 200 || response.statusCode >= 300 || response.statusCode == 206) {
            discard(response.body);
            notifyUser("The website did not provide a complete file. Reopen the link to retry.");
            return;
        }
        String mime = contentType(response);
        long length = -1;
        if (header(response.headers, "Content-Encoding").isEmpty()) {
            try { length = Long.parseLong(header(response.headers, "Content-Length")); }
            catch (NumberFormatException unknown) { /* Streamed response. */ }
        }
        offer(response.body, fileName(response, mime), mime, length, true);
    }

    /** The pass already has an explicit Save as PDF action. */
    void receive(InputStream stream, String name, String mime) {
        if (stream != null) offer(stream, name, mime, -1, false);
    }

    /** Ask before writing an AUMS resource the page fetched for the student. */
    void receiveAsk(InputStream stream, String name, String mime) {
        if (stream != null) offer(stream, name, mime, -1, true);
    }

    private void offer(InputStream stream, String name, String mime, long size, boolean confirm) {
        if (current != null || closed()) {
            discard(stream);
            if (current != null) notifyUser("Finish the current download first");
        } else if (!DocumentRules.accepts(name, mime) || size == 0 || size > DocumentRules.MAX_BYTES) {
            discard(stream);
            notifyUser(size > DocumentRules.MAX_BYTES ? "This file exceeds the 256 MB limit"
                    : "Empty or unsupported file. Check the link and your sign-in.");
        } else {
            Transfer transfer = new Transfer(stream, name, size);
            current = transfer;
            if (!confirm) transfer.start();
            else transfer.dialog = GlassDialog.show(activity, new AlertDialog.Builder(activity)
                    .setTitle("Save this file?")
                    .setMessage(name + (size > 0 ? " · " + format(size) : "")
                            + "\n\nChoose device storage in the file picker to keep it available offline.")
                    .setPositiveButton("Download", (d, w) -> transfer.start())
                    .setNegativeButton("Cancel", (d, w) -> clear()).setOnCancelListener(d -> clear()));
        }
    }

    // SAF can outlive this activity or the whole process. Save only a reference to a
    // complete, private cache file. Never retain the portal URL or the response stream.
    void saveState(Bundle out) {
        Transfer t = current;
        if (t == null || !t.picking) return;
        Bundle pending = new Bundle();
        pending.putString("profile", t.profile);
        pending.putString("file", t.file.getName());
        pending.putString("name", t.name);
        pending.putString("key", t.key);
        pending.putLong("bytes", t.file.length());
        out.putBundle("pendingDocument", pending);
        t.retained = true;
    }

    void restoreState(Bundle state) {
        Bundle pending = state == null ? null : state.getBundle("pendingDocument");
        if (pending == null || !AcademicProfile.id(activity).equals(pending.getString("profile"))) return;
        String path = pending.getString("file", "");
        String name = pending.getString("name", "");
        String key = pending.getString("key", "");
        long size = pending.getLong("bytes");
        if (!DocumentRules.pending(path, name, key, size)) return;
        Transfer t = new Transfer(null, name, size);
        t.file = new File(activity.getCacheDir(), path);
        t.key = key;
        t.picking = true;
        current = t;
    }

    void destroy() {
        if (current != null && current.picking && current.retained && !activity.isFinishing()) {
            current = null; // The recreated activity owns the cache file now.
        } else clear();
    }

    void onResult(int result, Intent data) {
        Transfer transfer = current;
        Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (transfer == null || !transfer.picking) {
            if (uri != null) notifyUser("Save interrupted. Check Files for an empty document and retry from the original link.");
            return;
        }
        transfer.picking = false;
        if (uri == null) clear();
        else if (!transfer.profile.equals(AcademicProfile.id(activity))) {
            clear();
            notifyUser("Profile changed. Open the original profile and retry the download.");
        } else if (!"content".equals(uri.getScheme())
                || (data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0) transfer.retry();
        else transfer.save(uri, data.getFlags());
    }

    void clear() {
        Transfer transfer = current;
        current = null;
        if (transfer == null) return;
        transfer.cancelled = true;
        transfer.dismiss();
        Closeable active = transfer.active;
        if (active != null) discard(active);
        if (transfer.file != null) transfer.file.delete();
    }

    private boolean closed() { return activity.isFinishing() || activity.isDestroyed(); }
    private String format(long bytes) { return Formatter.formatFileSize(activity, bytes); }
    private void notifyUser(String message) {
        if (!closed()) Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    static void discard(Closeable stream) {
        new Thread(() -> {
            try { stream.close(); } catch (IOException | RuntimeException ignored) { }
        }, "discard-download").start();
    }

    private final class Transfer {
        final InputStream source;
        final String name;
        final long length;
        final SharedPreferences index = OfflineFiles.index(activity);
        final String profile = AcademicProfile.id(activity);
        boolean picking, retained;
        volatile Closeable active;
        volatile boolean cancelled;
        volatile File file;
        AlertDialog dialog;
        String key;

        Transfer(InputStream source, String name, long length) {
            this.source = source;
            this.active = source;
            this.name = name;
            this.length = length;
        }

        void dismiss() {
            if (dialog != null) dialog.dismiss();
            dialog = null;
        }

        void progress(String title) {
            dismiss();
            Runnable stop = () -> {
                clear();
                if ("Saving".equals(title)) notifyUser("Save cancelled. Check Files for a partial copy.");
            };
            dialog = GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle(title)
                    .setMessage(name).setNegativeButton("Cancel", (d, w) -> stop.run())
                    .setOnCancelListener(d -> stop.run()));
        }

        void start() {
            progress("Downloading");
            new Thread(() -> {
                String error = null;
                MessageDigest digest = DocumentRules.digest();
                try (InputStream in = source) {
                    file = File.createTempFile("portal-download-", ".tmp", activity.getCacheDir());
                    try (OutputStream out = new FileOutputStream(file)) { copy(in, out, length, digest); }
                    if (!DocumentRules.valid(file, name)) error = "The file contents don’t match its type. Check the link and your sign-in.";
                } catch (IOException | RuntimeException failed) {
                    error = file != null && file.length() >= DocumentRules.MAX_BYTES
                            ? "This file exceeds the 256 MB limit"
                            : "Download incomplete. Check storage and connection, then tap the original link to retry.";
                } finally {
                    active = null;
                    if (cancelled && file != null) file.delete();
                }
                String failure = error;
                activity.runOnUiThread(() -> {
                    if (current != this || closed()) return;
                    dismiss();
                    key = DocumentRules.key(digest);
                    if (failure != null) {
                        clear();
                        notifyUser(failure);
                    } else if (index.contains(key)) {
                        clear();
                        GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle("Already saved")
                                .setMessage("This file is already in Offline files. If you moved it, remove its entry before saving again.")
                                .setPositiveButton("Offline files", (d, w) -> OfflineFiles.show(activity))
                                .setNegativeButton("Close", null));
                    } else choose();
                });
            }, "receive-download").start();
        }

        void choose() {
            picking = true;
            retained = false;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(DocumentRules.type(name)).putExtra(Intent.EXTRA_TITLE, name)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { activity.startActivityForResult(intent, SAVE_REQUEST); }
            catch (RuntimeException unavailable) {
                clear();
                notifyUser("No file picker available");
            }
        }

        void retry() {
            dismiss();
            dialog = GlassDialog.show(activity, new AlertDialog.Builder(activity).setTitle("Couldn’t save file")
                    .setMessage("Check storage and permissions, then choose a location again. Check Files for any partial copy.")
                    .setPositiveButton("Retry save", (d, w) -> choose())
                    .setNegativeButton("Cancel", (d, w) -> clear()).setOnCancelListener(d -> clear()));
        }

        void save(Uri uri, int flags) {
            progress("Saving");
            new Thread(() -> {
                boolean written = false;
                long bytes = file.length();
                if (source == null) {
                    // Verify restored bytes before opening any provider for writing.
                    boolean intact = false;
                    try (InputStream check = new FileInputStream(file)) {
                        active = check;
                        intact = DocumentRules.matches(check, length, key);
                    } catch (IOException ignored) { /* Android may have evicted the cache. */ }
                    finally { active = null; }
                    if (cancelled) return;
                    if (!intact) {
                        activity.runOnUiThread(() -> {
                            if (current != this || closed()) return;
                            clear();
                            notifyUser("The temporary file expired. Check Files for an empty document and download again.");
                        });
                        return;
                    }
                }
                try {
                    try (InputStream in = new FileInputStream(file);
                         OutputStream out = activity.getContentResolver().openOutputStream(uri, "w")) {
                        if (out == null) throw new IOException("No output stream");
                        active = out;
                        copy(in, out, bytes, null);
                        out.flush();
                    }
                    written = !cancelled;
                } catch (IOException | RuntimeException failed) {
                    // Keep the private temporary copy available for an explicit retry.
                } finally { active = null; }
                // A returned URI alone never authorizes deletion, even after an interrupted write.
                boolean saved = written;
                boolean indexed = saved && OfflineFiles.remember(activity.getContentResolver(), index, uri, flags, key, name, bytes);
                activity.runOnUiThread(() -> {
                    if (current != this || closed()) return;
                    if (!saved) retry();
                    else {
                        clear();
                        notifyUser(indexed ? "File saved · " + format(bytes)
                                : "File saved. This location doesn’t support reopening here. Open it in Files.");
                    }
                });
            }, "save-download").start();
        }

        void copy(InputStream in, OutputStream out, long size, MessageDigest digest) throws IOException {
            byte[] buffer = new byte[64 * 1024];
            long count = 0, nextUpdate = 0;
            for (int n; !cancelled && (n = in.read(buffer)) != -1; ) {
                if (cancelled || (count += n) > DocumentRules.MAX_BYTES) throw new IOException("Cancelled or too large");
                if (digest != null) digest.update(buffer, 0, n);
                out.write(buffer, 0, n);
                long now = android.os.SystemClock.elapsedRealtime();
                if (now >= nextUpdate) {
                    nextUpdate = now + 200;
                    long copied = count;
                    activity.runOnUiThread(() -> {
                        if (current == this && dialog != null) dialog.setMessage(name + "\n" + format(copied)
                                + (size > 0 ? " of " + format(size) + " · " + AcademicFormat.percent(100.0 * copied / size) : ""));
                    });
                }
            }
            if (cancelled || count == 0 || (size > 0 && count != size)) throw new IOException("Incomplete copy");
        }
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
        if (name.isEmpty()) {
            String path = Uri.parse(response.uri).getLastPathSegment();
            // A portal endpoint can contain an opaque ID or end in .php instead of a filename.
            name = path != null && !DocumentRules.type(path).isEmpty() ? path : "download";
        }
        name = DocumentRules.cleanName(name);
        if (!name.contains(".")) {
            String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            if (ext != null) name += "." + ext;
        }
        return name;
    }
}
