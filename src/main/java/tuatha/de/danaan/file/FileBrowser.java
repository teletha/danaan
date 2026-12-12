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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.DirectoryStream;
import java.nio.file.FileStore;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileSystemView;

import psychopath.Location;
import psychopath.Locator;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.util.PathUtil;

/** Lists a directory lazily with psychopath and delivers the result on the EDT. */
public final class FileBrowser {

    /** One row of the file list. Home entries carry a section and drive capacities. */
    public record Entry(Path path, String name, boolean directory, boolean archive, long size, long modified,
            String extension, String section, long free, long total, boolean hidden) {

        public Entry(Path path, String name, boolean directory, boolean archive, long size, long modified, String extension) {
            this(path, name, directory, archive, size, modified, extension, "", 0, 0, false);
        }

        public Entry(Path path, String name, boolean directory, boolean archive, long size, long modified,
                String extension, String section, long free, long total) {
            this(path, name, directory, archive, size, modified, extension, section, free, total, false);
        }
    }

    private static final Pattern NETWORK_LINE = Pattern.compile("^\\s*\\S+\\s+([A-Za-z]:)\\s+(\\\\\\\\[^\\s]+)");

    /** One key per mapped drive under {@code HKCU\Network}. */
    private static final Pattern NETWORK_KEY = Pattern.compile("^HKEY_CURRENT_USER\\\\Network\\\\([A-Za-z])$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern NETWORK_REMOTE = Pattern.compile("^\\s*RemotePath\\s+REG_SZ\\s+(.+)$");

    /** A persisted drive mapping, readable even from a process which cannot see the connection. */
    private record MappedDrive(char letter, Path remote) {
    }

    public record ArchiveLocation(Path file, Path root) {

        public String entryPath(Path path) {
            return root.relativize(path).toString().replace('\\', '/');
        }
    }

    /** The archive containing this path, or null for an ordinary path. */
    public static ArchiveLocation archiveLocation(Path path) {
        Path root = path.getRoot();
        if (root == null || root.getFileSystem().equals(FileSystems.getDefault())) {
            return null;
        }
        Location source = Locator.directory(root).upper();
        return source instanceof psychopath.File ? new ArchiveLocation(source.asJavaPath(), root) : null;
    }

    /** One step up in the UI, retaining the row to select in the destination. */
    public record Up(Path directory, Path previous) {
    }

    public static Up up(Path path) {
        Location previous = Locator.directory(path);
        Location upper = previous.upper();
        if (upper instanceof psychopath.File) {
            // The source file represents the archive root in tab history. Don't show it twice.
            previous = upper;
            upper = upper.upper();
        }
        if (upper == null) {
            return null;
        }
        Path parent = upper.asJavaPath();
        if (parent.equals(parent.getRoot()) && upper.upper() instanceof psychopath.File source) {
            parent = source.asJavaPath();
        }
        return new Up(parent, previous.asJavaPath());
    }

    /** Resolves a saved entry in a newly opened archive; the archive file represents its root. */
    static Path restoreArchive(Path archive, String entryPath) throws IOException {
        if (entryPath.isBlank()) {
            return archive;
        }
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path entry = root.resolve(entryPath.replace('\\', '/')).normalize();
        if (!entry.startsWith(root) || !Files.exists(entry)) {
            try (var mount = root.getFileSystem()) {
                throw new IOException("Archive entry not found: " + entryPath);
            }
        }
        return entry;
    }

    /** Stable, mount-independent identity for display and selection, not a filesystem path. */
    public static String displayPath(Path path) {
        ArchiveLocation archive = archiveLocation(path);
        if (archive == null) {
            return path.toString();
        }
        String source = displayPath(archive.file());
        String entry = archive.entryPath(path);
        return entry.isEmpty() ? source : source + "/" + entry;
    }

    public interface Callback {
        void done(List<Entry> entries, Exception error);
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-file-browser");
        thread.setDaemon(true);
        return thread;
    });

    /** Parallel attribute reads for NIO listings and Windows reparse points. */
    private static final ExecutorService ATTRIBUTES = Executors.newFixedThreadPool(
            Math.max(4, Math.min(16, Runtime.getRuntime().availableProcessors() * 4)), runnable -> {
        Thread thread = new Thread(runnable, "danaan-file-attributes");
        thread.setDaemon(true);
        return thread;
    });

    public void list(Path directory, Callback callback) {
        worker.execute(() -> {
            List<Entry> entries = new ArrayList<>();
            Exception failure = null;
            try {
                if (archiveLocation(directory) != null && Files.isDirectory(directory)) {
                    entries.addAll(Locator.directory(directory).children().map(FileBrowser::toEntry).toList());
                } else if (Files.isDirectory(directory)) {
                    entries.addAll(listDirectory(directory));
                } else if (Files.isRegularFile(directory) && PathUtil.isArchive(directory)) {
                    entries.addAll(Locator.file(directory).asArchiveDirectory().children().map(FileBrowser::toEntry).toList());
                }
                if (FileSettings.hideHidden()) {
                    entries.removeIf(FileBrowser::hidden);
                }
                entries.sort(Comparator.comparing(Entry::directory).reversed()
                        .thenComparing(entry -> entry.name().toLowerCase(java.util.Locale.ROOT)));
            } catch (Exception e) {
                failure = e;
            }
            List<Entry> result = entries;
            Exception error = failure;
            SwingUtilities.invokeLater(() -> callback.done(result, error));
        });
    }

    /** Lists drives and mapped network locations for the virtual home, off the EDT. */
    public void listHome(Callback callback) {
        worker.execute(() -> {
            List<Entry> result = new ArrayList<>();
            Exception failure = null;
            try {
                List<Entry> drives = new ArrayList<>();
                Set<String> roots = new HashSet<>();
                FileSystemView view = FileSystemView.getFileSystemView();
                for (Path root : FileSystems.getDefault().getRootDirectories()) {
                    if (!roots.add(root.toString().toUpperCase(Locale.ROOT))) {
                        continue;
                    }
                    String name = view.getSystemDisplayName(root.toFile());
                    if (name == null || name.isBlank()) {
                        name = root.toString();
                    }
                    long total = 0;
                    long free = 0;
                    try {
                        FileStore store = Files.getFileStore(root);
                        total = store.getTotalSpace();
                        free = store.getUsableSpace();
                    } catch (IOException ignored) {
                        // Some roots do not expose capacity; the tile still navigates.
                    }
                    drives.add(new Entry(root, name, true, false, total, 0, "", "ドライブ", free, total));
                }
                // An elevated process cannot see the network drives mapped in the user's normal
                // session. The persisted mappings are still in the registry, so add the ones the
                // root scan missed and browse them through their UNC path.
                drives.addAll(registryDrives(roots));
                drives.sort(Comparator.comparingInt(FileBrowser::driveOrder)
                        .thenComparing(entry -> entry.name(), String.CASE_INSENSITIVE_ORDER));
                result.addAll(drives);
                List<Entry> network = networkLocations();
                network.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
                result.addAll(network);
            } catch (Exception e) {
                failure = e;
            }
            List<Entry> found = result;
            Exception error = failure;
            SwingUtilities.invokeLater(() -> callback.done(found, error));
        });
    }

    /** Drive letters sort in Explorer order; registry-only entries keep the letter in the name. */
    private static int driveOrder(Entry entry) {
        String path = entry.path().toString();
        if (path.length() >= 2 && path.charAt(1) == ':') {
            return Character.toUpperCase(path.charAt(0));
        }
        String name = entry.name();
        if (name.length() >= 2 && name.charAt(1) == ':') {
            return Character.toUpperCase(name.charAt(0));
        }
        return Integer.MAX_VALUE;
    }

    /** Mapped network drives on Windows; other systems have no equivalent shell location. */
    private static List<Entry> networkLocations() {
        List<Entry> result = new ArrayList<>();
        if (!isWindows()) {
            return result;
        }
        Process process = null;
        try {
            process = new ProcessBuilder("net", "use").redirectErrorStream(true).start();
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                return result;
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                for (String line; (line = reader.readLine()) != null;) {
                    Matcher matcher = NETWORK_LINE.matcher(line);
                    if (matcher.find()) {
                        Path path = Path.of(matcher.group(1) + "\\");
                        result.add(new Entry(path, matcher.group(2).trim(), true, false, 0, 0, "", "ネットワーク", 0, 0));
                    }
                }
            }
        } catch (Exception ignored) {
            // No mapped drives, or net.exe is unavailable: the section simply stays empty.
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return result;
    }

    /** Persisted drive mappings which the current process could not enumerate as a root. */
    private static List<Entry> registryDrives(Set<String> roots) {
        List<Entry> result = new ArrayList<>();
        if (!isWindows()) {
            return result;
        }
        for (MappedDrive drive : registryMappings()) {
            String letter = drive.letter() + ":\\";
            if (!roots.add(letter.toUpperCase(Locale.ROOT))) {
                continue;
            }
            String remote = drive.remote().toString();
            if (remote.endsWith("\\")) {
                remote = remote.substring(0, remote.length() - 1);
            }
            result.add(new Entry(drive.remote(), mappedDriveName(drive, remote), true, false, 0, 0, "", "ドライブ", 0, 0));
        }
        return result;
    }

    /** A short label which keeps the drive letter first so truncation never hides it. */
    private static String mappedDriveName(MappedDrive drive, String remote) {
        String body = remote.startsWith("\\\\") ? remote.substring(2) : remote;
        int separator = body.indexOf('\\');
        if (separator < 0) {
            return drive.letter() + ": " + body;
        }
        return drive.letter() + ": " + body.substring(separator + 1) + " (\\\\" + body.substring(0, separator) + ")";
    }

    /** Reads {@code HKCU\Network} because it survives the token split caused by elevation. */
    private static List<MappedDrive> registryMappings() {
        List<MappedDrive> result = new ArrayList<>();
        Process process = null;
        try {
            process = new ProcessBuilder("reg", "query", "HKCU\\Network", "/s").redirectErrorStream(true).start();
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                return result;
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                char letter = 0;
                for (String line; (line = reader.readLine()) != null;) {
                    Matcher key = NETWORK_KEY.matcher(line.stripTrailing());
                    if (key.matches()) {
                        letter = key.group(1).charAt(0);
                        continue;
                    }
                    if (letter == 0) {
                        continue;
                    }
                    Matcher remote = NETWORK_REMOTE.matcher(line);
                    if (remote.matches()) {
                        String path = remote.group(1).strip();
                        if (path.startsWith("\\\\")) {
                            try {
                                result.add(new MappedDrive(letter, Path.of(path)));
                            } catch (InvalidPathException ignored) {
                                // A malformed registry value is not a location we can open.
                            }
                        }
                        letter = 0;
                    }
                }
            }
        } catch (Exception ignored) {
            // No reg.exe or no mapped drives: the drives section simply keeps the roots it has.
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return result;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    private static List<Entry> listDirectory(Path directory) throws IOException, InterruptedException {
        Exception nativeFailure = null;
        try {
            List<WindowsDirectory.Item> items = WindowsDirectory.list(directory);
            if (items != null) {
                return fromWindows(directory, items);
            }
        } catch (IOException | InvalidPathException e) {
            nativeFailure = e;
        }
        List<Path> paths = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path child : stream) {
                paths.add(child);
            }
        } catch (IOException | RuntimeException e) {
            if (nativeFailure != null) {
                e.addSuppressed(nativeFailure);
            }
            throw e;
        }
        return toEntries(paths);
    }

    private static List<Entry> fromWindows(Path directory, List<WindowsDirectory.Item> items) {
        List<Entry> entries = new ArrayList<>(items.size());
        Map<Integer, CompletableFuture<Entry>> pending = new HashMap<>();
        for (WindowsDirectory.Item item : items) {
            Path path = directory.resolve(item.name());
            if (item.reparsePoint()) {
                // Preserve NIO's attribute behaviour for junctions, symlinks and other reparse points.
                pending.put(entries.size(), readEntryAsync(path));
                entries.add(null);
            } else {
                entries.add(realEntry(path, item.name(), item.isDirectory(), item.hidden(), item.size(), item.modified()));
            }
        }
        pending.forEach((index, future) -> entries.set(index, future.join()));
        return entries;
    }

    private static CompletableFuture<Entry> readEntryAsync(Path path) {
        return CompletableFuture.supplyAsync(() -> toEntry(path), ATTRIBUTES);
    }

    private static List<Entry> toEntries(List<Path> paths) {
        List<CompletableFuture<Entry>> futures = paths.stream().map(FileBrowser::readEntryAsync).toList();
        List<Entry> entries = new ArrayList<>(futures.size());
        for (CompletableFuture<Entry> future : futures) {
            entries.add(future.join());
        }
        return entries;
    }

    private static boolean hidden(Entry entry) {
        return entry.hidden();
    }

    /** Entry from a real path, avoiding psychopath's attribute probes on network shares. */
    private static Entry toEntry(Path path) {
        String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        boolean directory = false;
        boolean hidden = false;
        long size = 0;
        long modified = 0;
        try {
            try {
                DosFileAttributes attributes = Files.readAttributes(path, DosFileAttributes.class);
                directory = attributes.isDirectory();
                hidden = attributes.isHidden();
                size = attributes.size();
                modified = attributes.lastModifiedTime().toMillis();
            } catch (UnsupportedOperationException unsupported) {
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                directory = attributes.isDirectory();
                hidden = name.startsWith(".");
                size = attributes.size();
                modified = attributes.lastModifiedTime().toMillis();
            }
        } catch (IOException ignored) {
            // A file which vanished mid-listing still gets a row.
        }
        return realEntry(path, name, directory, hidden, size, modified);
    }

    private static Entry realEntry(Path path, String name, boolean directory, boolean hidden, long size, long modified) {
        String extension = PathUtil.extension(path);
        return new Entry(path, name, directory, !directory && PathUtil.isArchive(path), size, modified,
                extension, "", 0, 0, hidden);
    }

    private static Entry toEntry(Location location) {
        Path path = location.asJavaPath();
        String name = location.name();
        String extension = location.extension();
        boolean directory = location.isDirectory();
        long size = 0;
        long modified = 0;
        try {
            size = location.size();
            modified = location.lastModifiedMilli();
        } catch (RuntimeException ignored) {
            // Virtual archive entries may not expose attributes; the row stays readable.
        }
        return new Entry(path, name, directory, !directory && PathUtil.isArchive(path), size, modified,
                extension, "", 0, 0, name.startsWith("."));
    }
}
