package io.github.chdcharger.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;

/** An independent reader for the live site; no website sources are bundled. */
public final class MainActivity extends Activity {
    private static final String SITE = "https://chd-charge.pages.dev/";
    private static final String ORIGIN = "https://chd-charge.pages.dev";
    private static final int FILE_PICKER = 100;
    private WebView webView;
    private ProgressBar progress;
    private TextView error;
    private ValueCallback<Uri[]> fileCallback;
    private long backgroundAt;
    private boolean mainFrameFailed;

    // This site's SW serves cached HTML before refreshing it. Disable registration
    // at document start in this dedicated reader so reopening shows network content.
    // localStorage (credentials, preferences, charging records) is left untouched.
    private static final String LIVE_PAGE_SCRIPT = """
        (() => {
          if (!('serviceWorker' in navigator)) return;
          Object.defineProperty(navigator.serviceWorker, 'register', {
            configurable: false,
            value: () => Promise.reject(new Error('Service Worker disabled in live reader'))
          });
        })();
        """;

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 246, 242));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return android.os.Build.VERSION.SDK_INT >= 30
                ? WindowInsets.CONSUMED : insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        root.requestApplyInsets();

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("充电桩查询");
        title.setTextColor(Color.rgb(44, 44, 42));
        title.setTextSize(16);
        title.setPadding(dp(14), 0, 0, 0);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button refresh = new Button(this);
        refresh.setText("刷新");
        refresh.setOnClickListener(v -> reloadSite());
        toolbar.addView(refresh);
        Button about = new Button(this);
        about.setText("关于");
        about.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("独立网页阅读器")
            .setMessage("本应用为独立制作的网页阅读器，与原网站作者、学校及运营商无隶属关系。\n\n"
                + "网页由长歌维护，内容直接加载自：\n" + SITE
                + "\n\n网站源码：\nhttps://github.com/Qishihe/longsong-chd-charger\n"
                + "原网站源码采用 MPL-2.0。本 APK 未内置网站源码。\n\n"
                + "Android 项目：\nhttps://github.com/zdzzsc/chd-charge-android\n\n"
                + "联网打开或刷新即可获取网站新版，无需重装 APK。"
                + "应用内的凭证、收藏及充电记录与手机浏览器各自保存。")
            .setPositiveButton("知道了", null)
            .setNegativeButton("项目源码", (dialog, which) -> openExternal(
                Uri.parse("https://github.com/zdzzsc/chd-charge-android")))
            .setNeutralButton("浏览器打开", (dialog, which) -> openExternal(Uri.parse(SITE)))
            .show());
        toolbar.addView(about);
        root.addView(toolbar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        error = new TextView(this);
        error.setTextColor(Color.rgb(163, 45, 45));
        error.setPadding(dp(14), dp(10), dp(14), dp(10));
        error.setVisibility(View.GONE);
        root.addView(error);

        webView = new WebView(this);
        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true); // Android document picker / screenshot import.
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);
        webView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isSite(uri)) return false;
                if (request.isForMainFrame() && request.hasGesture()) openExternal(uri);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                mainFrameFailed = false;
                error.setVisibility(View.GONE);
                progress.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                if (!mainFrameFailed) error.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError failure) {
                if (request.isForMainFrame()) showError();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) showError();
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                              FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), FILE_PICKER);
                } catch (ActivityNotFoundException e) {
                    fileCallback.onReceiveValue(null);
                    fileCallback = null;
                    Toast.makeText(MainActivity.this, "没有可用的文件选择器", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, LIVE_PAGE_SCRIPT,
                Collections.singleton(ORIGIN));
            reloadSite();
        } else {
            new AlertDialog.Builder(this)
                .setTitle("请更新 Android System WebView")
                .setMessage("当前网页内核过旧，无法保证同步网站新版。请更新 Android System WebView 或 Chrome 后重启应用，也可以先用浏览器打开。")
                .setPositiveButton("浏览器打开", (dialog, which) -> openExternal(Uri.parse(SITE)))
                .setNegativeButton("关闭", (dialog, which) -> finish())
                .setCancelable(false).show();
        }
    }

    private boolean isSite(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
            && "chd-charge.pages.dev".equalsIgnoreCase(uri.getHost())
            && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    private void reloadSite() {
        if (webView == null) return;
        Uri current = Uri.parse(webView.getUrl() == null ? SITE : webView.getUrl());
        webView.loadUrl(isSite(current) ? current.toString() : SITE,
            Collections.singletonMap("Cache-Control", "no-cache, no-store, max-age=0"));
    }

    private void showError() {
        mainFrameFailed = true;
        progress.setVisibility(View.GONE);
        error.setText("暂时连不上网站，请检查网络后点右上角「刷新」。也可以在「关于」中用浏览器打开。");
        error.setVisibility(View.VISIBLE);
    }

    private void openExternal(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (!java.util.Arrays.asList("https", "http", "alipays", "alipay", "weixin", "mqqapi", "mqq", "mailto", "tel").contains(scheme)) {
            Toast.makeText(this, "请在浏览器中打开此链接", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "未安装可打开此链接的应用", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onPause() {
        backgroundAt = SystemClock.elapsedRealtime();
        if (webView != null) webView.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            if (backgroundAt > 0 && SystemClock.elapsedRealtime() - backgroundAt >= 60_000) reloadSite();
        }
        backgroundAt = 0;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_PICKER && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
            // Keep an in-progress screenshot/JSON import when returning from the picker.
            backgroundAt = 0;
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        if (webView != null) {
            ((android.view.ViewGroup) webView.getParent()).removeView(webView);
            webView.destroy();
        }
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
