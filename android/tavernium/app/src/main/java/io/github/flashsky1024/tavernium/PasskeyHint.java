/*
 * Copyright (C) 2026 flashsky1024
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.flashsky1024.tavernium;

import android.app.AlertDialog;
import android.webkit.WebView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.Set;

/** Login pages use an isolated WebView. The probe only returns a boolean to Android. */
final class PasskeyHint {
    private final Set<String> warned = new HashSet<>();

    private static final String PROBE = """
            (function () {
                const text = document.body && document.body.innerText || '';
                return /passkey|通行密钥|安全密钥/i.test(text) &&
                    /not support|doesn.t support|不支持|无法使用|不可用/i.test(text);
            })()
            """;
    private static final String SWITCH = """
            (function () {
                for (const item of document.querySelectorAll('a,button,[role=button]')) {
                    const label = (item.innerText || '').replace(/\\s+/g, ' ').trim();
                    if (/^(back to sign in|sign in another way|don['’]t have a passkey[?？]?|返回登录|使用其他方式登录)$/i.test(label)
                            && !item.disabled && item.getClientRects().length) {
                        item.click();
                        return true;
                    }
                }
                return false;
            })()
            """;

    void onPageFinished(WebView page, String url, NetworkSettings network) {
        String host = UrlKit.hostOf(url);
        if (!UrlKit.isHttps(url) || warned.contains(host)
                || !NavigationPolicy.isLoginHost(host, network.loginHosts())) return;
        // SPA login screens can render after onPageFinished.
        Runnable probe = () -> {
            if (warned.contains(host) || !current(page, url)) return;
            page.evaluateJavascript(PROBE, value -> {
                if ("true".equals(value) && current(page, url) && warned.add(host)) show(page, url, host);
            });
        };
        page.postDelayed(probe, 1200L);
        page.postDelayed(probe, 3200L);
    }

    private boolean current(WebView page, String url) {
        return page.isAttachedToWindow() && page.isShown() && url.equals(page.getUrl());
    }

    private void show(WebView page, String url, String host) {
        new AlertDialog.Builder(page.getContext())
                .setTitle("此页面不支持通行密钥")
                .setMessage(host + " 提示无法使用 Passkey。可以返回登录页，改用邮箱验证码、Google 等方式登录。"
                        + "如果页面只提供通行密钥，请联系站点管理员开通其他登录方式。")
                .setPositiveButton("知道了", null)
                .setNeutralButton("换一种登录方式", (dialog, which) -> {
                    if (!current(page, url)) return;
                    page.evaluateJavascript(SWITCH, clicked -> {
                        if (!"true".equals(clicked) && current(page, url)) {
                            Toast.makeText(page.getContext(), "请在页面上点 Back to sign in 或 Sign in another way",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }
}
