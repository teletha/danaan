/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.sync;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import tuatha.de.danaan.sync.GitSyncEngine.Conflict;
import tuatha.de.danaan.sync.GitSyncEngine.Pending;
import tuatha.de.danaan.sync.GitSyncEngine.Side;

/** Persists conflict decisions so they survive a restart of ToyBox. */
final class GitSyncPending {

    private static final String FILE = "conflict.properties";

    private GitSyncPending() {
    }

    static String save(Path directory, Pending pending) throws IOException {
        String id = Long.toHexString(System.currentTimeMillis());
        Properties properties = new Properties();
        properties.setProperty("id", id);
        properties.setProperty("repository", pending.repository());
        properties.setProperty("branch", pending.branch());
        properties.setProperty("local", pending.localCommit());
        properties.setProperty("remote", pending.remoteCommit());
        properties.setProperty("message", pending.message());
        StringBuilder paths = new StringBuilder();
        int index = 0;
        for (Conflict conflict : pending.conflicts()) {
            if (paths.length() > 0) {
                paths.append('\n');
            }
            String key = Integer.toString(index++);
            paths.append(escape(conflict.path()));
            properties.setProperty("path." + key, escape(conflict.path()));
            properties.setProperty("localText." + key, encode(conflict.local()));
            properties.setProperty("remoteText." + key, encode(conflict.remote()));
            properties.setProperty("binary." + key, Boolean.toString(conflict.binary()));
            properties.setProperty("localExists." + key, Boolean.toString(conflict.localExists()));
            properties.setProperty("remoteExists." + key, Boolean.toString(conflict.remoteExists()));
            properties.setProperty("localDirectory." + key, Boolean.toString(conflict.localDirectory()));
            properties.setProperty("remoteDirectory." + key, Boolean.toString(conflict.remoteDirectory()));
        }
        properties.setProperty("paths", paths.toString());
        try (var out = Files.newBufferedWriter(stateFile(directory), StandardCharsets.UTF_8)) {
            properties.store(out, "ToyBox pending merge decisions");
        }
        return id;
    }

    static String get(Path directory) {
        Properties properties = read(directory);
        return properties.getProperty("id");
    }

    static boolean belongsToBranch(Path directory, String id, String branch) {
        Properties properties = read(directory);
        return id.equals(properties.getProperty("id")) && branch.equals(properties.getProperty("branch"));
    }

    static Pending load(Path directory, String expected) {
        Properties properties = read(directory);
        if (!expected.equals(properties.getProperty("id"))) {
            return null;
        }
        String paths = properties.getProperty("paths", "");
        List<Conflict> conflicts = new ArrayList<>();
        int index = 0;
        for (String line : paths.split("\\n")) {
            if (!line.isBlank()) {
                String key = Integer.toString(index++);
                conflicts.add(new Conflict(unescape(properties.getProperty("path." + key, unescape(line))),
                        decode(properties.getProperty("localText." + key)),
                        decode(properties.getProperty("remoteText." + key)),
                        Boolean.parseBoolean(properties.getProperty("binary." + key, "false")),
                        Boolean.parseBoolean(properties.getProperty("localExists." + key, "true")),
                        Boolean.parseBoolean(properties.getProperty("remoteExists." + key, "true")),
                        Boolean.parseBoolean(properties.getProperty("localDirectory." + key, "false")),
                        Boolean.parseBoolean(properties.getProperty("remoteDirectory." + key, "false"))));
            }
        }
        return new Pending(properties.getProperty("repository", ""), properties.getProperty("branch", ""),
                properties.getProperty("local", ""), properties.getProperty("remote", ""),
                properties.getProperty("message", ""), conflicts);
    }

    static Map<String, Side> choices(Path directory, String expected) {
        Properties properties = read(directory);
        if (!expected.equals(properties.getProperty("id"))) {
            return Map.of();
        }
        Map<String, Side> choices = new LinkedHashMap<>();
        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith("side.")) {
                choices.put(unescape(name.substring(5)), Side.valueOf(properties.getProperty(name)));
            }
        }
        return choices;
    }

    static void choose(Path directory, String path, Side side) throws IOException {
        Properties properties = read(directory);
        properties.setProperty("side." + escape(path), side.name());
        try (var out = Files.newBufferedWriter(stateFile(directory), StandardCharsets.UTF_8)) {
            properties.store(out, "ToyBox pending merge decisions");
        }
    }

    static void clear(Path directory) {
        try {
            Files.deleteIfExists(stateFile(directory));
        } catch (IOException ignored) {
            // The next pass will overwrite a stale file.
        }
    }

    private static Path stateFile(Path directory) {
        return directory.resolve(".git").resolve(FILE);
    }

    private static Properties read(Path directory) {
        Properties properties = new Properties();
        Path file = stateFile(directory);
        if (Files.isRegularFile(file)) {
            try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(in);
            } catch (IOException ignored) {
                // A broken state file is treated as an absent decision.
            }
        }
        return properties;
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("%", "%25").replace("\n", "%0A").replace("=", "%3D");
    }

    private static String unescape(String value) {
        return value.replace("%3D", "=").replace("%0A", "\n").replace("%25", "%");
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        if (value == null) {
            return "";
        }
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (RuntimeException error) {
            return "";
        }
    }
}
