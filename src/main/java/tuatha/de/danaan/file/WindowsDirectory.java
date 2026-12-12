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

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Batches a Windows directory's names and attributes in the same Win32 search. */
public final class WindowsDirectory {

    private static final int MAX_PATH = 260;
    private static final int FIND_EX_INFO_BASIC = 1;
    private static final int FIND_EX_SEARCH_NAME_MATCH = 0;
    private static final int FIND_FIRST_EX_LARGE_FETCH = 2;

    private static final int ERROR_FILE_NOT_FOUND = 2;
    private static final int ERROR_NO_MORE_FILES = 18;
    private static final int ERROR_NOT_SUPPORTED = 50;
    private static final int ERROR_INVALID_PARAMETER = 87;

    private static final int FILE_ATTRIBUTE_HIDDEN = 0x2;
    private static final int FILE_ATTRIBUTE_DIRECTORY = 0x10;
    private static final int FILE_ATTRIBUTE_DEVICE = 0x40;
    private static final int FILE_ATTRIBUTE_REPARSE_POINT = 0x400;
    private static final int IO_REPARSE_TAG_SYMLINK = 0xA000000C;

    private static final long EPOCH_IN_FILETIME_TICKS = 116_444_736_000_000_000L;

    private static final MemoryLayout FILE_TIME = MemoryLayout.structLayout(JAVA_INT.withName("low"), JAVA_INT.withName("high"));

    private static final MemoryLayout FILE_NAME = MemoryLayout.sequenceLayout(MAX_PATH, JAVA_CHAR);

    private static final MemoryLayout FIND_DATA = MemoryLayout.structLayout(
            JAVA_INT.withName("attributes"),
            FILE_TIME.withName("creationTime"),
            FILE_TIME.withName("lastAccessTime"),
            FILE_TIME.withName("lastWriteTime"),
            JAVA_INT.withName("sizeHigh"),
            JAVA_INT.withName("sizeLow"),
            JAVA_INT.withName("reparseTag"),
            MemoryLayout.paddingLayout(Integer.BYTES),
            FILE_NAME.withName("fileName"),
            MemoryLayout.sequenceLayout(14, JAVA_CHAR));

    private static final long ATTRIBUTES = FIND_DATA.byteOffset(groupElement("attributes"));
    private static final long CREATED = FIND_DATA.byteOffset(groupElement("creationTime"));
    private static final long ACCESSED = FIND_DATA.byteOffset(groupElement("lastAccessTime"));
    private static final long WRITTEN = FIND_DATA.byteOffset(groupElement("lastWriteTime"));
    private static final long SIZE_HIGH = FIND_DATA.byteOffset(groupElement("sizeHigh"));
    private static final long SIZE_LOW = FIND_DATA.byteOffset(groupElement("sizeLow"));
    private static final long NAME = FIND_DATA.byteOffset(groupElement("fileName"));
    private static final long REPARSE_TAG = FIND_DATA.byteOffset(groupElement("reparseTag"));

    private static final Bindings BINDINGS = WindowsNative.supported() ? Bindings.load() : null;

    /** Attributes of the directory entry itself. Read its target explicitly when following links. */
    public record Item(String name, int attributes, int reparseTag, long size, long created, long accessed,
            long written) implements BasicFileAttributes {

        @Override
        public boolean isDirectory() {
            return (attributes & FILE_ATTRIBUTE_DIRECTORY) != 0 && !reparsePoint();
        }

        public boolean hidden() {
            return (attributes & FILE_ATTRIBUTE_HIDDEN) != 0;
        }

        public boolean reparsePoint() {
            return (attributes & FILE_ATTRIBUTE_REPARSE_POINT) != 0;
        }

        @Override
        public boolean isSymbolicLink() {
            return reparsePoint() && reparseTag == IO_REPARSE_TAG_SYMLINK;
        }

        @Override
        public boolean isOther() {
            return !isSymbolicLink() && (attributes & (FILE_ATTRIBUTE_DEVICE | FILE_ATTRIBUTE_REPARSE_POINT)) != 0;
        }

        @Override
        public boolean isRegularFile() {
            return (attributes & (FILE_ATTRIBUTE_DIRECTORY | FILE_ATTRIBUTE_DEVICE | FILE_ATTRIBUTE_REPARSE_POINT)) == 0;
        }

        public long modified() {
            return (written - EPOCH_IN_FILETIME_TICKS) / 10_000;
        }

        @Override
        public FileTime lastModifiedTime() {
            return fileTime(written);
        }

        @Override
        public FileTime lastAccessTime() {
            return fileTime(accessed);
        }

        @Override
        public FileTime creationTime() {
            return fileTime(created);
        }

        @Override
        public Object fileKey() {
            return null;
        }
    }

    private WindowsDirectory() {
    }

    /** Returns null when the path must be listed using NIO. */
    public static List<Item> list(Path directory) throws IOException, InterruptedException {
        if (BINDINGS == null || directory.getFileSystem() != FileSystems.getDefault()) {
            return null;
        }
        return list(directory.toAbsolutePath().normalize().toString());
    }

    /** Lists an already extended Windows path, without parsing its possibly irregular name. */
    static List<Item> listLiteral(String directory) throws IOException, InterruptedException {
        if (BINDINGS == null) {
            throw new IOException("Windows directory listing is unavailable: " + directory);
        }
        return list(directory);
    }

    private static List<Item> list(String directory) throws IOException, InterruptedException {
        checkInterrupted();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pattern = WindowsNative.wideString(arena, searchPattern(directory));
            MemorySegment data = arena.allocate(FIND_DATA);
            MemorySegment state = arena.allocate(BINDINGS.state());
            MemorySegment cursor = findFirst(state, pattern, data, FIND_FIRST_EX_LARGE_FETCH);
            if (invalidHandle(cursor)) {
                int error = BINDINGS.error(state);
                if (error == ERROR_NOT_SUPPORTED || error == ERROR_INVALID_PARAMETER) {
                    cursor = findFirst(state, pattern, data, 0);
                    error = BINDINGS.error(state);
                }
                if (invalidHandle(cursor)) {
                    if (error == ERROR_FILE_NOT_FOUND) {
                        return List.of();
                    }
                    throw failure("FindFirstFileExW", directory, error);
                }
            }
            try {
                List<Item> items = new ArrayList<>();
                MemorySegment nameBuffer = data.asSlice(NAME, FILE_NAME.byteSize());
                do {
                    checkInterrupted();
                    String name = nameBuffer.getString(0, StandardCharsets.UTF_16LE);
                    if (!name.equals(".") && !name.equals("..")) {
                        items.add(new Item(name, data.get(JAVA_INT, ATTRIBUTES), data.get(JAVA_INT, REPARSE_TAG),
                                readLong(data, SIZE_HIGH, SIZE_LOW), readFileTime(data, CREATED), readFileTime(data, ACCESSED),
                                readFileTime(data, WRITTEN)));
                    }
                } while ((int) BINDINGS.next().invokeExact(state, cursor, data) != 0);
                checkInterrupted();
                int error = BINDINGS.error(state);
                if (error != ERROR_NO_MORE_FILES) {
                    throw failure("FindNextFileW", directory, error);
                }
                return items;
            } finally {
                BINDINGS.close().invoke(cursor);
            }
        } catch (IOException | InterruptedException e) {
            throw e;
        } catch (RuntimeException | LinkageError e) {
            throw new IOException("Cannot list Windows directory: " + directory, e);
        } catch (Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException("Cannot list Windows directory: " + directory, e);
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    private static long readFileTime(MemorySegment data, long offset) {
        return readLong(data, offset + Integer.BYTES, offset);
    }

    private static FileTime fileTime(long ticks) {
        try {
            long nanos = Math.multiplyExact(Math.subtractExact(ticks, EPOCH_IN_FILETIME_TICKS), 100);
            return FileTime.from(nanos, TimeUnit.NANOSECONDS);
        } catch (ArithmeticException overflow) {
            return FileTime.from(ticks / 10 - EPOCH_IN_FILETIME_TICKS / 10, TimeUnit.MICROSECONDS);
        }
    }

    private static String searchPattern(String path) {
        String pattern = path + (path.endsWith("\\") ? "*" : "\\*");
        return pattern.length() < MAX_PATH ? pattern : WindowsNative.extendedPath(pattern);
    }

    private static MemorySegment findFirst(MemorySegment state, MemorySegment pattern, MemorySegment data, int flags) throws Throwable {
        return (MemorySegment) BINDINGS.first().invokeExact(state, pattern, FIND_EX_INFO_BASIC, data,
                FIND_EX_SEARCH_NAME_MATCH, MemorySegment.NULL, flags);
    }

    private static boolean invalidHandle(MemorySegment handle) {
        return handle.address() == -1L;
    }

    private static long readLong(MemorySegment data, long high, long low) {
        return ((long) data.get(JAVA_INT, high) << 32) | Integer.toUnsignedLong(data.get(JAVA_INT, low));
    }

    private static IOException failure(String operation, String directory, int error) {
        return new IOException(operation + " failed (" + error + "): " + directory);
    }

    private record Bindings(MethodHandle first, MethodHandle next, MethodHandle close, MemoryLayout state, long lastError) {
        static Bindings load() {
            try {
                Linker linker = Linker.nativeLinker();
                SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
                Linker.Option capture = Linker.Option.captureCallState("GetLastError");
                MemoryLayout state = Linker.Option.captureStateLayout();
                return new Bindings(
                        linker.downcallHandle(kernel.findOrThrow("FindFirstFileExW"),
                                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT), capture),
                        linker.downcallHandle(kernel.findOrThrow("FindNextFileW"),
                                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), capture),
                        linker.downcallHandle(kernel.findOrThrow("FindClose"), FunctionDescriptor.of(JAVA_INT, ADDRESS)),
                        state, state.byteOffset(groupElement("GetLastError")));
            } catch (RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        int error(MemorySegment captured) {
            return captured.get(JAVA_INT, lastError);
        }
    }
}
