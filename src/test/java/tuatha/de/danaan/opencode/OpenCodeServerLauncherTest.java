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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class OpenCodeServerLauncherTest {

    @Test
    void buildsServiceStartCommandAfterConfiguredFixedArguments() {
        List<String> command = OpenCodeServerLauncher.command("my-opencode --print-logs");
        assertEquals("my-opencode", command.get(0));
        assertEquals("--print-logs", command.get(1));
        assertEquals(List.of("service", "start"), command.subList(command.size() - 2, command.size()));
    }

    @Test
    void buildsUpgradeCommandAfterConfiguredFixedArguments() {
        List<String> command = OpenCodeServerLauncher.command("my-opencode --print-logs", "upgrade", "2.8.0");
        assertEquals("my-opencode", command.get(0));
        assertEquals("--print-logs", command.get(1));
        assertEquals(List.of("upgrade", "2.8.0"), command.subList(command.size() - 2, command.size()));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void reportsSuccessfulStart(@TempDir Path folder) throws Exception {
        Path script = folder.resolve("fake-opencode.cmd");
        Files.writeString(script, "@echo off\r\necho started from fake\r\nexit /b 0\r\n");
        OpenCodeServerLauncher.Result result = OpenCodeServerLauncher.start(script.toString());
        assertTrue(result.success(), result.detail());
        assertTrue(result.detail().contains("started from fake"), result.detail());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void reportsFailureOutput(@TempDir Path folder) throws Exception {
        Path script = folder.resolve("fake-opencode-fail.cmd");
        Files.writeString(script, "@echo off\r\necho boom\r\nexit /b 3\r\n");
        OpenCodeServerLauncher.Result result = OpenCodeServerLauncher.start(script.toString());
        assertFalse(result.success());
        assertTrue(result.detail().contains("boom"), result.detail());
    }
}
