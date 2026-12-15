package com.ash.attendance;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebRequestError;

import java.util.function.Consumer;

/** Refreshes a portal session without opening an Activity or prompting for credentials. */
final class AttendanceRefresh {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finish(null);
    private final Consumer<JSONObject> completed;
    private final String preferredTermId;
    private GeckoSession session;
    private boolean done;
    private String requestedTermId;
    private boolean followedHome;

    AttendanceRefresh(String preferredTermId, Consumer<JSONObject> completed) {
        this.preferredTermId = preferredTermId;
        this.completed = completed;
    }

    void start(Context context) {
        handler.postDelayed(timeout, 15_000);
        GeckoRuntime runtime = BrowserActivity.runtime(context);
        runtime.getWebExtensionController().ensureBuiltIn(
                BrowserActivity.FEEDBACK_EXTENSION, BrowserActivity.FEEDBACK_EXTENSION_ID)
                .accept(extension -> {
                    if (!done) open(runtime, extension, AcademicProfile.id(context));
                }, error -> finish(null));
    }

    private void open(GeckoRuntime runtime, WebExtension extension, String profile) {
        session = BrowserActivity.newSession(profile);
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession current, LoadRequest request) {
                Uri uri = Uri.parse(request.uri);
                if (BrowserActivity.upgradeAmrita(current, uri)) return GeckoResult.deny();
                return BrowserActivity.isPortalPage(request.uri)
                        || BrowserActivity.isMicrosoftSignIn(uri)
                        || ("https".equals(uri.getScheme()) && "my.amrita.edu".equals(uri.getHost()))
                        ? null : GeckoResult.deny();
            }

            @Override public GeckoResult<String> onLoadError(GeckoSession current, String uri, WebRequestError error) {
                handler.post(() -> finish(null));
                return null;
            }
        });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onCrash(GeckoSession current) { finish(null); }
            @Override public void onKill(GeckoSession current) { finish(null); }
        });
        session.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
            @Override public GeckoResult<Object> onMessage(String app, Object message, WebExtension.MessageSender sender) {
                if (!"browser".equals(app) || sender.session != session || !sender.isTopLevel()) return null;
                JSONObject data = readAttendance(message, sender.url);
                if (data == null) return null;
                String selected = selectedTermId(data);
                if (requestedTermId == null) {
                    String target = preferredTermId.isEmpty() ? currentTermId(data) : preferredTermId;
                    if (target.isEmpty()) return null;
                    requestedTermId = target;
                    if (!target.equals(selected)) {
                        session.loadUri(termUrl(target));
                        return null;
                    }
                }
                // A previous document can report its table again while the new page loads.
                if (!requestedTermId.equals(selected)) return null;
                if (preferredTermId.isEmpty() && !MainActivity.currentTermName().equals(data.optString("term").trim())) return null;
                handler.post(() -> finish(data));
                return null;
            }

            @Override public void onConnect(WebExtension.Port port) {
                if (port.sender.session == session && port.sender.isTopLevel()
                        && BrowserActivity.isPortalHome(port.sender.url) && !followedHome) {
                    followedHome = true;
                    try { port.postMessage(new JSONObject().put("cmd", "attendance")); }
                    catch (org.json.JSONException ignored) { }
                }
            }
        }, "browser");
        session.open(runtime);
        session.setActive(true);
        session.loadUri(preferredTermId.isEmpty() ? MainActivity.URL : termUrl(preferredTermId));
    }

    static JSONObject readAttendance(Object message, String url) {
        if (!(message instanceof JSONObject envelope) || !"attendance".equals(envelope.optString("type"))
                || !BrowserActivity.isAttendancePage(url)) return null;
        String json = envelope.optString("dataJson", "");
        if (json.isEmpty() || json.length() > 200_000) return null;
        try {
            JSONObject data = new JSONObject(json);
            return MainActivity.parse(data.getJSONArray("rows")).length() == 0 ? null : data;
        } catch (Exception ignored) { return null; }
    }

    static String selectedTermId(JSONObject data) {
        JSONArray ids = data.optJSONArray("ids"), terms = data.optJSONArray("terms");
        int index = data.optInt("sel", -1);
        return ids != null && terms != null && index >= 0 && index < ids.length() && index < terms.length()
                ? AttendanceTerm.verifiedId(ids.optString(index), terms.optString(index), data.optString("term")) : "";
    }

    private static String currentTermId(JSONObject data) {
        JSONArray terms = data.optJSONArray("terms");
        JSONArray ids = data.optJSONArray("ids");
        if (terms == null || ids == null) return "";
        String current = MainActivity.currentTermName();
        for (int i = 0; i < terms.length(); i++) {
            if (!current.equals(terms.optString(i).trim())) continue;
            String id = ids.optString(i).trim();
            if (!id.isEmpty()) return id;
        }
        return "";
    }

    static String currentTermUrl(JSONObject data) {
        String id = currentTermId(data);
        return id.isEmpty() || id.equals(selectedTermId(data)) ? null : termUrl(id);
    }

    static String termUrl(String id) {
        return MainActivity.URL + "?academic_term_id=" + Uri.encode(id);
    }

    void cancel() {
        done = true;
        handler.removeCallbacks(timeout);
        if (session != null) {
            if (session.isOpen()) session.close();
            session = null;
        }
    }

    private void finish(JSONObject data) {
        if (done) return;
        cancel();
        completed.accept(data);
    }
}
