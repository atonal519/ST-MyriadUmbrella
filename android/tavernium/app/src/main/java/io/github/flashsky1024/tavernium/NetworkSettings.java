package io.github.flashsky1024.tavernium;

import android.content.SharedPreferences;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

final class NetworkSettings {
    private static final String TRUSTED_HTTP = "trusted_http_origins";
    private static final String LOGIN_HOSTS = "login_hosts";
    private static final String OPEN_EXTERNAL = "open_external";
    private static final String ALLOW_CGNAT = "allow_cgnat";
    private final SharedPreferences prefs;

    NetworkSettings(SharedPreferences prefs) { this.prefs = prefs; }

    boolean openExternal() { return prefs.getBoolean(OPEN_EXTERNAL, true); }
    boolean allowCgnat() { return prefs.getBoolean(ALLOW_CGNAT, true); }
    void setOpenExternal(boolean value) { prefs.edit().putBoolean(OPEN_EXTERNAL, value).apply(); }
    void setAllowCgnat(boolean value) { prefs.edit().putBoolean(ALLOW_CGNAT, value).apply(); }
    Set<String> trustedHttp() { return read(TRUSTED_HTTP); }
    Set<String> loginHosts() { return read(LOGIN_HOSTS); }
    boolean allows(String url) { return NavigationPolicy.allowedServer(url, allowCgnat(), trustedHttp()); }
    NavigationPolicy.Route route(String url, String server) {
        return NavigationPolicy.route(url, server, openExternal(), loginHosts(), allows(url));
    }

    void changeEntry(boolean login, String entry, boolean remove) {
        String key = login ? LOGIN_HOSTS : TRUSTED_HTTP;
        String value = login ? NavigationPolicy.normalizeLoginHost(entry) : NavigationPolicy.trustableOrigin(entry);
        if (value.isEmpty()) throw new IllegalArgumentException(login ? "请填写有效的登录域名" : "请填写完整的明文 HTTP 地址");
        Set<String> entries = read(key);
        if (remove) entries.remove(value);
        else entries.add(value);
        prefs.edit().putStringSet(key, entries).apply();
    }

    private Set<String> read(String key) {
        return new TreeSet<>(prefs.getStringSet(key, Collections.emptySet()));
    }
}
