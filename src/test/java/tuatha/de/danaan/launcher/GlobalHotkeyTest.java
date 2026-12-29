/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import com.sun.jna.platform.win32.WinUser;

@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
class GlobalHotkeyTest {

    @Test
    void aTakenShortcutKeepsThePreviousRegistrationIncludingAtStartup() throws Exception {
        int modifiers = WinUser.MOD_CONTROL | WinUser.MOD_ALT | WinUser.MOD_SHIFT;
        GlobalHotkey.Binding original = new GlobalHotkey.Binding(modifiers, 0x87); // F24
        GlobalHotkey.Binding taken = new GlobalHotkey.Binding(modifiers, 0x86); // F23
        var blockerStatus = new LinkedBlockingQueue<Boolean>();
        var clientStatus = new LinkedBlockingQueue<Boolean>();

        try (GlobalHotkey blocker = new GlobalHotkey(() -> {}, blockerStatus::add, null, taken, null)) {
            assumeTrue(Boolean.TRUE.equals(blockerStatus.poll(5, TimeUnit.SECONDS)), "Cannot reserve the test shortcut");
            try (GlobalHotkey client = new GlobalHotkey(() -> {}, clientStatus::add, null, original, null)) {
                assumeTrue(Boolean.TRUE.equals(clientStatus.poll(5, TimeUnit.SECONDS)), "Cannot reserve the original test shortcut");
                client.bind(taken);
                assertEquals(Boolean.FALSE, clientStatus.poll(5, TimeUnit.SECONDS));
                assertRegistered(original);
                client.bind(null);
                assertEquals(Boolean.TRUE, clientStatus.poll(5, TimeUnit.SECONDS));
            }
            try (GlobalHotkey restarted = new GlobalHotkey(() -> {}, clientStatus::add, null, taken, original)) {
                assertEquals(Boolean.FALSE, clientStatus.poll(5, TimeUnit.SECONDS));
                assertRegistered(original);
            }
        }
    }

    private static void assertRegistered(GlobalHotkey.Binding binding) throws InterruptedException {
        var status = new LinkedBlockingQueue<Boolean>();
        try (GlobalHotkey probe = new GlobalHotkey(() -> {}, status::add, null, binding, null)) {
            assertEquals(Boolean.FALSE, status.poll(5, TimeUnit.SECONDS));
        }
    }
}
