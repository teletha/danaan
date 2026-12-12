/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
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
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;

import laevatain.task.TaskContext;

/** Deletes Win32 paths that would resolve to the wrong entry if normalized by Windows. */
final class WindowsExactDeletion {

    private static final int FILE_NOT_FOUND = 2;
    private static final int PATH_NOT_FOUND = 3;
    private static final int ACCESS_DENIED = 5;
    private static final int INVALID_ATTRIBUTES = -1;
    private static final int READ_ONLY = 0x1;
    private static final int DIRECTORY = 0x10;
    private static final int NORMAL = 0x80;
    private static final int REPARSE_POINT = 0x400;

    static boolean required(Path path) {
        if (!WindowsNative.supported() || path.getFileSystem() != FileSystems.getDefault()) {
            return false;
        }
        for (Path component : path) {
            String name = component.toString();
            if (name.endsWith(" ") || (name.endsWith(".") && !name.equals(".") && !name.equals(".."))) {
                return true;
            }
        }
        return false;
    }

    static void delete(Path path, TaskContext context) throws IOException {
        String literal = WindowsNative.extendedPath(path.toAbsolutePath().normalize().toString());
        try {
            deleteTree(literal, context);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (IOException | CancellationException error) {
            throw error;
        } catch (RuntimeException | LinkageError error) {
            throw new IOException("Cannot delete the exact Windows path: " + literal, error);
        } catch (Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IOException("Cannot delete the exact Windows path: " + literal, error);
        }
    }

    private static void deleteTree(String literal, TaskContext context) throws Throwable {
        context.checkCancelled();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment name = WindowsNative.wideString(arena, literal);
            MemorySegment state = arena.allocate(Native.STATE);
            int attributes = (int) Native.GET_ATTRIBUTES.invokeExact(state, name);
            if (attributes == INVALID_ATTRIBUTES) {
                checkError(literal, Native.error(state));
                return;
            }

            boolean folder = (attributes & DIRECTORY) != 0;
            boolean link = (attributes & REPARSE_POINT) != 0;
            if (folder && !link) {
                for (WindowsDirectory.Item child : WindowsDirectory.listLiteral(literal)) {
                    deleteTree(literal + "\\" + child.name(), context);
                }
            }

            context.checkCancelled();
            MethodHandle remove = folder ? Native.REMOVE_DIRECTORY : Native.DELETE_FILE;
            if ((int) remove.invokeExact(state, name) != 0) {
                return;
            }
            int error = Native.error(state);
            if (error == ACCESS_DENIED && !folder && !link && (attributes & READ_ONLY) != 0) {
                deleteReadOnly(literal, state, name, attributes);
            } else {
                checkError(literal, error);
            }
        }
    }

    private static void deleteReadOnly(String literal, MemorySegment state, MemorySegment name, int attributes) throws Throwable {
        int writable = attributes & ~READ_ONLY;
        if ((int) Native.SET_ATTRIBUTES.invokeExact(state, name, writable == 0 ? NORMAL : writable) == 0) {
            checkError(literal, Native.error(state));
            return;
        }
        if ((int) Native.DELETE_FILE.invokeExact(state, name) != 0) {
            return;
        }
        int error = Native.error(state);
        int restored = (int) Native.SET_ATTRIBUTES.invokeExact(state, name, attributes);
        try {
            checkError(literal, error);
        } catch (IOException failure) {
            if (restored == 0) {
                failure.addSuppressed(new IOException("Could not restore Windows file attributes: " + literal));
            }
            throw failure;
        }
    }

    private static void checkError(String literal, int error) throws IOException {
        if (error != FILE_NOT_FOUND && error != PATH_NOT_FOUND) {
            throw new IOException("Windows error " + error + ": " + literal);
        }
    }

    private static final class Native {
        private static final SymbolLookup KERNEL = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
        private static final Linker LINKER = Linker.nativeLinker();
        private static final Linker.Option CAPTURE = Linker.Option.captureCallState("GetLastError");
        private static final MemoryLayout STATE = Linker.Option.captureStateLayout();
        private static final long LAST_ERROR = STATE.byteOffset(groupElement("GetLastError"));
        private static final FunctionDescriptor PATH_FUNCTION = FunctionDescriptor.of(JAVA_INT, ADDRESS);

        private static final MethodHandle GET_ATTRIBUTES = bind("GetFileAttributesW", PATH_FUNCTION);
        private static final MethodHandle DELETE_FILE = bind("DeleteFileW", PATH_FUNCTION);
        private static final MethodHandle REMOVE_DIRECTORY = bind("RemoveDirectoryW", PATH_FUNCTION);
        private static final MethodHandle SET_ATTRIBUTES = bind("SetFileAttributesW", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));

        private static MethodHandle bind(String name, FunctionDescriptor type) {
            return LINKER.downcallHandle(KERNEL.findOrThrow(name), type, CAPTURE);
        }

        private static int error(MemorySegment state) {
            return state.get(JAVA_INT, LAST_ERROR);
        }
    }
}
