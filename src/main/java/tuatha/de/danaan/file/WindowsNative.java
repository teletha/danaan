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

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Locale;

/** Shared Win32 plumbing for the file manager. */
final class WindowsNative {

    /** {@code DRIVE_REMOTE}: a mapped network drive or an UNC path. */
    private static final int DRIVE_REMOTE = 4;

    private static final MethodHandle driveType = bind();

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

    /**
     * Binds {@code GetDriveTypeW} once. The lookup is skipped off Windows, where the caller falls
     * back to the literal UNC test.
     */
    private static MethodHandle bind() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return null;
        }
        try {
            SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
            return Linker.nativeLinker().downcallHandle(kernel32.find("GetDriveTypeW").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS));
        } catch (Throwable e) {
            return null;
        }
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

    /**
     * Whether the path lives on a mapped or UNC network location, which decides how aggressively a
     * transfer is parallelized. Non-Windows platforms fall back to the literal UNC prefix.
     */
    static boolean isRemote(Path path) {
        if (path == null) {
            return false;
        }
        String text = path.toAbsolutePath().toString();
        if (text.startsWith("\\\\")) {
            return true;
        }
        if (!supported() || driveType == null || text.length() < 2 || text.charAt(1) != ':') {
            return false;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment root = wideString(arena, text.substring(0, 2) + "\\");
            return (int) driveType.invokeExact(root) == DRIVE_REMOTE;
        } catch (Throwable e) {
            // Without the binding (or on a stub drive) the UNC check above is the best answer.
            return false;
        }
    }
}
