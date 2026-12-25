package io.github.flashsky1024.tavernium;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Home and plugin operations share the browser's Cookie jar and saved Basic account. */
final class SessionClient {
    interface Cookies { String get(String url); void set(String url, String value) throws IOException; }
    interface BasicEncoder { String encode(byte[] value); }
    interface Events { void response(String method, String path, int status); }
    static final class Response {
        final int status;
        final byte[] body;
        Response(int status, byte[] body) {
            this.status = status; this.body = body;
        }
        String text() { return new String(body, StandardCharsets.UTF_8); }
    }
    private final Cookies cookies;
    private final Events events;
    private final BasicEncoder basicEncoder;
    private final java.util.function.Predicate<String> allowsServer;
    SessionClient(Cookies cookies, Events events, BasicEncoder basicEncoder) {
        this(cookies, events, basicEncoder, UrlKit::isAllowedServerUrl);
    }
    SessionClient(Cookies cookies, Events events, BasicEncoder basicEncoder,
                  java.util.function.Predicate<String> allowsServer) {
        this.cookies = cookies;
        this.events = events;
        this.basicEncoder = basicEncoder;
        this.allowsServer = allowsServer;
    }

    Response request(String base, String user, String password, String method, String path,
                     String json, String csrf) throws IOException {
        if (!allowsServer.test(base)) throw new IOException("请先在网络与账号中允许此连接。");
        URI origin = URI.create(UrlKit.normalizeResourceUrl(base));
        URI target = origin.resolve(path);
        if (!target.getScheme().equalsIgnoreCase(origin.getScheme())
                || !target.getRawAuthority().equalsIgnoreCase(origin.getRawAuthority())) {
            throw new IOException("请求地址必须属于当前酒馆");
        }
        HttpURLConnection connection = (HttpURLConnection) target.toURL().openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(25000);
            // A login redirect belongs to the browser; credentials stay on this origin.
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            String cookie = cookies.get(target.toString());
            if (cookie != null && !cookie.isEmpty()) connection.setRequestProperty("Cookie", cookie);
            if (user != null && !user.isEmpty()) {
                String account = user + ":" + (password == null ? "" : password);
                connection.setRequestProperty("Authorization", "Basic "
                        + basicEncoder.encode(account.getBytes(StandardCharsets.UTF_8)));
            }
            if (csrf != null && !csrf.isEmpty()) connection.setRequestProperty("X-CSRF-Token", csrf);
            if (json != null) {
                byte[] data = json.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(data.length);
                try (java.io.OutputStream out = connection.getOutputStream()) { out.write(data); }
            }
            int status = connection.getResponseCode();
            for (Map.Entry<String, List<String>> header : connection.getHeaderFields().entrySet()) {
                if (header.getKey() != null && header.getKey().equalsIgnoreCase("Set-Cookie")) {
                    for (String value : header.getValue()) cookies.set(target.toString(), value);
                }
            }
            events.response(method, target.getPath(), status);
            try (InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream()) {
                if (input == null) return new Response(status, new byte[0]);
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                return new Response(status, output.toByteArray());
            }
        } finally {
            connection.disconnect();
        }
    }
}
