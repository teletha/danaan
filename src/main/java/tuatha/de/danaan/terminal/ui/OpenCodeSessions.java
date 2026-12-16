/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds the opencode session which was last shown in a directory. opencode keeps this in its own
 * SQLite store; reading it read-only lets a restored console tab reopen the exact conversation.
 */
final class OpenCodeSessions {

    private OpenCodeSessions() {
    }

    /** The most recently viewed root session for the directory, or null when none is known. */
    static String latest(Path directory) {
        Path database = database();
        if (database == null || directory == null) {
            return null;
        }
        String path = directory.toAbsolutePath().normalize().toString().replace('\\', '/');
        try (Connection connection = connect(database)) {
            String id = query(connection, "session_v2", path, true);
            return id != null ? id : query(connection, "session", path, false);
        } catch (Exception e) {
            // No opencode store, a schema this version does not know, or a locked database.
            return null;
        }
    }

    /** Opens the store read-only; the short busy timeout rides out a concurrent write by opencode. */
    private static Connection connect(Path database) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + database.toUri() + "?mode=ro&busy_timeout=1500");
    }

    private static String query(Connection connection, String table, String path, boolean viewed) {
        String sql = "select id from " + table
                + " where lower(replace(directory, '\\', '/')) = lower(?)"
                + " and parent_id is null and time_archived is null"
                + " order by " + (viewed ? "coalesce(time_viewed, time_updated)" : "time_updated")
                + " desc limit 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, path);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The directory of the most recently viewed session with the given title. Notifications carry
     * the session title, which is the only link back to the tab when opencode broadcasts a
     * completion to several terminals.
     */
    static Path directoryForTitle(String title) {
        return directoryForTitle(database(), title);
    }

    /** Reads the given database, or returns null when nothing matches the title. */
    static Path directoryForTitle(Path database, String title) {
        if (database == null || title == null || title.isBlank()) {
            return null;
        }
        try (Connection connection = connect(database)) {
            Path directory = directoryForTitle(connection, "session_v2", title, true);
            return directory != null ? directory : directoryForTitle(connection, "session", title, false);
        } catch (Exception e) {
            return null;
        }
    }

    private static Path directoryForTitle(Connection connection, String table, String title, boolean viewed) {
        Path exact = queryDirectory(connection, table, "title = ?", title, viewed);
        if (exact != null) {
            return exact;
        }
        // The notification title is truncated to 80 characters by the TUI.
        String escaped = title.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return queryDirectory(connection, table, "title like ? escape '\\'", escaped + "%", viewed);
    }

    private static Path queryDirectory(Connection connection, String table, String condition, String value,
            boolean viewed) {
        // Child sessions (tasks and subagents) share their conversation's folder, and their own
        // completion notifications carry their own titles, so any session may identify the tab.
        String sql = "select directory from " + table
                + " where " + condition + " and time_archived is null"
                + " order by " + (viewed ? "coalesce(time_viewed, time_updated)" : "time_updated")
                + " desc limit 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Path.of(result.getString(1)) : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the session still exists, so a stale saved id is not recreated as an empty session. */
    static boolean exists(String id) {
        Path database = database();
        if (database == null || id == null || id.isBlank()) {
            return false;
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toUri() + "?mode=ro")) {
            return exists(connection, "session_v2", id) || exists(connection, "session", id);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean exists(Connection connection, String table, String id) {
        try (PreparedStatement statement = connection.prepareStatement("select 1 from " + table + " where id = ?")) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static Path database() {
        List<Path> candidates = new ArrayList<>();
        String xdg = System.getenv("XDG_DATA_HOME");
        if (xdg != null && !xdg.isBlank()) {
            candidates.add(Path.of(xdg, "opencode", "opencode.db"));
        }
        candidates.add(Path.of(System.getProperty("user.home"), ".local", "share", "opencode", "opencode.db"));
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) {
            candidates.add(Path.of(local, "opencode", "opencode.db"));
        }
        String roaming = System.getenv("APPDATA");
        if (roaming != null && !roaming.isBlank()) {
            candidates.add(Path.of(roaming, "opencode", "opencode.db"));
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }
}
