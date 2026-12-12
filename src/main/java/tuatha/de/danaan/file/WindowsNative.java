/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static java.lang.foreign.ValueLayout.JAVA_CHAR;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Locale;

/** Shared Win32 plumbing for the file manager. */
final class WindowsNative {

    private WindowsNative() {
    }

    /** Whether the process is running on Windows. */
    static boolean supported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    /** Preserves the exact spelling of an absolute Windows path, including trailing spaces. */
    static String extendedPath(String absolute) {
        if (absolute.startsWith("\\\\?\\") || absolute.startsWith("\\\\.\\")) {
            return absolute;
        }
        return absolute.startsWith("\\\\") ? "\\\\?\\UNC\\" + absolute.substring(2) : "\\\\?\\" + absolute;
    }

    /** Allocates a NUL-terminated UTF-16 string, the format Win32 expects for {@code LPCWSTR}. */
    static MemorySegment wideString(Arena arena, String text) {
        MemorySegment string = arena.allocate((long) (text.length() + 1) * Character.BYTES, 2);
        for (int i = 0; i < text.length(); i++) {
            string.set(JAVA_CHAR, (long) i * Character.BYTES, text.charAt(i));
        }
        string.set(JAVA_CHAR, (long) text.length() * Character.BYTES, (char) 0);
        return string;
    }
}
