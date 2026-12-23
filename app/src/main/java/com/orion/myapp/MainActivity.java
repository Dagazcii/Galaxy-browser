package com.orion.myapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.view.DragEvent;
import android.content.ClipData;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;

import com.orion.myapp.SheetDialog;

public class MainActivity extends Activity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(ThemeHelper.wrap(newBase));
    }

    private static final String HOME = "https://duckduckgo.com";
    private static final String PREFS = "orion_prefs";
    private static final String KEY_SESSION = "session_v2";

    private static final String KEY_SEARCH_ENGINE = "search_engine";

    private BackgroundManager bgManager;
    private FavoritesManager favorites;
    private AdBlockManager adBlock;
    private HistoryManager history;
    private SitePermissionsManager sitePerms;
    private CosmeticFilterManager cosmetic;
    private DownloadsTracker downloads;
    private final ExecutorService io = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "orion-download");
            t.setDaemon(true);
            return t;
        }
    });
    private boolean chromeHidden;
    private int lastScrollY;
    private float lastTouchX;
    private float lastTouchY;
    private static final int MAX_TABS = 20;
    private static final String KEY_DESKTOP = "desktop_site";
    private static final String KEY_BLOCK_COOKIES = "block_cookies";
    private static final String KEY_BLOCK_REDIRECTS = "block_redirects";
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";
    /** Ancho lógico que se fuerza en el viewport cuando el modo escritorio está activo. */
    private static final int DESKTOP_VIEWPORT_WIDTH = 1280;

    private final Handler bgHandler = new Handler(Looper.getMainLooper());
    private static final String STATE_COUNT = "tab_count";
    private static final String STATE_CURRENT = "current_tab";
    private static final String STATE_TAB = "tab_";
    private static final String STATE_TITLE = "title_";
    private static final String STATE_URL = "url_";

    private static class Tab {
        final WebView web;
        String title = "Nueva pestaña";
        String url = "";
        Bitmap favicon;
        // URL restaurada pendiente de cargar hasta que la pestaña se muestra por primera vez.
        String pendingUrl;
        // true: la pestaña muestra la página de inicio nativa (StartView) en lugar del WebView.
        boolean home = true;
        // Id de la carpeta a la que pertenece (null = pestaña suelta)
        String groupId;
        // Vídeos que la página pide por red (se llena en el hilo de red, se vacía al cargar otra página)
        final Set<String> sniffed = Collections.synchronizedSet(new LinkedHashSet<String>());

        Tab(WebView web) {
            this.web = web;
        }
    }

    private final List<Tab> tabs = new ArrayList<>();
    private int currentTab = -1;
    private boolean resumed;

    // Página de inicio nativa (StartView) y su fondo decodificado.
    private StartView startView;
    private Bitmap homeBg;
    private boolean homeBgDirty = true;
    private boolean homeBgLoading;

    private LinearLayout mainContent;
    private FrameLayout webContainer;
    private FrameLayout fullscreenContainer;
    private EditText urlInput;
    private ProgressBar progress;
    private ImageButton btnBack;
    private ImageButton btnForward;
    private ImageButton btnHome;
    private ImageButton btnTabs;
    private TextView pageTitle;
    private TextView tabCountBadge;
    private View homeHeader;
    private View webHeader;
    private SharedPreferences prefs;
    private boolean lastAppliedDesktop;

    private View customView;
    private float brightnessBeforeFullscreen = -1f;
    private WebChromeClient.CustomViewCallback customViewCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Accent.apply(this);
        // targetSdk 36 / Android 15+: edge-to-edge obligatorio.
        // El contenido dibuja detrás de status/navigation bars y los insets se aplican a mano.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        Window window = getWindow();
        window.setStatusBarColor(0x00000000);
        window.setNavigationBarColor(0x00000000);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_main);
        accentApplied = Accent.current(this);
        themeApplied = getSharedPreferences(PREFS, MODE_PRIVATE).getString(ThemeHelper.KEY_THEME, "auto");
        applyNavPosition();

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        lastAppliedDesktop = prefs.getBoolean(KEY_DESKTOP, false);
        bgManager = new BackgroundManager(this);
        favorites = new FavoritesManager(this);
        adBlock = new AdBlockManager(this);
        history = new HistoryManager(this);
        sitePerms = new SitePermissionsManager(this);
        cosmetic = new CosmeticFilterManager(this);
        downloads = new DownloadsTracker(this);
        mainContent = (LinearLayout) findViewById(R.id.mainContent);
        webContainer = (FrameLayout) findViewById(R.id.webContainer);
        fullscreenContainer = (FrameLayout) findViewById(R.id.fullscreenContainer);
        urlInput = (EditText) findViewById(R.id.urlInput);
        progress = (ProgressBar) findViewById(R.id.progress);
        btnBack = (ImageButton) findViewById(R.id.btnBack);
        btnForward = (ImageButton) findViewById(R.id.btnForward);
        btnHome = (ImageButton) findViewById(R.id.btnHome);
        pageTitle = (TextView) findViewById(R.id.pageTitle);
        btnTabs = (ImageButton) findViewById(R.id.btnTabs);
        tabCountBadge = (TextView) findViewById(R.id.tabCountBadge);
        homeHeader = findViewById(R.id.homeHeader);
        webHeader = findViewById(R.id.webHeader);
        View btnQr = findViewById(R.id.btnQr);
        if (btnQr != null) {
            btnQr.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // Sin cámara QR aún: enfoca la búsqueda de inicio
                    if (startView != null && startView.getVisibility() == View.VISIBLE) {
                        startView.focusSearch();
                    } else if (urlInput != null) {
                        urlInput.requestFocus();
                    }
                }
            });
        }

        startView = new StartView(this, prefs);
        startView.setOnShortcutClick(new StartView.OnShortcutClick() {
            @Override public void open(String url) { openUrlFromHome(url); }
        });
        startView.setVisibility(View.GONE);
        webContainer.addView(startView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        startView.setListener(new StartView.Listener() {
            @Override public void onOpenUrl(String url) {
                openUrlInCurrentTab(url);
            }

            @Override public void onSearch(String query) {
                loadFromText(query);
            }
        });

        applyEdgeToEdgeInsets();
        final View spacer = findViewById(R.id.webSpacer);
        mainContent.getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                boolean home = startView.getVisibility() == View.VISIBLE;
                int top = home ? 0 : spacer.getTop();
                int bottom = home ? 0 : Math.max(0, mainContent.getHeight() - spacer.getBottom());
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webContainer.getLayoutParams();
                if (lp.topMargin == top && lp.bottomMargin == bottom) return;
                lp.topMargin = top;
                lp.bottomMargin = bottom;
                webContainer.setLayoutParams(lp);
            }
        });

        findViewById(R.id.btnHome).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goHomeKeepingTab();
            }
        });
        findViewById(R.id.btnTabs).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTabsPanel();
            }
        });
        findViewById(R.id.btnMenu).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentTab >= 0) showMoreMenu();
            }
        });
        findViewById(R.id.btnMenuBottom).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentTab >= 0) showMoreMenu();
            }
        });
        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentTab < 0) return;
                WebView web = cur().web;
                if (web != null && web.canGoBack()) web.goBack();
            }
        });
        findViewById(R.id.btnForward).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentTab < 0) return;
                WebView web = cur().web;
                if (web != null && web.canGoForward()) web.goForward();
            }
        });

        // Al tocar la barra de dirección, seleccionar todo el texto para editarlo fácilmente.
        urlInput.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    urlInput.selectAll();
                }
                return false;
            }
        });

        urlInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                boolean enter = event != null
                        && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN;
                if (actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || enter) {
                    loadFromInput();
                    return true;
                }
                return false;
            }
        });

        // El fondo nativo (@color/background) ya se pinta; el primer WebView (Chromium) se crea
        // después del primer frame para que la ventana aparezca antes.
        final Bundle restored = savedInstanceState;
        getWindow().getDecorView().post(new Runnable() {
            @Override
            public void run() {
                if (!tabs.isEmpty()) return;
                if (restored != null && restored.getInt(STATE_COUNT, 0) > 0) {
                    restoreTabs(restored);
                } else if (!restoreSession()) {
                    Tab first = createTab();
                    switchTo(first);
                    showStartPage(first);
                }
                handleIncomingIntent(getIntent());
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    /** Abre URLs recibidas vía ACTION_VIEW (enlaces desde otras apps). */
    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        if (!Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri data = intent.getData();
        if (data == null) return;
        String url = data.toString();
        if (url.isEmpty()) return;
        if (tabs.isEmpty()) {
            Tab t = createTab();
            switchTo(t);
            openUrlInCurrentTab(url);
        } else if (canCreateTab()) {
            Tab t = createTab();
            switchTo(t);
            openUrlInCurrentTab(url);
        }
    }

    // ---------- Pestañas ----------

    private Tab createTab() {
        applyCookiePolicy();
        final WebView web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        // Mejor reproducción de video (autoplay con gesto del usuario ya hecho en la página).
        s.setMediaPlaybackRequiresUserGesture(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            s.setMediaPlaybackRequiresUserGesture(false);
        }
        if (prefs.getBoolean(KEY_DESKTOP, false)) {
            s.setUserAgentString(DESKTOP_UA);
        } else {
            s.setUserAgentString(WebSettings.getDefaultUserAgent(this));
        }

        // --- Hardening de seguridad ---
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.setSafeBrowsingEnabled(true);
        }
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(null); // se instala abajo con el cliente real
        web.getSettings().setGeolocationEnabled(true);
        web.getSettings().setSupportZoom(true);
        web.getSettings().setTextZoom(AppPrefs.get(this).getInt(AppPrefs.TEXT_ZOOM, 100));
        final Tab tab = new Tab(web);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleSpecialScheme(url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String url = request.getUrl().toString();
                if (handleSpecialScheme(url)) return true;
                if (shouldBlockRedirect(view, request, url)) {
                    toast("Redirección bloqueada");
                    return true;
                }
                return false;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (MainActivity.this.adBlock.isBlocked(url)) return new WebResourceResponse(
                        "text/plain", "UTF-8", new java.io.ByteArrayInputStream(new byte[0]));
                noteMedia(tab, url);
                return null;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, android.webkit.WebResourceRequest request) {
                if (request != null && !request.isForMainFrame() && MainActivity.this.adBlock.isBlocked(request.getUrl().toString())) {
                    return new WebResourceResponse(
                            "text/plain", "UTF-8", new java.io.ByteArrayInputStream(new byte[0]));
                }
                if (request != null) noteMedia(tab, request.getUrl().toString());
                return null;
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                replaceDeadTab(tab);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (tab.home) return;
                tab.url = url;
                tab.sniffed.clear();
                if (favicon != null) tab.favicon = favicon;
                if (isCurrent(tab)) {
                    urlInput.setText(tab.url == null ? "" : tab.url);
                    progress.setVisibility(View.VISIBLE);
                    updateFavButton();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (tab.home) {
                    if (isCurrent(tab)) {
                        urlInput.setText("");
                        progress.setVisibility(View.GONE);
                    }
                    return;
                }
                tab.url = url;
                if (url != null && !url.isEmpty() && !isStartPage(url)) {
                    history.add(tab.title, url);
                    if (adBlock.isEnabled()) {
                        cosmetic.inject(view, url);
                    }
                    // Modo escritorio: forzar viewport ancho para que el CSS no quede en layout móvil
                    if (prefs.getBoolean(KEY_DESKTOP, false)) {
                        injectDesktopViewport(view);
                    }
                }
                if (isCurrent(tab)) {
                    urlInput.setText(tab.url == null ? "" : tab.url);
                    progress.setVisibility(View.GONE);
                    updateFavButton();
                    updateNavButtons();
                    showChrome(true);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (!isCurrent(tab)) return;
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress < 100 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title == null) return;
                tab.title = title;
                if (isCurrent(tab)) {
                    setTitle(title);
                    if (pageTitle != null) pageTitle.setText(title);
                }
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                showCustomView(view, callback);
            }

            @Override
            public void onHideCustomView() {
                exitFullscreenVideo();
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                handleSitePermission(origin, SitePermissionsManager.GEO,
                        "¿Permitir ubicación a " + origin + "?",
                        new boolean[]{false},
                        new Runnable() {
                            @Override public void run() {
                                withPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                                        android.Manifest.permission.ACCESS_COARSE_LOCATION}, true,
                                        new Runnable() { @Override public void run() { callback.invoke(origin, true, false); } },
                                        new Runnable() { @Override public void run() { callback.invoke(origin, false, false); } });
                            }
                        },
                        new Runnable() {
                            @Override public void run() { callback.invoke(origin, false, false); }
                        });
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
                final String origin = request.getOrigin() != null ? request.getOrigin().toString() : "";
                String[] res = request.getResources();
                boolean wantCam = false, wantMic = false;
                if (res != null) {
                    for (String r : res) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) wantCam = true;
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) wantMic = true;
                    }
                }
                final boolean cam = wantCam;
                final boolean mic = wantMic;
                if (!cam && !mic) {
                    request.deny();
                    return;
                }
                String type = cam && mic ? "camera_microphone"
                        : cam ? SitePermissionsManager.CAMERA : SitePermissionsManager.MICROPHONE;
                String msg = "¿Permitir " + (cam && mic ? "cámara y micrófono" : cam ? "cámara" : "micrófono")
                        + " a " + origin + "?";
                final List<String> android = new ArrayList<>();
                final List<String> web = new ArrayList<>();
                if (cam) {
                    android.add("android.permission.CAMERA");
                    web.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
                }
                if (mic) {
                    android.add("android.permission.RECORD_AUDIO");
                    web.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                }
                final Runnable deny = new Runnable() {
                    @Override public void run() {
                        try { request.deny(); } catch (Exception ignored) {}
                    }
                };
                handleSitePermission(origin, type, msg, new boolean[]{false},
                        new Runnable() {
                            @Override public void run() {
                                withPermissions(android.toArray(new String[0]), false, new Runnable() {
                                    @Override public void run() {
                                        try { request.grant(web.toArray(new String[0])); } catch (Exception ignored) {}
                                    }
                                }, deny);
                            }
                        }, deny);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent pick = params.createIntent();
                    if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    }
                    startActivityForResult(pick, REQ_FILE);
                } catch (android.content.ActivityNotFoundException e) {
                    fileCallback = null;
                    toast("No hay app para elegir archivos");
                    return false;
                }
                return true;
            }
        });

        // Enlaces de descarga directos (Content-Disposition o tipo application/*).
        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimetype, long contentLength) {
                enqueueDownload(url, userAgent, contentDisposition, mimetype, tab.url);
            }
        });

        web.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN
                        || event.getAction() == MotionEvent.ACTION_MOVE) {
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                }
                return false;
            }
        });
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                return handleLinkLongPress(web);
            }
        });

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            web.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                @Override
                public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                    if (!isCurrent(tab) || tab.home) return;
                    onWebScroll(scrollY, oldScrollY);
                }
            });
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,
                    !prefs.getBoolean(KEY_BLOCK_COOKIES, false));
        }

        webContainer.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        web.setVisibility(View.GONE);

        tabs.add(tab);
        updateTabCountBadge();
        return tab;
    }

    private void replaceDeadTab(Tab dead) {
        int i = tabs.indexOf(dead);
        if (i < 0) return;
        if (i == currentTab && customView != null) exitFullscreenVideo();
        tabs.remove(i);
        webContainer.removeView(dead.web);
        dead.web.destroy();
        Tab n = createTab();
        tabs.remove(n);
        tabs.add(i, n);
        n.title = dead.title;
        n.url = dead.url;
        n.groupId = dead.groupId;
        n.home = dead.home;
        if (!n.home) n.pendingUrl = n.url;
        if (i == currentTab) switchTo(n);
    }

    private void switchTo(Tab t) {
        setBarsHidden(false);
        if (customView != null) exitFullscreenVideo();
        if (t.pendingUrl != null) {
            // Pestaña restaurada con URL real: no es una pestaña de inicio.
            t.home = false;
        }
        for (Tab x : tabs) {
            x.web.setVisibility(x == t && !t.home ? View.VISIBLE : View.GONE);
            // Solo la pestaña visible consume CPU, JS y media; el resto se pausa.
            if (x == t && resumed) {
                x.web.onResume();
            } else {
                x.web.onPause();
            }
        }
        currentTab = tabs.indexOf(t);
        if (t.home) {
            showHomeView();
        } else {
            hideHomeView();
        }
        if (t.pendingUrl != null) {
            String pending = t.pendingUrl;
            t.pendingUrl = null;
            t.web.loadUrl(pending);
        }
        if (!t.home) t.web.requestFocus();
        if (t.home) {
            urlInput.setText("");
            setTitle("Inicio");
        } else {
            urlInput.setText(t.url == null ? "" : t.url);
            setTitle(t.title);
        }
        progress.setVisibility(View.GONE);
        updateFavButton();
        updateHomeButton();
        updateNavButtons();
        updateTabCountBadge();
        showChrome(true);
    }

    private void closeTab(Tab t) {
        if (tabs.size() == 1) {
            showStartPage(t);
            return;
        }
        doCloseTab(t);
    }

    private void doCloseTab(Tab t) {
        Tab was = cur();
        int idx = tabs.indexOf(t);
        String gid = t.groupId;
        tabs.remove(idx);
        removeGroupIfEmpty(gid);
        webContainer.removeView(t.web);
        t.web.destroy();
        Tab next = (t == was) ? tabs.get(Math.min(idx, tabs.size() - 1)) : was;
        switchTo(next);
    }

    // ---------- Personalización: barra, zoom, atajos, scroll y columnas ----------

    private String accentApplied;
    private String themeApplied;
    private boolean barsHidden;
    private long barsChangedAt;
    private boolean hideOnScroll;
    private Boolean navTopApplied;

    private void refreshPrefs() {
        int zoom = AppPrefs.get(this).getInt(AppPrefs.TEXT_ZOOM, 100);
        for (Tab t : tabs) {
            if (t.web != null) t.web.getSettings().setTextZoom(zoom);
        }
        applyNavPosition();
        hideOnScroll = AppPrefs.get(this).getBoolean(AppPrefs.HIDE_ON_SCROLL, false);
        if (!hideOnScroll) setBarsHidden(false);
        refreshShortcuts();
    }

    // Coloca la barra de navegación arriba (junto a la barra de URL) o abajo.
    private void applyNavPosition() {
        boolean top = AppPrefs.get(this).getBoolean(AppPrefs.NAV_TOP, false);
        if (navTopApplied != null && navTopApplied == top) return;
        View topBar = findViewById(R.id.topChrome);
        View nav = findViewById(R.id.bottomChrome);
        View div = findViewById(R.id.bottomDivider);
        LinearLayout mc = (LinearLayout) findViewById(R.id.mainContent);
        if (topBar == null || nav == null || div == null || mc == null) return;
        navTopApplied = top;
        mc.removeView(nav);
        mc.removeView(div);
        if (top) {
            int at = mc.indexOfChild(topBar) + 1;
            mc.addView(nav, at);
            mc.addView(div, at + 1);
        } else {
            mc.addView(div);
            mc.addView(nav);
        }
    }

    // Oculta (o muestra) la barra de URL y la de navegación con un fundido.
    private void setBarsHidden(boolean hide) {
        if (barsHidden == hide) return;
        if (hide && urlInput != null && urlInput.hasFocus()) return;
        barsHidden = hide;
        barsChangedAt = android.os.SystemClock.uptimeMillis();
        View[] bars = {
                findViewById(R.id.topChrome),
                findViewById(R.id.bottomChrome),
                findViewById(R.id.bottomDivider)
        };
        for (final View bar : bars) {
            if (bar == null) continue;
            if (!hide) bar.setVisibility(View.VISIBLE);
            bar.animate().alpha(hide ? 0f : 1f).setDuration(180).withEndAction(new Runnable() {
                @Override public void run() {
                    if (barsHidden) bar.setVisibility(View.GONE);
                }
            });
        }
    }

    // Atajos de búsqueda: "!yt gatos" busca directamente en otro sitio.
    private static String bangUrl(String text) {
        if (!text.startsWith("!")) return null;
        int sp = text.indexOf(' ');
        if (sp < 2) return null;
        String key = text.substring(1, sp).toLowerCase(java.util.Locale.ROOT);
        String q = text.substring(sp + 1).trim();
        if (q.isEmpty()) return null;
        String enc = android.net.Uri.encode(q);
        switch (key) {
            case "yt": return "https://www.youtube.com/results?search_query=" + enc;
            case "wiki": return "https://es.wikipedia.org/w/index.php?search=" + enc;
            case "img": return "https://www.google.com/search?tbm=isch&q=" + enc;
            case "g": return "https://www.google.com/search?q=" + enc;
            case "ddg": return "https://duckduckgo.com/?q=" + enc;
            case "maps": return "https://www.google.com/maps/search/" + enc;
            default: return null;
        }
    }

    private int tabColumns() {
        return Math.max(2, Math.min(3, AppPrefs.get(this).getInt(AppPrefs.TAB_COLUMNS, 2)));
    }

    private void openUrlFromHome(String url) {
        if (currentTab < 0 || url == null || url.isEmpty()) return;
        Tab t = cur();
        if (t.home) {
            t.home = false;
            hideHomeView();
            t.web.setVisibility(View.VISIBLE);
        }
        t.web.loadUrl(url);
        t.web.requestFocus();
    }

    // Muestra en la pantalla de inicio los favoritos como accesos directos (máximo 8).
    private void refreshShortcuts() {
        if (startView == null) return;
        if (!AppPrefs.get(this).getBoolean(AppPrefs.HOME_SHORTCUTS, true)) {
            startView.setShortcuts(null);
            return;
        }
        List<String[]> items = new ArrayList<>();
        JSONArray arr = favorites.load();
        for (int i = 0; i < arr.length() && items.size() < 8; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url", "");
            if (url.isEmpty()) continue;
            items.add(new String[]{o.optString("title", url), url});
        }
        startView.setShortcuts(items);
    }

    // ---------- Carpetas de pestañas ----------

    private static class TabGroup {
        final String id;
        String name;

        TabGroup(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private interface NameCallback {
        void onName(String name);
    }

    private final List<TabGroup> groups = new ArrayList<>();
    // Pestaña que se arrastra ahora mismo dentro del panel (null si no hay arrastre).
    private Tab dragTab;

    private TabGroup findGroup(String id) {
        if (id == null) return null;
        for (TabGroup g : groups) {
            if (id.equals(g.id)) return g;
        }
        return null;
    }

    private int tabsInGroup(String id) {
        int n = 0;
        for (Tab t : tabs) {
            if (id != null && id.equals(t.groupId)) n++;
        }
        return n;
    }

    // Borra una carpeta solo si se quedó sin pestañas al cerrarla o al sacarle la última.
    private void removeGroupIfEmpty(String id) {
        if (id == null) return;
        TabGroup g = findGroup(id);
        if (g != null && tabsInGroup(id) == 0) groups.remove(g);
    }

    private TabGroup newGroup(String name) {
        TabGroup g = new TabGroup(String.valueOf(System.nanoTime()), name);
        groups.add(g);
        return g;
    }

    private void moveTab(Tab t, String groupId) {
        String old = t.groupId;
        t.groupId = groupId;
        removeGroupIfEmpty(old);
        saveSession();
    }

    private void askName(String title, final String initial, final NameCallback cb) {
        final EditText input = new EditText(this);
        input.setText(initial);
        input.setSingleLine(true);
        input.setSelectAllOnFocus(true);
        int p = dp(16);
        input.setPadding(p, p, p, p);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Aceptar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        cb.onName(name.isEmpty() ? initial : name);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private boolean startTabDrag(View v, Tab t) {
        dragTab = t;
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(v);
        ClipData clip = ClipData.newPlainText("pestaña", t.url == null ? "" : t.url);
        boolean ok = Build.VERSION.SDK_INT >= 24
                ? v.startDragAndDrop(clip, shadow, t, 0)
                : v.startDrag(clip, shadow, t, 0);
        if (!ok) dragTab = null;
        return ok;
    }

    private TextView panelText(String s, int size, boolean bold, int color) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return tv;
    }

    private TextView actionButton(String label) {
        TextView t = panelText(label, 13, true, getColor(R.color.text));
        t.setGravity(android.view.Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_chip);
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        return t;
    }

    private android.widget.GridLayout.LayoutParams gridLp(int w) {
        android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
        lp.width = w;
        lp.height = android.widget.GridLayout.LayoutParams.WRAP_CONTENT;
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        return lp;
    }

    // Panel de pestañas con carpetas. Arrastra una pestaña sobre una carpeta o sobre otra pestaña para agruparla.
    private void showTabsPanel() {
        final String[] open = new String[1]; // carpeta abierta (null = vista principal)

        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(12));

        final LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        content.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final TextView outZone = panelText("Sacar de la carpeta", 13, false, getColor(R.color.text_secondary));
        outZone.setGravity(android.view.Gravity.CENTER);
        outZone.setPadding(dp(8), dp(10), dp(8), dp(10));
        outZone.setBackgroundResource(R.drawable.bg_chip);
        outZone.setVisibility(View.GONE);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        outLp.topMargin = dp(8);
        content.addView(outZone, outLp);

        final LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(8);
        content.addView(actions, actLp);

        final android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(tabColumns());
        grid.setUseDefaultMargins(false);
        final android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(grid, new android.widget.ScrollView.LayoutParams(
                android.widget.ScrollView.LayoutParams.MATCH_PARENT,
                android.widget.ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420));
        scrollLp.topMargin = dp(8);
        content.addView(scroll, scrollLp);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .setNegativeButton("Cerrar", null)
                .create();

        // Raíz: recibe el fin de cualquier arrastre para olvidar la pestaña arrastrada
        content.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                if (e.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
                if (e.getAction() == DragEvent.ACTION_DRAG_ENDED) {
                    dragTab = null;
                    return true;
                }
                return false;
            }
        });

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override public void run() {
                header.removeAllViews();
                actions.removeAllViews();
                grid.removeAllViews();
                if (open[0] != null && findGroup(open[0]) == null) open[0] = null;
                final TabGroup folder = findGroup(open[0]);
                final int textColor = getColor(R.color.text);
                final int subColor = getColor(R.color.text_secondary);
                final Runnable rr = render[0];

                // Cabecera
                if (folder == null) {
                    header.addView(panelText("Pestañas (" + tabs.size() + ")", 18, true, textColor),
                            new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    TextView back = panelText("\u2039 Volver", 14, true, textColor);
                    back.setPadding(0, dp(8), dp(12), dp(8));
                    back.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            open[0] = null;
                            rr.run();
                        }
                    });
                    header.addView(back);

                    TextView name = panelText(folder.name, 16, true, textColor);
                    name.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            askName("Renombrar carpeta", folder.name, new NameCallback() {
                                @Override public void onName(String n) {
                                    folder.name = n;
                                    saveSession();
                                    rr.run();
                                }
                            });
                            return true;
                        }
                    });
                    header.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    TextView ungroup = panelText("Opciones", 13, false, subColor);
                    ungroup.setPadding(dp(12), dp(8), 0, dp(8));
                    ungroup.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showFolderOptions(folder, rr);
                        }
                    });
                    header.addView(ungroup);
                }

                // Zona para sacar una pestaña de la carpeta abierta
                outZone.setVisibility(folder == null ? View.GONE : View.VISIBLE);
                outZone.setOnDragListener(new View.OnDragListener() {
                    @Override public boolean onDrag(View v, DragEvent e) {
                        switch (e.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                            case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                            case DragEvent.ACTION_DRAG_EXITED:
                            case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                            case DragEvent.ACTION_DROP: {
                                v.setAlpha(1f);
                                Tab src = dragTab;
                                dragTab = null;
                                if (src != null) moveTab(src, null);
                                rr.run();
                                return true;
                            }
                        }
                        return false;
                    }
                });

                // Acciones
                TextView newTab = actionButton("+ Pestaña");
                newTab.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!canCreateTab()) return;
                        Tab t = createTab();
                        if (folder != null) t.groupId = folder.id;
                        switchTo(t);
                        showStartPage(t);
                        dialog.dismiss();
                    }
                });
                actions.addView(newTab, actionLp());

                TextView newFolder = actionButton("+ Carpeta");
                newFolder.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                            @Override public void onName(String n) {
                                newGroup(n);
                                rr.run();
                            }
                        });
                    }
                });
                // Soltar una pestaña aquí crea una carpeta nueva con ella
                newFolder.setOnDragListener(new View.OnDragListener() {
                    @Override public boolean onDrag(View v, DragEvent e) {
                        switch (e.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                            case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                            case DragEvent.ACTION_DRAG_EXITED:
                            case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                            case DragEvent.ACTION_DROP: {
                                v.setAlpha(1f);
                                final Tab src = dragTab;
                                dragTab = null;
                                if (src == null) return true;
                                askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                                    @Override public void onName(String n) {
                                        TabGroup g = newGroup(n);
                                        moveTab(src, g.id);
                                        rr.run();
                                    }
                                });
                                return true;
                            }
                        }
                        return false;
                    }
                });
                actions.addView(newFolder, actionLp());

                TextView closeAll = actionButton("Cerrar todas");
                closeAll.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("Cerrar todas las pestañas")
                                .setMessage("Se cerrarán " + tabs.size() + " pestañas. ¿Continuar?")
                                .setPositiveButton("Cerrar todas", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        while (tabs.size() > 1) doCloseTab(tabs.get(0));
                                        for (Tab t : tabs) t.groupId = null;
                                        groups.clear();
                                        open[0] = null;
                                        showStartPage(cur());
                                        rr.run();
                                    }
                                })
                                .setNegativeButton("Cancelar", null)
                                .show();
                    }
                });
                actions.addView(closeAll, actionLp());

                // Cuadrícula: carpetas y pestañas sueltas en la vista principal; pestañas de la carpeta dentro
                int w = (getResources().getDisplayMetrics().widthPixels - dp(64)) / tabColumns();
                if (folder == null) {
                    for (TabGroup g : groups) grid.addView(folderCard(g, w, open, rr), gridLp(w));
                    for (Tab t : tabs) {
                        if (t.groupId == null) grid.addView(tabCard(t, w, rr, dialog), gridLp(w));
                    }
                } else {
                    for (Tab t : tabs) {
                        if (folder.id.equals(t.groupId)) grid.addView(tabCard(t, w, rr, dialog), gridLp(w));
                    }
                    if (tabsInGroup(folder.id) == 0) {
                        TextView hint = panelText("Arrastra pestañas aquí", 13, false, subColor);
                        hint.setSingleLine(false);
                        hint.setGravity(android.view.Gravity.CENTER);
                        hint.setPadding(dp(8), dp(24), dp(8), dp(24));
                        grid.addView(hint, gridLp(w * tabColumns()));
                    }
                }
            }
        };
        render[0].run();
        dialog.show();
    }

    private void showFolderOptions(final TabGroup g, final Runnable rr) {
        String[] opts = {
                "Renombrar",
                "Eliminar carpeta (las pestañas quedan sueltas)",
                "Eliminar carpeta y cerrar sus pestañas"
        };
        new AlertDialog.Builder(this)
                .setTitle(g.name)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            askName("Renombrar carpeta", g.name, new NameCallback() {
                                @Override public void onName(String name) {
                                    g.name = name;
                                    saveSession();
                                    rr.run();
                                }
                            });
                        } else if (which == 1) {
                            deleteFolder(g, false);
                            rr.run();
                        } else {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Eliminar carpeta y cerrar pestañas")
                                    .setMessage("Se cerrarán " + tabsInGroup(g.id) + " pestañas. ¿Continuar?")
                                    .setPositiveButton("Cerrar", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d2, int w) {
                                            deleteFolder(g, true);
                                            rr.run();
                                        }
                                    })
                                    .setNegativeButton("Cancelar", null)
                                    .show();
                        }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // Borra la carpeta. Sus pestañas quedan sueltas, o se cierran si closeTabs es true
    // (si es la última pestaña abierta, se queda suelta para no dejar la app sin pestañas).
    private void deleteFolder(TabGroup g, boolean closeTabs) {
        for (Tab t : new ArrayList<>(tabs)) {
            if (!g.id.equals(t.groupId)) continue;
            if (closeTabs && tabs.size() > 1) {
                doCloseTab(t);
            } else {
                t.groupId = null;
            }
        }
        groups.remove(g);
        saveSession();
    }

    private LinearLayout.LayoutParams actionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private View folderCard(final TabGroup g, int w, final String[] open, final Runnable rr) {
        int n = tabsInGroup(g.id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackgroundResource(R.drawable.bg_chip);
        card.setClickable(true);
        card.setFocusable(true);
        card.addView(panelText(g.name, 14, true, getColor(R.color.text)));
        card.addView(panelText(n == 0 ? "Vacía" : n + (n == 1 ? " pestaña" : " pestañas"),
                12, false, getColor(R.color.text_secondary)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                open[0] = g.id;
                rr.run();
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showFolderOptions(g, rr);
                return true;
            }
        });
        // Soltar una pestaña sobre la carpeta la mete dentro
        card.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                switch (e.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return dragTab != null;
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP: {
                        v.setAlpha(1f);
                        Tab src = dragTab;
                        dragTab = null;
                        if (src != null) moveTab(src, g.id);
                        rr.run();
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }

    private View tabCard(final Tab t, int w, final Runnable rr, final AlertDialog d) {
        boolean isCurrent = isCurrent(t);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (isCurrent) card.setBackground(MangaUi.chipSelected(this));
        else card.setBackgroundResource(R.drawable.bg_chip);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.ImageView fav = new android.widget.ImageView(this);
        if (t.favicon != null) {
            fav.setImageBitmap(t.favicon);
        } else {
            fav.setImageResource(R.drawable.ic_star);
        }
        fav.setPadding(0, 0, dp(8), 0);
        topRow.addView(fav, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView titleView = panelText(t.title == null || t.title.isEmpty() ? "Nueva pestaña" : t.title,
                14, false, getColor(R.color.text));
        topRow.addView(titleView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeView = new TextView(this);
        closeView.setText("\u00d7");
        closeView.setTextSize(18);
        closeView.setTextColor(getColor(R.color.text_secondary));
        closeView.setPadding(dp(6), dp(2), dp(6), dp(2));
        closeView.setContentDescription("Cerrar pestaña");
        closeView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeTab(t);
                rr.run();
            }
        });
        topRow.addView(closeView);
        card.addView(topRow);

        card.addView(panelText(t.url == null || t.url.isEmpty() ? "Página de inicio" : t.url,
                12, false, getColor(R.color.text_secondary)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                switchTo(t);
                d.dismiss();
            }
        });
        // Mantener pulsada = arrastrar (la X sigue cerrando)
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                return startTabDrag(v, t);
            }
        });
        // Soltar otra pestaña encima: si ya está en carpeta la mete ahí; si no, crea una carpeta con ambas
        card.setOnDragListener(new View.OnDragListener() {
            @Override public boolean onDrag(View v, DragEvent e) {
                switch (e.getAction()) {
                    case DragEvent.ACTION_DRAG_STARTED: return dragTab != null && dragTab != t;
                    case DragEvent.ACTION_DRAG_ENTERED: v.setAlpha(0.6f); return true;
                    case DragEvent.ACTION_DRAG_EXITED:
                    case DragEvent.ACTION_DRAG_ENDED: v.setAlpha(1f); return true;
                    case DragEvent.ACTION_DROP: {
                        v.setAlpha(1f);
                        final Tab src = dragTab;
                        dragTab = null;
                        if (src == null || src == t) return true;
                        if (t.groupId != null) {
                            moveTab(src, t.groupId);
                            rr.run();
                            return true;
                        }
                        askName("Nueva carpeta", "Carpeta " + (groups.size() + 1), new NameCallback() {
                            @Override public void onName(String name) {
                                TabGroup g = newGroup(name);
                                moveTab(t, g.id);
                                moveTab(src, g.id);
                                rr.run();
                            }
                        });
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }

    private void restoreTabs(Bundle in) {
        groups.clear();
        ArrayList<String> gs = in.getStringArrayList("groups");
        for (int i = 0; gs != null && i + 1 < gs.size(); i += 2) {
            groups.add(new TabGroup(gs.get(i), gs.get(i + 1)));
        }
        int n = in.getInt(STATE_COUNT, 0);
        for (int i = 0; i < n; i++) {
            Tab t = createTab();
            t.title = in.getString(STATE_TITLE + i, t.title);
            t.url = in.getString(STATE_URL + i, "");
            t.home = in.getBoolean("home_" + i, isStartPage(t.url));
            t.groupId = in.getString("group_" + i);
            Bundle state = in.getBundle(STATE_TAB + i);
            boolean restored = state != null && t.web.restoreState(state) != null;
            if (!restored && !t.home) t.pendingUrl = t.url;
        }
        int c = in.getInt(STATE_CURRENT, 0);
        switchTo(tabs.get(Math.max(0, Math.min(c, tabs.size() - 1))));
    }

    private Tab cur() {
        return tabs.get(currentTab);
    }

    private boolean isCurrent(Tab t) {
        return currentTab >= 0 && tabs.get(currentTab) == t;
    }

    // Página de inicio nativa: marca la pestaña como "home" y muestra StartView.
    // El WebView no se destruye ni se detiene: conserva la página e historial;
    // solo se oculta para que StartView no quede detrás/tapado y el fondo
    // de la home (sin bitmap) salga oscuro/transparente sobre el WebView.
    private void showStartPage(Tab t) {
        refreshShortcuts();
        t.home = true;
        t.title = "Inicio";
        t.url = "";
        t.pendingUrl = null;
        if (t.web != null) {
            t.web.stopLoading();
            t.web.setVisibility(View.GONE);
        }
        showHomeView();
        // loadHomeBackgroundAsync() solo carga una vez por sesión: si el Bitmap
        // es null (fondo no decodificado o sin fondo), reintenta para no quedarse en negro.
        if (homeBg == null && !homeBgLoading) {
            homeBgDirty = true;
            loadHomeBackgroundAsync();
        }
    }

    // Muestra la home minimalista (emblema + búsqueda) con fondo opcional.
    private void showHomeView() {
        startView.clearSearch();
        startView.setBackgroundBitmap(homeBg);
        startView.setFavorites(favorites.load());
        startView.startTicking();
        webContainer.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        startView.setVisibility(View.VISIBLE);
        urlInput.setText("");
        if (pageTitle != null) {
            pageTitle.setText("");
            pageTitle.setVisibility(View.GONE);
        }
        setTitle(getString(R.string.app_name));
        applyChromeForHome(true);
        showChrome(true);
        updateTabCountBadge();
        loadHomeBackgroundAsync();
    }

    // Oculta la vista nativa de inicio (p. ej. al abrir una URL en la pestaña activa).
    private void hideHomeView() {
        startView.stopTicking();
        startView.setVisibility(View.GONE);
        webContainer.setBackgroundColor(android.graphics.Color.WHITE);
        applyChromeForHome(false);
    }

    /** En inicio no hay barra superior (solo la píldora centrada). En web, barra URL. */
    private void applyChromeForHome(boolean home) {
        if (homeHeader != null) homeHeader.setVisibility(View.GONE);
        if (webHeader != null) webHeader.setVisibility(home ? View.GONE : View.VISIBLE);
        View top = findViewById(R.id.topChrome);
        if (top != null) {
            // En home colapsa el chrome superior; en web lo muestra con la URL
            top.setVisibility(home ? View.GONE : View.VISIBLE);
        }
    }

    private void updateTabCountBadge() {
        if (tabCountBadge == null) return;
        int n = Math.max(1, tabs.size());
        tabCountBadge.setText(n > 99 ? "99+" : String.valueOf(n));
    }

    // Decodifica el fondo en segundo plano una sola vez por sesión.
    private void loadHomeBackgroundAsync() {
        if (!homeBgDirty || homeBgLoading) return;
        homeBgLoading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = bgManager.loadBitmap(2160);
                bgHandler.post(new Runnable() {
                    @Override public void run() {
                        homeBgLoading = false;
                        homeBgDirty = bmp == null; // si falla, se reintenta la próxima vez
                        homeBg = bmp;
                        if (startView.getVisibility() == View.VISIBLE) {
                            startView.setBackgroundBitmap(homeBg);
                        }
                    }
                });
            }
        }).start();
    }

    // (Home nativa: ver StartView.java)

    private static boolean isStartPage(String url) {
        return url == null || url.isEmpty() || url.startsWith("data:") || url.startsWith("about:");
    }

    // ---------- Navegación ----------

    /** Abre uma URL en la pestaña actual; si estaba en la home, la home se oculta. */
    private void openUrlInCurrentTab(String url) {
        if (url == null || url.isEmpty() || currentTab < 0) return;
        Tab t = cur();
        t.home = false;
        hideHomeView();
        applyChromeForHome(false);
        t.web.setVisibility(View.VISIBLE);
        t.web.loadUrl(url);
        t.web.requestFocus();
        urlInput.setText(url);
        InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(urlInput.getWindowToken(), 0);
    }

    /** Misma lógica que loadFromInput pero con texto ya dado (buscador de la home). */
    private void loadFromText(String text) {
        if (text == null) return;
        // Se reutiliza la barra URL de arriba para no duplicar la lógica de decisión
        // URL vs búsqueda ni la gestión de la home.
        urlInput.setText(text);
        loadFromInput();
    }

    private void loadFromInput() {
        String text = urlInput.getText().toString().trim();
        if (text.isEmpty()) return;

        String url;
        String bang = AppPrefs.get(this).getBoolean(AppPrefs.BANG, true) ? bangUrl(text) : null;
        if (bang != null) {
            url = bang;
        } else if (text.startsWith("http://") || text.startsWith("https://")
                || text.startsWith("file://")) {
            url = text;
        } else if (text.contains(".") && !text.contains(" ")) {
            // Sin espacios y con punto: parece un dominio o ruta → abrir como URL.
            // "www." y ".../" siempre son enlaces.
            url = "https://" + text;
        } else {
            // Texto sin punto o con espacios: es una búsqueda por nombre.
            String engine = prefs.getString(KEY_SEARCH_ENGINE, HOME);
            if (engine == null || engine.isEmpty()) engine = HOME;
            url = engine + (engine.indexOf('?') >= 0 ? "&" : "?")
                    + "q=" + android.net.Uri.encode(text);
        }
        if (currentTab < 0) return;
        Tab t = cur();
        if (t.home) {
            t.home = false;
            hideHomeView();
            t.web.setVisibility(View.VISIBLE);
        }
        cur().web.loadUrl(url);
        cur().web.requestFocus();

        InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(urlInput.getWindowToken(), 0);
    }

    // ---------- Favoritos ----------

    private boolean isFavorite(String url) {
        return favorites.isFavorite(url);
    }

    // Ya no hay botón de estrella: el estado se refleja en el menú ⋮ (showMoreMenu).
    private void updateFavButton() {
        // Sin acción: la estrella vive dentro del menú de 3 puntos.
    }

    /** Activa/desactiva los botones Atrás y Adelante según el historial del WebView. */
    private void updateNavButtons() {
        if (btnBack == null || btnForward == null || currentTab < 0) return;
        WebView web = cur().web;
        boolean canBack = web != null && web.canGoBack();
        boolean canFwd = web != null && web.canGoForward();
        btnBack.setEnabled(canBack);
        btnForward.setEnabled(canFwd);
        btnBack.setAlpha(canBack ? 1f : 0.45f);
        btnForward.setAlpha(canFwd ? 1f : 0.45f);
    }

    private void toggleFavorite() {
        String url = cur().url;
        if (url == null || url.isEmpty()) {
            toast("No hay página que guardar");
            return;
        }
        if (isFavorite(url)) {
            confirmRemoveFavorite(url);
            return;
        }
        favorites.save(cur().title, url);
        toast("Añadido a favoritos");
        updateFavButton();
    }

    private void confirmRemoveFavorite(final String url) {
        new AlertDialog.Builder(this)
                .setTitle("Quitar favorito")
                .setMessage("¿Quitar esta página de tus favoritos?")
                .setPositiveButton("Quitar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        favorites.remove(url);
                        toast("Quitado de favoritos");
                        updateFavButton();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showFavorites() {
        final JSONArray favs = favorites.load();
        if (favs.length() == 0) {
            toast("No tienes favoritos");
            return;
        }
        final String[] labels = new String[favs.length()];
        final String[] urls = new String[favs.length()];
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            urls[i] = o == null ? "" : o.optString("url");
            String title = o == null ? "" : o.optString("title");
            labels[i] = title.isEmpty() ? urls[i] : title;
        }
        new AlertDialog.Builder(this)
                .setTitle("Favoritos")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (urls[which].isEmpty()) return;
                        if (!canCreateTab()) return;
                        Tab t = createTab();
                        switchTo(t);
                        openUrlInCurrentTab(urls[which]);
                    }
                })
                .setNeutralButton("Editar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        showFavoritesEditor();
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    // Editor de favoritos: añadir/quitar/renombrar y reordenar (subir).
    private void showFavoritesEditor() {
        final JSONArray favs = favorites.load();
        final List<String> titles = new ArrayList<>();
        final List<String> urls = new ArrayList<>();
        for (int i = 0; i < favs.length(); i++) {
            JSONObject o = favs.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url", "");
            if (url.isEmpty()) continue;
            urls.add(url);
            String title = o.optString("title", "");
            titles.add(title.isEmpty() ? url : title);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Editar favoritos");
        b.setItems(titles.toArray(new String[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                showFavoriteActions(which, titles, urls);
            }
        });
        b.setPositiveButton("Añadir", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                showAddFavoriteDialog();
            }
        });
        b.setNegativeButton("Cerrar", null);
        b.show();
    }

    private void showAddFavoriteDialog() {
        final EditText titleInput = new EditText(this);
        titleInput.setHint("Nombre (opcional)");
        final EditText urlInput = new EditText(this);
        urlInput.setHint("https://ejemplo.com");
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        box.addView(titleInput);
        box.addView(urlInput);
        new AlertDialog.Builder(this)
                .setTitle("Añadir favorito")
                .setView(box)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String title = titleInput.getText().toString().trim();
                        String url = urlInput.getText().toString().trim();
                        if (url.isEmpty()) return;
                        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
                        favorites.save(title.isEmpty() ? url : title, url);
                        toast("Favorito añadido");
                        showFavoritesEditor(); // reabrir para ver el cambio
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showFavoriteActions(final int index, final List<String> titles, final List<String> urls) {
        if (index < 0 || index >= urls.size()) return;
        String title = titles.get(index);
        final String url = urls.get(index);
        String[] actions = {
                "Renombrar",
                index > 0 ? "Subir" : "Subir (no disponible)",
                "Quitar"
        };
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            final EditText rename = new EditText(MainActivity.this);
                            rename.setText(title);
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Renombrar")
                                    .setView(rename)
                                    .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface dd, int ww) {
                                            String nt = rename.getText().toString().trim();
                                            if (nt.isEmpty()) nt = url;
                                            favorites.rename(url, nt);
                                            toast("Renombrado");
                                            showFavoritesEditor();
                                        }
                                    })
                                    .setNegativeButton("Cancelar", null)
                                    .show();
                        } else if (which == 1) {
                            if (index > 0) {
                                favorites.moveUp(index);
                                toast("Movido arriba");
                            } else {
                                toast("Ya está arriba");
                            }
                            showFavoritesEditor();
                        } else if (which == 2) {
                            confirmRemoveFavorite(url);
                        }
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    // ---------- Descargas ----------

    // Extrae URLs de <video>, <source>, y elementos media comunes (incluye m3u8/mp4).
    private void findVideosToDownload() {
        final Tab t = cur();
        String js = "(function(){"
                + "var r=[];"
                + "function add(u){"
                + "  if(!u||typeof u!=='string')return;"
                + "  u=u.trim();"
                + "  if((u.indexOf('http://')===0||u.indexOf('https://')===0)&&r.indexOf(u)<0)r.push(u);"
                + "}"
                + "document.querySelectorAll('video').forEach(function(v){"
                + "  add(v.currentSrc);add(v.src);"
                + "  v.querySelectorAll('source').forEach(function(s){add(s.src);});"
                + "});"
                + "document.querySelectorAll('source[src],a[href]').forEach(function(el){"
                + "  var u=el.src||el.href||'';"
                + "  if(/\\.(mp4|webm|mkv|m3u8|mpd)(\\?|$)/i.test(u)||/m3u8|mpd|video/i.test(u))add(u);"
                + "});"
                + "return r;"
                + "})()";
        t.web.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                showVideoChooser(t, value, snapshotSniffed(t));
            }
        });
    }

    private void showVideoChooser(final Tab t, String json, List<String> sniffed) {
        final List<String> urls = new ArrayList<>();
        for (String u : sniffed) {
            if (!urls.contains(u)) urls.add(u);
        }
        try {
            JSONArray arr = new JSONArray(json == null ? "[]" : json);
            for (int i = 0; i < arr.length(); i++) {
                String u = arr.optString(i, "");
                if (!u.isEmpty() && !urls.contains(u)) urls.add(u);
            }
        } catch (JSONException e) {
            // Sin resultados válidos: se usan solo los detectados por la red.
        }
        if (urls.isEmpty()) {
            toast("No se encontraron videos en esta página. Reprodúcelo primero e inténtalo de nuevo.");
            return;
        }
        String[] labels = new String[urls.size()];
        for (int i = 0; i < urls.size(); i++) {
            labels[i] = kindOf(urls.get(i)) + " · " + URLUtil.guessFileName(urls.get(i), null, null);
        }
        new AlertDialog.Builder(this)
                .setTitle("Descargar video")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        downloadVideo(t, urls.get(which));
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private List<String> snapshotSniffed(Tab t) {
        synchronized (t.sniffed) {
            return new ArrayList<>(t.sniffed);
        }
    }

    private void noteMedia(Tab t, String url) {
        if (t == null || url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        if (!isMediaUrl(url) || t.sniffed.size() >= 40) return;
        t.sniffed.add(url);
    }

    private static boolean isMediaUrl(String url) {
        String l = noQuery(url);
        return l.endsWith(".mp4") || l.endsWith(".webm") || l.endsWith(".mkv") || l.endsWith(".mov")
                || l.endsWith(".m3u8") || l.endsWith(".mpd");
    }

    private static String noQuery(String url) {
        String u = url;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        return u.toLowerCase(java.util.Locale.ROOT);
    }

    private static String kindOf(String url) {
        String l = noQuery(url);
        if (l.endsWith(".m3u8")) return "HLS";
        if (l.endsWith(".mpd")) return "DASH";
        if (l.endsWith(".webm")) return "WEBM";
        if (l.endsWith(".mkv")) return "MKV";
        if (l.endsWith(".mov")) return "MOV";
        return "MP4";
    }

    // Decide cómo descargar cada tipo: HLS dentro de la app, archivos directos con DownloadManager.
    private void downloadVideo(Tab t, String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            toast("Este video no se puede descargar directamente");
            return;
        }
        String kind = kindOf(url);
        if ("DASH".equals(kind)) {
            toast("Este video usa DASH, todavía no es compatible");
            return;
        }
        String ua = t.web.getSettings().getUserAgentString();
        String ref = t.url;
        if ("HLS".equals(kind)) {
            String cookie = CookieManager.getInstance().getCookie(url);
            startHlsDownload(url, ua, ref, cookie, pageBaseName(t));
            return;
        }
        String name = URLUtil.guessFileName(url, null, null);
        if (t.title != null && !t.title.isEmpty() && !"Nueva pestaña".equals(t.title)) {
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".mp4";
            name = safeFileName(t.title) + ext;
        }
        confirmAndDownload(url, ua, null, null, ref, name);
    }

    private String pageBaseName(Tab t) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
                .format(new java.util.Date());
        return safeFileName(t.title) + "_" + stamp;
    }

    private static String safeFileName(String s) {
        String r = (s == null ? "" : s).replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", "_").trim();
        if (r.length() > 80) r = r.substring(0, 80).trim();
        return r.isEmpty() ? "video" : r;
    }

    private void startHlsDownload(final String url, String ua, String ref, String cookie, final String baseName) {
        final File outDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (outDir == null) {
            toast("No hay almacenamiento disponible");
            return;
        }
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));
        final TextView status = new TextView(this);
        status.setText("Preparando la descarga…");
        box.addView(status);
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        box.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final VideoDownloader dl = new VideoDownloader(ua, ref, cookie);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Descargando video")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        dl.cancel();
                    }
                })
                .show();

        final Handler ui = new Handler(Looper.getMainLooper());
        io.execute(new Runnable() {
            @Override public void run() {
                dl.run(url, outDir, baseName, new VideoDownloader.Listener() {
                    @Override public void onProgress(final int done, final int total) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                bar.setProgress(done * 100 / total);
                                status.setText(done + " de " + total + " partes");
                            }
                        });
                    }
                    @Override public void onFinished(final File file, final long bytes) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                dlg.dismiss();
                                registerCompleted(file, url);
                                toast("Video guardado: " + file.getName());
                            }
                        });
                    }
                    @Override public void onFailed(final String message) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                dlg.dismiss();
                                toast(message);
                            }
                        });
                    }
                });
            }
        });
    }

    // Lo deja en la lista de descargas del sistema y en el registro de Orión, con su botón Abrir.
    private void registerCompleted(File file, String url) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) return;
            String mime = file.getName().endsWith(".mp4") ? "video/mp4" : "video/mp2t";
            long id = dm.addCompletedDownload(file.getName(), file.getName(), true, mime,
                    file.getAbsolutePath(), file.length(), true);
            downloads.add(file.getName(), url, id);
        } catch (IllegalArgumentException | SecurityException e) {
            toast("Video guardado en: " + file.getAbsolutePath());
        }
    }

    // Encola la descarga en DownloadManager, con cookies y referer de la página de origen.
    private void enqueueDownload(String url, String userAgent, String contentDisposition,
                                 String mimeType, String referer) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            toast("Este archivo no se puede descargar directamente");
            return;
        }
        confirmAndDownload(url, userAgent, contentDisposition, mimeType, referer,
                URLUtil.guessFileName(url, contentDisposition, mimeType));
    }

    private void confirmAndDownload(final String url, final String userAgent, final String contentDisposition,
                                    final String mimeType, final String referer, final String fileName) {
        new AlertDialog.Builder(this)
                .setTitle("Confirmar descarga")
                .setMessage("¿Descargar este archivo?\n\n" + fileName)
                .setPositiveButton("Descargar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        doEnqueueDownload(url, userAgent, contentDisposition, mimeType, referer, fileName);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void doEnqueueDownload(final String url, final String userAgent, final String contentDisposition,
                                   final String mimeType, final String referer, final String fileName) {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            withPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, false,
                    new Runnable() { @Override public void run() {
                        doEnqueueDownload(url, userAgent, contentDisposition, mimeType, referer, fileName);
                    } },
                    new Runnable() { @Override public void run() { toast("Sin permiso para guardar"); } });
            return;
        }
        try {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle(fileName);
            if (mimeType != null) req.setMimeType(mimeType);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) req.addRequestHeader("Cookie", cookie);
            if (userAgent != null) req.addRequestHeader("User-Agent", userAgent);
            if (referer != null && !referer.isEmpty()) req.addRequestHeader("Referer", referer);
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) {
                toast("El gestor de descargas no está disponible");
                return;
            }
            long id = dm.enqueue(req);
            downloads.add(fileName, url, id);
            toast("Descargando " + fileName);
        } catch (IllegalStateException | IllegalArgumentException | SecurityException e) {
            toast("No se pudo iniciar la descarga");
        }
    }

    // ---------- Video a pantalla completa ----------

    private void showCustomView(View view, WebChromeClient.CustomViewCallback callback) {
        if (customView != null) {
            callback.onCustomViewHidden();
            return;
        }
        customViewCallback = callback;
        brightnessBeforeFullscreen = getWindow().getAttributes().screenBrightness;
        fullscreenContainer.removeAllViews();
        FullscreenGestureLayer layer = new FullscreenGestureLayer(this, new FullscreenGestureLayer.Controller() {
            @Override public float brightness() {
                float b = getWindow().getAttributes().screenBrightness;
                if (b >= 0f) return b;
                try {
                    return android.provider.Settings.System.getInt(getContentResolver(),
                            android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
                } catch (Exception e) {
                    return 0.5f;
                }
            }
            @Override public void setBrightness(float v) {
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = v;
                getWindow().setAttributes(lp);
            }
            @Override public float volume() {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                return max == 0 ? 0f : am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / (float) max;
            }
            @Override public void setVolume(float v) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(v * max), 0);
            }
        }, Accent.color(this));
        layer.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        customView = layer;
        fullscreenContainer.addView(layer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        fullscreenContainer.setVisibility(View.VISIBLE);
        mainContent.setVisibility(View.GONE);
        // Forzar horizontal al ver video a pantalla completa (sensor landscape).
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyImmersiveMode(true);
    }

    private void exitFullscreenVideo() {
        if (customView == null) return;
        fullscreenContainer.removeView(customView);
        fullscreenContainer.removeAllViews();
        fullscreenContainer.setVisibility(View.GONE);
        mainContent.setVisibility(View.VISIBLE);
        customView = null;
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Exception ignored) {}
        }
        customViewCallback = null;
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        android.view.WindowManager.LayoutParams restore = getWindow().getAttributes();
        restore.screenBrightness = brightnessBeforeFullscreen;
        getWindow().setAttributes(restore);
        applyImmersiveMode(false);
    }

    private void applyImmersiveMode(boolean on) {
        View decor = getWindow().getDecorView();
        if (on) {
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            decor.setSystemUiVisibility(flags);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.layoutInDisplayCutoutMode =
                        android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                getWindow().setAttributes(lp);
            }
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.layoutInDisplayCutoutMode =
                        android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
                getWindow().setAttributes(lp);
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && customView != null) applyImmersiveMode(true);
    }

    // ---------- Ciclo de vida ----------

    private void refreshStartPageIfShowing() {
        if (currentTab >= 0 && cur().web != null) showStartPage(cur());
    }

    // ---------- Ajustes ----------

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    // Menú ⋮ (3 puntos): menú modernizado al estilo Material 3.
    private void showMoreMenu() {
        SheetDialog sheet = new SheetDialog(this, "Más opciones");
        sheet.addRow(R.drawable.ic_back, "Atrás", "Ir a la página anterior", new Runnable() {
            @Override public void run() {
                if (cur().web.canGoBack()) cur().web.goBack();
            }
        });
        sheet.addRow(R.drawable.ic_forward, "Adelante", "Ir a la página siguiente", new Runnable() {
            @Override public void run() {
                if (cur().web.canGoForward()) cur().web.goForward();
            }
        });
        sheet.addRow(R.drawable.ic_reload, "Recargar", "Actualizar esta página", new Runnable() {
            @Override public void run() {
                cur().web.reload();
            }
        });
        final String favLabel = isCurrentFavorite()
                ? "Quitar de favoritos" : "Añadir a favoritos";
        sheet.addRow(R.drawable.ic_star_filled, favLabel, "Añadir o quitar de favoritos", new Runnable() {
            @Override public void run() {
                toggleFavorite();
            }
        });
        sheet.addRow(R.drawable.ic_list, "Ver favoritos", "Abrir tu lista de páginas favoritas", new Runnable() {
            @Override public void run() {
                showFavorites();
            }
        });
        sheet.addRow(R.drawable.ic_list, "Historial", "Páginas visitadas recientemente", new Runnable() {
            @Override public void run() {
                showHistory();
            }
        });
        sheet.addRow(R.drawable.ic_share, "Compartir página", "Compartir esta página con otras apps", new Runnable() {
            @Override public void run() {
                shareCurrentPage();
            }
        });
        final boolean desktop = prefs.getBoolean(KEY_DESKTOP, false);
        sheet.addRow(R.drawable.ic_home, desktop ? "Sitio móvil" : "Sitio de escritorio",
                desktop ? "Volver al User-Agent móvil" : "Usar User-Agent de escritorio", new Runnable() {
            @Override public void run() {
                toggleDesktopSite();
            }
        });
        sheet.addRow(R.drawable.ic_edit, "Buscar en la página", "Buscar texto en el contenido actual", new Runnable() {
            @Override public void run() {
                showFindInPage();
            }
        });
        sheet.addRow(R.drawable.ic_download, "Descargar video", "Extraer videos de la página para descargar", new Runnable() {
            @Override public void run() {
                findVideosToDownload();
            }
        });
        sheet.addRow(R.drawable.ic_download, "Descargas", "Ver archivos descargados", new Runnable() {
            @Override public void run() {
                showDownloads();
            }
        });
        sheet.addRow(R.drawable.ic_settings, "Ajustes", "Abrir configuración de la aplicación", new Runnable() {
            @Override public void run() {
                openSettings();
            }
        });
        sheet.addClose();
        sheet.show();
    }

    private boolean isCurrentFavorite() {
        if (currentTab < 0) return false;
        String u = cur().url;
        return u != null && !u.isEmpty() && isFavorite(u);
    }

    private void shareCurrentPage() {
        Tab t = cur();
        if (t.url == null || t.url.isEmpty()) {
            toast("No hay página para compartir");
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, t.title == null ? "" : t.title);
        share.putExtra(Intent.EXTRA_TEXT, t.url);
        try {
            startActivity(Intent.createChooser(share, "Compartir página"));
        } catch (Exception e) {
            toast("No hay app para compartir");
        }
    }

    // ---------- Ajustes ----------

    private void handleSitePermission(final String origin, final String type, String message,
                                        final boolean[] decided, final Runnable onAllow, final Runnable onDeny) {
        String state = sitePerms.get(origin, type);
        if (SitePermissionsManager.ALLOW.equals(state)) {
            onAllow.run();
            return;
        }
        if (SitePermissionsManager.DENY.equals(state)) {
            onDeny.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Permiso del sitio")
                .setMessage(message)
                .setPositiveButton("Permitir", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        sitePerms.set(origin, type, SitePermissionsManager.ALLOW);
                        onAllow.run();
                    }
                })
                .setNegativeButton("Denegar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        sitePerms.set(origin, type, SitePermissionsManager.DENY);
                        onDeny.run();
                    }
                })
                .setNeutralButton("Solo ahora", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        onAllow.run();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) {
                        onDeny.run();
                    }
                })
                .show();
    }

    private boolean handleLinkLongPress(final WebView web) {
        int type = web.getHitTestResult().getType();
        if (type == WebView.HitTestResult.EDIT_TEXT_TYPE) return false;
        boolean link = type == WebView.HitTestResult.SRC_ANCHOR_TYPE
                || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                || type == WebView.HitTestResult.IMAGE_TYPE;
        tryResolveVideoAtTouch(web);
        // Solo se consume en enlaces e imágenes: el texto se puede seleccionar.
        return link;
    }

    /** Busca un VIDEO en las coordenadas del long-press; si no, cae al hit-test de enlaces/imágenes. */
    private void tryResolveVideoAtTouch(final WebView web) {
        float density = getResources().getDisplayMetrics().density;
        final int x = Math.round(lastTouchX / density);
        final int y = Math.round(lastTouchY / density);
        String js = "(function(x,y){try{"
                + "var el=document.elementFromPoint(x,y);"
                + "function vidUrl(v){if(!v)return '';"
                + "var u=v.currentSrc||v.src||'';"
                + "if(!u){var s=v.querySelector('source');if(s)u=s.src||'';}"
                + "return u||'';}"
                + "while(el){"
                + "if(el.tagName==='VIDEO')return JSON.stringify({k:'video',u:vidUrl(el)});"
                + "if(el.tagName==='SOURCE'&&el.parentElement&&el.parentElement.tagName==='VIDEO')"
                + "return JSON.stringify({k:'video',u:vidUrl(el.parentElement)});"
                + "el=el.parentElement;}"
                + "return JSON.stringify({k:'none',u:''});"
                + "}catch(e){return JSON.stringify({k:'none',u:''});}})(" + x + "," + y + ")";
        web.evaluateJavascript(js, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                String kind = "none";
                String mediaUrl = "";
                try {
                    String raw = value;
                    // evaluateJavascript envuelve el resultado en comillas JSON
                    if (raw != null && raw.length() >= 2 && raw.charAt(0) == '"') {
                        raw = new JSONObject("{\"x\":" + raw + "}").getString("x");
                    }
                    if (raw != null && raw.startsWith("{")) {
                        JSONObject o = new JSONObject(raw);
                        kind = o.optString("k", "none");
                        mediaUrl = o.optString("u", "");
                    }
                } catch (Exception ignored) {}
                if ("video".equals(kind) && mediaUrl != null && mediaUrl.startsWith("http")) {
                    showVideoDownloadDialog(web, mediaUrl);
                    return;
                }
                showLinkLongPressMenu(web);
            }
        });
    }

    private void showVideoDownloadDialog(final WebView web, final String videoUrl) {
        final String label = URLUtil.guessFileName(videoUrl, null, null);
        new AlertDialog.Builder(this)
                .setTitle("Video")
                .setMessage(label)
                .setPositiveButton("Descargar este video", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String ua = web.getSettings().getUserAgentString();
                        String ref = web.getUrl();
                        downloadVideo(cur(), videoUrl);
                    }
                })
                .setNeutralButton("Copiar URL", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        android.content.ClipboardManager cb =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cb != null) {
                            cb.setPrimaryClip(android.content.ClipData.newPlainText("video", videoUrl));
                            toast("URL copiada");
                        }
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showLinkLongPressMenu(final WebView web) {
        WebView.HitTestResult hit = web.getHitTestResult();
        if (hit == null) return;
        int type = hit.getType();
        final String extra = hit.getExtra();
        if (extra == null || extra.isEmpty()) return;
        if (type != WebView.HitTestResult.SRC_ANCHOR_TYPE
                && type != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                && type != WebView.HitTestResult.IMAGE_TYPE) {
            return;
        }
        final String url = extra;
        String[] items = new String[]{
                "Abrir",
                "Abrir en nueva pestaña",
                "Abrir en segundo plano",
                "Copiar enlace",
                "Compartir"
        };
        new AlertDialog.Builder(this)
                .setTitle(url.length() > 60 ? url.substring(0, 57) + "…" : url)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            openUrlInCurrentTab(url);
                        } else if (which == 1) {
                            if (!canCreateTab()) return;
                            Tab t = createTab();
                            switchTo(t);
                            openUrlInCurrentTab(url);
                        } else if (which == 2) {
                            openInBackground(url);
                        } else if (which == 3) {
                            android.content.ClipboardManager cb =
                                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            if (cb != null) {
                                cb.setPrimaryClip(android.content.ClipData.newPlainText("url", url));
                                toast("Enlace copiado");
                            }
                        } else if (which == 4) {
                            Intent share = new Intent(Intent.ACTION_SEND);
                            share.setType("text/plain");
                            share.putExtra(Intent.EXTRA_TEXT, url);
                            try {
                                startActivity(Intent.createChooser(share, "Compartir enlace"));
                            } catch (Exception e) {
                                toast("No hay app para compartir");
                            }
                        }
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void openInBackground(String url) {
        if (url == null || url.isEmpty()) return;
        if (!canCreateTab()) return;
        Tab t = createTab();
        t.home = false;
        t.url = url;
        t.title = "Cargando…";
        t.pendingUrl = url;
        // No switchTo: la pestaña actual sigue visible; se cargará al enfocarla
        // Forzar carga en background
        t.home = false;
        t.pendingUrl = null;
        t.web.setVisibility(View.GONE);
        t.web.onPause();
        t.web.loadUrl(url);
        toast("Abierta en segundo plano");
    }

    private void onWebScroll(int scrollY, int oldScrollY) {
        // Pausa tras cada cambio: al redimensionar la web llegan scrolls falsos.
        if (!hideOnScroll || android.os.SystemClock.uptimeMillis() - barsChangedAt < 350) return;
        int dy = scrollY - oldScrollY;
        if (scrollY < dp(60) || dy < -12) setBarsHidden(false);
        else if (dy > 12) setBarsHidden(true);
    }

    private void showChrome(boolean show) {
        if (mainContent == null) return;
        if (show && !chromeHidden) return;
        if (!show && chromeHidden) return;
        chromeHidden = !show;
        mainContent.animate().cancel();
        if (show) {
            mainContent.setVisibility(View.VISIBLE);
            mainContent.animate().alpha(1f).setDuration(160).start();
        } else {
            mainContent.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                @Override public void run() {
                    if (chromeHidden) mainContent.setVisibility(View.INVISIBLE);
                }
            }).start();
        }
    }

    private void showDownloads() {
        final org.json.JSONArray items = downloads.load();
        if (items.length() == 0) {
            toast("No hay descargas");
            return;
        }

        final android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(8), dp(12), dp(8));
        scroll.addView(list);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Descargas")
                .setView(scroll)
                .setNeutralButton("Borrar lista", null)
                .setNegativeButton("Cerrar", null)
                .create();

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = new Runnable() {
            @Override public void run() {
                list.removeAllViews();
                final org.json.JSONArray cur = downloads.load();
                if (cur.length() == 0) {
                    TextView empty = new TextView(MainActivity.this);
                    empty.setText("No hay descargas");
                    empty.setPadding(dp(8), dp(16), dp(8), dp(16));
                    list.addView(empty);
                    return;
                }
                for (int i = 0; i < cur.length(); i++) {
                    final int index = i;
                    final org.json.JSONObject o = cur.optJSONObject(i);
                    if (o == null) continue;
                    final String name = o.optString("name", "archivo");
                    final long id = o.optLong("id", -1);
                    final long ts = o.optLong("ts", 0);

                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(10), dp(12), dp(10), dp(12));
                    row.setBackgroundResource(R.drawable.bg_chip);
                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    rowLp.bottomMargin = dp(8);
                    row.setLayoutParams(rowLp);

                    LinearLayout texts = new LinearLayout(MainActivity.this);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    TextView title = new TextView(MainActivity.this);
                    title.setText(name);
                    title.setTextSize(15);
                    title.setTextColor(getResources().getColor(R.color.text));
                    title.setSingleLine(true);
                    title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                    texts.addView(title);
                    if (ts > 0) {
                        TextView sub = new TextView(MainActivity.this);
                        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                                "dd/MM/yyyy HH:mm", java.util.Locale.getDefault());
                        sub.setText(fmt.format(new java.util.Date(ts)));
                        sub.setTextSize(12);
                        sub.setTextColor(getResources().getColor(R.color.text_secondary));
                        texts.addView(sub);
                    }
                    row.addView(texts, new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    TextView openBtn = new TextView(MainActivity.this);
                    openBtn.setText("Abrir");
                    openBtn.setTextColor(Accent.color(MainActivity.this));
                    openBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
                    openBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            try {
                                if (id >= 0) {
                                    DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                                    if (dm != null) {
                                        Uri uri = dm.getUriForDownloadedFile(id);
                                        if (uri != null) {
                                            Intent open = new Intent(Intent.ACTION_VIEW);
                                            open.setData(uri);
                                            open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                            startActivity(open);
                                            return;
                                        }
                                    }
                                }
                                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
                            } catch (Exception e) {
                                toast("No se pudo abrir el archivo");
                            }
                        }
                    });
                    row.addView(openBtn);

                    TextView delBtn = new TextView(MainActivity.this);
                    delBtn.setText("Borrar");
                    delBtn.setTextColor(getResources().getColor(R.color.danger));
                    delBtn.setPadding(dp(10), dp(6), dp(4), dp(6));
                    delBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Borrar de la lista")
                                    .setMessage("¿Quitar \"" + name + "\" de descargas?\n(El archivo en el almacenamiento no se elimina.)")
                                    .setPositiveButton("Borrar", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d, int w) {
                                            downloads.removeAt(index);
                                            rebuild[0].run();
                                        }
                                    })
                                    .setNegativeButton("Cancelar", null)
                                    .show();
                        }
                    });
                    row.addView(delBtn);
                    list.addView(row);
                }
            }
        };
        rebuild[0].run();

        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                android.widget.Button neu = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                if (neu != null) {
                    neu.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            downloads.clear();
                            rebuild[0].run();
                            toast("Lista borrada");
                        }
                    });
                }
            }
        });
        dialog.show();
    }

    private void applyCookiePolicy() {
        boolean block = prefs.getBoolean(KEY_BLOCK_COOKIES, false);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(!block);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            // Aplicar a WebViews existentes
            for (Tab t : tabs) {
                if (t.web != null) {
                    cm.setAcceptThirdPartyCookies(t.web, !block);
                }
            }
        }
        if (block) {
            cm.removeAllCookies(null);
            cm.flush();
        }
    }

    /**
     * Bloquea redirecciones HTTP/meta a otro dominio distinto de la página actual.
     * Usa isRedirect() (API 24+) cuando está disponible.
     */
    private boolean shouldBlockRedirect(WebView view, android.webkit.WebResourceRequest request, String url) {
        if (!prefs.getBoolean(KEY_BLOCK_REDIRECTS, false)) return false;
        if (url == null || view == null) return false;
        boolean isRedirect = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isRedirect = request.isRedirect();
        }
        if (!isRedirect) return false;
        try {
            String current = view.getUrl();
            if (current == null || current.isEmpty()) return false;
            String curHost = android.net.Uri.parse(current).getHost();
            String newHost = android.net.Uri.parse(url).getHost();
            if (curHost == null || newHost == null) return false;
            // Solo bloquear si cambia de sitio (host)
            return !curHost.equalsIgnoreCase(newHost);
        } catch (Exception e) {
            return false;
        }
    }

    /** Intercepta esquemas que deben abrir otras apps (tel, mailto, intent, market…). */
    private boolean handleSpecialScheme(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("about:") || lower.startsWith("data:")
                || lower.startsWith("javascript:") || lower.startsWith("file:")) {
            return false;
        }
        Intent intent;
        try {
            intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
        } catch (java.net.URISyntaxException e) {
            return true;
        }
        // Una web no puede elegir componentes concretos ni pedir permisos sobre URIs.
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setComponent(null);
        intent.setSelector(null);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            String fallback = intent.getStringExtra("browser_fallback_url");
            if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
                openUrlInCurrentTab(fallback);
            } else {
                toast("No hay app para abrir este enlace");
            }
        }
        return true;
    }

    private boolean canCreateTab() {
        if (tabs.size() >= MAX_TABS) {
            toast(getString(R.string.tab_limit_reached));
            return false;
        }
        return true;
    }

    private static final int REQ_HISTORY = 4101;
    private static final int REQ_FILE = 4102;
    private static final int REQ_PERM = 4103;
    private ValueCallback<Uri[]> fileCallback;
    private Runnable permOk;
    private Runnable permNo;
    private boolean permAny;

    /** Ejecuta ok solo si Android concede los permisos (any: basta con uno). */
    private void withPermissions(String[] perms, boolean any, Runnable ok, Runnable no) {
        int granted = 0;
        for (String p : perms) {
            if (checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED) granted++;
        }
        if (granted == perms.length || (any && granted > 0)) {
            ok.run();
        } else if (permOk != null) {
            no.run();
        } else {
            permOk = ok;
            permNo = no;
            permAny = any;
            requestPermissions(perms, REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != REQ_PERM || permOk == null) return;
        int granted = 0;
        for (int r : results) {
            if (r == android.content.pm.PackageManager.PERMISSION_GRANTED) granted++;
        }
        boolean ok = results.length > 0 && (granted == results.length || (permAny && granted > 0));
        Runnable next = ok ? permOk : permNo;
        permOk = null;
        permNo = null;
        next.run();
    }

    private void showHistory() {
        startActivityForResult(new Intent(this, HistoryActivity.class), REQ_HISTORY);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE) {
            if (fileCallback == null) return;
            Uri[] picked = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            if (resultCode == RESULT_OK && data != null && data.getClipData() != null) {
                picked = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < picked.length; i++) picked[i] = data.getClipData().getItemAt(i).getUri();
            }
            fileCallback.onReceiveValue(picked);
            fileCallback = null;
            return;
        }
        if (requestCode != REQ_HISTORY || resultCode != RESULT_OK || data == null) return;
        if (HistoryActivity.ACTION_TABS.equals(data.getStringExtra(HistoryActivity.EXTRA_ACTION))) {
            showTabsPanel();
            return;
        }
        String url = data.getStringExtra(HistoryActivity.EXTRA_URL);
        if (url == null || url.isEmpty()) return;
        if (!canCreateTab()) return;
        Tab t = createTab();
        switchTo(t);
        openUrlInCurrentTab(url);
    }

    private void toggleDesktopSite() {
        boolean next = !prefs.getBoolean(KEY_DESKTOP, false);
        prefs.edit().putBoolean(KEY_DESKTOP, next).apply();
        lastAppliedDesktop = next;
        applyDesktopModeToAllTabs(next);
        toast(next
                ? "Modo escritorio: recargando páginas…"
                : "Modo móvil: recargando páginas…");
    }

    /** Aplica o quita el modo escritorio en todas las pestañas y recarga con el UA nuevo. */
    private void applyDesktopModeToAllTabs(boolean desktop) {
        String mobileUa = WebSettings.getDefaultUserAgent(this);
        for (Tab t : tabs) {
            if (t.web == null) continue;
            WebSettings s = t.web.getSettings();
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setSupportZoom(true);
            s.setBuiltInZoomControls(true);
            s.setDisplayZoomControls(false);
            if (desktop) {
                s.setUserAgentString(DESKTOP_UA);
            } else {
                s.setUserAgentString(mobileUa);
            }
            if (!t.home) {
                String url = t.url;
                if (url == null || url.isEmpty()) {
                    try { url = t.web.getUrl(); } catch (Exception ignored) {}
                }
                if (url != null && !url.isEmpty() && !isStartPage(url)) {
                    t.web.stopLoading();
                    // Evitar caché del layout móvil anterior
                    java.util.Map<String, String> headers = new java.util.HashMap<>();
                    headers.put("Cache-Control", "max-age=0");
                    headers.put("Pragma", "no-cache");
                    t.web.loadUrl(url, headers);
                }
            }
        }
    }

    /**
     * Fuerza un viewport de escritorio para que media queries (@media max-width)
     * no activen el layout móvil aunque la pantalla física sea estrecha.
     */
    private void injectDesktopViewport(WebView web) {
        if (web == null) return;
        // width fijo → el sitio cree que es un monitor; useWideViewPort escala a la pantalla.
        String js = "(function(){"
                + "try{"
                + "var w=" + DESKTOP_VIEWPORT_WIDTH + ";"
                + "var m=document.querySelector('meta[name=\"viewport\"]');"
                + "if(!m){m=document.createElement('meta');m.name='viewport';"
                + "(document.head||document.documentElement).appendChild(m);}"
                + "m.setAttribute('content','width='+w+', initial-scale=1, user-scalable=yes');"
                + "}catch(e){}"
                + "})();";
        try {
            web.evaluateJavascript(js, null);
        } catch (Exception ignored) {}
    }

    private void showFindInPage() {
        if (currentTab < 0 || cur().home) {
            toast("Abre una página primero");
            return;
        }
        final EditText input = new EditText(this);
        input.setHint("Texto a buscar");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle(R.string.find_in_page)
                .setView(input)
                .setPositiveButton("Buscar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String q = input.getText().toString().trim();
                        if (q.isEmpty()) return;
                        cur().web.findAllAsync(q);
                    }
                })
                .setNeutralButton("Siguiente", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cur().web.findNext(true);
                    }
                })
                .setNegativeButton("Cerrar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        cur().web.clearMatches();
                    }
                })
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // Padding base de mainContent en XML: start 10dp, end 10dp, bottom 8dp (top 0).
    // Se guarda para no acumular insets en cada callback.
    private int basePadLeft;
    private int basePadRight;
    private int basePadTop;
    private int basePadBottom;
    private boolean basePadSaved;

    /**
     * Manejo de insets para targetSdk 36 / Android 15+ (edge-to-edge).
     *
     * El WebView ocupa todo el área visible, salvo las barras del sistema.
     * mainContent recibe padding por el status bar (arriba) y la navigation bar (abajo),
     * para que la barra de URL y los botones (abajo) no queden tapados por la navegación.
     * El WebView así dibuja a todo pantalla entre ambas barras, respetando solo
     * el cutout (notch) lateral.
     */
    /** Inicio: conserva la página actual, muestra StartView sin destruir web ni historial. */
    private void goHomeKeepingTab() {
        if (currentTab < 0) return;
        Tab t = cur();
        t.pendingUrl = null;
        showStartPage(t);
        updateHomeButton();
    }

    /** Dale color al botón Inicio si la pestaña actual está en la página de inicio. */
    private void updateHomeButton() {
        if (btnHome == null || currentTab < 0) return;
        boolean isHome = cur().home;
        btnHome.setColorFilter(isHome ? Accent.color(MainActivity.this) : getResources().getColor(R.color.text_secondary));
        if (btnTabs != null) {
            btnTabs.setColorFilter(tabs.size() > 1 ? Accent.color(MainActivity.this) : getResources().getColor(R.color.text_secondary));
        }
    }

    private void applyEdgeToEdgeInsets() {
        final View root = findViewById(R.id.root);
        final View content = mainContent;

        if (!basePadSaved) {
            basePadLeft = content.getPaddingLeft();
            basePadRight = content.getPaddingRight();
            basePadTop = content.getPaddingTop();
            basePadBottom = content.getPaddingBottom();
            basePadSaved = true;
        }

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets displayCutoutInsets = insets.getInsets(WindowInsetsCompat.Type.displayCutout());

            // El full-screen del WebView usa todo el área visible menos las barras,
            // pero respetando el cutout (notch) lateral.
            int extraLeft = Math.max(systemInsets.left, displayCutoutInsets.left);
            int extraRight = Math.max(systemInsets.right, displayCutoutInsets.right);
            int extraTop = systemInsets.top;
            int extraBottom = systemInsets.bottom;

            // Mantener el padding base del layout y sumar solo los insets.
            content.setPadding(basePadLeft + extraLeft, basePadTop + extraTop,
                    basePadRight + extraRight, basePadBottom + extraBottom);

            // Cuando el teclado está abierto (IME), la navegación de sistema se transparenta
            // detrás del teclado; no se aplica el padding de navegación para no dejar hueco.
            int imeBottom = imeInsets.bottom;
            if (startView != null) startView.setKeyboardInset(imeBottom);
            if (imeBottom > 0) {
                content.setPadding(basePadLeft + extraLeft, basePadTop + extraTop,
                        basePadRight + extraRight, basePadBottom + imeBottom);
            }

            // Iconos claros/oscuros según tema para que se vean sobre el fondo transparente.
            boolean isDark = (getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.setAppearanceLightStatusBars(!isDark);
            controller.setAppearanceLightNavigationBars(!isDark);

            return insets;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if ((accentApplied != null && !accentApplied.equals(Accent.current(this)))
                || (themeApplied != null && !themeApplied.equals(
                getSharedPreferences(PREFS, MODE_PRIVATE).getString(ThemeHelper.KEY_THEME, "auto")))) {
            recreate();
            return;
        }
        refreshPrefs();
        resumed = true;
        FontHelper.apply(this, getWindow().getDecorView());
        if (currentTab >= 0) {
            cur().web.resumeTimers();
            cur().web.onResume();
        }
        // Si se cambió el modo escritorio en Ajustes, aplicarlo al volver.
        boolean wantDesktop = prefs.getBoolean(KEY_DESKTOP, false);
        if (wantDesktop != lastAppliedDesktop) {
            lastAppliedDesktop = wantDesktop;
            applyDesktopModeToAllTabs(wantDesktop);
        }
        // Si la primera pestaña aún no se ha creado, switchTo() respetará "resumed" más tarde.
    }

    @Override
    protected void onStop() {
        super.onStop();
        saveSession();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND) {
            // Fondo de la pantalla de inicio: se vuelve a decodificar al mostrarla
            homeBg = null;
            homeBgDirty = true;
        }
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            // Pestañas que no se ven: sin favicon y con la caché del WebView liberada
            for (int i = 0; i < tabs.size(); i++) {
                if (i == currentTab) continue;
                Tab t = tabs.get(i);
                t.favicon = null;
                if (t.web != null) t.web.freeMemory();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        saveSession();
        if (currentTab >= 0) {
            cur().web.onPause();
            cur().web.pauseTimers();
        }
    }

    // Guarda las URLs de las pestañas, sus títulos y la pestaña activa.
    private void saveSession() {
        if (tabs.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray();
            for (Tab t : tabs) {
                JSONObject o = new JSONObject();
                boolean isHome = t.home || t.url == null || t.url.isEmpty() || isStartPage(t.url);
                o.put("home", isHome);
                // Si está en inicio no persistir la URL anterior (evita reabrir páginas al arrancar).
                o.put("url", isHome ? "" : (t.url == null ? "" : t.url));
                o.put("title", isHome ? "Inicio" : t.title);
                if (t.groupId != null) o.put("group", t.groupId);
                arr.put(o);
            }
            JSONArray ga = new JSONArray();
            for (TabGroup g : groups) {
                JSONObject go = new JSONObject();
                go.put("id", g.id);
                go.put("name", g.name);
                ga.put(go);
            }
            JSONObject session = new JSONObject();
            session.put("groups", ga);
            session.put("tabs", arr);
            session.put("current", Math.max(0, currentTab));
            prefs.edit().putString(KEY_SESSION, session.toString()).apply();
        } catch (JSONException e) {
            // silencioso
        }
        CookieManager.getInstance().flush();
    }

    // Reabre las pestañas guardadas. Devuelve false si no hay sesión previa.
    private boolean restoreSession() {
        String raw = prefs.getString(KEY_SESSION, null);
        if (raw == null) return false;
        try {
            JSONObject session = new JSONObject(raw);
            JSONArray arr = session.optJSONArray("tabs");
            if (arr == null || arr.length() == 0) return false;
            groups.clear();
            JSONArray ga = session.optJSONArray("groups");
            if (ga != null) {
                for (int g = 0; g < ga.length(); g++) {
                    JSONObject go = ga.optJSONObject(g);
                    if (go == null) continue;
                    String gid = go.optString("id", "");
                    if (!gid.isEmpty()) groups.add(new TabGroup(gid, go.optString("name", "Carpeta")));
                }
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String url = o.optString("url", "");
                boolean home = o.optBoolean("home", url.isEmpty());
                Tab t = createTab();
                String gid = o.optString("group", "");
                if (!gid.isEmpty() && findGroup(gid) != null) t.groupId = gid;
                if (home || url.isEmpty() || isStartPage(url)) {
                    t.title = "Inicio";
                    t.url = "";
                    t.home = true;
                    t.pendingUrl = null;
                } else {
                    t.title = o.optString("title", t.title);
                    t.url = url;
                    t.home = false;
                    // Se carga al mostrar la pestaña (ver switchTo), no al arrancar.
                    t.pendingUrl = url;
                }
            }
            // Si todas son home, dejar solo una pestaña de inicio limpia
            boolean anyReal = false;
            for (Tab t : tabs) {
                if (!t.home) { anyReal = true; break; }
            }
            if (!anyReal && tabs.size() > 1) {
                while (tabs.size() > 1) {
                    Tab drop = tabs.get(tabs.size() - 1);
                    tabs.remove(drop);
                    webContainer.removeView(drop.web);
                    drop.web.destroy();
                }
            }
            int c = session.optInt("current", 0);
            switchTo(tabs.get(Math.max(0, Math.min(c, tabs.size() - 1))));
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_COUNT, tabs.size());
        outState.putInt(STATE_CURRENT, currentTab);
        ArrayList<String> gs = new ArrayList<>();
        for (TabGroup g : groups) { gs.add(g.id); gs.add(g.name); }
        outState.putStringArrayList("groups", gs);
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            Bundle state = new Bundle();
            t.web.saveState(state);
            outState.putBundle(STATE_TAB + i, state);
            outState.putString(STATE_TITLE + i, t.title);
            outState.putString(STATE_URL + i, t.url);
            outState.putBoolean("home_" + i, t.home);
            outState.putString("group_" + i, t.groupId);
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            exitFullscreenVideo();
            return;
        }
        if (currentTab < 0) {
            super.onBackPressed();
            return;
        }
        Tab t = cur();
        // Si se muestra la home nativa pero hay una página debajo, volver a ella.
        if (t.home) {
            if (t.web != null && t.url != null && !t.url.isEmpty() && !isStartPage(t.url)) {
                t.home = false;
                hideHomeView();
                t.web.setVisibility(View.VISIBLE);
                urlInput.setText(t.url);
                setTitle(t.title);
                return;
            }
            if (t.web != null && t.web.canGoBack()) {
                t.home = false;
                hideHomeView();
                t.web.setVisibility(View.VISIBLE);
                t.web.goBack();
                return;
            }
            super.onBackPressed();
            return;
        }
        // Navegación atrás en el historial del WebView.
        if (t.web.canGoBack()) {
            t.web.goBack();
            return;
        }
        // Sin historial: ir a la página de inicio (no salir de la app).
        showStartPage(t);
    }

    @Override
    protected void onDestroy() {
        if (startView != null) startView.stopTicking();
        if (homeBg != null) {
            homeBg.recycle();
            homeBg = null;
        }
        for (Tab t : tabs) {
            try {
                t.web.onPause();
                t.web.removeAllViews();
                t.web.destroy();
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}
