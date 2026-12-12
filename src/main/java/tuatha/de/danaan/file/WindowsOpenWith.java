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
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

/**
 * The documented Windows "Open with" dialog.
 * <p>
 * The shell's older {@code OpenAs_RunDLL} entry point is undocumented and no longer reliable on
 * recent Windows, so the supported {@code SHOpenWithDialog} function is used instead. The dialog is
 * modal and blocks until the user picks an application or cancels; callers must not invoke it on
 * the event dispatch thread.
 * </p>
 */
final class WindowsOpenWith {

    /** {@code OAIF_EXEC}: launch the file with the selected application. */
    private static final int OAIF_EXEC = 0x4;

    /** {@code COINIT_APARTMENTTHREADED}, the apartment the shell dialog expects. */
    private static final int COINIT_APARTMENTTHREADED = 0x2;

    /** {@code typedef struct _OPENASINFO { LPCWSTR; LPCWSTR; OPENASINFO_FLAGS; } OPENASINFO;} */
    private static final MemoryLayout INFO_LAYOUT = MemoryLayout.structLayout(
            ADDRESS.withName("pcszFile"), ADDRESS.withName("pcszClass"), JAVA_INT.withName("oaifInFlags"));

    private static final long FILE_OFFSET = offset("pcszFile");

    private static final long CLASS_OFFSET = offset("pcszClass");

    private static final long FLAGS_OFFSET = offset("oaifInFlags");

    private record Native(MethodHandle dialog, MethodHandle initialize, MethodHandle uninitialize) {
    }

    private static volatile Native nativeApi;

    private static volatile Throwable failure;

    private WindowsOpenWith() {
    }

    /** Whether this platform has the shell dialog. */
    static boolean supported() {
        return WindowsNative.supported();
    }

    /**
     * Shows the dialog for one file and launches the chosen application.
     *
     * @param file an existing file
     * @throws Throwable when the dialog cannot be shown or fails
     */
    static void open(Path file) throws Throwable {
        Native api = binding();
        // A plain Java thread has no COM apartment; the shell dialog needs one.
        int initialized = (int) api.initialize().invokeExact(MemorySegment.NULL, COINIT_APARTMENTTHREADED);
        try {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment info = arena.allocate(INFO_LAYOUT);
                info.set(ADDRESS, FILE_OFFSET, WindowsNative.wideString(arena, file.toString()));
                info.set(ADDRESS, CLASS_OFFSET, MemorySegment.NULL);
                info.set(JAVA_INT, FLAGS_OFFSET, OAIF_EXEC);
                int result = (int) api.dialog().invokeExact(MemorySegment.NULL, info);
                if (result < 0) {
                    throw new IOException("SHOpenWithDialog failed: 0x" + Integer.toHexString(result));
                }
            }
        } finally {
            // S_OK and S_FALSE both own an initialization; RPC_E_CHANGED_MODE does not.
            if (initialized >= 0) {
                api.uninitialize().invokeExact();
            }
        }
    }

    private static long offset(String name) {
        return INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement(name));
    }

    private static Native binding() throws Throwable {
        Native current = nativeApi;
        if (current != null) {
            return current;
        }
        synchronized (WindowsOpenWith.class) {
            if (nativeApi != null) {
                return nativeApi;
            }
            if (failure != null) {
                throw failure;
            }
            try {
                Linker linker = Linker.nativeLinker();
                SymbolLookup shell = SymbolLookup.libraryLookup("shell32.dll", Arena.global());
                SymbolLookup ole = SymbolLookup.libraryLookup("ole32.dll", Arena.global());
                return nativeApi = new Native(
                        linker.downcallHandle(shell.findOrThrow("SHOpenWithDialog"),
                                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)),
                        linker.downcallHandle(ole.findOrThrow("CoInitializeEx"),
                                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT)),
                        linker.downcallHandle(ole.findOrThrow("CoUninitialize"), FunctionDescriptor.ofVoid()));
            } catch (Throwable e) {
                failure = e;
                throw e;
            }
        }
    }
}
