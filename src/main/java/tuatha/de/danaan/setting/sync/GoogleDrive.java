/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import java.awt.Desktop;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import kiss.I;
import kiss.JSON;

/**
 * Minimal Google Drive app-data client used for settings synchronization. Credentials are supplied by
 * system properties, environment variables or the optional {@code /toybox-google-oauth.properties}
 * classpath resource; nothing is persisted by this class.
 */
public final class GoogleDrive implements GoogleSettingsSync.Drive {

    /** Prefix shared by every settings snapshot stored in the Drive app-data folder. */
    public static final String PREFIX = "toybox-settings-v1-";

    static final String BACKGROUND_PREFIX = "toybox-console-background-v1-";

    private static final String AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";

    private static final String TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";

    private static final String DRIVE_ENDPOINT = "https://www.googleapis.com/drive/v3";

    private static final String UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files";

    private static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";

    private static final String CLIENT_ID_PROPERTY = "toybox.google.clientId";

    private static final String CLIENT_SECRET_PROPERTY = "toybox.google.clientSecret";

    private static final String CLIENT_ID_ENV = "TOYBOX_GOOGLE_CLIENT_ID";

    private static final String CLIENT_SECRET_ENV = "TOYBOX_GOOGLE_CLIENT_SECRET";

    private static final String CLASSPATH_PROPERTIES = "/toybox-google-oauth.properties";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);

    private static final Duration TOKEN_TIMEOUT = Duration.ofSeconds(30);

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

    private static final Duration SIGN_IN_TIMEOUT = Duration.ofSeconds(180);

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    private static final SecureRandom RANDOM = new SecureRandom();

    private final String clientId;

    private final String clientSecret;

    private GoogleDrive(String clientId, String clientSecret) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    /** OAuth tokens returned by Google; {@code expiresAt} is an epoch millisecond timestamp. */
    public record Session(String accessToken, String refreshToken, long expiresAt) {
    }

    /** Google account identity used as the remote owner key. */
    public record Account(String id, String label, String photoLink) {
    }

    /** Raised when Google rejects the grant or the access token (HTTP 401 / invalid_grant). */
    public static class AuthorizationException extends IOException {

        public AuthorizationException(String message) {
            super(message);
        }

        public AuthorizationException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Build a client from deployment configuration and environment overrides. */
    public static GoogleDrive configured() {
        Properties properties = loadProperties();
        return new GoogleDrive(
                configuration(CLIENT_ID_PROPERTY, CLIENT_ID_ENV, "clientId", properties),
                configuration(CLIENT_SECRET_PROPERTY, CLIENT_SECRET_ENV, "clientSecret", properties));
    }

    /** Whether a client id is available to start an OAuth flow. */
    public boolean available() {
        return clientId != null;
    }

    @Override
    public String clientId() {
        return clientId;
    }

    /**
     * Run the desktop OAuth flow against a loopback redirect and return the acquired session.
     * The refresh token may be absent only if Google omitted it from the response.
     */
    public Session signIn() throws IOException, InterruptedException {
        if (!available()) {
            throw new IOException("Google Drive is not configured (missing client id)");
        }

        String verifier = randomToken(32);
        String challenge = base64Url(sha256(verifier));
        String state = randomToken(32);
        CompletableFuture<String> authorization = new CompletableFuture<>();
        HttpServer server = null;
        ExecutorService executor = null;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
            executor = Executors.newVirtualThreadPerTaskExecutor();
            server.setExecutor(executor);
            server.createContext("/", exchange -> handleCallback(exchange, state, authorization));
            server.start();

            String redirectUri = "http://127.0.0.1:" + server.getAddress().getPort();
            Map<String, String> params = new LinkedHashMap<>();
            params.put("client_id", clientId);
            params.put("redirect_uri", redirectUri);
            params.put("response_type", "code");
            params.put("scope", SCOPE);
            params.put("state", state);
            params.put("code_challenge", challenge);
            params.put("code_challenge_method", "S256");
            params.put("access_type", "offline");
            params.put("prompt", "consent");
            URI authorizationUri = URI.create(AUTH_ENDPOINT + "?" + form(params));

            openBrowser(authorizationUri);

            String code;
            try {
                code = authorization.get(SIGN_IN_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new IOException("Google sign-in timed out waiting for browser authorization");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof IOException io) {
                    throw io;
                }
                throw new IOException("Google sign-in failed", cause);
            }

            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "authorization_code");
            form.put("code", code);
            form.put("client_id", clientId);
            form.put("redirect_uri", redirectUri);
            form.put("code_verifier", verifier);
            if (hasText(clientSecret)) {
                form.put("client_secret", clientSecret);
            }
            JSON token = exchangeToken(form);
            return session(token, null);
        } finally {
            if (server != null) {
                server.stop(0);
            }
            if (executor != null) {
                executor.shutdownNow();
            }
        }
    }

    /** Refresh an access token using a stored refresh token. */
    public Session refresh(String refreshToken) throws IOException, InterruptedException {
        if (!available()) {
            throw new IOException("Google Drive is not configured (missing client id)");
        }
        if (!hasText(refreshToken)) {
            throw new AuthorizationException("Google Drive refresh token is missing");
        }

        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", refreshToken);
        form.put("client_id", clientId);
        if (hasText(clientSecret)) {
            form.put("client_secret", clientSecret);
        }
        JSON token = exchangeToken(form);
        return session(token, refreshToken);
    }

    /** Resolve the Drive owner identity for the signed-in user. */
    public Account account(Session session) throws IOException, InterruptedException {
        String url = DRIVE_ENDPOINT + "/about?fields=" + encode("user(permissionId,emailAddress,displayName,photoLink)");
        JSON root = getJson(session, url, "Google Drive account request");
        JSON user = root.get("user");
        if (user == null) {
            throw new IOException("Google Drive account response did not include user information");
        }
        String id = user.text("permissionId");
        if (!hasText(id)) {
            throw new IOException("Google Drive account response did not include a user id");
        }
        String label = user.text("emailAddress");
        if (!hasText(label)) {
            label = user.text("displayName");
        }
        if (!hasText(label)) {
            label = id;
        }
        return new Account(id, label, user.text("photoLink"));
    }

    @Override
    public BufferedImage avatar(Account account) throws IOException, InterruptedException {
        URI uri = avatarUri(account.photoLink());
        if (uri == null) {
            return null;
        }
        // The profile image is hosted separately from the API. Do not send OAuth credentials to it.
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).GET().build();
        HttpResponse<InputStream> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                return null;
            }
            int maximum = 512 * 1024;
            byte[] bytes = body.readNBytes(maximum + 1);
            if (bytes.length > maximum) {
                return null;
            }
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    return null;
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    if (reader.getWidth(0) > 1024 || reader.getHeight(0) > 1024) {
                        return null;
                    }
                    return reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
        }
    }

    static URI avatarUri(String photoLink) {
        if (!hasText(photoLink)) {
            return null;
        }
        try {
            URI uri = URI.create(photoLink);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getPort() != -1 && uri.getPort() != 443) {
                return null;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return host.equals("googleusercontent.com") || host.endsWith(".googleusercontent.com")
                    || host.equals("gstatic.com") || host.endsWith(".gstatic.com") ? uri : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * List settings snapshots in the app-data folder, mapping each Drive file id to its file name.
     * Only names carrying {@link #PREFIX} are included, and every page is followed.
     */
    public Map<String, String> files(Session session) throws IOException, InterruptedException {
        Map<String, String> revisions = list(session, "name contains '" + PREFIX + "' and trashed = false");
        revisions.values().removeIf(name -> !name.startsWith(PREFIX));
        return revisions;
    }

    @Override
    public List<String> backgroundFiles(Session session, String hash) throws IOException, InterruptedException {
        if (!BackgroundAssets.isImage(hash)) {
            throw new IOException("Invalid console background reference");
        }
        return List.copyOf(list(session, "name = '" + BACKGROUND_PREFIX + hash + "' and trashed = false").keySet());
    }

    private Map<String, String> list(Session session, String query) throws IOException, InterruptedException {
        Map<String, String> result = new LinkedHashMap<>();
        String pageToken = null;
        Set<String> seenPageTokens = new HashSet<>();

        while (true) {
            StringBuilder url = new StringBuilder(DRIVE_ENDPOINT)
                    .append("/files?spaces=appDataFolder")
                    .append("&pageSize=1000")
                    .append("&fields=").append(encode("nextPageToken,files(id,name)"))
                    .append("&q=").append(encode(query));
            if (pageToken != null) {
                url.append("&pageToken=").append(encode(pageToken));
            }

            JSON root = getJson(session, url.toString(), "Google Drive file list request");
            for (JSON file : root.find("files", "*")) {
                String id = file.text("id");
                String name = file.text("name");
                if (hasText(id) && hasText(name)) {
                    result.put(id, name);
                }
            }

            pageToken = root.text("nextPageToken");
            if (!hasText(pageToken)) {
                return result;
            }
            if (!seenPageTokens.add(pageToken)) {
                throw new IOException("Google Drive file list paging did not advance");
            }
        }
    }

    /** Download a file's raw content from Drive. */
    public byte[] download(Session session, String id) throws IOException, InterruptedException {
        if (!hasText(id)) {
            throw new IOException("Google Drive file id is required");
        }
        String url = DRIVE_ENDPOINT + "/files/" + encode(id) + "?alt=media";
        HttpRequest request = authorized(session, url, REQUEST_TIMEOUT)
                .GET()
                .build();
        HttpResponse<InputStream> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() / 100 != 2) {
                throw driveError("Google Drive download", response.statusCode(), new String(body.readNBytes(16_384), StandardCharsets.UTF_8));
            }
            byte[] content = body.readNBytes(BackgroundAssets.MAX_BYTES + 1);
            if (content.length > BackgroundAssets.MAX_BYTES) {
                throw new IOException("Google Drive file exceeds the download limit");
            }
            return content;
        }
    }

    /**
     * Create a new immutable settings snapshot in the app-data folder using multipart upload.
     * Repeated uploads of the same name intentionally create distinct Drive files.
     */
    public void upload(Session session, String name, byte[] content) throws IOException, InterruptedException {
        if (name == null || !(name.matches(PREFIX + "[0-9a-f-]{36}")
                || name.startsWith(BACKGROUND_PREFIX) && BackgroundAssets.isImage(name.substring(BACKGROUND_PREFIX.length())))) {
            throw new IOException("Invalid upload name for a ToyBox sync file");
        }
        Objects.requireNonNull(content, "content");

        String boundary = "----ToyBox" + randomToken(18);
        byte[] body = multipart(boundary, name, content);

        String url = UPLOAD_ENDPOINT + "?uploadType=multipart&fields=id";
        HttpRequest request = authorized(session, url, REQUEST_TIMEOUT)
                .header("Content-Type", "multipart/related; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) {
            throw driveError("Google Drive upload", response.statusCode(), response.body());
        }
    }

    private JSON exchangeToken(Map<String, String> form) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(TOKEN_ENDPOINT))
                .timeout(TOKEN_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form(form), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) {
            throw oauthError(response.statusCode(), response.body());
        }
        try {
            return I.json(response.body());
        } catch (RuntimeException e) {
            throw new IOException("Google OAuth response was not valid JSON");
        }
    }

    private static Session session(JSON token, String previousRefreshToken) throws IOException {
        String accessToken = token.text("access_token");
        if (!hasText(accessToken)) {
            throw new IOException("Google OAuth response did not include an access token");
        }
        long expiresIn = 3600;
        try {
            Long value = token.get(Long.class, "expires_in");
            if (value != null) {
                expiresIn = value;
            }
        } catch (RuntimeException e) {
            // Fall back to Google's documented one-hour default.
        }
        String refreshToken = token.text("refresh_token");
        if (!hasText(refreshToken)) {
            refreshToken = previousRefreshToken;
        }
        long expiresAt = System.currentTimeMillis() + Math.max(0, expiresIn) * 1000L;
        return new Session(accessToken, refreshToken, expiresAt);
    }

    private static JSON getJson(Session session, String url, String action) throws IOException, InterruptedException {
        HttpRequest request = authorized(session, url, REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) {
            throw driveError(action, response.statusCode(), response.body());
        }
        try {
            return I.json(response.body());
        } catch (RuntimeException e) {
            throw new IOException(action + " returned invalid JSON");
        }
    }

    private static HttpRequest.Builder authorized(Session session, String url, Duration timeout) throws AuthorizationException {
        if (session == null || !hasText(session.accessToken())) {
            throw new AuthorizationException("Google Drive session has no access token");
        }
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Authorization", "Bearer " + session.accessToken());
    }

    private static byte[] multipart(String boundary, String name, byte[] content) {
        String metadata = "{\"name\":\"" + name + "\",\"parents\":[\"appDataFolder\"]}";
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length + metadata.length() + 256);
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Type: application/json; charset=UTF-8\r\n\r\n");
        write(out, metadata);
        write(out, "\r\n--" + boundary + "\r\n");
        write(out, "Content-Type: application/octet-stream\r\n\r\n");
        out.writeBytes(content);
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static IOException oauthError(int status, String body) {
        String code = null;
        String description = null;
        try {
            JSON json = I.json(body);
            code = json.text("error");
            description = json.text("error_description");
        } catch (RuntimeException ignored) {
            // Keep the sanitized status-only message.
        }
        String detail = detail(code, description);
        String message = "Google OAuth request failed (HTTP " + status + ")" + detail;
        if (status == 401 || "invalid_grant".equals(code)) {
            return new AuthorizationException(message);
        }
        return new IOException(message);
    }

    private static IOException driveError(String action, int status, String body) {
        String code = null;
        String description = null;
        try {
            JSON json = I.json(body);
            JSON error = json.get("error");
            if (error != null) {
                description = error.text("message");
                code = error.text("status");
            } else {
                code = json.text("error");
            }
        } catch (RuntimeException ignored) {
            // Keep the sanitized status-only message.
        }
        String detail = detail(code, description);
        String message = action + " failed (HTTP " + status + ")" + detail;
        if (status == 401 || "invalid_grant".equals(code)) {
            return new AuthorizationException(message);
        }
        return new IOException(message);
    }

    private static String detail(String code, String description) {
        String a = sanitize(code);
        String b = sanitize(description);
        if (a.isEmpty() && b.isEmpty()) {
            return "";
        }
        if (a.isEmpty()) {
            return ": " + b;
        }
        if (b.isEmpty() || b.equalsIgnoreCase(a)) {
            return ": " + a;
        }
        return ": " + a + " (" + b + ")";
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(value.length(), 200));
        boolean space = false;
        for (int i = 0; i < value.length() && builder.length() < 200; i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                space = builder.length() > 0;
            } else if (Character.isWhitespace(c)) {
                space = builder.length() > 0;
            } else {
                if (space && builder.length() < 200) {
                    builder.append(' ');
                }
                space = false;
                builder.append(c);
            }
        }
        return builder.toString().trim();
    }

    private static void handleCallback(HttpExchange exchange, String expectedState, CompletableFuture<String> result)
            throws IOException {
        try {
            try {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    respond(exchange, 405, "Method not allowed.");
                    return;
                }
                if (!"/".equals(exchange.getRequestURI().getPath())) {
                    respond(exchange, 404, "Not found.");
                    return;
                }
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                String error = query.get("error");
                String code = query.get("code");
                if (error == null && code == null) {
                    respond(exchange, 400, "Missing authorization response.");
                    return;
                }
                String state = query.get("state");
                if (state == null || !MessageDigest.isEqual(state.getBytes(StandardCharsets.UTF_8),
                        expectedState.getBytes(StandardCharsets.UTF_8))) {
                    respond(exchange, 400, "Authorization state did not match. Return to the ToyBox login tab.");
                    return;
                }
                if (error != null) {
                    String detail = sanitize(error);
                    respond(exchange, 400, "Authorization was not completed. You may close this window.");
                    result.completeExceptionally(new IOException("Google sign-in was not granted"
                            + (detail.isEmpty() ? "" : ": " + detail)));
                    return;
                }
                if (!hasText(code)) {
                    respond(exchange, 400, "Missing authorization code. You may close this window.");
                    result.completeExceptionally(new IOException("Google sign-in response did not include a code"));
                    return;
                }
                respond(exchange, 200, "Google sign-in complete. You may close this window and return to ToyBox.");
                result.complete(code);
            } catch (RuntimeException e) {
                respond(exchange, 400, "Invalid authorization response.");
            }
        } finally {
            exchange.close();
        }
    }

    private static void respond(HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = ("<!doctype html><html><head><meta charset=\"utf-8\"><title>ToyBox</title></head><body><p>"
                + message + "</p></body></html>").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> values = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return values;
        }
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int index = pair.indexOf('=');
            String key = index < 0 ? pair : pair.substring(0, index);
            String value = index < 0 ? "" : pair.substring(index + 1);
            values.put(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return values;
    }

    private static void openBrowser(URI uri) throws IOException {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
                return;
            }
        } catch (Exception e) {
            // Fall through to platform launchers.
        }

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command = new ArrayList<>();
        if (os.contains("win")) {
            command.add("rundll32");
            command.add("url.dll,FileProtocolHandler");
        } else if (os.contains("mac")) {
            command.add("open");
        } else {
            command.add("xdg-open");
        }
        command.add(uri.toString());
        try {
            new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            throw new IOException("Could not open the system browser for Google sign-in");
        }
    }

    private static String form(Map<String, String> values) {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        return builder.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String randomToken(int byteCount) {
        byte[] bytes = new byte[byteCount];
        RANDOM.nextBytes(bytes);
        return base64Url(bytes);
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String configuration(String property, String environment, String resourceKey, Properties properties) {
        String value = null;
        try {
            value = System.getProperty(property);
        } catch (SecurityException ignored) {
        }
        if (!hasText(value)) {
            try {
                value = System.getenv(environment);
            } catch (SecurityException ignored) {
            }
        }
        if (!hasText(value)) {
            value = properties.getProperty(resourceKey);
        }
        return hasText(value) ? value.trim() : null;
    }

    private static Properties loadProperties() {
        Properties properties = new Properties();
        try (InputStream input = GoogleDrive.class.getResourceAsStream(CLASSPATH_PROPERTIES)) {
            if (input != null) {
                properties.load(input);
            }
        } catch (IOException | RuntimeException ignored) {
            // The deployment resource is optional.
        }
        return properties;
    }
}
