/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.store;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import psychopath.Directory;
import psychopath.Location;
import psychopath.Locator;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.util.PathUtil;

/**
 * Reads images inside every archive the file manager can browse, through psychopath's archive file
 * system. No entry is extracted to a permanent location: a virtual photo keeps a synthetic path
 * below the archive and all reads of the original bytes go through {@link #read(Photo)}.
 * <p>
 * The identity of an entry is its cleaned name, which keeps the catalog stable even when the
 * archive was created on a machine with a different path separator.
 * </p>
 */
public final class Archives {

    /** The type marker stored for archives. */
    public static final String PSYCHO = "PSYCHO";

    /** Legacy markers which can still appear in an existing catalog. */
    public static final String ZIP = "ZIP";

    /** Legacy 7z marker which can still appear in an existing catalog. */
    public static final String SEVEN_Z = "7Z";

    /** Archive suffixes removed from a container's display name, longest first. */
    private static final List<String> SUFFIXES = List.of(".tar.bz2", ".tar.gz", ".tar.xz", ".tar.lzma", ".tar.z",
            ".zip", ".7z", ".rar", ".jar", ".war", ".apk", ".tar", ".tgz", ".tbz2", ".tbz", ".txz", ".tlz", ".taz",
            ".cab", ".cpio", ".lzh", ".lha");

    /** No single entry may be read into memory beyond this size. */
    private static final long MAX_ENTRY_BYTES = 256L * 1024 * 1024;

    private Archives() {
    }

    /** One image entry of an archive. */
    public record Entry(String name, long size, long modifiedAt) {
    }

    /**
     * Returns the marker for an archive file, or null for any other path.
     *
     * @param path a file
     * @return {@link #PSYCHO}, or null
     */
    public static String type(Path path) {
        return path != null && PathUtil.isArchive(path) ? PSYCHO : null;
    }

    /**
     * Tests whether a path is an archive this application can read.
     *
     * @param path a file
     * @return true when the file manager can browse the format
     */
    public static boolean isArchive(Path path) {
        return type(path) != null;
    }

    /**
     * Returns the name under which a folder path should be shown. An archive is registered as a
     * folder of its own, but the container suffix is a format detail rather than part of the name.
     *
     * @param path a directory or archive file
     * @return the last path element, without the archive extension
     */
    public static String displayName(Path path) {
        String name = PathUtil.folderName(path);
        if (!isArchive(path)) {
            return name;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String suffix : SUFFIXES) {
            if (lower.endsWith(suffix)) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    /**
     * Lists the image entries of an archive. Directories, hidden metadata entries and entries whose
     * name does not carry a supported image extension are skipped.
     *
     * @param archive the archive file
     * @return the image entries, in archive order
     * @throws IOException when the archive cannot be opened
     */
    public static List<Entry> entries(Path archive) throws IOException {
        Directory root = open(archive);
        Path base = root.asJavaPath();
        List<Entry> entries = new ArrayList<>();
        for (Location location : root.descendant().toList()) {
            if (!location.isFile()) {
                continue;
            }
            String name = clean(base.relativize(location.asJavaPath()).toString());
            if (!name.isBlank() && PathUtil.isImage(Path.of(name))) {
                entries.add(new Entry(name, location.size(), location.lastModifiedMilli()));
            }
        }
        return entries;
    }

    /**
     * Reads one entry as bytes. The type marker is kept for callers reading it from the catalog;
     * legacy ZIP/7Z markers use the same psychopath path as new archives.
     *
     * @param archive the archive file
     * @param type the marker stored with the catalog row, ignored for dispatch
     * @param entryName the cleaned entry name
     * @return the uncompressed bytes
     * @throws IOException when the entry is missing, too large or unreadable
     */
    public static byte[] read(Path archive, String type, String entryName) throws IOException {
        Directory root = open(archive);
        Path entry = root.asJavaPath().resolve(entryName);
        if (!Files.isRegularFile(entry)) {
            throw new IOException("アーカイブにエントリがありません: " + entryName);
        }
        return read(Files.size(entry), Files.newInputStream(entry));
    }

    /** Opens any supported archive as a directory, wrapping psychopath failures as IO errors. */
    private static Directory open(Path archive) throws IOException {
        try {
            return Locator.file(archive).asArchiveDirectory();
        } catch (RuntimeException e) {
            throw new IOException("アーカイブを開けませんでした: " + archive.getFileName(), e);
        }
    }

    /**
     * Reads the entry a virtual photo was indexed from.
     *
     * @param photo a photo, possibly an archive entry
     * @return the original bytes
     * @throws IOException when the source cannot be read
     */
    public static byte[] read(Photo photo) throws IOException {
        if (photo == null) {
            throw new IOException("写真がありません");
        }
        if (photo.archived()) {
            return read(Path.of(photo.archivePath()), photo.archiveType(), photo.entryName());
        }
        Path path = photo.path();
        if (path.getFileSystem() != java.nio.file.FileSystems.getDefault()) {
            return read(Files.size(path), Files.newInputStream(path));
        }
        return Files.readAllBytes(path);
    }

    /**
     * Reads a synthetic entry path such as {@code album.zip/folder/image.jpg} when the entry is not
     * in the catalog. The nearest existing ancestor is the archive itself.
     *
     * @param synthetic a path below an archive file
     * @return the uncompressed bytes
     * @throws IOException when no readable archive contains the path
     */
    public static byte[] read(Path synthetic) throws IOException {
        Path archive = synthetic;
        while (archive != null && !Files.exists(archive)) {
            archive = archive.getParent();
        }
        if (archive == null || !isArchive(archive)) {
            throw new IOException("アーカイブが見つかりません: " + synthetic);
        }
        String entryName = archive.relativize(synthetic).toString().replace('\\', '/');
        return read(archive, type(archive), entryName);
    }

    /**
     * Copies a synthetic archive entry into a temporary file so it can be handed to the desktop.
     * The file is marked for deletion on exit.
     *
     * @param synthetic a path below an archive file
     * @return the temporary file
     * @throws IOException when the entry cannot be read
     */
    public static Path materialize(Path synthetic) throws IOException {
        byte[] bytes = read(synthetic);
        String name = synthetic.getFileName() == null ? "file" : synthetic.getFileName().toString();
        Path temporary = Files.createTempFile("danaan-", "-" + name);
        Files.write(temporary, bytes);
        temporary.toFile().deleteOnExit();
        return temporary;
    }

    /**
     * Builds the synthetic path stored for an entry. The path is never opened on the file system;
     * its only jobs are to give the row a stable unique key and a readable name.
     *
     * @param archive the archive file
     * @param entryName the cleaned entry name
     * @return the synthetic path
     */
    public static Path entryPath(Path archive, String entryName) {
        return archive.resolve(clean(entryName).replace('/', java.io.File.separatorChar));
    }

    private static byte[] read(long size, InputStream input) throws IOException {
        try (InputStream stream = input) {
            if (size > MAX_ENTRY_BYTES) {
                throw new IOException("アーカイブ内の画像が大きすぎます");
            }
            byte[] bytes = stream.readNBytes((int) MAX_ENTRY_BYTES + 1);
            if (bytes.length > MAX_ENTRY_BYTES) {
                throw new IOException("アーカイブ内の画像が大きすぎます");
            }
            return bytes;
        }
    }

    /** Turns an archive entry name into a portable, path-traversal-free relative name. */
    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String name = raw.replace('\\', '/');
        List<String> parts = new ArrayList<>();
        for (String part : name.split("/")) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                continue;
            }
            parts.add(part);
        }
        return String.join("/", parts);
    }

    /** Lower-cases the marker so a hand-edited catalog row still resolves. */
    static String normalizedType(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
