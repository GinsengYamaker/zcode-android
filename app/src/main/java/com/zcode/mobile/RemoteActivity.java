package com.zcode.mobile;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

import java.util.concurrent.Executors;

/**
 * Контейнер официальной remote-страницы без JavaScript bridges и download bridges.
 * OAuth остаётся встроенным для совместимости с официальным callback; это отдельный
 * известный риск, а не утверждение о полной безопасности OAuth в WebView.
 */
public class RemoteActivity extends AppCompatActivity {

    public static final String EXTRA_DEVICE_ID = "device_id";

    /* Точные хосты OAuth; произвольные поддомены и user-content origins запрещены. */
    private static final String[] AUTH_HOSTS = {
            "chat.z.ai", "accounts.z.ai", "zcode.z.ai", "www.zcode.z.ai",
            "zcode.chatglm.site", "chatglm.cn", "www.chatglm.cn", "open.bigmodel.cn",
            "accounts.youtube.com", "accounts.google.ru",
            "accounts.google.com", "accounts.google.co.uk", "myaccount.google.com",
            "www.google.com", "www.google.co.uk", "oauth2.googleapis.com",
            "openidconnect.googleapis.com", "content.googleapis.com",
            "www.gstatic.com", "ssl.gstatic.com", "fonts.gstatic.com",
            "github.com", "api.github.com", "github.githubassets.com",
            "login.microsoftonline.com", "login.live.com", "account.live.com"
    };

    private WebView webView;
    private View errorOverlay;
    private PrefStore prefStore;
    private String deviceId;
    private String remoteUrl;
    private boolean pendingPrecheck = true;

    private final ActivityResultLauncher<ScanOptions> rescanLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                String content = result.getContents();
                if (content == null) {
                    return;
                }
                String normalized = PairUrl.parse(content);
                String sid = PairUrl.extractDeviceSid(normalized);
                if (normalized == null || sid == null) {
                    Toast.makeText(this, R.string.invalid_qr_message, Toast.LENGTH_LONG).show();
                    return;
                }
                prefStore.addOrReplace(new PairedDevice(sid, normalized,
                        PairUrl.extractDeviceName(normalized), System.currentTimeMillis(),
                        PairUrl.extractDeviceMid(normalized)));
                PairedDevice saved = prefStore.getDevice(sid);
                if (prefStore.hasStorageError() || saved == null) {
                    Toast.makeText(this, R.string.storage_error, Toast.LENGTH_LONG).show();
                    return;
                }
                deviceId = saved.id;
                remoteUrl = saved.url;
                prefStore.setLastDeviceId(deviceId);
                hideOverlay();
                pendingPrecheck = false;
                webView.loadUrl(remoteUrl);
            });

    private final androidx.activity.OnBackPressedCallback backCallback =
            new androidx.activity.OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                        setEnabled(true);
                    }
                }
            };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LegacyPrivacyCleanup.run(this);
        setContentView(R.layout.activity_remote);
        getOnBackPressedDispatcher().addCallback(this, backCallback);

        prefStore = new PrefStore(this);
        deviceId = getIntent().getStringExtra(EXTRA_DEVICE_ID);
        if (deviceId == null) {
            deviceId = prefStore.getLastDeviceId();
        }
        PairedDevice device = prefStore.getDevice(deviceId);
        if (device == null || prefStore.hasStorageError()) {
            Toast.makeText(this, R.string.storage_error, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        deviceId = device.id;
        remoteUrl = device.url;
        prefStore.setLastDeviceId(deviceId);

        if (PrefStore.keepAliveEnabled(this)) {
            SessionKeepAliveService.start(this);
        }
        if (PrefStore.keepAliveEnabled(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1002);
        }

        webView = findViewById(R.id.web_view);
        errorOverlay = findViewById(R.id.error_overlay);
        Button retryButton = findViewById(R.id.btn_retry);
        Button rescanButton = findViewById(R.id.btn_rescan);
        Button openAnywayButton = findViewById(R.id.btn_open_anyway);
        retryButton.setOnClickListener(v -> {
            hideOverlay();
            startPrecheck();
        });
        rescanButton.setOnClickListener(v -> launchScanner());
        openAnywayButton.setOnClickListener(v -> {
            hideOverlay();
            pendingPrecheck = false;
            webView.loadUrl(remoteUrl);
        });

        configureWebView();
        // Не restoreState: WebView history содержит полный URL с sid/hash.
        startPrecheck();
    }

    private void configureWebView() {
        // super.onSaveInstanceState() сохраняет и view hierarchy; явного
        // WebView.saveState() недостаточно, чтобы исключить URL с sid из Bundle.
        webView.setSaveEnabled(false);
        webView.setSaveFromParentEnabled(false);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setGeolocationEnabled(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setSafeBrowsingEnabled(true);
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);
        webView.setBackgroundColor(0xFF0D0D0D);
        // Глобально отключено в ZCodeApplication до создания первого WebView.

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (isAllowedMainFrameRequest(request)) {
                    return false;
                }
                // Не передаём потенциально секретный URL внешнему приложению.
                Toast.makeText(RemoteActivity.this, R.string.external_link_blocked, Toast.LENGTH_SHORT).show();
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                // Этот callback, в отличие от shouldOverrideUrlLoading, может
                // остановить POST main-frame до отправки запроса в сеть.
                if (request.isForMainFrame() && !isAllowedMainFrameRequest(request)) {
                    return new WebResourceResponse(
                            "text/plain", "UTF-8", 403, "Blocked by privacy policy",
                            Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (url == null || "about:blank".equals(url)) {
                    return;
                }
                Uri uri = Uri.parse(url);
                if (!isExpectedRemotePage(uri, false) && !isAllowedOAuthUrl(uri)) {
                    view.stopLoading();
                    if (!pendingPrecheck) {
                        showError(getString(R.string.external_link_blocked));
                    }
                }
            }

            @Override
            public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler,
                                                  String host, String realm) {
                handler.cancel();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                Uri uri = Uri.parse(url);
                if (isExpectedRemotePage(uri)) {
                    applyPageZoom(view);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && !pendingPrecheck) {
                    // Не показываем системный error text: в нём может быть URL с sid.
                    showError(getString(R.string.error_load_failed_generic));
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                if (webView != null) {
                    webView.destroy();
                    webView = null;
                }
                recreate();
                return true;
            }
        });
    }

    private boolean isAllowedMainFrameRequest(WebResourceRequest request) {
        if (request == null) {
            return false;
        }
        String method = request.getMethod();
        Uri uri = request.getUrl();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            return isExpectedRemotePage(uri, false) || isAllowedOAuthUrl(uri);
        }
        // OAuth может требовать POST; remote-странице он здесь не нужен.
        return "POST".equalsIgnoreCase(method) && isAllowedOAuthUrl(uri)
                && !isExpectedRemotePage(uri, false);
    }

    private boolean isAllowedOAuthUrl(Uri uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme())
                && isAuthHost(uri.getHost()) && uri.getUserInfo() == null;
    }

    private static boolean isAuthHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        for (String allowed : AUTH_HOSTS) {
            if (normalized.equals(allowed)) {
                return true;
            }
        }
        return false;
    }

    private boolean isExpectedRemotePage(Uri actual) {
        return isExpectedRemotePage(actual, true);
    }

    /** Сравнивает origin/path и, при requireSid, sid с сохранённым remote URL. */
    private boolean isExpectedRemotePage(Uri actual, boolean requireSid) {
        if (actual == null || remoteUrl == null) {
            return false;
        }
        try {
            Uri expected = Uri.parse(remoteUrl);
            String expectedHost = expected.getHost();
            String expectedPath = expected.getPath();
            String actualPath = actual.getPath();
            String expectedSid = expected.getQueryParameter("sid");
            if (expectedHost == null || expectedPath == null || expectedSid == null
                    || !"https".equalsIgnoreCase(expected.getScheme())
                    || !"https".equalsIgnoreCase(actual.getScheme())
                    || !expectedHost.equalsIgnoreCase(actual.getHost())
                    || effectivePort(expected) != effectivePort(actual)
                    || actual.getUserInfo() != null || actual.getFragment() != null
                    || actualPath == null || !(actualPath.equals(expectedPath)
                    || actualPath.equals(expectedPath + "/") || actualPath.startsWith(expectedPath + "/"))
                    || (requireSid && !expectedSid.equals(actual.getQueryParameter("sid")))
                    || (!requireSid && actual.getQueryParameter("sid") != null
                    && !expectedSid.equals(actual.getQueryParameter("sid")))) {
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static int effectivePort(Uri uri) {
        return uri.getPort() == -1 ? 443 : uri.getPort();
    }

    private void applyPageZoom(WebView view) {
        float zoom = PrefStore.zoomFactor(this);
        if (Math.abs(zoom - 1.0f) < 0.01f) {
            return;
        }
        String value = org.json.JSONObject.quote(Float.toString(zoom));
        view.evaluateJavascript("(function(){document.documentElement.style.zoom=" + value + ";})();", null);
    }

    private void startPrecheck() {
        if (webView == null || remoteUrl == null) {
            return;
        }
        pendingPrecheck = true;
        final String url = remoteUrl;
        showError(getString(R.string.cred_checking));
        if (!url.contains("/remote/v3")) {
            pendingPrecheck = false;
            hideOverlay();
            webView.loadUrl(url);
            return;
        }
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            RelayProbe.Result result = RelayProbe.probe(url, 8_000);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || webView == null
                        || !pendingPrecheck || !url.equals(remoteUrl)) {
                    return;
                }
                if (result == RelayProbe.Result.STALE) {
                    prefStore.setCredStatus(deviceId, CredentialHealth.STATUS_STALE);
                    showStale();
                    return;
                }
                if (result == RelayProbe.Result.VALID) {
                    prefStore.setCredStatus(deviceId, CredentialHealth.STATUS_VALID);
                }
                pendingPrecheck = false;
                hideOverlay();
                webView.loadUrl(url);
            });
            executor.shutdown();
        });
    }

    private void launchScanner() {
        ScanOptions options = new ScanOptions();
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        options.setPrompt(getString(R.string.scan_prompt));
        options.setBeepEnabled(false);
        options.setOrientationLocked(true);
        rescanLauncher.launch(options);
    }

    private void showStale() {
        errorOverlay.setVisibility(View.VISIBLE);
        TextView errorTitle = findViewById(R.id.error_title);
        TextView errorMessage = findViewById(R.id.error_message);
        PairedDevice device = prefStore.getDevice(deviceId);
        errorTitle.setVisibility(View.VISIBLE);
        errorTitle.setText(R.string.stale_title);
        errorMessage.setText(getString(R.string.stale_message,
                device == null ? getString(R.string.hero_title) : device.name));
        findViewById(R.id.btn_retry).setVisibility(View.GONE);
        findViewById(R.id.btn_rescan).setVisibility(View.VISIBLE);
        findViewById(R.id.btn_open_anyway).setVisibility(View.VISIBLE);
    }

    private void showError(String message) {
        errorOverlay.setVisibility(View.VISIBLE);
        findViewById(R.id.error_title).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.error_message)).setText(message);
        findViewById(R.id.btn_retry).setVisibility(View.VISIBLE);
        findViewById(R.id.btn_rescan).setVisibility(View.GONE);
        findViewById(R.id.btn_open_anyway).setVisibility(View.GONE);
    }

    private void hideOverlay() {
        errorOverlay.setVisibility(View.GONE);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("has_session", remoteUrl != null);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        if (isFinishing()) {
            SessionKeepAliveService.stop(this);
        }
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.clearHistory();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
