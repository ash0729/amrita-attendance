package com.ash.attendance;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.content.pm.PackageInfoCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;

public final class AppUpdater {
    private static final int INSTALL_PERMISSION = 76;
    private static final int INSTALL_APK = 77;
    private final Activity activity;
    private final File directory;
    private final File apk;
    private Thread worker;
    private AlertDialog progress;
    private boolean resumed;
    private boolean readyToInstall;
    private boolean installerOpen;
    private AlertDialog pendingMessage;
    private AlertDialog shownMessage;

    public static final class Provider extends FileProvider { }

    AppUpdater(Activity activity) {
        this.activity = activity;
        directory = new File(activity.getCacheDir(), "updates");
        apk = new File(directory, UpdateRelease.APK);
    }

    void check() {
        if (worker != null || installerOpen) return;
        run("Checking for updates…", "Couldn’t check for updates", 0, this::findUpdate, update -> {
            if (update == null) {
                dialog(new AlertDialog.Builder(activity).setMessage(R.string.update_current));
                return;
            }
            offer(update, false);
        });
    }

    /** Looks for a newer release without a progress dialog, and pops up only when one exists. */
    void checkQuiet() {
        if (worker != null || installerOpen || !resumed) return;
        android.content.SharedPreferences prefs = activity.getSharedPreferences("theme", 0);
        long now = System.currentTimeMillis();
        if (now - prefs.getLong("update.lastQuiet", 0) < 6L * 60 * 60 * 1000) return;
        worker = new Thread(() -> {
            UpdateRelease update = null;
            boolean checked = false;
            try { update = findUpdate(); checked = true; }
            catch (Exception ignored) { }
            UpdateRelease found = update;
            boolean ok = checked;
            activity.runOnUiThread(() -> {
                worker = null;
                if (ok) prefs.edit().putLong("update.lastQuiet", System.currentTimeMillis()).apply();
                if (activity.isDestroyed() || activity.isFinishing() || found == null) return;
                android.content.SharedPreferences store = activity.getSharedPreferences("theme", 0);
                if (found.version().equals(store.getString("update.snooze.tag", ""))
                        && System.currentTimeMillis() - store.getLong("update.snooze.at", 0) < 24L * 60 * 60 * 1000)
                    return;
                offer(found, true);
            });
        }, "app-update-quiet");
        worker.start();
    }

    private UpdateRelease findUpdate() throws Exception {
        PackageInfo installed = packageManager().getPackageInfo(activity.getPackageName(), 0);
        if (apk.lastModified() <= installed.lastUpdateTime) apk.delete();
        JSONObject latest = new JSONObject(readLatest());
        String tag = latest.getString("tag_name");
        if (!UpdateRelease.newer(tag, installed.versionName)) return null;
        JSONArray assets = latest.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (UpdateRelease.APK.equals(asset.optString("name")) && "uploaded".equals(asset.optString("state"))) {
                return UpdateRelease.fromAsset(tag, asset.getString("browser_download_url"),
                        asset.getLong("size"), asset.isNull("digest") ? "" : asset.optString("digest"));
            }
        }
        throw new IOException("The latest release is missing its APK");
    }

    private void offer(UpdateRelease update, boolean quiet) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.update_available, update.version()))
                .setMessage(activity.getString(R.string.update_download_size,
                        android.text.format.Formatter.formatFileSize(activity, update.size())))
                .setPositiveButton(R.string.update_download, (d, w) -> download(update))
                .setNegativeButton(quiet ? "Later" : activity.getString(android.R.string.cancel), (d, w) -> {
                    if (quiet) activity.getSharedPreferences("theme", 0).edit()
                            .putString("update.snooze.tag", update.version())
                            .putLong("update.snooze.at", System.currentTimeMillis()).apply();
                });
        show(builder);
    }

    private void download(UpdateRelease update) {
        run("Downloading update…", "Couldn’t download the update", 100, () -> {
            if (apk.isFile() && apk.length() == update.size() && verifyDigest(apk, update.digest())) {
                verifyPackage(apk, update);
                return apk;
            }
            if (!directory.isDirectory() && !directory.mkdir()) throw new IOException("Couldn’t open update storage");
            if (directory.getUsableSpace() < update.size()) throw new IOException("Free up some phone storage and try again");
            File temporary = new File(directory, "download.apk");
            HttpsURLConnection connection = connect(update.apk(), true);
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[64 * 1024];
                    long total = 0;
                    int lastPercent = -1;
                    for (int count; (count = in.read(buffer)) != -1; ) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        total += count;
                        if (total > update.size()) throw new IOException("The download is larger than expected");
                        digest.update(buffer, 0, count);
                        out.write(buffer, 0, count);
                        int percent = (int) (100 * total / update.size());
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            activity.runOnUiThread(() -> setProgress(percent));
                        }
                    }
                    if (total != update.size()) throw new IOException("The download was incomplete");
                }
                if (!matchesDigest(digest.digest(), update.digest())) throw new IOException("The download checksum did not match");
                verifyPackage(temporary, update);
                if (!temporary.renameTo(apk)) throw new IOException("Couldn’t save the update");
                return apk;
            } finally {
                connection.disconnect();
                temporary.delete();
            }
        }, file -> {
            readyToInstall = true;
            resumeInstall();
        });
    }

    private void verifyPackage(File file, UpdateRelease update) throws PackageManager.NameNotFoundException, IOException {
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = packageManager().getPackageInfo(activity.getPackageName(), flags);
        PackageInfo candidate = packageManager().getPackageArchiveInfo(file.getAbsolutePath(), flags);
        if (candidate == null || !installed.packageName.equals(candidate.packageName)) {
            throw new IOException("The downloaded APK is for a different app or could not be read");
        }
        Signature[] original = signers(installed);
        Signature[] incoming = signers(candidate);
        if (original.length == 0 || !Arrays.equals(original, incoming)) {
            throw new IOException("The APK is signed with a different key");
        }
        if (!update.matchesVersion(candidate.versionName)) {
            throw new IOException("The APK version doesn’t match the GitHub release tag");
        }
        if (PackageInfoCompat.getLongVersionCode(candidate) <= PackageInfoCompat.getLongVersionCode(installed)) {
            throw new IOException("The release APK needs a higher Android version code");
        }
    }

    private static Signature[] signers(PackageInfo info) {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
                ? info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners() : info.signatures;
        return signatures == null ? new Signature[0] : signatures;
    }

    private void resumeInstall() {
        if (!readyToInstall || !resumed) return;
        readyToInstall = false;
        if (!apk.isFile()) {
            dialog(new AlertDialog.Builder(activity).setMessage("Download the update again to install it."));
            return;
        }
        if (!packageManager().canRequestPackageInstalls()) {
            show(new AlertDialog.Builder(activity)
                    .setTitle(R.string.update_allow_install)
                    .setMessage(R.string.update_permission_message)
                    .setPositiveButton(R.string.update_open_settings, (d, w) -> {
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", activity.getPackageName(), null));
                        launch(settings, INSTALL_PERMISSION);
                    })
                    .setNegativeButton(android.R.string.cancel, null));
            return;
        }
        Uri file = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", apk);
        Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE, file)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true);
        installerOpen = launch(install, INSTALL_APK);
    }

    private boolean launch(Intent intent, int request) {
        try {
            activity.startActivityForResult(intent, request);
            return true;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            dialog(new AlertDialog.Builder(activity).setMessage(R.string.update_installer_unavailable));
            return false;
        }
    }

    boolean onActivityResult(int request) {
        if (request == INSTALL_PERMISSION) {
            readyToInstall = packageManager().canRequestPackageInstalls();
            if (!readyToInstall) Toast.makeText(activity, R.string.update_permission_message, Toast.LENGTH_LONG).show();
            resumeInstall();
            return true;
        }
        if (request != INSTALL_APK) return false;
        installerOpen = false;
        apk.delete();
        return true;
    }

    void onResume() {
        resumed = true;
        if (pendingMessage != null) {
            pendingMessage.show();
            GlassDialog.style(activity, pendingMessage);
            pendingMessage = null;
        }
        resumeInstall();
    }

    void onPause() { resumed = false; }

    /** True while update work or an update message is on screen; other popups wait for it. */
    boolean busy() {
        return worker != null || (progress != null && progress.isShowing()) || pendingMessage != null
                || (shownMessage != null && shownMessage.isShowing());
    }

    void onDestroy() {
        if (worker != null) worker.interrupt();
        if (progress != null) progress.dismiss();
        if (pendingMessage != null) pendingMessage.dismiss();
    }

    private PackageManager packageManager() { return activity.getPackageManager(); }

    private void dialog(AlertDialog.Builder builder) {
        show(builder.setPositiveButton(android.R.string.ok, null));
    }

    private void show(AlertDialog.Builder builder) {
        if (resumed) shownMessage = GlassDialog.show(activity, builder);
        else pendingMessage = builder.create();
    }

    private <T> void run(String title, String errorTitle, int max, Callable<T> work, Consumer<T> finished) {
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(max == 0);
        bar.setMax(100);
        ColorStateList accent = ColorStateList.valueOf(MainActivity.ACCENT);
        bar.setProgressTintList(accent);
        bar.setIndeterminateTintList(accent);
        int side = Glass.dp(activity, Glass.ROOM);
        bar.setPadding(side, 0, side, 0);
        progress = new AlertDialog.Builder(activity)
                .setTitle(title).setView(bar)
                .setNegativeButton(android.R.string.cancel, (d, w) -> worker.interrupt())
                .setOnCancelListener(d -> worker.interrupt()).create();
        worker = new Thread(() -> {
            Thread task = Thread.currentThread();
            T result = null;
            Exception failure = null;
            try { result = work.call(); }
            catch (Exception e) { failure = e; }
            T value = result;
            Exception error = failure;
            activity.runOnUiThread(() -> {
                worker = null;
                progress.dismiss();
                progress = null;
                if (task.isInterrupted() || activity.isDestroyed() || activity.isFinishing()) return;
                if (error == null) finished.accept(value);
                else dialog(new AlertDialog.Builder(activity).setTitle(errorTitle).setMessage(
                        error instanceof IOException || error instanceof IllegalArgumentException
                                ? error.getMessage() : activity.getString(R.string.update_retry)));
            });
        }, "app-update");
        bar.setId(android.R.id.progress);
        progress.show();
        GlassDialog.style(activity, progress);
        worker.start();
    }

    private void setProgress(int percent) {
        if (progress == null) return;
        ProgressBar bar = progress.findViewById(android.R.id.progress);
        if (bar != null) bar.setProgress(percent);
    }

    private static String readLatest() throws Exception {
        HttpsURLConnection connection = connect(UpdateRelease.LATEST, false);
        try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) != -1; ) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                if (out.size() + count > 1024 * 1024) throw new IOException("The release information is too large");
                out.write(buffer, 0, count);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { connection.disconnect(); }
    }

    private static HttpsURLConnection connect(URI url, boolean download) throws IOException {
        for (int i = 0; i < 5; i++) {
            String host = url.getHost();
            boolean allowed = download ? "github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host) : "api.github.com".equals(host);
            if (!allowed || !"https".equals(url.getScheme()) || url.getUserInfo() != null || url.getPort() != -1) {
                throw new IOException("GitHub sent an unexpected update address");
            }
            HttpsURLConnection connection = (HttpsURLConnection) url.toURL().openConnection();
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(20_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "Amrita-Attendance-Android");
            if (!download) connection.setRequestProperty("Accept", "application/vnd.github+json");
            boolean success = false;
            try {
                int status = connection.getResponseCode();
                if (status == 200) { success = true; return connection; }
                String location = connection.getHeaderField("Location");
                if (download && status >= 300 && status < 400 && location != null) url = url.resolve(location);
                else if (status == 403 || status == 429) throw new IOException("GitHub is limiting update checks. Try again later.");
                else throw new IOException("GitHub returned HTTP " + status);
            } finally { if (!success) connection.disconnect(); }
        }
        throw new IOException("GitHub redirected the download too many times");
    }

    private static boolean verifyDigest(File file, String expected) throws Exception {
        if (expected.isEmpty()) return false;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            for (int count; (count = in.read(buffer)) != -1; ) digest.update(buffer, 0, count);
        }
        return matchesDigest(digest.digest(), expected);
    }

    private static boolean matchesDigest(byte[] bytes, String expected) {
        if (expected.isEmpty()) return true;
        StringBuilder hex = new StringBuilder("sha256:");
        for (byte value : bytes) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return expected.equalsIgnoreCase(hex.toString());
    }
}
