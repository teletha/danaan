/*
 * Copyright (C) 2026 The DANAAN Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import tuatha.de.danaan.setting.LauncherSettings.ScanLocation;
import tuatha.de.danaan.util.PathUtil;

/** Searches a cached snapshot while a single background worker refreshes it. */
final class ApplicationIndex implements AutoCloseable {

    private record Entry(Path path, String name, String searchPath) {

        Entry(Path path) {
            this(path, fileName(path), searchKey(path.toString()));
        }

        int matchRank(String term) {
            if (searchPath.equals(term)) {
                return 0;
            }
            return name.contains(term) ? 1 : 2;
        }
    }

    private static final Set<String> EXTENSIONS = Set.of("exe", "lnk", "bat", "cmd", "vbs");

    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-launcher-index");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final Path cache;

    private final Path legacyCache;

    private final Supplier<List<ScanLocation>> locations;

    private final LaunchHistory history;

    private volatile List<Entry> items = List.of();

    private Future<?> pending;

    ApplicationIndex(Path cache, Path legacyCache, Supplier<List<ScanLocation>> locations, LaunchHistory history) {
        this.cache = cache;
        this.legacyCache = legacyCache;
        this.locations = locations;
        this.history = history;
    }

    void start(Runnable onChange) {
        worker.execute(() -> {
            Path source = Files.isRegularFile(cache) ? cache : legacyCache;
            if (!Files.isRegularFile(source)) {
                return;
            }
            try {
                List<ScanLocation> roots = locations.get();
                items = Files.readAllLines(source).stream().map(ApplicationIndex::parsePath)
                        .filter(path -> path != null && searchable(path) && inRoots(path, roots))
                        .distinct().map(Entry::new).toList();
                SwingUtilities.invokeLater(onChange);
            } catch (IOException e) {
                System.err.println("Launcher index: " + e.getMessage());
            }
        });
        // Give startup a chance to finish before walking Program Files and other large roots.
        pending = worker.schedule(() -> scan(onChange), 3, TimeUnit.SECONDS);
    }

    void rescan(Runnable onDone) {
        if (pending != null) {
            pending.cancel(true);
        }
        pending = worker.submit(() -> scan(onDone));
    }

    int size() {
        return items.size();
    }

    List<Path> search(String query, int limit) {
        String term = searchKey(query);
        return items.stream().filter(entry -> entry.searchPath().contains(term))
                .sorted(Comparator.comparingInt((Entry entry) -> entry.matchRank(term))
                        .thenComparing(Entry::path, history.ranking())
                        .thenComparing(Entry::name).thenComparing(entry -> entry.path().toString()))
                .limit(limit).map(Entry::path).toList();
    }

    static boolean matchesFileName(Path path, String query) {
        return fileName(path).contains(searchKey(query));
    }

    private void scan(Runnable onDone) {
        Set<Path> found = new LinkedHashSet<>();
        for (ScanLocation location : locations.get()) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            try {
                Files.walkFileTree(location.path(), Set.of(), location.depth(), new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                        return continuation();
                    }

                    @Override
                    public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                        if (searchable(path) && (attributes.isRegularFile() || attributes.isSymbolicLink() && Files.isRegularFile(path))) {
                            found.add(path);
                        }
                        return continuation();
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path path, IOException error) {
                        // Skip inaccessible paths without dropping the rest of the scan root.
                        return continuation();
                    }
                });
            } catch (IOException | SecurityException ignored) {
                // PATH can contain stale entries or unavailable drives.
            }
        }
        if (Thread.currentThread().isInterrupted()) {
            return;
        }
        items = found.stream().map(Entry::new).toList();
        try {
            Files.createDirectories(cache.getParent());
            Path temporary = cache.resolveSibling("apps.tmp");
            Files.write(temporary, found.stream().map(Path::toString).toList());
            Files.move(temporary, cache, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("Launcher index: " + e.getMessage());
        }
        SwingUtilities.invokeLater(onDone);
    }

    private static FileVisitResult continuation() {
        return Thread.currentThread().isInterrupted() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
    }

    private static boolean inRoots(Path path, List<ScanLocation> roots) {
        return roots.stream().anyMatch(root -> path.startsWith(root.path())
                && path.getNameCount() - root.path().getNameCount() <= root.depth());
    }

    private static Path parsePath(String line) {
        try {
            return Path.of(line).normalize();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static boolean searchable(Path path) {
        return path.isAbsolute() && path.getFileName() != null && EXTENSIONS.contains(PathUtil.extension(path));
    }

    private static String fileName(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT);
    }

    private static String searchKey(String text) {
        return text.toLowerCase(Locale.ROOT).replace('\\', '/');
    }

    @Override
    public void close() {
        worker.shutdownNow();
    }
}
