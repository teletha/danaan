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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OpenCodeSessionsTest {

    @Test
    void resolvesChildSessionTitleToItsDirectory(@TempDir Path root) throws Exception {
        Path database = root.resolve("opencode.db");
        Path project = Files.createDirectories(root.resolve("project"));
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toUri());
                Statement statement = connection.createStatement()) {
            statement.execute("create table session_v2 (id text, directory text, title text, parent_id text, "
                    + "time_archived integer, time_viewed integer, time_updated integer)");
            statement.execute("create table session (id text, directory text, title text, parent_id text, "
                    + "time_archived integer, time_updated integer)");
            try (PreparedStatement insert = connection.prepareStatement(
                    "insert into session_v2 values ('child', ?, 'Implement thing', 'root', null, null, 10)")) {
                insert.setString(1, project.toString().replace('\\', '/'));
                insert.executeUpdate();
            }
        }

        assertEquals(project, OpenCodeSessions.directoryForTitle(database, "Implement thing"));
    }

    @Test
    void ignoresArchivedSessionTitles(@TempDir Path root) throws Exception {
        Path database = root.resolve("opencode.db");
        Path project = Files.createDirectories(root.resolve("project"));
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toUri());
                Statement statement = connection.createStatement()) {
            statement.execute("create table session_v2 (id text, directory text, title text, parent_id text, "
                    + "time_archived integer, time_viewed integer, time_updated integer)");
            statement.execute("create table session (id text, directory text, title text, parent_id text, "
                    + "time_archived integer, time_updated integer)");
            try (PreparedStatement insert = connection.prepareStatement(
                    "insert into session_v2 values ('old', ?, 'Archived thing', null, 5, null, 10)")) {
                insert.setString(1, project.toString().replace('\\', '/'));
                insert.executeUpdate();
            }
        }

        assertEquals(null, OpenCodeSessions.directoryForTitle(database, "Archived thing"));
    }
}
