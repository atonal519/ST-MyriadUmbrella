package io.github.flashsky1024.tavernium;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Message;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.util.Collections;

final class ExternalWebPage {
    interface Host {
        NavigationPolicy.Route route(String url);
        boolean allows(String url);
        void openSystem(Uri uri);
        void loginPageFinished(WebView page, String url);
        void returnToTavern(String url);
        void refreshTavern();
        void closed(ExternalWebPage page);
    }

    private final Dialog dialog;
    private final WebView view;
    private final TextView address;
    private final Host host;
    private final boolean popup;
    private boolean completedOnTavern;

    @SuppressLint("SetJavaScriptEnabled")
    ExternalWebPage(Activity activity, Host host, boolean popup) {
        this.host = host;
        this.popup = popup;

        dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout content = new LinearLayout(dialog.getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout toolbar = new LinearLayout(dialog.getContext());
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button close = new Button(dialog.getContext());
        close.setText("返回酒馆");
        close.setOnClickListener(button -> returnToTavern());
        toolbar.addView(close);
        address = new TextView(dialog.getContext());
        address.setSingleLine();
        address.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toolbar.addView(address, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(toolbar);
        view = new WebView(dialog.getContext());
        content.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
        view.setWebChromeClient(new WebChromeClient() {
            @Override public void onCloseWindow(WebView window) { close(); }
        });
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView browser, WebResourceRequest request) {
                return request.isForMainFrame() && route(request.getUrl(), false);
            }

            @Override public void onPageStarted(WebView browser, String url, Bitmap icon) {
                completedOnTavern = false;
                if (url != null) route(Uri.parse(url), true);
            }

            @Override public void onPageCommitVisible(WebView browser, String url) {
                completedOnTavern = !popup && host.route(url) == NavigationPolicy.Route.TAVERN;
            }

            @Override public void onPageFinished(WebView browser, String url) {
                host.loginPageFinished(browser, url);
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView browser, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.regionMatches(true, 0, "http:", 0, 5) && !host.allows(url)) return blockedHttp();
                return null;
            }

            @Override public void onReceivedHttpAuthRequest(WebView browser, HttpAuthHandler handler, String host, String realm) {
                handler.cancel();
            }

            @Override public boolean onRenderProcessGone(WebView browser, RenderProcessGoneDetail detail) {
                close();
                return true;
            }
        });
        dialog.setContentView(content);
        dialog.setOnCancelListener(cancelled -> {
            if (completedOnTavern) host.refreshTavern();
        });
        dialog.setOnDismissListener(closed -> {
            view.setWebViewClient(new WebViewClient());
            view.stopLoading();
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            view.destroy();
            host.closed(this);
        });
        dialog.show();
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    void load(Uri url) { view.loadUrl(url.toString()); }

    void attach(Message result) {
        ((WebView.WebViewTransport) result.obj).setWebView(view);
        result.sendToTarget();
    }

    void close() { dialog.dismiss(); }

    private void returnToTavern() {
        boolean refresh = completedOnTavern;
        close();
        if (refresh) host.refreshTavern();
    }

    private boolean route(Uri uri, boolean started) {
        String url = uri.toString();
        if (started && "about:blank".equals(url)) return false;
        address.setText(UrlKit.originOf(url));
        switch (host.route(url)) {
            case TAVERN:
                // Keep the browser's opener and POST response in a real popup.
                if (popup || started) return false;
                close();
                host.returnToTavern(url);
                return true;
            case ISOLATED:
                return false;
            case SYSTEM:
                if (started) view.stopLoading();
                close();
                host.openSystem(uri);
                return true;
            default:
                if (started) view.stopLoading();
                return true;
        }
    }

    static WebResourceResponse blockedHttp() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Cleartext not allowed",
                Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(new byte[0]));
    }
}
