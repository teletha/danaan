/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the public Artificial Analysis model chart data embedded in its leaderboard page. The site
 * has no public JSON API, so the server-rendered page is decoded and reduced to model scores.
 */
public final class ArtificialAnalysis {

    /** The displayed Artificial Analysis Intelligence Index for one model. */
    public record Score(String slug, String name, double intelligenceIndex) {
    }

    private record Snapshot(long fetchedAt, Map<String, Score> scores) {
    }

    private static final String PAGE = "https://artificialanalysis.ai/ja/models";

    private static final long CACHE_MILLIS = Duration.ofHours(12).toMillis();

    private static final long RETRY_MILLIS = Duration.ofMinutes(5).toMillis();

    private static final String FLIGHT_MARKER = "self.__next_f.push([1,\"";

    private static final Pattern MODEL_START = Pattern.compile("\\{\"id\":\"[0-9a-fA-F-]{36}\",\"slug\":\"");

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private static volatile Snapshot snapshot;

    private ArtificialAnalysis() {
    }

    /**
     * Returns the cached model scores, refreshing them when stale. Network failures keep the last
     * successful data and never block callers with an exception.
     */
    public static Map<String, Score> scores() {
        long now = System.currentTimeMillis();
        Snapshot current = snapshot;
        if (current != null) {
            long age = now - current.fetchedAt();
            if (!current.scores().isEmpty() && age < CACHE_MILLIS) {
                return current.scores();
            }
            if (current.scores().isEmpty() && age < RETRY_MILLIS) {
                return current.scores();
            }
        }
        synchronized (ArtificialAnalysis.class) {
            current = snapshot;
            now = System.currentTimeMillis();
            if (current != null) {
                long age = now - current.fetchedAt();
                if (!current.scores().isEmpty() && age < CACHE_MILLIS
                        || current.scores().isEmpty() && age < RETRY_MILLIS) {
                    return current.scores();
                }
            }
            try {
                Map<String, Score> loaded = parse(fetch());
                if (loaded.isEmpty() && current != null) {
                    snapshot = new Snapshot(now, current.scores());
                    return current.scores();
                }
                snapshot = new Snapshot(now, loaded);
                return loaded;
            } catch (IOException | RuntimeException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                Map<String, Score> fallback = current == null ? Map.of() : current.scores();
                snapshot = new Snapshot(now, fallback);
                return fallback;
            }
        }
    }

    private static String fetch() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(PAGE))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml")
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Artificial Analysis HTTP " + response.statusCode());
        }
        return response.body();
    }

    /** Extracts model scores from the Next.js flight payload embedded in the models page. */
    static Map<String, Score> parse(String html) {
        if (html == null || html.isBlank()) {
            return Map.of();
        }
        StringBuilder flight = new StringBuilder();
        int position = 0;
        while ((position = html.indexOf(FLIGHT_MARKER, position)) >= 0) {
            int start = position + FLIGHT_MARKER.length();
            int end = start;
            boolean escaped = false;
            while (end < html.length()) {
                char c = html.charAt(end);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    break;
                }
                end++;
            }
            if (end >= html.length()) {
                break;
            }
            try {
                Object decoded = Json.parse("\"" + html.substring(start, end) + "\"");
                if (decoded instanceof String text) {
                    flight.append(text);
                }
            } catch (RuntimeException ignored) {
                // A malformed chunk should not discard the rest of the page.
            }
            position = end + 1;
        }
        String text = flight.toString();
        Map<String, Score> scores = new LinkedHashMap<>();
        Matcher starts = MODEL_START.matcher(text);
        while (starts.find()) {
            int start = starts.start();
            int end = objectEnd(text, start);
            if (end < 0) {
                continue;
            }
            try {
                Map<String, Object> model = Json.map(Json.parse(text.substring(start, end)));
                if (!model.containsKey("releaseDate")) {
                    continue;
                }
                String slug = Json.string(model, "slug");
                Object index = model.get("intelligenceIndex");
                if (slug == null || slug.isBlank() || !(index instanceof Number number)) {
                    continue;
                }
                Score score = new Score(slug, Json.string(model, "name"), number.doubleValue());
                String key = normalize(slug);
                scores.merge(key, score, ArtificialAnalysis::better);
                addAlias(scores, Json.string(model, "name"), score);
                addAlias(scores, Json.string(model, "shortName"), score);
            } catch (RuntimeException ignored) {
                // Skip an unrelated or malformed object and keep parsing the rest.
            }
        }
        return Map.copyOf(scores);
    }

    private static void addAlias(Map<String, Score> scores, String name, Score score) {
        if (name == null || name.isBlank()) {
            return;
        }
        int cut = name.indexOf(" (");
        if (cut > 0) {
            String key = normalize(name.substring(0, cut));
            if (!key.isEmpty()) {
                scores.putIfAbsent(key, score);
            }
        }
    }

    private static Score better(Score first, Score second) {
        return first.intelligenceIndex() >= second.intelligenceIndex() ? first : second;
    }

    /** Finds a score for an OpenCode model, trying its ID and display name variants. */
    public static Score findScore(Map<String, Score> scores, ModelOption option) {
        if (scores == null || scores.isEmpty() || option == null) {
            return null;
        }
        String id = normalize(option.modelID());
        Score found = lookup(scores, id);
        if (found == null) {
            found = lookup(scores, stripSuffixes(id));
        }
        if (found == null && option.name() != null) {
            found = lookup(scores, normalize(option.name()));
        }
        return found;
    }

    private static Score lookup(Map<String, Score> scores, String key) {
        return key == null || key.isEmpty() ? null : scores.get(key);
    }

    private static String stripSuffixes(String key) {
        String value = key;
        boolean changed;
        do {
            changed = false;
            for (String suffix : new String[] { "-free", "-fast" }) {
                if (value.endsWith(suffix) && value.length() > suffix.length()) {
                    value = value.substring(0, value.length() - suffix.length());
                    changed = true;
                }
            }
        } while (changed);
        return value;
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]+", "-")
                .replaceAll("-+", "-")
                .replaceAll("^-|-$", "");
    }

    private static int objectEnd(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i + 1;
            }
        }
        return -1;
    }
}
