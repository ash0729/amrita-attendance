package com.ash.attendance;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Locale;

/** A small in-app Firefox browser for portal pages. */
public final class BrowserActivity extends Activity {
    static final String EXTRA_URL = "browser_url";
    static final String EXTRA_ATTENDANCE_JSON = "browser_attendance_json";
    static final String EXTRA_PAGE_JSON = "browser_page_json";
    /** One AUMS page to open once the signed-in AUMS shell asks (aums-mobile.js takeIntent). Only "registration". */
    static final String EXTRA_AUMS_OPEN = "browser_aums_open";
    private String aumsOpen = "";
    static final String FEEDBACK_EXTENSION = "resource://android/assets/geckoview-feedback/";
    static final String FEEDBACK_EXTENSION_ID = "feedback-helper@amrita-attendance";
    /** students.amrita.edu answers any Firefox/Gecko User-Agent with "Please use Chrome or Safari browser". */
    static final String CHROME_UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36";
    /** AUMS sends phone browsers to its app's Play Store page after sign-in, so AUMS gets the desktop site. The
     *  phone layout there comes from aums-mobile.js, not from the User-Agent. */
    static final String DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36";

    static String userAgentFor(String url) {
        return isAumsPage(url) ? DESKTOP_UA : CHROME_UA;
    }

    private static GeckoRuntime runtime;
    private GeckoView browser;
    private final BrowserPrompts prompts = new BrowserPrompts(this);
    private final BrowserDownloads downloads = new BrowserDownloads(this);
    private final AumsSave aumsSave = new AumsSave(this);
    BrowserDownloads downloads() { return downloads; }
    private final ArrayDeque<Opener> openers = new ArrayDeque<>();

    private GeckoSession session;
    private WebExtension extension;
    private EditText address;
    private View back;
    private Button useAttendance;
    private Button usePage;
    private Button external;
    private Button saveBusPass;
    private TextView externalHint;
    private ProgressBar progress;
    private JSONObject attendanceData;
    private JSONObject pageData;
    private boolean attendanceTermResolved;
    private boolean attendanceRouteRequested;
    private boolean canGoBack;
    private boolean canGoForward;
    private WebExtension.Port tidyPort;
    private final java.util.ArrayList<WebExtension.Port> aumsPorts = new java.util.ArrayList<>();
    private boolean awaitingAumsBack;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int hiddenCount;
    private boolean picking;
    private String requestedAttendanceUrl;
    private String pageUrl = "";
    /** The session whose top-level page just moved from the AUMS sign-in to AUMS; cleared once that page stops. */
    private GeckoSession purgeAfterSignIn;
    /** Last committed top-level location per session, from onLocationChange only. */
    private final java.util.WeakHashMap<GeckoSession, String> committed = new java.util.WeakHashMap<>();
    private boolean downloadDenied;
    private boolean busPassReady;

    private record Opener(GeckoSession session, String url, boolean back, boolean forward,
                          WebExtension.Port port, JSONObject attendance, JSONObject page) { }

    public static Intent intent(Context context, String url) {
        return new Intent(context, BrowserActivity.class).putExtra(EXTRA_URL, url);
    }

    static GeckoRuntime runtime(Context context) {
        if (runtime == null) {
            Context app = context.getApplicationContext();
            AumsTrace.init(app);
            runtime = GeckoRuntime.create(app, new GeckoRuntimeSettings.Builder().loginAutofillEnabled(true)
                    .consoleOutput(AumsTrace.on()).build());

        }
        return runtime;
    }

    static GeckoSession newSession(String profile) {
        GeckoSessionSettings.Builder builder = new GeckoSessionSettings.Builder().userAgentOverride(CHROME_UA);
        if (!profile.isEmpty()) builder.contextId(profile);
        return new GeckoSession(builder.build());
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        downloads.restoreState(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        MainActivity.applyTheme(this); // the process may start here, so the palette may not be set yet
        buildUi();
        String initialUrl = getIntent().getStringExtra(EXTRA_URL);
        if ("registration".equals(getIntent().getStringExtra(EXTRA_AUMS_OPEN))) aumsOpen = "registration";
        if (initialUrl == null) initialUrl = MainActivity.URL;
        String normalized = normalize(initialUrl);
        String firstUrl = normalized == null ? MainActivity.URL : normalized;
        attendanceRouteRequested = isAttendancePage(firstUrl);
        requestedAttendanceUrl = attendanceRouteRequested ? firstUrl : null;
        runtime(this).setAutocompleteStorageDelegate(new AumsAutofill(this));
        runtime(this).getWebExtensionController().ensureBuiltIn(FEEDBACK_EXTENSION, FEEDBACK_EXTENSION_ID)
                .accept(builtIn -> {
                    if (isDestroyed() || isFinishing()) return;
                    extension = builtIn;
                    openPage(firstUrl);
                }, error -> {
                    if (isDestroyed() || isFinishing()) return;
                    Toast.makeText(this, "Feedback helper could not be loaded", Toast.LENGTH_LONG).show();
                    openPage(firstUrl);
                });
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MainActivity.BG);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(Glass.TRACK), dp(Glass.XS), dp(Glass.TRACK), dp(Glass.XS));
        toolbar.setBackground(Glass.card(this, Glass.RADIUS_CARD));

        View close = Glass.iconButton(this, Glass.IC_CLOSE, MainActivity.TXT, "Close browser", v -> finish());
        toolbar.addView(close, new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET)));

        back = Glass.iconButton(this, Glass.IC_BACK, MainActivity.TXT, "Back", v -> goBack());
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET));
        backParams.setMarginStart(dp(Glass.XS));
        toolbar.addView(back, backParams);

        address = new EditText(this);
        address.setSingleLine(true);
        address.setMinHeight(dp(Glass.TARGET));
        address.setContentDescription("Website address");
        address.setTextSize(Glass.CAPTION);
        address.setTextColor(MainActivity.TXT);
        address.setHintTextColor(MainActivity.DIM);
        address.setHint("Website address");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setSelectAllOnFocus(true);
        address.setPadding(dp(Glass.PAD), 0, dp(Glass.PAD), 0);
        address.setCompoundDrawablePadding(dp(Glass.GAP));
        address.setBackground(Glass.input(this));
        address.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                loadAddress();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams addressParams = new LinearLayout.LayoutParams(0, -2, 1);
        addressParams.setMargins(dp(Glass.TRACK), 0, dp(Glass.TRACK), 0);
        toolbar.addView(address, addressParams);

        View menu = Glass.iconButton(this, Glass.IC_MORE, MainActivity.TXT,
                "Menu: portal sections, hide parts of the page, forward", v -> showMenu());
        toolbar.addView(menu, new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET)));

        View reload = Glass.iconButton(this, Glass.IC_REFRESH, MainActivity.TXT, "Reload",
                v -> { if (session != null) session.reload(); });
        LinearLayout.LayoutParams reloadParams = new LinearLayout.LayoutParams(dp(Glass.TARGET), dp(Glass.TARGET));
        reloadParams.setMarginStart(dp(Glass.XS));
        toolbar.addView(reload, reloadParams);

        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, -2);
        barParams.setMargins(dp(Glass.PAD), dp(Glass.GAP), dp(Glass.PAD), dp(Glass.GAP));
        root.addView(toolbar, barParams);

        useAttendance = accentButton("Use attendance from Firefox", "Use attendance from this Firefox page");
        useAttendance.setOnClickListener(v -> {
            if (attendanceData == null) return;
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_ATTENDANCE_JSON, attendanceData.toString()));
            finish();
        });
        LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(-1, -2);
        pickParams.setMargins(dp(Glass.PAD), dp(0), dp(Glass.PAD), dp(Glass.GAP));
        root.addView(useAttendance, pickParams);

        usePage = accentButton("Use this page", "Keep a copy of this page's tables in the Campus tab");
        usePage.setOnClickListener(v -> {
            if (pageData == null) return;
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_PAGE_JSON, pageData.toString()));
            finish();
        });
        root.addView(usePage, pickParams);

        externalHint = new TextView(this);
        externalHint.setTextColor(MainActivity.DIM);
        externalHint.setTextSize(Glass.CAPTION);
        externalHint.setPadding(dp(Glass.GUTTER), dp(Glass.XS), dp(Glass.GUTTER), 0);
        externalHint.setVisibility(View.GONE);
        root.addView(externalHint);
        external = accentButton("Open in Chrome or Edge", "Open in Chrome or Edge");
        external.setOnClickListener(v -> openInSupportedBrowser());
        root.addView(external, pickParams);
        saveBusPass = accentButton("Save bus pass as PDF", "Save bus pass as PDF");
        saveBusPass.setOnClickListener(v -> saveBusPass());
        root.addView(saveBusPass, pickParams);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(Glass.RULE)));

        browser = new GeckoView(this);
        paintGecko(null);
        root.addView(browser, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        updateNavigationButtons();
    }

    private Button accentButton(String label, String description) {
        Button b = button(label, description);
        b.setTextSize(Glass.LABEL);
        b.setTextColor(MainActivity.ON_SEL);
        b.setBackground(Glass.selected(this, Glass.RADIUS_CONTROL));
        b.setTypeface(Glass.semibold());
        b.setVisibility(View.GONE);
        return b;
    }

    private Button button(String label, String description) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(Glass.LEAD);
        button.setTextColor(MainActivity.TXT);
        button.setContentDescription(description);
        button.setMinHeight(dp(Glass.TARGET));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(Glass.PAD), 0, dp(Glass.PAD), 0);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setBackground(Glass.surface(this, Glass.RADIUS_CONTROL));
        Glass.pressable(button);
        return button;
    }

    private void openPage(String url) {
        AumsTrace.event("openPage(newSession)", url, null);
        GeckoSession next = createSession();
        // The right User-Agent from the start: otherwise onLoadRequest denies the first AUMS load and issues it again.
        next.getSettings().setUserAgentOverride(userAgentFor(url));
        next.open(runtime);
        activate(next, url);
        next.loadUri(url);
    }

    private GeckoSession createSession() {
        GeckoSession configured = newSession(AcademicProfile.id(this));
        configured.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onExternalResponse(GeckoSession current, org.mozilla.geckoview.WebResponse response) {
                if (current == session) downloads.receive(response);
                else if (response.body != null) BrowserDownloads.discard(response.body);
            }

            @Override public void onCloseRequest(GeckoSession current) {
                if (current == session) closeCurrentPage();
            }

            @Override public void onCrash(GeckoSession current) { restart(current); }

            @Override public void onKill(GeckoSession current) { restart(current); }
        });
        configured.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession current, String uri) {
                AumsTrace.event(current == session ? "pageStart" : "pageStart(bg)", uri, null);
                if (current != session) return;
                pageUrl = uri;
                paintGecko(uri);
                progress.setProgress(0);
                progress.setVisibility(View.VISIBLE);
                pageData = null;
                usePage.setVisibility(View.GONE);
                attendanceData = null;
                useAttendance.setVisibility(View.GONE);
                tidyPort = null;
                picking = false;
                downloadDenied = false;
                busPassReady = false;
                updateExternal();
                setAddress(uri);
            }

            @Override public void onProgressChange(GeckoSession current, int value) {
                if (current == session) progress.setProgress(value, true);
            }

            @Override public void onPageStop(GeckoSession current, boolean success) {
                AumsTrace.event("pageStop", pageUrl, success ? "ok" : "failed");
                // Purged once the signed-in page has finished loading, so its frames' history starts clean.
                if (purgeAfterSignIn == current) {
                    purgeAfterSignIn = null;
                    if (success) {
                        AumsTrace.event("purgeHistory", pageUrl, "after sign-in");
                        current.purgeHistory();
                    }
                }
                if (current == session) progress.setVisibility(View.GONE);
            }
        });
        configured.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession current, String uri,
                    java.util.List<GeckoSession.PermissionDelegate.ContentPermission> permissions,
                    Boolean hasUserGesture) {
                AumsTrace.event("location", uri, Boolean.TRUE.equals(hasUserGesture) ? "gesture" : "");
                // Signed in to AUMS: the CAS sign-in step must not stay in Back history, where going back replays
                // its POST and leaves a blank page. The AUMS home becomes the start of this session's history.
                // Compared with the last committed location (not pageUrl, which onPageStart already moved on).
                String previous = committed.put(current, uri);
                if (isAumsSignIn(previous) && isAumsPage(uri) && !isAumsSignIn(uri)) purgeAfterSignIn = current;
                else if (purgeAfterSignIn == current) purgeAfterSignIn = null;
                if (current != session) return;
                pageUrl = uri;
                paintGecko(uri);
                updateExternal();
                setAddress(uri);
            }

            @Override public void onCanGoBack(GeckoSession current, boolean value) {
                AumsTrace.event("canGoBack", null, String.valueOf(value));
                if (current != session) return;
                canGoBack = value;
                updateNavigationButtons();
            }

            @Override public void onCanGoForward(GeckoSession current, boolean value) {
                if (current != session) return;
                canGoForward = value;
                updateNavigationButtons();
            }

            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession current,
                    GeckoSession.NavigationDelegate.LoadRequest request) {
                Uri uri = Uri.parse(request.uri);
                AumsTrace.event("loadRequest", request.uri, (request.isRedirect ? "redirect " : "")
                        + (request.hasUserGesture ? "gesture " : "") + "target=" + request.target);
                if (upgradeAmrita(current, uri)) return GeckoResult.deny();
                String scheme = uri.getScheme();
                if (scheme == null) return GeckoResult.deny();
                // Switching between AUMS and the other portals swaps the User-Agent, then loads the page again with it.
                if ("https".equalsIgnoreCase(scheme)) {
                    String ua = userAgentFor(request.uri);
                    if (!ua.equals(current.getSettings().getUserAgentOverride())) {
                        current.getSettings().setUserAgentOverride(ua);
                        AumsTrace.event("uaSwitchReload", request.uri, null);
                        current.load(new GeckoSession.Loader().uri(request.uri).referrer(current));
                        return GeckoResult.deny();
                    }
                }
                switch (scheme.toLowerCase(Locale.ROOT)) {
                    case "https", "blob" -> { return null; }
                    case "about" -> { return "about:blank".equals(request.uri) ? null : GeckoResult.deny(); }
                    case "http" -> {
                        if (isDebugLoopback(uri)) return null;
                        return GeckoResult.deny();
                    }
                    case "mailto", "tel" -> {
                        if (current == session && request.hasUserGesture && !request.isRedirect) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
                            } catch (ActivityNotFoundException ignored) { }
                        }
                        return GeckoResult.deny();
                    }
                    default -> { return GeckoResult.deny(); }
                }
            }

            @Override public GeckoResult<AllowOrDeny> onSubframeLoadRequest(GeckoSession current,
                    GeckoSession.NavigationDelegate.LoadRequest request) {
                AumsTrace.event("subframeLoad", request.uri, (request.isRedirect ? "redirect " : "")
                        + (request.hasUserGesture ? "gesture" : ""));
                return null;
            }

            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession current, String uri) {
                if (current != session || isFinishing()) return null;
                openers.push(new Opener(current, pageUrl, canGoBack, canGoForward, tidyPort, attendanceData, pageData));
                GeckoSession popup = createSession();
                popup.getSettings().setUserAgentOverride(userAgentFor(uri));
                activate(popup, uri);
                return GeckoResult.fromValue(popup);
            }
        });
        configured.setPromptDelegate(prompts);
        if (extension != null) {
            configured.getWebExtensionController().setMessageDelegate(extension, new WebExtension.MessageDelegate() {
                @Override public GeckoResult<Object> onMessage(String nativeApp, Object message,
                        WebExtension.MessageSender sender) {
                    if ("browser".equals(nativeApp) && sender.session == session
                            && message instanceof JSONObject study && "aumsStudy".equals(study.optString("type"))
                            && isAumsPage(sender.url)) {
                        return AcademicStudy.capturePage(BrowserActivity.this, sender.url, study);
                    }
                    // AUMS result pages sit in a child frame, so this branch does not require a top-level sender.
                    if ("browser".equals(nativeApp) && sender.session == session && message instanceof JSONObject
                            && "aumsRecord".equals(((JSONObject) message).optString("type"))) {
                        return GeckoResult.fromValue(saveAumsRecord((JSONObject) message, sender.url));
                    }
                    // AUMS pages ask for the chosen accent colour. Only the colour string is returned.
                    if ("browser".equals(nativeApp) && sender.session == session && message instanceof JSONObject
                            && "aumsTheme".equals(((JSONObject) message).optString("type")) && isAumsPage(sender.url)) {
                        return GeckoResult.fromValue(ThemeColors.webHex(MainActivity.currentPreset(BrowserActivity.this)));
                    }
                    if ("browser".equals(nativeApp) && sender.session == session && message instanceof JSONObject
                            && "aumsAppearance".equals(((JSONObject) message).optString("type")) && isAumsPage(sender.url)) {
                        try {
                            return GeckoResult.fromValue(new JSONObject().put("dark", MainActivity.dark)
                                    .put("accent", ThemeColors.webHex(MainActivity.currentPreset(BrowserActivity.this))));
                        } catch (Exception e) {
                            return GeckoResult.fromValue(null);
                        }
                    }
                    if ("browser".equals(nativeApp) && sender.session == session && message instanceof JSONObject
                            && ((JSONObject) message).optString("type").startsWith("aumsSave") && isAumsPage(sender.url)) {
                        return GeckoResult.fromValue(aumsSave.handle((JSONObject) message));
                    }
                    // The AUMS shell asks once whether the app wants a page opened; the answer is given only once.
                    if ("browser".equals(nativeApp) && sender.session == session && sender.isTopLevel()
                            && message instanceof JSONObject && "aumsIntent".equals(((JSONObject) message).optString("type"))
                            && isAumsPage(sender.url)) {
                        String open = aumsOpen;
                        aumsOpen = "";
                        return GeckoResult.fromValue(open);
                    }
                    if (!"browser".equals(nativeApp) || sender.session != session || !sender.isTopLevel()
                            || !(message instanceof JSONObject)) return null;
                    JSONObject envelope = (JSONObject) message;
                    String type = envelope.optString("type");
                    if ("page".equals(type) && isPortalPage(sender.url)) {
                        onPageData(envelope, isAttendancePage(sender.url));
                        return null;
                    }
                    if ("busPass".equals(type) && isBusPass(sender.url)) {
                        busPassReady = true;
                        updateExternal();
                        return null;
                    }
                    if ("downloadDenied".equals(type) && isPortalPage(sender.url)
                            && (isDownloads(pageUrl) || hasDownloadsOpener())) {
                        downloadDenied = true;
                        updateExternal();
                        return null;
                    }
                    JSONObject data = AttendanceRefresh.readAttendance(envelope, sender.url);
                    if (data == null) return null;
                    attendanceRouteRequested = false;
                    if (!attendanceTermResolved) {
                        attendanceTermResolved = true;
                        if (hasTerm(requestedAttendanceUrl) && !hasTerm(sender.url)) {
                            String requestedId = Uri.parse(requestedAttendanceUrl).getQueryParameter("academic_term_id");
                            if (requestedId != null && !requestedId.equals(AttendanceRefresh.selectedTermId(data))) {
                                session.loadUri(requestedAttendanceUrl);
                                return null;
                            }
                        }
                        if (!hasTerm(sender.url) && !hasTerm(requestedAttendanceUrl)) {
                            String target = AttendanceRefresh.currentTermUrl(data);
                            if (target != null) {
                                session.loadUri(target);
                                return null;
                            }
                        }
                    }
                    attendanceData = data;
                    showAttendanceAction();
                    return null;
                }

                /** The tidy script on each portal page connects a port; keep the top-level one for menu commands.
                 *  AUMS frames (including nested Sakai) connect so Back can return to the course tool list. */
                @Override public void onConnect(WebExtension.Port port) {
                    if (port.sender.session != session) { port.disconnect(); return; }
                    if (isAumsPage(port.sender.url)) {
                        AumsTrace.event("aumsPort", port.sender.url, port.sender.isTopLevel() ? "top" : "frame");
                        aumsPorts.add(port);
                        port.setDelegate(new WebExtension.PortDelegate() {
                            @Override public void onPortMessage(Object m, WebExtension.Port p) {
                                if (m instanceof JSONObject
                                        && "aumsBack".equals(((JSONObject) m).optString("type"))) {
                                    onAumsBackReply(((JSONObject) m).optBoolean("handled", false));
                                }
                            }
                            @Override public void onDisconnect(WebExtension.Port p) { aumsPorts.remove(p); }
                        });
                        return;
                    }
                    if (!port.sender.isTopLevel() || !isPortalPage(port.sender.url)) { port.disconnect(); return; }
                    tidyPort = port;
                    port.setDelegate(new WebExtension.PortDelegate() {
                        @Override public void onPortMessage(Object m, WebExtension.Port p) {
                            if (tidyPort == p && m instanceof JSONObject && "tidy".equals(((JSONObject) m).optString("type"))) {
                                hiddenCount = ((JSONObject) m).optInt("count", hiddenCount);
                                picking = ((JSONObject) m).optBoolean("picking", false);
                            }
                        }

                        @Override public void onDisconnect(WebExtension.Port p) { if (tidyPort == p) tidyPort = null; }
                    });
                    tidy("phone", getPreferences(MODE_PRIVATE).getBoolean("phone_layout", true));
                    if (attendanceRouteRequested && isPortalHome(port.sender.url)) {
                        attendanceRouteRequested = false;
                        if (hasTerm(requestedAttendanceUrl)) {
                            session.load(new GeckoSession.Loader().uri(requestedAttendanceUrl).referrer(session));
                        } else tidy("attendance", null);
                    }
                }
            }, "browser");
        }
        return configured;
    }

    private void activate(GeckoSession next, String url) {
        if (session != null && session != next) {
            session.setFocused(false);
            session.setActive(false);
        }
        session = next;
        pageUrl = url == null ? "" : url;
        attendanceData = null;
        pageData = null;
        tidyPort = null;
        aumsPorts.clear();
        awaitingAumsBack = false;
        hiddenCount = 0;
        picking = false;
        downloadDenied = false;
        busPassReady = false;
        canGoBack = canGoForward = false;
        progress.setVisibility(View.GONE);
        usePage.setVisibility(View.GONE);
        useAttendance.setVisibility(View.GONE);
        browser.setSession(next);
        next.setActive(true);
        next.setFocused(true);
        address.setText(pageUrl);
        paintGecko(pageUrl);
        updateNavigationButtons();
        updateExternal();
    }

    private void showAttendanceAction() {
        String term = attendanceData.optString("term");
        useAttendance.setText(term.isEmpty() ? "Use attendance from Firefox" : "Use attendance · " + AcademicFormat.term(term));
        useAttendance.setVisibility(View.VISIBLE);
    }

    private void closeCurrentPage() {
        if (openers.isEmpty()) { finish(); return; }
        GeckoSession previous = session;
        Opener opener = openers.pop();
        activate(opener.session(), opener.url());
        if (previous.isOpen()) previous.close();
        canGoBack = opener.back();
        canGoForward = opener.forward();
        tidyPort = opener.port();
        attendanceData = opener.attendance();
        if (attendanceData != null) showAttendanceAction();
        if (opener.page() != null) {
            pageData = opener.page();
            Campus.Kind kind = Campus.classify(CampusStore.toPage(pageData)).kind;
            if (kind != Campus.Kind.GENERIC && kind != Campus.Kind.NONE) {
                usePage.setText("Use this page · " + Campus.label(kind));
                usePage.setVisibility(View.VISIBLE);
            }
        }
        updateNavigationButtons();
    }

    /** A table/pair dump of a portal page: offer it when the Campus parser finds something in it. */
    private void onPageData(JSONObject envelope, boolean attendancePage) {
        try {
            String json = envelope.optString("dataJson", null);
            if (json == null || json.length() > 200000) return;
            JSONObject data = new JSONObject(json);
            Campus.Kind kind = Campus.classify(CampusStore.toPage(data)).kind;
            // The attendance page has its own button; its table would only show up here as a plain page.
            // Plain tables are kept from the menu instead, so the button only shows for pages the Campus tab reads.
            if (kind == Campus.Kind.GENERIC) { pageData = data; usePage.setVisibility(View.GONE); return; }
            if (kind == Campus.Kind.NONE || (attendancePage && attendanceData != null)) {
                pageData = null;
                usePage.setVisibility(View.GONE);
                return;
            }
            pageData = data;
            usePage.setText("Use this page \u00B7 " + Campus.label(kind));
            usePage.setVisibility(View.VISIBLE);
        } catch (Exception ignored) { }
    }

    /** The page's content process died: start a fresh tab on the same address instead of a blank view. */
    private void restart(GeckoSession dead) {
        if (dead != session) return;
        String url = normalize(address.getText().toString());
        openPage(url == null ? "https://" + MainActivity.HOST + "/client/index" : url);
        try { dead.close(); } catch (Exception ignored) { }
    }

    private void tidy(String cmd, Boolean on) {
        if (tidyPort == null) return;
        try {
            JSONObject m = new JSONObject().put("cmd", cmd);
            if (on != null) m.put("on", on);
            tidyPort.postMessage(m);
        } catch (Exception ignored) { }
    }

    /** Portal sections, in the order of the portal's home page. Paths are relative to https://students.amrita.edu. */
    static final String[][] SECTIONS = {
            {"Home", "/client/index"},
            {"Class attendance", "/client/class-attendance"},
            {"Absent report", "/client/absent-report"},
            {"Timetable", "/client/timetable"},
            {"Marks", "/client/mark"},
            {"Course feedback", "/client/course-feedback-list"},
            {"TLP feedback", "/client/class-feedback"},
            {"Leave list", "/client/leave-list"},
            {"Gate pass \u00B7 Hostel", "/hostel/index"},
            {"Profile", "/client/profile"},
            {"Payments", "/client/payment"},
            {"Services", "/client/request-list"},
            {"Complaints", "/client/complaints"},
            {"Downloads", "/client/downloads"},
            {"Documents", "/client/document"},
            {"Incidents", "/client/incidents"},
            {"Awards", "/client/award-list"},
            {"Supplementary", "/client/supply-request"},
            {"Refund", "/client/refund-list"},
            {"Exit survey", "/client/exit-survey"},
    };

    private void showMenu() {
        boolean portal = tidyPort != null;
        boolean phone = getPreferences(MODE_PRIVATE).getBoolean("phone_layout", true);
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<Runnable> actions = new java.util.ArrayList<>();
        labels.add("Portal sections\u2026"); actions.add(this::showSections);
        if (canGoForward) { labels.add("Forward"); actions.add(() -> session.goForward()); }
        if (isAumsPage(pageUrl)) { labels.add("Open AUMS in your browser"); actions.add(this::openInSupportedBrowser); }
        if (portal) {
            labels.add("Hide parts of this page"); actions.add(() -> tidy("pick", null));
            if (hiddenCount > 0) {
                labels.add("Show everything I hid (" + hiddenCount + ")");
                actions.add(() -> tidy("reset", null));
            }
            labels.add(phone ? "Phone layout: on" : "Phone layout: off");
            actions.add(() -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean("phone_layout", !phone).apply();
                tidy("phone", !phone);
            });
        }
        if (pageData != null && !usePage.isShown()) {
            labels.add("Keep this page's tables in Campus");
            actions.add(() -> {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_PAGE_JSON, pageData.toString()));
                finish();
            });
        }
        glassList(null, labels.toArray(new String[0]), i -> actions.get(i).run());
    }

    private void showSections() {
        String[] names = new String[SECTIONS.length];
        for (int i = 0; i < names.length; i++) names[i] = SECTIONS[i][0];
        glassList("Portal sections", names, i -> {
            if (session != null) session.loadUri("https://" + MainActivity.HOST + SECTIONS[i][1]);
        });
    }

    private interface Pick { void at(int i); }

    private void glassList(String title, String[] items, Pick pick) {
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this)
                .setAdapter(GlassDialog.choices(this, items, -1), (d, i) -> pick.at(i));
        if (title != null) b.setTitle(title);
        android.app.AlertDialog d = b.create();
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(Glass.sheet(this), dp(Glass.PAD)));
            d.getWindow().setGravity(Gravity.TOP | Gravity.END);
        }
        GlassDialog.style(this, d);
        if (d.getWindow() != null) d.getWindow().setGravity(Gravity.TOP | Gravity.END);
    }

    private void loadAddress() {
        String url = normalize(address.getText().toString());
        if (url == null || ("http".equalsIgnoreCase(Uri.parse(url).getScheme()) && !isDebugLoopback(Uri.parse(url)))) {
            Toast.makeText(this, "Enter an HTTPS address", Toast.LENGTH_SHORT).show();
            return;
        }
        if (session == null) return;
        address.clearFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(address.getWindowToken(), 0);
        session.loadUri(url);
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String input = value.trim();
        if (input.isEmpty() || input.contains(" ")) return null;
        if (!input.matches("(?i)^https?://.*")) input = "https://" + input;
        Uri uri = Uri.parse(input);
        String scheme = uri.getScheme();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || uri.getHost() == null || uri.getUserInfo() != null) return null;
        if ("http".equalsIgnoreCase(scheme) && isAmritaHost(uri.getHost())) {
            uri = uri.buildUpon().scheme("https").build();
        }
        return uri.toString();
    }

    private static boolean isAmritaHost(String host) {
        return host != null && (host.equalsIgnoreCase("amrita.edu")
                || host.toLowerCase(java.util.Locale.ROOT).endsWith(".amrita.edu"));
    }

    static boolean isPortalPage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return isStandardHttps(uri) && MainActivity.HOST.equalsIgnoreCase(uri.getHost());
    }

    static boolean isAttendancePage(String url) {
        return isPortalPage(url) && "/client/class-attendance".equals(Uri.parse(url).getPath());
    }

    private static boolean hasTerm(String url) {
        return isAttendancePage(url) && Uri.parse(url).getQueryParameter("academic_term_id") != null;
    }

    static boolean upgradeAmrita(GeckoSession session, Uri uri) {
        if (!"http".equalsIgnoreCase(uri.getScheme()) || !isAmritaHost(uri.getHost())) return false;
        session.load(new GeckoSession.Loader().uri(uri.buildUpon().scheme("https").build()).referrer(session));
        return true;
    }

    private boolean isDebugLoopback(Uri uri) {
        return (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && "127.0.0.1".equals(uri.getHost());
    }

    private static boolean isStandardHttps(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    static boolean isMicrosoftSignIn(Uri uri) {
        String host = uri.getHost();
        return isStandardHttps(uri) && ("login.microsoft.com".equalsIgnoreCase(host)
                || "login.microsoftonline.com".equalsIgnoreCase(host));
    }

    static boolean isAumsSignIn(String url) {
        if (!isAumsPage(url)) return false;
        String path = Uri.parse(url).getPath();
        return path != null && path.startsWith("/cas/");
    }

    static boolean isAumsPage(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return isStandardHttps(uri) && "aumscb.amrita.edu".equalsIgnoreCase(uri.getHost());
    }

    /** Stores one semester result from an AUMS result page. Returns the reply the page shows: "saved" or a reason. */
    private String saveAumsRecord(JSONObject envelope, String url) {
        if (!isAumsPage(url) || !AumsRecords.isRecordPath(Uri.parse(url).getPath())
                || envelope.toString().length() > AumsRecords.MAX_MESSAGE) return "not allowed here";
        return AumsStore.save(this, envelope.optString("kind"), envelope.optString("semValue"),
                envelope.optString("semLabel"), envelope.optJSONObject("data")) ? "saved" : "invalid record";
    }

    private static boolean isDownloads(String url) {
        return isPortalPage(url) && "/client/downloads".equals(Uri.parse(url).getPath());
    }

    private static boolean isBusPass(String url) {
        return isPortalPage(url) && "bus_application.php".equals(Uri.parse(url).getLastPathSegment());
    }

    private boolean hasDownloadsOpener() {
        return openers.stream().anyMatch(opener -> isDownloads(opener.url()));
    }

    private void updateExternal() {
        Uri uri = Uri.parse(pageUrl);
        boolean secure = "https".equalsIgnoreCase(uri.getScheme());
        address.setCompoundDrawables(Glass.dot(this, secure ? MainActivity.GOOD : MainActivity.WARN, 7), null, null, null);
        address.setContentDescription(secure ? "Secure address" : "Address");
        boolean signIn = isMicrosoftSignIn(uri);
        boolean downloadPage = isDownloads(pageUrl) || hasDownloadsOpener();
        boolean canSavePass = busPassReady && isBusPass(pageUrl);
        // On AUMS the hint and button only take space on the sign-in page; afterwards the ⋮ menu has the same action.
        boolean aums = !canSavePass && isAumsPage(pageUrl) && "/cas/login".equals(uri.getPath());
        saveBusPass.setVisibility(canSavePass ? View.VISIBLE : View.GONE);
        externalHint.setVisibility(signIn || downloadDenied ? View.VISIBLE : View.GONE);
        external.setVisibility(!canSavePass && (signIn || downloadDenied || downloadPage || aums) ? View.VISIBLE : View.GONE);
        external.setText(aums ? "Open in browser" : "Open in Chrome or Edge");
        external.setContentDescription(external.getText());
        if (signIn) externalHint.setText("If the passkey prompt doesn’t open, choose another sign-in method or open the portal in Chrome or Edge. That browser uses its own sign-in session.");
        else if (downloadDenied) externalHint.setText("Amrita rejected this download session. Try signing in to the portal in Chrome or Edge.");
    }

    private void saveBusPass() {
        GeckoSession source = session;
        String url = pageUrl;
        if (source == null || !busPassReady || !isBusPass(url)) return;
        saveBusPass.setEnabled(false);
        source.saveAsPdf().accept(stream -> runOnUiThread(() -> {
            saveBusPass.setEnabled(true);
            if (source == session && pageUrl.equals(url)) {
                downloads.receive(stream, "Amrita Bus Pass.pdf", "application/pdf");
            } else if (stream != null) BrowserDownloads.discard(stream);
        }), error -> runOnUiThread(() -> {
            saveBusPass.setEnabled(true);
            if (!isFinishing() && !isDestroyed()) {
                Toast.makeText(this, "Couldn’t create the bus pass PDF", Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void openInSupportedBrowser() {
        if (isAumsPage(pageUrl)) {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(CampusTab.AUMS_ENTRY)).addCategory(Intent.CATEGORY_BROWSABLE);
            launchBrowser(Intent.createChooser(view, "Open AUMS"));
            return;
        }
        boolean signIn = isMicrosoftSignIn(Uri.parse(pageUrl));
        Uri target = Uri.parse(signIn ? "https://my.amrita.edu/" : "https://" + MainActivity.HOST + "/client/downloads");
        java.util.ArrayList<Intent> browsers = new java.util.ArrayList<>();
        for (String pkg : new String[]{"com.android.chrome", "com.microsoft.emmx"}) {
            Intent intent = new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
            if (intent.resolveActivity(getPackageManager()) != null) browsers.add(intent);
        }
        if (browsers.isEmpty()) {
            GlassDialog.show(this, new android.app.AlertDialog.Builder(this)
                    .setTitle("Chrome or Edge unavailable")
                    .setMessage("Open Amrita in your default browser. For passkey sign-in, use Chrome or Edge when available.")
                    .setPositiveButton("Open browser", (dialog, which) ->
                            launchBrowser(new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE)))
                    .setNegativeButton(android.R.string.cancel, null));
            return;
        }
        Intent intent = browsers.get(0);
        if (browsers.size() > 1) {
            intent = Intent.createChooser(intent, "Open Amrita");
            intent.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{browsers.get(1)});
        }
        launchBrowser(intent);
    }

    private void launchBrowser(Intent intent) {
        try { startActivity(intent); }
        catch (ActivityNotFoundException ignored) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    static boolean isPortalHome(String url) {
        Uri uri = Uri.parse(url);
        return isPortalPage(url) && "/client/index".equals(uri.getPath());
    }

    private void setAddress(String url) {
        if (url != null && !address.hasFocus()) address.setText(url);
    }

    /** AUMS canvas is true black in dark appearance and true white in light; other sites follow the app palette. */
    private void paintGecko(String url) {
        if (browser == null) return;
        browser.setBackgroundColor(isAumsPage(url)
                ? (MainActivity.dark ? 0xFF000000 : 0xFFFFFFFF)
                : MainActivity.BG);
    }

    private void goBack() {
        if (askAumsToolBack()) return;
        finishGoBack();
    }

    /** Ask AUMS frames to leave a tool (Assignments, …) for the course tool list. True if a question was sent. */
    private boolean askAumsToolBack() {
        if (aumsPorts.isEmpty()) return false;
        JSONObject msg;
        try { msg = new JSONObject().put("type", "aumsBack"); }
        catch (Exception e) { return false; }
        awaitingAumsBack = true;
        for (WebExtension.Port p : new java.util.ArrayList<>(aumsPorts)) {
            try { p.postMessage(msg); } catch (Exception e) { /* closed */ }
        }
        mainHandler.postDelayed(() -> {
            if (!awaitingAumsBack) return;
            awaitingAumsBack = false;
            finishGoBack();
        }, 220);
        return true;
    }

    private void onAumsBackReply(boolean handled) {
        if (!awaitingAumsBack) return;
        if (handled) awaitingAumsBack = false;
    }

    private void finishGoBack() {
        if (canGoBack && session != null) session.goBack();
        else closeCurrentPage();
    }

    private void updateNavigationButtons() {
        boolean backAvailable = canGoBack || !openers.isEmpty();
        if (back != null) { back.setEnabled(backAvailable); back.setAlpha(backAvailable ? 1f : 0.35f); }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        downloads.saveState(state);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == BrowserPrompts.FILE_REQUEST) prompts.onFileResult(resultCode, data);
        if (requestCode == BrowserDownloads.SAVE_REQUEST) downloads.onResult(resultCode, data);
    }

    @Override public void onResume() {
        super.onResume();
        if (session != null) {
            session.setActive(true);
            session.setFocused(true);
        }
    }

    @Override public void onPause() {
        if (session != null) {
            session.setFocused(false);
            session.setActive(false);
        }
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (picking) { tidy("stop", null); picking = false; return; }
        goBack();
    }

    @Override public void onDestroy() {
        if (runtime != null) runtime.setAutocompleteStorageDelegate(null);
        if (browser != null) browser.releaseSession();
        if (session != null && session.isOpen()) session.close();
        for (Opener opener : openers) if (opener.session().isOpen()) opener.session().close();
        openers.clear();
        downloads.destroy();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
