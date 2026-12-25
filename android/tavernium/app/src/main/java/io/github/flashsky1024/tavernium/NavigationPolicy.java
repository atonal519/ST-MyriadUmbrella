/*
 * Copyright (C) 2026 flashsky1024
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package io.github.flashsky1024.tavernium;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Chooses the browsing surface. Only TAVERN can use the native wine bridge. */
final class NavigationPolicy {
    enum Route { TAVERN, ISOLATED, SYSTEM, DENY }

    static final Set<String> DEFAULT_LOGIN_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "discord.com", "discordapp.com", "accounts.google.com", "github.com",
            "login.microsoftonline.com", "appleid.apple.com", "cloudflareaccess.com")));
    private static final Set<String> GENERIC_SLD = new HashSet<>(Arrays.asList(
            "com", "net", "org", "gov", "edu", "co", "ac", "or", "ne", "go",
            "in", "me", "info", "biz", "dev", "app", "io"));

    private NavigationPolicy() {}

    static Route route(String url, String server, boolean externalByDefault, Set<String> customLoginHosts) {
        return route(url, server, externalByDefault, customLoginHosts, UrlKit.isAllowedServerUrl(url));
    }

    static Route route(String url, String server, boolean externalByDefault, Set<String> customLoginHosts,
                       boolean addressAllowed) {
        String origin = UrlKit.originOf(url);
        if (origin.isEmpty()) {
            int colon = url == null ? -1 : url.indexOf(':');
            if (colon < 0) return Route.DENY;
            switch (url.substring(0, colon).toLowerCase(Locale.ROOT)) {
                case "http": case "https": case "about": case "file": case "content":
                case "javascript": case "data": case "blob":
                    return Route.DENY;
                default:
                    return Route.SYSTEM;
            }
        }
        if (UrlKit.isSameOrigin(url, server)) return Route.TAVERN;
        if (!addressAllowed) return Route.SYSTEM;
        String host = UrlKit.hostOf(url);
        if (sameSite(host, UrlKit.hostOf(server)) || isLoginHost(host, customLoginHosts) || !externalByDefault) {
            return Route.ISOLATED;
        }
        return Route.SYSTEM;
    }

    static boolean allowedServer(String url, boolean allowCgnat, Set<String> trustedHttpOrigins) {
        if (UrlKit.isAllowedServerUrl(url)) return true;
        String origin = UrlKit.originOf(url);
        if (!origin.startsWith("http://")) return false;
        return trustedHttpOrigins.contains(origin) || (allowCgnat && isCgnat(UrlKit.hostOf(url)));
    }

    static String trustableOrigin(String url) {
        String origin = UrlKit.originOf(url);
        return origin.startsWith("http://") && !UrlKit.isAllowedServerUrl(url) ? origin : "";
    }

    static String normalizeLoginHost(String entry) {
        String value = entry.trim();
        if (value.startsWith("*.")) value = value.substring(2);
        if (!value.contains("://")) value = "https://" + value;
        if (UrlKit.originOf(value).isEmpty()) return "";
        String host = UrlKit.hostOf(value);
        return host.indexOf('.') >= 0 && !host.matches("[0-9.]+") && host.indexOf(':') < 0 ? host : "";
    }

    private static boolean isCgnat(String host) {
        String[] octets = host.split("\\.", -1);
        if (octets.length != 4 || !octets[0].equals("100")) return false;
        for (String octet : octets) {
            if (!octet.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(octet) > 255) return false;
        }
        int block = Integer.parseInt(octets[1]);
        return block >= 64 && block <= 127;
    }

    static boolean isLoginHost(String host, Set<String> customLoginHosts) {
        return matchesLoginHost(host, DEFAULT_LOGIN_HOSTS) || matchesLoginHost(host, customLoginHosts);
    }

    private static boolean matchesLoginHost(String host, Set<String> entries) {
        for (String domain : entries) if (underDomain(host, domain)) return true;
        return false;
    }

    private static boolean sameSite(String host, String server) {
        if (host.isEmpty() || server.isEmpty()) return false;
        if (host.equals(server)) return true;
        if (server.indexOf('.') < 0 || server.matches("[0-9.]+")) return false;
        if (underDomain(host, server)) return true;
        String[] labels = server.split("\\.");
        if (labels.length < 3) return false;
        int length = labels.length;
        String secondLast = labels[length - 2];
        if (GENERIC_SLD.contains(secondLast)) return false;
        return underDomain(host, secondLast + "." + labels[length - 1]);
    }

    private static boolean underDomain(String host, String domain) {
        return !domain.isEmpty() && (host.equals(domain) || host.endsWith("." + domain));
    }
}
