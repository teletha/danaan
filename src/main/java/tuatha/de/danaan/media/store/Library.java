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
import java.io.IOError;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import tuatha.de.danaan.file.FileRename;
import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.LibraryStats;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.PhotoFilter;
import tuatha.de.danaan.media.Tag;
import tuatha.de.danaan.util.PathUtil;
import tuatha.de.danaan.util.SmartTags;

/**
 * The SQLite-backed photo catalog.
 * <p>
 * A single connection is guarded by the intrinsic lock of this object. SQLite is fast enough for
 * the reads the UI makes, and keeping one writer avoids {@code SQLITE_BUSY} between the scanner
 * and the rest of the application. All thumbnails are stored in a separate table so browsing the
 * catalog never reads megabyte-sized blobs by accident.
 * </p>
 */
public final class Library implements AutoCloseable {

    /** How far back the "recent" view reaches. */
    private static final long RECENT_WINDOW = 3L * 24 * 60 * 60 * 1000;

    /** Extensions recognised as videos, shared by the migration and the video-only filter. */
    private static final String VIDEO_EXTENSIONS_SQL = "'mp4','m4v','mov','mkv','webm','avi','wmv','flv','mpg','mpeg','m2ts','ts','3gp','ogv','vob'";

    /**
     * Bumped whenever thumbnail generation changes. Rows below this revision are decoded again by
     * the next scan, which is how existing libraries pick up a new thumbnail pipeline.
     */
    private static final int THUMBNAIL_REVISION = 9;

    /** A thumbnail stored in the database. */
    public record Thumbnail(byte[] data, int width, int height) {
    }

    /** The file attributes a scan compares against the catalog. */
    public record FileStamp(long size, long modifiedAt) {
    }

    /** A string greater than every possible path key sharing the same prefix. */
    private static final String KEY_MAX = new String(Character.toChars(Character.MAX_CODE_POINT));

    private static String upperBound(String prefix) {
        return prefix + KEY_MAX;
    }

    /** Raised when a database operation fails. */
    public static class LibraryException extends RuntimeException {

        public LibraryException(String message) {
            super(message);
        }

        public LibraryException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final Path database;

    /**
     * Installed by each UI entry point. Every SQL-bearing method fails fast when called on a UI
     * thread, so a stray call cannot silently block the event dispatch thread or the JavaFX thread.
     */
    private BooleanSupplier uiThreadCheck = () -> false;

    /** The single writer connection, guarded by this object's intrinsic lock. */
    private final Connection connection;

    /**
     * A second connection for catalog reads. SQLite's WAL mode lets it read while the scanner
     * commits a batch, so a background refresh never waits for the writer lock. An in-memory
     * database cannot be shared, so it uses the writer connection.
     */
    private final Connection reader;

    /** Guards the reader connection; the same lock as the writer when the connection is shared. */
    private final Object readerLock;

    /** Installs the predicate which identifies the calling UI thread. */
    public void setUiThreadCheck(BooleanSupplier check) {
        uiThreadCheck = check == null ? () -> false : check;
    }

    /** Fails fast when a database operation is attempted on a UI thread. */
    private void assertOffUiThread() {
        if (uiThreadCheck.getAsBoolean()) {
            throw new IllegalStateException("Library SQL must not run on a UI thread");
        }
    }

    /**
     * Opens a library database, creating it when necessary.
     *
     * @param database the SQLite file, or {@code :memory:}
     * @throws SQLException when the database cannot be opened
     */
    public Library(Path database) throws SQLException {
        this.database = database;
        try {
            // Loading by name also works when the service descriptor of the driver is not visible,
            // for example in an IDE that builds its classpath from an older project configuration.
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("The SQLite JDBC driver (org.xerial:sqlite-jdbc) is not on the classpath.", e);
        }
        boolean memory = ":memory:".equals(database.toString());
        if (!memory) {
            Path parent = database.toAbsolutePath().getParent();
            if (parent != null) {
                try {
                    Files.createDirectories(parent);
                } catch (IOException e) {
                    throw new SQLException("Cannot create the library directory: " + parent, e);
                }
            }
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
        } else {
            this.connection = DriverManager.getConnection("jdbc:sqlite::memory:");
        }
        initialize();
        if (memory) {
            this.reader = this.connection;
            this.readerLock = this;
        } else {
            this.reader = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
            this.readerLock = new Object();
            try (Statement statement = reader.createStatement()) {
                statement.execute("PRAGMA busy_timeout=5000");
            } catch (SQLException e) {
                throw new SQLException("Cannot prepare the library reader connection", e);
            }
        }
    }

    /**
     * Returns the database file.
     *
     * @return the database location
     */
    public Path location() {
        return database;
    }

    private void initialize() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("PRAGMA temp_store=MEMORY");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS folders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        path TEXT NOT NULL,
                        path_key TEXT NOT NULL UNIQUE,
                        name TEXT NOT NULL DEFAULT '',
                        added_at INTEGER NOT NULL,
                        last_scan_at INTEGER NOT NULL DEFAULT 0,
                        sort_order TEXT NOT NULL DEFAULT 'NAME',
                        explicit INTEGER NOT NULL DEFAULT 1,
                        scan_enabled INTEGER NOT NULL DEFAULT 1
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS photos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        folder_id INTEGER NOT NULL REFERENCES folders(id) ON DELETE CASCADE,
                        path TEXT NOT NULL,
                        path_key TEXT NOT NULL UNIQUE,
                        file_name TEXT NOT NULL,
                        extension TEXT NOT NULL,
                        byte_size INTEGER NOT NULL,
                        modified_at INTEGER NOT NULL,
                        width INTEGER NOT NULL DEFAULT 0,
                        height INTEGER NOT NULL DEFAULT 0,
                        captured_at INTEGER NOT NULL,
                        camera_make TEXT,
                        camera_model TEXT,
                        lens TEXT,
                        exposure TEXT,
                        aperture REAL,
                        iso INTEGER,
                        focal_length REAL,
                        orientation INTEGER NOT NULL DEFAULT 1,
                        duration_ms INTEGER NOT NULL DEFAULT 0,
                        playback_position_ms INTEGER NOT NULL DEFAULT 0,
                        favorite INTEGER NOT NULL DEFAULT 0,
                        rating INTEGER NOT NULL DEFAULT 0,
                        caption TEXT,
                        thumbnail_revision INTEGER NOT NULL DEFAULT 9,
                        imported_at INTEGER NOT NULL,
                        scan_token TEXT
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS thumbnails (
                        photo_id INTEGER PRIMARY KEY REFERENCES photos(id) ON DELETE CASCADE,
                        width INTEGER NOT NULL,
                        height INTEGER NOT NULL,
                        data BLOB NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS photo_hashes (
                        photo_id INTEGER PRIMARY KEY REFERENCES photos(id) ON DELETE CASCADE,
                        hash INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS photo_hashes_value ON photo_hashes(hash)");
            statement.execute("DROP TABLE IF EXISTS display_images");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS danbooru_posts (
                        photo_id INTEGER PRIMARY KEY REFERENCES photos(id) ON DELETE CASCADE,
                        post_id INTEGER NOT NULL,
                        rating TEXT NOT NULL,
                        tag TEXT NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS danbooru_posts_tag ON danbooru_posts(tag, rating, post_id)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS tags (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL UNIQUE COLLATE NOCASE
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS folder_tags (
                        folder_id INTEGER NOT NULL REFERENCES folders(id) ON DELETE CASCADE,
                        tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                        PRIMARY KEY (folder_id, tag_id)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS tag_links (
                        source_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                        target_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                        PRIMARY KEY (source_id, target_id)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS settings (
                        key TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS photos_folder ON photos(folder_id, captured_at DESC)");
            statement.execute("CREATE INDEX IF NOT EXISTS photos_captured ON photos(captured_at DESC)");
            statement.execute("CREATE INDEX IF NOT EXISTS photos_name ON photos(file_name COLLATE NOCASE)");
            statement.execute("CREATE INDEX IF NOT EXISTS photos_imported ON photos(imported_at DESC)");
        }
        ensureColumn("folders", "sort_order", "TEXT NOT NULL DEFAULT 'NAME'");
        ensureColumn("folders", "explicit", "INTEGER NOT NULL DEFAULT 1");
        ensureColumn("folders", "name", "TEXT NOT NULL DEFAULT ''");
        ensureColumn("folders", "scan_enabled", "INTEGER NOT NULL DEFAULT 1");
        ensureColumn("photos", "thumbnail_revision", "INTEGER NOT NULL DEFAULT 1");
        // Entries indexed from ZIP/7z containers. A null archive_type marks a regular file.
        ensureColumn("photos", "archive_path", "TEXT");
        ensureColumn("photos", "archive_type", "TEXT");
        ensureColumn("photos", "entry_name", "TEXT");
        ensureColumn("photos", "duration_ms", "INTEGER NOT NULL DEFAULT 0");
        ensureColumn("photos", "playback_position_ms", "INTEGER NOT NULL DEFAULT 0");
        normalizeExistingTags();
        backfillFolderNames();
        migrateThumbnailRevision();
        retryFailedVideos();
    }

    /** Converts tags stored with full-width names to the half-width spelling used now. */
    private void normalizeExistingTags() throws SQLException {
        List<Long> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet results = statement.executeQuery("SELECT id, name FROM tags")) {
            while (results.next()) {
                ids.add(results.getLong("id"));
                names.add(results.getString("name"));
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.get(i);
            String normalized = SmartTags.normalize(names.get(i));
            if (normalized.isEmpty() || normalized.equals(names.get(i))) {
                continue;
            }
            Long existing = null;
            try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM tags WHERE name=? AND id<>?")) {
                statement.setString(1, normalized);
                statement.setLong(2, id);
                try (ResultSet results = statement.executeQuery()) {
                    if (results.next()) {
                        existing = results.getLong(1);
                    }
                }
            }
            if (existing == null) {
                try (PreparedStatement statement = connection.prepareStatement("UPDATE tags SET name=? WHERE id=?")) {
                    statement.setString(1, normalized);
                    statement.setLong(2, id);
                    statement.executeUpdate();
                }
            } else {
                // Two spellings of the same tag: merge the assignments into the existing row.
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT OR IGNORE INTO folder_tags(folder_id, tag_id) SELECT folder_id, ? FROM folder_tags WHERE tag_id=?")) {
                    statement.setLong(1, existing);
                    statement.setLong(2, id);
                    statement.executeUpdate();
                }
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM tags WHERE id=?")) {
                    statement.setLong(1, id);
                    statement.executeUpdate();
                }
            }
        }
    }

    /**
     * Fills the folder name of libraries created before names were stored separately.
     */
    private void backfillFolderNames() throws SQLException {
        List<Long> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try (Statement statement = connection.createStatement(); ResultSet results = statement.executeQuery("SELECT id, path FROM folders WHERE name IS NULL OR name=''")) {
            while (results.next()) {
                ids.add(results.getLong("id"));
                names.add(PathUtil.folderName(Path.of(results.getString("path"))));
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement("UPDATE folders SET name=? WHERE id=?")) {
            for (int i = 0; i < ids.size(); i++) {
                statement.setString(1, names.get(i));
                statement.setLong(2, ids.get(i));
                statement.addBatch();
            }
            statement.executeBatch();
        }
        for (int i = 0; i < ids.size(); i++) {
            applySmartTags(ids.get(i), names.get(i));
        }
    }

    /**
     * Drops thumbnails produced before the WebP thumbnail format was introduced. The next scan
     * regenerates them.
     */
    private void migrateThumbnailRevision() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM thumbnails WHERE photo_id IN (SELECT id FROM photos WHERE thumbnail_revision < 4)");
        }
    }

    /**
     * Re-queues video rows whose first analysis failed before retries existed. This runs once, so a
     * genuinely unplayable file is not re-analysed on every startup.
     */
    private void retryFailedVideos() throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet results = statement.executeQuery("SELECT 1 FROM settings WHERE key='video_retry_migration'")) {
            if (results.next()) {
                return;
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE photos SET thumbnail_revision=0 WHERE width<=0 AND extension IN ("
                    + VIDEO_EXTENSIONS_SQL + ")");
            statement.executeUpdate("INSERT INTO settings(key, value) VALUES('video_retry_migration', '1')");
        }
    }

    /**
     * Adds a column to an existing table when an older library is opened.
     *
     * @param table the table name, which is a compile-time constant here
     * @param column the column name
     * @param definition the column definition
     */
    private void ensureColumn(String table, String column, String definition) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet results = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (results.next()) {
                if (column.equalsIgnoreCase(results.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    /**
     * Registers a directory.
     * <p>
     * Registering the same directory twice returns the existing entry. A directory below an
     * already registered scan root is accepted as a managed folder; the root scan discovers those
     * directories automatically, so selecting one in the dialog simply navigates to it. A new
     * parent above an existing root is rejected because it would scan the same files twice.
     * </p>
     *
     * @param path the directory
     * @return the registered folder
     */
    public synchronized Folder addFolder(Path path) {
        assertOffUiThread();
        Path normalized = PathUtil.normalize(path);
        if (!Files.isDirectory(normalized)) {
            throw new IllegalArgumentException("Not a directory: " + normalized);
        }
        String key = PathUtil.key(normalized);
        List<Folder> folders = folders();
        for (Folder folder : folders) {
            if (PathUtil.key(folder.path()).equals(key)) {
                return folder;
            }
        }
        for (Folder folder : folders) {
            if (!folder.explicit()) {
                continue;
            }
            String existing = PathUtil.key(folder.path());
            if (key.startsWith(PathUtil.prefix(existing))) {
                // The root scan already owns this directory. Register it as a managed folder so
                // it has its own row even before the next scan walks the tree.
                return register(normalized, key, false);
            }
            if (existing.startsWith(PathUtil.prefix(key))) {
                throw new IllegalArgumentException("The folder overlaps an existing library folder: " + folder.path());
            }
        }
        return register(normalized, key, true);
    }

    /** Registers a folder and attaches the smart tags found in its name. */
    private Folder register(Path normalized, String key, boolean explicit) {
        Folder folder = insertFolder(normalized, key, explicit);
        applySmartTags(folder.id(), folder.name());
        return folder(folder.id()).orElse(folder);
    }

    /**
     * Registers a directory discovered by the scanner.
     *
     * @param path the directory
     * @return the existing or newly created managed folder
     */
    public synchronized Folder ensureFolder(Path path) {
        assertOffUiThread();
        Path normalized = PathUtil.normalize(path);
        String key = PathUtil.key(normalized);
        Folder existing = findFolderByKey(key);
        return existing != null ? existing : register(normalized, key, false);
    }

    /**
     * Applies a file manager rename and carries the same catalog IDs to their new paths. Stage
     * keys inside the transaction so a batch can swap names without hitting the unique indexes.
     */
    public synchronized boolean renamePaths(List<FileRename.Change> changes) throws IOException {
        assertOffUiThread();
        List<FileRename.Change> normalized = changes.stream().map(change -> new FileRename.Change(
                PathUtil.normalize(change.source()), PathUtil.normalize(change.target()))).toList();
        if (normalized.isEmpty()) {
            return false;
        }
        String temporary = "rename:" + UUID.randomUUID() + ":";
        boolean moved = false;
        try {
            connection.setAutoCommit(false);
            int updated = stageRenameKeys(normalized, temporary, "folders") + stageRenameKeys(normalized, temporary, "photos");
            if (updated > 0) {
                finishRenamePaths(normalized, temporary);
            }
            FileRename.apply(normalized);
            moved = true;
            connection.commit();
            return updated > 0;
        } catch (IOException | RuntimeException e) {
            rollback();
            throw e;
        } catch (SQLException e) {
            rollback();
            IOException failure = new IOException("ライブラリのパスを更新できませんでした", e);
            if (moved) {
                try {
                    FileRename.apply(normalized.stream()
                            .map(change -> new FileRename.Change(change.target(), change.source())).toList());
                } catch (IOException | RuntimeException restore) {
                    failure.addSuppressed(restore);
                }
            }
            throw failure;
        } finally {
            autoCommit(true);
        }
    }

    private int stageRenameKeys(List<FileRename.Change> changes, String temporary, String table) throws SQLException {
        int updated = 0;
        try (PreparedStatement stage = connection.prepareStatement(
                "UPDATE " + table + " SET path_key = ? || path_key WHERE path_key = ? OR (path_key >= ? AND path_key < ?)")) {
            stage.setString(1, temporary);
            for (FileRename.Change change : changes) {
                bindPathRange(stage, 2, PathUtil.key(change.source()));
                updated += stage.executeUpdate();
            }
        }
        return updated;
    }

    private void finishRenamePaths(List<FileRename.Change> changes, String temporary) throws SQLException {
        try (PreparedStatement folder = connection.prepareStatement("""
                UPDATE folders SET path = ?1 || substr(path, length(?2) + 1),
                    path_key = ?3 || substr(path_key, length(?4) + 1),
                    name = CASE WHEN path_key = ?4 AND name = ?7 THEN ?8 ELSE name END
                WHERE path_key = ?4 OR (path_key >= ?5 AND path_key < ?6)
                """);
                PreparedStatement photo = connection.prepareStatement("""
                UPDATE photos SET path = ?1 || substr(path, length(?2) + 1),
                    path_key = ?3 || substr(path_key, length(?4) + 1),
                    file_name = CASE WHEN path_key = ?4 THEN ?7 ELSE file_name END,
                    extension = CASE WHEN path_key = ?4 THEN ?8 ELSE extension END,
                    archive_path = ?3 || substr(archive_path, length(?9) + 1)
                WHERE path_key = ?4 OR (path_key >= ?5 AND path_key < ?6)
                """)) {
            for (FileRename.Change change : changes) {
                Path source = change.source();
                Path target = change.target();
                String sourceKey = PathUtil.key(source);
                for (PreparedStatement update : List.of(folder, photo)) {
                    update.setString(1, target.toString());
                    update.setString(2, source.toString());
                    update.setString(3, PathUtil.key(target));
                    bindPathRange(update, 4, temporary + sourceKey);
                }
                folder.setString(7, Archives.displayName(source));
                folder.setString(8, Archives.displayName(target));
                folder.executeUpdate();
                photo.setString(7, target.getFileName().toString());
                photo.setString(8, PathUtil.extension(target));
                photo.setString(9, sourceKey);
                photo.executeUpdate();
            }
        }
    }

    private static void bindPathRange(PreparedStatement statement, int index, String key) throws SQLException {
        String prefix = PathUtil.prefix(key);
        statement.setString(index, key);
        statement.setString(index + 1, prefix);
        statement.setString(index + 2, upperBound(prefix));
    }

    private String folderPath(long folderId) {
        try (PreparedStatement statement = reader.prepareStatement("SELECT path FROM folders WHERE id=?")) {
            statement.setLong(1, folderId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the folder path", e);
        }
    }

    private Folder findFolderByKey(String key) {
        String sql = """
                SELECT f.id, f.path, f.name, f.added_at, f.last_scan_at, f.sort_order, f.explicit, f.scan_enabled,
                       (SELECT COUNT(*) FROM photos p WHERE p.folder_id = f.id) AS photo_count
                FROM folders f
                WHERE f.path_key = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? mapFolder(results, connection) : null;
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the folder: " + key, e);
        }
    }

    private Folder insertFolder(Path normalized, String key, boolean explicit) throws LibraryException {
        long now = System.currentTimeMillis();
        String name = Archives.displayName(normalized);
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO folders(path, path_key, name, added_at, sort_order, explicit) VALUES(?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, normalized.toString());
            statement.setString(2, key);
            statement.setString(3, name);
            statement.setLong(4, now);
            statement.setString(5, PhotoFilter.SortOrder.NAME.name());
            statement.setInt(6, explicit ? 1 : 0);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return new Folder(keys.getLong(1), normalized, name, 0, now, 0, PhotoFilter.SortOrder.NAME, explicit, List.of(), true);
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to add the folder: " + normalized, e);
        }
    }


    /**
     * Returns all registered folders with their photo counts.
     *
     * @return the folders ordered by name, with the path as a tie-breaker
     */
    public List<Folder> folders() {
        assertOffUiThread();
        synchronized (readerLock) {
            return foldersInternal();
        }
    }

    private List<Folder> foldersInternal() {
        String sql = """
                SELECT f.id, f.path, f.name, f.added_at, f.last_scan_at, f.sort_order, f.explicit, f.scan_enabled, COUNT(p.id) AS photo_count
                FROM folders f
                LEFT JOIN photos p ON p.folder_id = f.id
                GROUP BY f.id
                ORDER BY f.name COLLATE NOCASE, f.path COLLATE NOCASE
                """;
        try (Statement statement = reader.createStatement(); ResultSet results = statement.executeQuery(sql)) {
            List<Folder> folders = new ArrayList<>();
            while (results.next()) {
                folders.add(mapFolder(results, reader));
            }
            return folders;
        } catch (SQLException e) {
            throw new LibraryException("Failed to read folders", e);
        }
    }

    private Folder mapFolder(ResultSet results, Connection source) throws SQLException {
        Path path = Path.of(results.getString("path"));
        String name = results.getString("name");
        if (name == null || name.isBlank()) {
            name = PathUtil.folderName(path);
        }
        long folderId = results.getLong("id");
        return new Folder(folderId, path, name, results.getInt("photo_count"), results.getLong("added_at"),
                results.getLong("last_scan_at"), parseSort(results.getString("sort_order")),
                results.getInt("explicit") != 0, folderTags(folderId, source),
                results.getInt("scan_enabled") != 0);
    }

    private List<String> folderTags(long folderId, Connection source) throws SQLException {
        String sql = """
                SELECT t.name FROM tags t
                JOIN folder_tags ft ON ft.tag_id = t.id
                WHERE ft.folder_id = ? ORDER BY t.name COLLATE NOCASE
                """;
        try (PreparedStatement statement = source.prepareStatement(sql)) {
            statement.setLong(1, folderId);
            try (ResultSet results = statement.executeQuery()) {
                List<String> tags = new ArrayList<>();
                while (results.next()) {
                    tags.add(results.getString(1));
                }
                return List.copyOf(tags);
            }
        }
    }

    /**
     * Applies smart tags to every folder that has bracketed names. Tags assigned by hand are kept.
     *
     * @return how many folders gained at least one tag
     */
    public synchronized int applySmartTagsToAllFolders() {
        assertOffUiThread();
        int updated = 0;
        for (Folder folder : folders()) {
            List<String> smart = SmartTags.fromFolderName(folder.name());
            if (smart.isEmpty()) {
                continue;
            }
            Set<String> merged = new LinkedHashSet<>();
            try {
                merged.addAll(folderTags(folder.id(), connection));
            } catch (SQLException e) {
                throw new LibraryException("Failed to read folder tags", e);
            }
            int before = merged.size();
            merged.addAll(smart);
            if (merged.size() > before) {
                setFolderTags(folder.id(), merged);
                updated++;
            }
        }
        return updated;
    }

    /** Adds the tags parsed from a folder name without dropping tags the user assigned by hand. */
    private void applySmartTags(long folderId, String folderName) {
        List<String> smart = SmartTags.fromFolderName(folderName);
        if (smart.isEmpty()) {
            return;
        }
        List<String> merged = new ArrayList<>(smart);
        try {
            for (String tag : folderTags(folderId, connection)) {
                if (!merged.contains(tag)) {
                    merged.add(tag);
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read folder tags", e);
        }
        setFolderTags(folderId, merged);
    }

    private static PhotoFilter.SortOrder parseSort(String value) {
        if (value != null) {
            try {
                return PhotoFilter.SortOrder.valueOf(value);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return PhotoFilter.SortOrder.NAME;
    }

    /** Lists every tag with the number of folders carrying it. */
    public List<Tag> tags() {
        assertOffUiThread();
        synchronized (readerLock) {
            return tagsInternal();
        }
    }

    private List<Tag> tagsInternal() {
        String sql = """
                SELECT t.id, t.name, COUNT(ft.folder_id) AS folder_count
                FROM tags t LEFT JOIN folder_tags ft ON ft.tag_id = t.id
                GROUP BY t.id ORDER BY t.name COLLATE NOCASE
                """;
        try (Statement statement = reader.createStatement(); ResultSet results = statement.executeQuery(sql)) {
            List<Tag> tags = new ArrayList<>();
            while (results.next()) {
                tags.add(new Tag(results.getLong("id"), results.getString("name"), results.getInt("folder_count")));
            }
            return List.copyOf(tags);
        } catch (SQLException e) {
            throw new LibraryException("Failed to read tags", e);
        }
    }

    /** Tags that a tag points to; searching one of those also finds folders carrying this tag. */
    public List<Tag> linkedTargets(long sourceId) {
        assertOffUiThread();
        synchronized (readerLock) {
            return linkedTags("l.target_id = t.id AND l.source_id = ?", sourceId);
        }
    }

    /** Tags that point to a tag; these are the ones whose folders match a search for it. */
    public List<Tag> linkedSources(long targetId) {
        assertOffUiThread();
        synchronized (readerLock) {
            return linkedTags("l.source_id = t.id AND l.target_id = ?", targetId);
        }
    }

    private List<Tag> linkedTags(String condition, long id) {
        String sql = "SELECT t.id, t.name, 0 AS folder_count FROM tags t JOIN tag_links l ON "
                + condition + " ORDER BY t.name COLLATE NOCASE";
        try (PreparedStatement statement = reader.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet results = statement.executeQuery()) {
                List<Tag> tags = new ArrayList<>();
                while (results.next()) {
                    tags.add(new Tag(results.getLong("id"), results.getString("name"), 0));
                }
                return List.copyOf(tags);
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read tag links", e);
        }
    }

    /** Replaces the outgoing links of a tag. Links are one-way: source implies target. */
    public synchronized void setTagLinks(long sourceId, Collection<Long> targetIds) {
        assertOffUiThread();
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM tag_links WHERE source_id=?")) {
                statement.setLong(1, sourceId);
                statement.executeUpdate();
            }
            if (targetIds != null) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT OR IGNORE INTO tag_links(source_id, target_id) VALUES(?,?)")) {
                    for (Long target : targetIds) {
                        if (target == null || target == sourceId) {
                            continue;
                        }
                        statement.setLong(1, sourceId);
                        statement.setLong(2, target);
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
            }
            connection.commit();
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to update tag links", e);
        } finally {
            autoCommit(true);
        }
    }

    /** Returns the names of the tags attached to one folder. */
    public synchronized List<String> folderTags(long folderId) {
        assertOffUiThread();
        synchronized (readerLock) {
            try {
                return folderTags(folderId, connection);
            } catch (SQLException e) {
                throw new LibraryException("Failed to read folder tags", e);
            }
        }
    }

    /** Creates a tag. */
    public synchronized long addTag(String name) {
        assertOffUiThread();
        String value = tagName(name);
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO tags(name) VALUES(?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, value);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        } catch (SQLException e) {
            throw new LibraryException("A tag named '" + value + "' already exists", e);
        }
    }

    /** Renames a tag; the name must remain unique. */
    public synchronized void renameTag(long id, String name) {
        assertOffUiThread();
        String value = tagName(name);
        try (PreparedStatement statement = connection.prepareStatement("UPDATE tags SET name=? WHERE id=?")) {
            statement.setString(1, value);
            statement.setLong(2, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("A tag named '" + value + "' already exists", e);
        }
    }

    /** Deletes tags everywhere; their folder assignments go with them. */
    public synchronized void deleteTags(Collection<Long> ids) {
        assertOffUiThread();
        if (ids == null || ids.isEmpty()) {
            return;
        }
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM tags WHERE id=?")) {
                for (Long id : ids) {
                    statement.setLong(1, id);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            connection.commit();
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to delete tags", e);
        } finally {
            autoCommit(true);
        }
    }

    /**
     * Replaces a piece of the name in every selected tag. The whole operation is rejected when a
     * result would be blank or collide with another tag, so a bulk edit never leaves a half-applied
     * rename behind.
     *
     * @return how many tags were renamed
     */
    public synchronized int bulkRenameTags(Collection<Long> ids, String from, String to) {
        assertOffUiThread();
        if (from == null || from.isEmpty()) {
            throw new IllegalArgumentException("置換する文字列を入力してください");
        }
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        Set<Long> selected = new HashSet<>(ids);
        List<Tag> current = tags();
        Map<String, Long> others = new HashMap<>();
        for (Tag tag : current) {
            if (!selected.contains(tag.id())) {
                others.put(tag.name().toLowerCase(Locale.ROOT), tag.id());
            }
        }
        List<Tag> changes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Tag tag : current) {
            if (!selected.contains(tag.id())) {
                continue;
            }
            String next = tag.name().replace(from, to == null ? "" : to).trim();
            if (next.isEmpty()) {
                throw new IllegalArgumentException("名前が空になるタグがあります: " + tag.name());
            }
            String key = next.toLowerCase(Locale.ROOT);
            if ((others.containsKey(key) && !selected.contains(others.get(key))) || !seen.add(key)) {
                throw new LibraryException("タグ '" + next + "' は既に存在します");
            }
            changes.add(new Tag(tag.id(), next, 0));
        }
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("UPDATE tags SET name=? WHERE id=?")) {
                for (Tag tag : changes) {
                    statement.setString(1, tag.name());
                    statement.setLong(2, tag.id());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            connection.commit();
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to rename tags", e);
        } finally {
            autoCommit(true);
        }
        return changes.size();
    }

    /** Replaces the complete set of tags on a folder, creating tags that do not exist yet. */
    public synchronized void setFolderTags(long folderId, Collection<String> names) {
        assertOffUiThread();
        List<String> values = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (names != null) {
            for (String name : names) {
                if (name == null || name.isBlank()) {
                    continue;
                }
                String value = SmartTags.normalize(name);
                if (value.isEmpty()) {
                    continue;
                }
                if (seen.add(value.toLowerCase(Locale.ROOT))) {
                    values.add(value);
                }
            }
        }
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM folder_tags WHERE folder_id=?")) {
                statement.setLong(1, folderId);
                statement.executeUpdate();
            }
            for (String value : values) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT OR IGNORE INTO folder_tags(folder_id, tag_id) VALUES(?,?)")) {
                    statement.setLong(1, folderId);
                    statement.setLong(2, tagId(value));
                    statement.executeUpdate();
                }
            }
            connection.commit();
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to update folder tags", e);
        } finally {
            autoCommit(true);
        }
    }

    private long tagId(String name) throws SQLException {
        String value = SmartTags.normalize(name);
        try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM tags WHERE name=?")) {
            statement.setString(1, value);
            try (ResultSet results = statement.executeQuery()) {
                if (results.next()) {
                    return results.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO tags(name) VALUES(?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, value);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        }
    }

    private static String tagName(String name) {
        String value = SmartTags.normalize(name);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("タグ名を入力してください");
        }
        return value;
    }

    private void autoCommit(boolean value) {
        try {
            connection.setAutoCommit(value);
        } catch (SQLException ignored) {
        }
    }

    /**
     * Stores the display order for one folder.
     *
     * @param folderId the folder identifier
     * @param sort the display order
     */
    public synchronized void setFolderSort(long folderId, PhotoFilter.SortOrder sort) {
        assertOffUiThread();
        PhotoFilter.SortOrder value = sort == null ? PhotoFilter.SortOrder.NAME : sort;
        try (PreparedStatement statement = connection.prepareStatement("UPDATE folders SET sort_order=? WHERE id=?")) {
            statement.setString(1, value.name());
            statement.setLong(2, folderId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the folder display order", e);
        }
    }

    /** Removes every folder and, through foreign keys, everything catalogued below them. */
    public synchronized void clearFolders() {
        assertOffUiThread();
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM folders");
        } catch (SQLException e) {
            throw new LibraryException("Failed to clear folders", e);
        }
    }

    /** Enables or disables a folder as a scan target. Its photos stay in the catalog. */
    public synchronized void setFolderScanEnabled(long folderId, boolean enabled) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE folders SET scan_enabled=? WHERE id=?")) {
            statement.setInt(1, enabled ? 1 : 0);
            statement.setLong(2, folderId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the folder scan flag", e);
        }
    }

    /** Sets the scan flag on several folders in one transaction. */
    public synchronized void setFolderScanEnabled(Collection<Long> folderIds, boolean enabled) {
        assertOffUiThread();
        List<Long> ids = normalizedIds(folderIds);
        if (ids.isEmpty()) {
            return;
        }
        inTransaction(() -> {
            for (List<Long> chunk : chunks(ids, 500)) {
                String sql = "UPDATE folders SET scan_enabled=? WHERE id IN (" + placeholders(chunk.size()) + ")";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setInt(1, enabled ? 1 : 0);
                    for (int i = 0; i < chunk.size(); i++) {
                        statement.setLong(i + 2, chunk.get(i));
                    }
                    statement.executeUpdate();
                }
            }
            return null;
        });
    }

    /**
     * Changes a folder's display name. The directory on disk is not touched; the name stored here
     * is what the sidebar and the grid headers show.
     *
     * @param folderId the folder identifier
     * @param name the new display name
     */
    public synchronized void renameFolder(long folderId, String name) {
        assertOffUiThread();
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A folder name cannot be blank");
        }
        try (PreparedStatement statement = connection.prepareStatement("UPDATE folders SET name=? WHERE id=?")) {
            statement.setString(1, name.trim());
            statement.setLong(2, folderId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to rename the folder", e);
        }
        applySmartTags(folderId, name.trim());
    }

    /**
     * Finds a registered folder by its database identifier.
     *
     * @param id a folder identifier
     * @return the folder, if it exists
     */
    public Optional<Folder> folder(long id) {
        assertOffUiThread();
        synchronized (readerLock) {
            return folders().stream().filter(folder -> folder.id() == id).findFirst();
        }
    }

    /**
     * Removes a folder and every catalog entry below it. Files on disk are not touched.
     *
     * @param folderId the folder identifier
     */
    public synchronized void removeFolder(long folderId) {
        assertOffUiThread();
        Optional<Folder> found = folder(folderId);
        if (found.isEmpty()) {
            return;
        }
        String key = PathUtil.key(found.get().path());
        String prefix = PathUtil.prefix(key);
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM folders WHERE path_key=? OR (path_key>=? AND path_key<?)")) {
            statement.setString(1, key);
            statement.setString(2, prefix);
            statement.setString(3, upperBound(prefix));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to remove the folder", e);
        }
    }

    /**
     * Removes several folder trees in one transaction. Like {@link #removeFolder(long)}, this
     * deletes the registered folders and all descendants, including explicit scan roots.
     *
     * @param folderIds folder identifiers
     */
    public synchronized void removeFolders(Collection<Long> folderIds) {
        assertOffUiThread();
        List<Long> ids = normalizedIds(folderIds);
        if (ids.isEmpty()) {
            return;
        }
        inTransaction(() -> {
            for (Long id : ids) {
                Optional<Folder> found = folder(id);
                if (found.isEmpty()) {
                    continue;
                }
                String key = PathUtil.key(found.get().path());
                String prefix = PathUtil.prefix(key);
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM folders WHERE path_key=? OR (path_key>=? AND path_key<?)")) {
                    statement.setString(1, key);
                    statement.setString(2, prefix);
                    statement.setString(3, upperBound(prefix));
                    statement.executeUpdate();
                }
            }
            return null;
        });
    }

    /**
     * Removes managed folders below a directory which disappeared from disk. The explicit scan
     * root is kept so a temporarily unavailable drive can be reconnected.
     *
     * @param path the deleted directory
     * @return the number of removed folders
     */
    public synchronized int removeAutoFoldersUnder(Path path) {
        assertOffUiThread();
        String key = PathUtil.key(path);
        String prefix = PathUtil.prefix(key);
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM folders WHERE explicit=0 AND (path_key=? OR (path_key>=? AND path_key<?))")) {
            statement.setString(1, key);
            statement.setString(2, prefix);
            statement.setString(3, upperBound(prefix));
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to remove folders below " + path, e);
        }
    }

    /**
     * Removes managed folders which a scan no longer found.
     *
     * @param folderIds folder identifiers
     * @return the number of removed folders
     */
    public synchronized int deleteFolders(java.util.Collection<Long> folderIds) {
        assertOffUiThread();
        List<Long> ids = normalizedIds(folderIds);
        if (ids.isEmpty()) {
            return 0;
        }
        return inTransaction(() -> {
            int count = 0;
            for (List<Long> chunk : chunks(ids, 500)) {
                String sql = "DELETE FROM folders WHERE explicit=0 AND id IN (" + placeholders(chunk.size()) + ")";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    for (int i = 0; i < chunk.size(); i++) {
                        statement.setLong(i + 1, chunk.get(i));
                    }
                    count += statement.executeUpdate();
                }
            }
            return count;
        });
    }

    /**
     * Returns photos matching a filter.
     *
     * @param filter the query
     * @return matching photos in the requested order
     */
    public List<Photo> photos(PhotoFilter filter) {
        assertOffUiThread();
        synchronized (readerLock) {
            return photosInternal(filter);
        }
    }

    private List<Photo> photosInternal(PhotoFilter filter) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.*, f.path AS folder_path
                FROM photos p
                JOIN folders f ON f.id = p.folder_id
                WHERE 1 = 1
                """);
        List<Object> parameters = new ArrayList<>();
        if (filter.folderId() != null) {
            if (filter.includeSubfolders()) {
                String folderPath = folderPath(filter.folderId());
                if (folderPath == null) {
                    sql.append(" AND 1 = 0");
                } else {
                    String prefix = PathUtil.prefix(PathUtil.key(Path.of(folderPath)));
                    sql.append(" AND p.path_key >= ? AND p.path_key < ?");
                    parameters.add(prefix);
                    parameters.add(upperBound(prefix));
                }
            } else {
                sql.append(" AND p.folder_id = ?");
                parameters.add(filter.folderId());
            }
        }
        if (filter.favoritesOnly()) {
            sql.append(" AND p.favorite = 1");
        }
        if (filter.recentOnly()) {
            sql.append(" AND p.imported_at >= ?");
            parameters.add(Instant.now().minus(RECENT_WINDOW, ChronoUnit.MILLIS).toEpochMilli());
        }
        if (filter.videosOnly()) {
            sql.append(" AND p.extension IN (").append(VIDEO_EXTENSIONS_SQL).append(')');
        }
        if (filter.search() != null) {
            String search = "%" + PathUtil.likeValue(filter.search()) + "%";
            // Free-text search also matches tags on the folder, including tags linked from them.
            sql.append(" AND (f.name LIKE ? ESCAPE '\\' OR EXISTS (")
                    .append("SELECT 1 FROM folder_tags ft JOIN tags t ON t.id = ft.tag_id ")
                    .append("LEFT JOIN tag_links l ON l.source_id = t.id ")
                    .append("LEFT JOIN tags linked ON linked.id = l.target_id ")
                    .append("WHERE ft.folder_id = p.folder_id ")
                    .append("AND (t.name LIKE ? ESCAPE '\\' OR linked.name LIKE ? ESCAPE '\\')))");
            parameters.add(search);
            parameters.add(search);
            parameters.add(search);
        }
        if (!filter.tagIds().isEmpty()) {
            // A tag that points to a selected tag is also a match: "井上和彦 → 漫画" means a
            // search for 漫画 finds folders tagged with either name.
            Set<Long> matches = new LinkedHashSet<>(filter.tagIds());
            StringBuilder links = new StringBuilder("SELECT source_id FROM tag_links WHERE target_id IN (");
            for (int i = 0; i < filter.tagIds().size(); i++) {
                links.append(i == 0 ? "?" : ",?");
            }
            links.append(')');
            try (PreparedStatement statement = reader.prepareStatement(links.toString())) {
                for (int i = 0; i < filter.tagIds().size(); i++) {
                    statement.setObject(i + 1, filter.tagIds().get(i));
                }
                try (ResultSet results = statement.executeQuery()) {
                    while (results.next()) {
                        matches.add(results.getLong(1));
                    }
                }
            } catch (SQLException e) {
                throw new LibraryException("Failed to read tag links", e);
            }
            sql.append(" AND EXISTS (SELECT 1 FROM folder_tags ft WHERE ft.folder_id = p.folder_id AND ft.tag_id IN (");
            int index = 0;
            for (Long id : matches) {
                sql.append(index++ == 0 ? "?" : ",?");
                parameters.add(id);
            }
            sql.append("))");
        }
        if (!filter.photoIds().isEmpty()) {
            sql.append(" AND p.id IN (");
            for (int i = 0; i < filter.photoIds().size(); i++) {
                sql.append(i == 0 ? "?" : ",?");
                parameters.add(filter.photoIds().get(i));
            }
            sql.append(')');
        }
        sql.append(switch (filter.sort()) {
        case DATE_OLDEST -> " ORDER BY p.captured_at ASC, p.file_name COLLATE NOCASE ASC";
        case NAME -> " ORDER BY p.file_name COLLATE NOCASE ASC, p.captured_at DESC";
        case SIZE -> " ORDER BY p.byte_size DESC, p.file_name COLLATE NOCASE ASC";
        default -> " ORDER BY p.captured_at DESC, p.file_name COLLATE NOCASE ASC";
        });

        try (PreparedStatement statement = reader.prepareStatement(sql.toString())) {
            for (int i = 0; i < parameters.size(); i++) {
                statement.setObject(i + 1, parameters.get(i));
            }
            try (ResultSet results = statement.executeQuery()) {
                List<Photo> photos = new ArrayList<>();
                while (results.next()) {
                    photos.add(mapPhoto(results));
                }
                return photos;
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read photos", e);
        }
    }

    /**
     * Finds a catalogued photo by its file path, or null when the path is not in the library.
     *
     * @param path the file to look up
     * @return the matching photo, or null
     */
    public Photo photo(Path path) {
        assertOffUiThread();
        synchronized (readerLock) {
            try (PreparedStatement statement = reader.prepareStatement("""
                    SELECT p.*, f.path AS folder_path
                    FROM photos p JOIN folders f ON f.id = p.folder_id
                    WHERE p.path_key = ?
                    """)) {
                statement.setString(1, PathUtil.key(path));
                try (ResultSet results = statement.executeQuery()) {
                    return results.next() ? mapPhoto(results) : null;
                }
            } catch (SQLException e) {
                throw new LibraryException("Failed to find the photo at " + path, e);
            }
        }
    }

    /**
     * Finds a photo by identifier.
     *
     * @param id a photo identifier
     * @return the photo, if it exists
     */
    public Optional<Photo> photo(long id) {
        assertOffUiThread();
        synchronized (readerLock) {
            return photoInternal(id);
        }
    }

    private Optional<Photo> photoInternal(long id) {
        String sql = """
                SELECT p.*, f.path AS folder_path
                FROM photos p
                JOIN folders f ON f.id = p.folder_id
                WHERE p.id = ?
                """;
        try (PreparedStatement statement = reader.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(mapPhoto(results)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the photo", e);
        }
    }

    /**
     * Loads the thumbnail of a photo.
     *
     * @param photoId a photo identifier
     * @return the thumbnail, if one has been generated
     */
    public Optional<Thumbnail> thumbnail(long photoId) {
        assertOffUiThread();
        synchronized (readerLock) {
            return thumbnailInternal(photoId);
        }
    }

    private Optional<Thumbnail> thumbnailInternal(long photoId) {
        try (PreparedStatement statement = reader.prepareStatement("SELECT width, height, data FROM thumbnails WHERE photo_id=?")) {
            statement.setLong(1, photoId);
            try (ResultSet results = statement.executeQuery()) {
                if (results.next()) {
                    return Optional.of(new Thumbnail(results.getBytes("data"), results.getInt("width"), results.getInt("height")));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the thumbnail", e);
        }
    }

    /**
     * Finds visually similar photos in the same folder, ordered by increasing hash distance.
     * Photos catalogued before hashing was introduced are hashed on first use.
     *
     * @param photoId the photo to compare against
     * @param maxDistance highest accepted Hamming distance
     * @param limit maximum number of results
     * @return matching photo ids, excluding the source photo
     */
    public synchronized List<Long> similarPhotos(long photoId, int maxDistance, int limit) {
        assertOffUiThread();
        Photo source = photo(photoId).orElse(null);
        if (source == null) {
            return List.of();
        }
        long target = photoHash(photoId);
        if (target == 0) {
            Optional<Thumbnail> thumbnail = thumbnailInternal(photoId);
            if (thumbnail.isEmpty()) {
                return List.of();
            }
            target = ImageHashes.dHash(thumbnail.get().data());
            setPhotoHash(photoId, target);
        }
        List<long[]> ranked = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : folderHashes(source.folderId()).entrySet()) {
            if (entry.getKey() == photoId) {
                continue;
            }
            int distance = ImageHashes.distance(target, entry.getValue());
            if (distance <= maxDistance) {
                ranked.add(new long[] {distance, entry.getKey()});
            }
        }
        ranked.sort(Comparator.comparingLong(entry -> entry[0]));
        List<Long> result = new ArrayList<>();
        for (long[] entry : ranked) {
            result.add(entry[1]);
            if (result.size() >= limit) {
                break;
            }
        }
        return List.copyOf(result);
    }

    /** Returns the photo id in {@code directory} whose hash is closest, or -1 when none is near. */
    public synchronized long findNearDuplicate(Path directory, long hash, int maxDistance) {
        assertOffUiThread();
        String key = PathUtil.key(directory);
        long bestId = -1;
        int bestDistance = Integer.MAX_VALUE;
        try (PreparedStatement statement = reader.prepareStatement("""
                SELECT p.id, p.path, h.hash FROM photos p JOIN photo_hashes h ON h.photo_id = p.id
                """);
                ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                Path parent = Path.of(results.getString("path")).getParent();
                if (parent == null || !key.equals(PathUtil.key(parent))) {
                    continue;
                }
                int distance = ImageHashes.distance(hash, results.getLong("hash"));
                if (distance <= maxDistance && distance < bestDistance) {
                    bestDistance = distance;
                    bestId = results.getLong("id");
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to compare image hashes", e);
        }
        return bestId;
    }

    /** Records which Danbooru post produced a catalogued photo. */
    public synchronized void recordDanbooruPost(long photoId, int postId, String rating, String tag) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO danbooru_posts(photo_id, post_id, rating, tag) VALUES(?,?,?,?)
                ON CONFLICT(photo_id) DO UPDATE SET post_id=excluded.post_id, rating=excluded.rating, tag=excluded.tag
                """)) {
            statement.setLong(1, photoId);
            statement.setInt(2, postId);
            statement.setString(3, rating == null ? "" : rating);
            statement.setString(4, tag == null ? "" : tag);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to record the Danbooru post id", e);
        }
    }

    /** Removes the collected post ids for one tag and rating so the next run starts from newest. */
    public synchronized int clearDanbooruPosts(String tag, String rating) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM danbooru_posts WHERE tag=? AND rating=?")) {
            statement.setString(1, tag == null ? "" : tag);
            statement.setString(2, rating == null ? "" : rating);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to reset Danbooru progress", e);
        }
    }

    /** Returns the Danbooru post ids already collected for one tag and rating. */
    public synchronized List<Integer> danbooruPostIds(String tag, String rating) {
        assertOffUiThread();
        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement statement = reader.prepareStatement("""
                SELECT post_id FROM danbooru_posts WHERE tag=? AND rating=? ORDER BY post_id
                """)) {
            statement.setString(1, tag == null ? "" : tag);
            statement.setString(2, rating == null ? "" : rating);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    ids.add(results.getInt(1));
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read Danbooru post ids", e);
        }
        return List.copyOf(ids);
    }

    /**
     * Finds the smaller photos in one folder which are near-duplicates of a larger one.
     * Photos are considered largest-first, so the first copy of a group is always kept.
     */
    public synchronized List<Long> duplicateIdsInFolder(long folderId, int maxDistance) {
        assertOffUiThread();
        List<Photo> photos = new ArrayList<>(photosInternal(PhotoFilter.folder(folderId)));
        photos.sort(Comparator.comparingLong((Photo photo) -> (long) photo.width() * photo.height()).reversed()
                .thenComparing(Comparator.comparingLong(Photo::byteSize).reversed()));
        Map<Long, Long> hashes = folderHashes(folderId);
        List<Long> kept = new ArrayList<>();
        List<Long> duplicates = new ArrayList<>();
        for (Photo photo : photos) {
            Long hash = hashes.get(photo.id());
            if (hash == null || hash == 0) {
                continue;
            }
            if (ImageHashes.isNearDuplicate(hash, kept, maxDistance)) {
                duplicates.add(photo.id());
            } else {
                kept.add(hash);
            }
        }
        return List.copyOf(duplicates);
    }

    /** Computes hashes for photos which were catalogued before hashing was introduced. */
    public synchronized int ensurePhotoHashes() {
        assertOffUiThread();
        List<long[]> missing = new ArrayList<>();
        try (PreparedStatement statement = reader.prepareStatement("""
                SELECT t.photo_id, t.data FROM thumbnails t
                LEFT JOIN photo_hashes h ON h.photo_id = t.photo_id
                WHERE h.photo_id IS NULL
                """);
                ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                try {
                    missing.add(new long[] {results.getLong("photo_id"), ImageHashes.dHash(results.getBytes("data"))});
                } catch (RuntimeException | IOError | LinkageError ignored) {
                    // Unreadable thumbnails simply stay without a hash.
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read thumbnails for hashing", e);
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT OR IGNORE INTO photo_hashes(photo_id, hash) VALUES(?,?)
                """)) {
            for (long[] entry : missing) {
                statement.setLong(1, entry[0]);
                statement.setLong(2, entry[1]);
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to save image hashes", e);
        }
        return missing.size();
    }

    private long photoHash(long photoId) {
        try (PreparedStatement statement = reader.prepareStatement("SELECT hash FROM photo_hashes WHERE photo_id=?")) {
            statement.setLong(1, photoId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the image hash", e);
        }
    }

    private void setPhotoHash(long photoId, long hash) {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO photo_hashes(photo_id, hash) VALUES(?,?)
                ON CONFLICT(photo_id) DO UPDATE SET hash=excluded.hash
                """)) {
            statement.setLong(1, photoId);
            statement.setLong(2, hash);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to save the image hash", e);
        }
    }

    private Map<Long, Long> folderHashes(long folderId) {
        Map<Long, Long> hashes = new HashMap<>();
        try (PreparedStatement statement = reader.prepareStatement("""
                SELECT p.id, h.hash FROM photos p JOIN photo_hashes h ON h.photo_id = p.id
                WHERE p.folder_id = ?
                """)) {
            statement.setLong(1, folderId);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    hashes.put(results.getLong("id"), results.getLong("hash"));
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read image hashes", e);
        }
        return hashes;
    }

    /**
     * Returns aggregate counters.
     *
     * @return library statistics
     */
    public LibraryStats stats() {
        assertOffUiThread();
        synchronized (readerLock) {
            return statsInternal();
        }
    }

    private LibraryStats statsInternal() {
        long recentSince = Instant.now().minus(RECENT_WINDOW, ChronoUnit.MILLIS).toEpochMilli();
        try (PreparedStatement statement = reader.prepareStatement("""
                SELECT COUNT(*) AS total,
                       COALESCE(SUM(favorite), 0) AS favorites,
                       COALESCE(SUM(CASE WHEN imported_at >= ? THEN 1 ELSE 0 END), 0) AS recent,
                       COALESCE(SUM(byte_size), 0) AS bytes,
                       (SELECT COUNT(*) FROM folders) AS folders
                FROM photos
                """)) {
            statement.setLong(1, recentSince);
            try (ResultSet results = statement.executeQuery()) {
                results.next();
                return new LibraryStats(results.getInt("total"), results.getInt("favorites"), results.getInt("recent"), results.getInt("folders"), results.getLong("bytes"));
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read statistics", e);
        }
    }

    /**
     * Tests whether a file is already cataloged with the given size and modification time.
     *
     * @param key a normalized path key
     * @param size the file size
     * @param modifiedAt the modification time
     * @return true when the catalog row is current
     */
    public synchronized boolean isCurrent(String key, long size, long modifiedAt) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM photos WHERE path_key=? AND byte_size=? AND modified_at=? AND thumbnail_revision>=?")) {
            statement.setString(1, key);
            statement.setLong(2, size);
            statement.setLong(3, modifiedAt);
            statement.setInt(4, THUMBNAIL_REVISION);
            try (ResultSet results = statement.executeQuery()) {
                return results.next();
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to test the catalog entry", e);
        }
    }

    /**
     * Loads every up-to-date file under a scan root in one query so the scanner can compare stamps
     * in memory instead of issuing one {@code SELECT} per file.
     *
     * @param root the scanned directory tree
     * @return the catalog stamp for each current photo, keyed by normalized path key
     */
    public synchronized Map<String, FileStamp> currentFiles(Path root) {
        assertOffUiThread();
        String prefix = PathUtil.prefix(PathUtil.key(root));
        String sql = """
                SELECT path_key, byte_size, modified_at FROM photos
                WHERE thumbnail_revision >= ? AND path_key >= ? AND path_key < ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, THUMBNAIL_REVISION);
            statement.setString(2, prefix);
            statement.setString(3, upperBound(prefix));
            Map<String, FileStamp> stamps = new HashMap<>();
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    stamps.put(results.getString(1), new FileStamp(results.getLong(2), results.getLong(3)));
                }
            }
            return stamps;
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the catalog stamps for " + root, e);
        }
    }

    /**
     * Marks a group of catalog rows as seen by the current full scan. All keys must belong to the
     * same folder, which lets one statement replace hundreds of individual updates.
     *
     * @param keys normalized path keys
     * @param token the scan token
     * @param folderId the folder containing the files
     */
    public synchronized void touchBatch(Collection<String> keys, String token, long folderId) {
        assertOffUiThread();
        if (keys.isEmpty() || token == null) {
            return;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(keys.size(), "?"));
        String sql = "UPDATE photos SET scan_token=?, folder_id=? WHERE path_key IN (" + placeholders + ")";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, token);
            statement.setLong(2, folderId);
            int index = 3;
            for (String key : keys) {
                statement.setString(index++, key);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to touch catalog entries", e);
        }
    }

    /**
     * Marks a catalog row as seen by the current full scan.
     *
     * @param key a normalized path key
     * @param token the scan token
     */
    public synchronized void touch(String key, String token) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET scan_token=? WHERE path_key=?")) {
            statement.setString(1, token);
            statement.setString(2, key);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to touch the catalog entry", e);
        }
    }

    /**
     * Marks a row as seen and moves it to the folder which actually contains the file.
     *
     * @param key a normalized path key
     * @param token the scan token, or null to leave the current token untouched
     * @param folderId the folder containing the file
     */
    public synchronized void touch(String key, String token, long folderId) {
        assertOffUiThread();
        String sql = token == null ? "UPDATE photos SET folder_id=? WHERE path_key=?" : "UPDATE photos SET folder_id=?, scan_token=? WHERE path_key=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, folderId);
            if (token == null) {
                statement.setString(2, key);
            } else {
                statement.setString(2, token);
                statement.setString(3, key);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the catalog entry", e);
        }
    }

    /**
     * Starts a full scan and returns its token.
     *
     * @param folderId the folder being scanned
     * @return a token which must be passed back to {@link #finishScan(long, String)}
     */
    public synchronized String beginScan(long folderId) {
        assertOffUiThread();
        return UUID.randomUUID().toString();
    }

    /**
     * Finishes a full scan and removes rows which were not seen.
     *
     * @param folderId the folder that was scanned
     * @param token the token returned by {@link #beginScan(long)}
     * @return the number of removed rows
     */
    public synchronized int finishScan(long folderId, String token) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM photos WHERE folder_id=? AND (scan_token IS NULL OR scan_token <> ?)")) {
            statement.setLong(1, folderId);
            statement.setString(2, token);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to finish the scan", e);
        }
    }

    /**
     * Finishes a recursive scan of a directory tree and removes rows which were not seen.
     *
     * @param root the scanned directory
     * @param token the token returned by {@link #beginScan(long)}
     * @return the number of removed rows
     */
    public synchronized int finishScanTree(Path root, String token) {
        assertOffUiThread();
        String prefix = PathUtil.prefix(PathUtil.key(root));
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM photos WHERE (scan_token IS NULL OR scan_token <> ?) AND path_key >= ? AND path_key < ?")) {
            statement.setString(1, token);
            statement.setString(2, prefix);
            statement.setString(3, upperBound(prefix));
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to finish the scan of " + root, e);
        }
    }

    /**
     * Records that a folder was scanned now.
     *
     * @param folderId the folder identifier
     */
    public synchronized void markFolderScanned(long folderId) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE folders SET last_scan_at=? WHERE id=?")) {
            statement.setLong(1, System.currentTimeMillis());
            statement.setLong(2, folderId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the folder", e);
        }
    }

    /** One catalog write waiting to be committed. */
    public record PhotoSave(long folderId, Path file, long size, long modifiedAt,
            PhotoImporter.AnalyzedPhoto analyzed, String token, String archivePath, String archiveType, String entryName) {

        /** A regular file on disk. */
        public PhotoSave(long folderId, Path file, long size, long modifiedAt,
                PhotoImporter.AnalyzedPhoto analyzed, String token) {
            this(folderId, file, size, modifiedAt, analyzed, token, null, null, null);
        }
    }

    /**
     * Returns the keys of every virtual photo indexed from one archive. The scanner touches them
     * when the archive itself has not changed, so a plain rescan cannot prune them.
     *
     * @param archivePath the normalized key of the archive file
     * @return the synthetic keys of its entries
     */
    public synchronized List<String> archiveKeys(String archivePath) {
        assertOffUiThread();
        List<String> keys = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("SELECT path_key FROM photos WHERE archive_path=?")) {
            statement.setString(1, archivePath);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    keys.add(results.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the archive entries of " + archivePath, e);
        }
        return keys;
    }

    /**
     * Inserts or updates a catalog row and its thumbnail in its own transaction.
     *
     * @param folderId the owning folder
     * @param file the image file
     * @param size the file size at scan time
     * @param modifiedAt the modification time at scan time
     * @param analyzed the decoded metadata, or null for a file that could not be decoded
     * @param token the current scan token, or null for a watch event
     * @return the photo identifier
     */
    public synchronized long savePhoto(long folderId, Path file, long size, long modifiedAt, PhotoImporter.AnalyzedPhoto analyzed, String token) {
        assertOffUiThread();
        return savePhoto(new PhotoSave(folderId, file, size, modifiedAt, analyzed, token));
    }

    /**
     * Commits one write with its own transaction. Used by watch events, which are too sparse to
     * justify a batch.
     *
     * @param save the write to perform
     * @return the photo identifier
     */
    public synchronized long savePhoto(PhotoSave save) {
        assertOffUiThread();
        try {
            connection.setAutoCommit(false);
            long id = savePhotoInternal(save);
            connection.commit();
            return id;
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to save the photo: " + save.file(), e);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    /**
     * Commits many writes in one transaction. An initial scan saves tens of thousands of photos,
     * and one commit per photo is a substantial cost even in WAL mode.
     *
     * @param saves the writes to perform
     */
    public synchronized void savePhotoBatch(List<PhotoSave> saves) {
        assertOffUiThread();
        if (saves.isEmpty()) {
            return;
        }
        try {
            connection.setAutoCommit(false);
            for (PhotoSave save : saves) {
                savePhotoInternal(save);
            }
            connection.commit();
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to save a batch of " + saves.size() + " photos", e);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    private long savePhotoInternal(PhotoSave save) throws SQLException {
        long folderId = save.folderId();
        Path file = save.file();
        long size = save.size();
        long modifiedAt = save.modifiedAt();
        PhotoImporter.AnalyzedPhoto analyzed = save.analyzed();
        String token = save.token();
        Path normalized = PathUtil.normalize(file);
        String key = PathUtil.key(normalized);
        Exif.Data exif = analyzed == null ? Exif.Data.EMPTY : analyzed.exif();
        long capturedAt = analyzed == null ? modifiedAt : analyzed.capturedAt();
        int width = analyzed == null ? 0 : analyzed.width();
        int height = analyzed == null ? 0 : analyzed.height();
        long durationMillis = analyzed == null ? 0 : analyzed.durationMillis();
        // A negative duration is the retry marker from VideoImporter.failed: leave the row below
        // THUMBNAIL_REVISION so the next scan analyses it again instead of trusting the placeholder.
        int revision = durationMillis < 0 ? 0 : THUMBNAIL_REVISION;
        if (durationMillis < 0) {
            durationMillis = 0;
        }
        long now = System.currentTimeMillis();
        {
            long photoId;
            try (PreparedStatement find = connection.prepareStatement("SELECT id FROM photos WHERE path_key=?")) {
                find.setString(1, key);
                try (ResultSet results = find.executeQuery()) {
                    photoId = results.next() ? results.getLong(1) : -1;
                }
            }
            if (photoId < 0) {
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO photos(folder_id, path, path_key, file_name, extension, byte_size, modified_at,
                            width, height, captured_at, camera_make, camera_model, lens, exposure, aperture, iso,
                            focal_length, orientation, thumbnail_revision, imported_at, scan_token,
                            archive_path, archive_type, entry_name, duration_ms)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    bindCommon(insert, folderId, normalized, key, size, modifiedAt, exif, capturedAt, width, height);
                    insert.setInt(19, revision);
                    insert.setLong(20, now);
                    insert.setString(21, token);
                    insert.setString(22, save.archivePath());
                    insert.setString(23, save.archiveType());
                    insert.setString(24, save.entryName());
                    insert.setLong(25, durationMillis);
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        keys.next();
                        photoId = keys.getLong(1);
                    }
                }
            } else {
                // User-owned properties (favorite, rating, caption) are deliberately not touched.
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE photos SET folder_id=?, path=?, file_name=?, extension=?, byte_size=?, modified_at=?,
                            width=?, height=?, captured_at=?, camera_make=?, camera_model=?, lens=?, exposure=?,
                            aperture=?, iso=?, focal_length=?, orientation=?, thumbnail_revision=?, scan_token=?,
                            archive_path=?, archive_type=?, entry_name=?, duration_ms=?
                        WHERE id=?
                        """)) {
                    update.setLong(1, folderId);
                    update.setString(2, normalized.toString());
                    update.setString(3, normalized.getFileName().toString());
                    update.setString(4, PathUtil.extension(normalized));
                    update.setLong(5, size);
                    update.setLong(6, modifiedAt);
                    update.setInt(7, width);
                    update.setInt(8, height);
                    update.setLong(9, capturedAt);
                    update.setString(10, exif.make());
                    update.setString(11, exif.model());
                    update.setString(12, exif.lens());
                    update.setString(13, exif.exposure());
                    setDouble(update, 14, exif.aperture());
                    setInteger(update, 15, exif.iso());
                    setDouble(update, 16, exif.focalLength());
                    update.setInt(17, exif.orientation());
                    update.setInt(18, revision);
                    update.setString(19, token);
                    update.setString(20, save.archivePath());
                    update.setString(21, save.archiveType());
                    update.setString(22, save.entryName());
                    update.setLong(23, durationMillis);
                    update.setLong(24, photoId);
                    update.executeUpdate();
                }
            }
            if (analyzed != null) {
                try (PreparedStatement thumb = connection.prepareStatement("""
                        INSERT INTO thumbnails(photo_id, width, height, data) VALUES(?,?,?,?)
                        ON CONFLICT(photo_id) DO UPDATE SET width=excluded.width, height=excluded.height, data=excluded.data
                        """)) {
                    thumb.setLong(1, photoId);
                    thumb.setInt(2, analyzed.thumbnailWidth());
                    thumb.setInt(3, analyzed.thumbnailHeight());
                    thumb.setBytes(4, analyzed.thumbnail());
                    thumb.executeUpdate();
                    try {
                        long hash = ImageHashes.dHash(analyzed.thumbnail());
                        try (PreparedStatement hashes = connection.prepareStatement("""
                                INSERT INTO photo_hashes(photo_id, hash) VALUES(?,?)
                                ON CONFLICT(photo_id) DO UPDATE SET hash=excluded.hash
                                """)) {
                            hashes.setLong(1, photoId);
                            hashes.setLong(2, hash);
                            hashes.executeUpdate();
                        }
                    } catch (RuntimeException | IOError | LinkageError ignored) {
                        // A thumbnail which cannot be decoded simply has no similarity hash yet.
                    }
                }
            } else {
                try (PreparedStatement thumb = connection.prepareStatement("DELETE FROM thumbnails WHERE photo_id=?")) {
                    thumb.setLong(1, photoId);
                    thumb.executeUpdate();
                }
            }
            return photoId;
        }
    }

    private void bindCommon(PreparedStatement statement, long folderId, Path file, String key, long size, long modifiedAt, Exif.Data exif, long capturedAt, int width, int height) throws SQLException {
        statement.setLong(1, folderId);
        statement.setString(2, file.toString());
        statement.setString(3, key);
        statement.setString(4, file.getFileName().toString());
        statement.setString(5, PathUtil.extension(file));
        statement.setLong(6, size);
        statement.setLong(7, modifiedAt);
        statement.setInt(8, width);
        statement.setInt(9, height);
        statement.setLong(10, capturedAt);
        statement.setString(11, exif.make());
        statement.setString(12, exif.model());
        statement.setString(13, exif.lens());
        statement.setString(14, exif.exposure());
        setDouble(statement, 15, exif.aperture());
        setInteger(statement, 16, exif.iso());
        setDouble(statement, 17, exif.focalLength());
        statement.setInt(18, exif.orientation());
    }

    /**
     * Marks a catalog row stale so the next scan decodes it again.
     *
     * @param photoId a photo identifier
     */
    public synchronized void invalidate(long photoId) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET byte_size=-1 WHERE id=?")) {
            statement.setLong(1, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to invalidate the photo", e);
        }
    }

    /** Positions in the opening ten seconds start from the beginning instead of resuming. */
    public static final long RESUME_THRESHOLD_MS = 10_000;

    /**
     * Returns every stored playback position, keyed by photo id.
     *
     * @return positions in milliseconds, only for videos which have been played past the threshold
     */
    public synchronized Map<Long, Long> playbackPositions() {
        assertOffUiThread();
        Map<Long, Long> positions = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, playback_position_ms FROM photos WHERE playback_position_ms > ?")) {
            statement.setLong(1, RESUME_THRESHOLD_MS);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    positions.put(results.getLong(1), results.getLong(2));
                }
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the playback positions", e);
        }
        return positions;
    }

    /**
     * Returns where playback of a video last stopped.
     *
     * @param photoId a photo identifier
     * @return milliseconds from the start of the video, or 0 when it has not been played
     */
    public synchronized long playbackPosition(long photoId) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("SELECT playback_position_ms FROM photos WHERE id=?")) {
            statement.setLong(1, photoId);
            try (ResultSet results = statement.executeQuery()) {
                long value = results.next() ? results.getLong(1) : 0;
                return value > RESUME_THRESHOLD_MS ? value : 0;
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the playback position", e);
        }
    }

    /**
     * Remembers where playback of a video stopped. Zero marks a video watched to the end.
     *
     * @param photoId a photo identifier
     * @param millis milliseconds from the start of the video
     */
    public synchronized void savePlaybackPosition(long photoId, long millis) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET playback_position_ms=? WHERE id=?")) {
            statement.setLong(1, millis > RESUME_THRESHOLD_MS ? millis : 0);
            statement.setLong(2, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to save the playback position", e);
        }
    }

    /**
     * Removes a photo from the catalog. The file on disk is not touched.
     *
     * @param photoId a photo identifier
     */
    public synchronized void deletePhoto(long photoId) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM photos WHERE id=?")) {
            statement.setLong(1, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to remove the photo", e);
        }
    }

    /**
     * Removes a catalog row by path.
     *
     * @param key a normalized path key
     * @return true when a row was removed
     */
    public synchronized boolean deletePhoto(String key) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM photos WHERE path_key=?")) {
            statement.setString(1, key);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new LibraryException("Failed to remove the photo", e);
        }
    }

    /**
     * Removes several catalog rows in one transaction. Thumbnail rows disappear through the foreign
     * key cascade; files on disk are not touched.
     *
     * @param photoIds photo identifiers
     * @return the number of removed rows
     */
    public synchronized int deletePhotos(Collection<Long> photoIds) {
        assertOffUiThread();
        List<Long> ids = normalizedIds(photoIds);
        if (ids.isEmpty()) {
            return 0;
        }
        return inTransaction(() -> {
            int deleted = 0;
            for (List<Long> chunk : chunks(ids, 500)) {
                String sql = "DELETE FROM photos WHERE id IN (" + placeholders(chunk.size()) + ")";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    for (int i = 0; i < chunk.size(); i++) {
                        statement.setLong(i + 1, chunk.get(i));
                    }
                    deleted += statement.executeUpdate();
                }
            }
            return deleted;
        });
    }

    /** Sets the same favorite flag on several photos in one transaction. */
    public synchronized void setFavorites(Collection<Long> photoIds, boolean favorite) {
        assertOffUiThread();
        List<Long> ids = normalizedIds(photoIds);
        if (ids.isEmpty()) {
            return;
        }
        inTransaction(() -> {
            for (List<Long> chunk : chunks(ids, 500)) {
                String sql = "UPDATE photos SET favorite=? WHERE id IN (" + placeholders(chunk.size()) + ")";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setBoolean(1, favorite);
                    for (int i = 0; i < chunk.size(); i++) {
                        statement.setLong(i + 2, chunk.get(i));
                    }
                    statement.executeUpdate();
                }
            }
            return null;
        });
    }

    /** Sets several ratings in one transaction. Values outside 0..5 are clamped. */
    public synchronized void setRatings(Map<Long, Integer> ratings) {
        assertOffUiThread();
        if (ratings == null || ratings.isEmpty()) {
            return;
        }
        inTransaction(() -> {
            try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET rating=? WHERE id=?")) {
                for (Map.Entry<Long, Integer> entry : ratings.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) {
                        continue;
                    }
                    statement.setInt(1, Math.max(0, Math.min(5, entry.getValue())));
                    statement.setLong(2, entry.getKey());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    /** Sets several captions in one transaction. Blank captions are stored as null. */
    public synchronized void setCaptions(Map<Long, String> captions) {
        assertOffUiThread();
        if (captions == null || captions.isEmpty()) {
            return;
        }
        inTransaction(() -> {
            try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET caption=? WHERE id=?")) {
                for (Map.Entry<Long, String> entry : captions.entrySet()) {
                    if (entry.getKey() == null) {
                        continue;
                    }
                    String value = entry.getValue();
                    statement.setString(1, value == null || value.isBlank() ? null : value.trim());
                    statement.setLong(2, entry.getKey());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    /**
     * Removes every photo under a directory which is no longer present.
     *
     * @param folderId the owning folder
     * @param directory the deleted directory
     * @return the number of removed rows
     */
    public synchronized int deleteUnder(long folderId, Path directory) {
        assertOffUiThread();
        String prefix = PathUtil.key(directory);
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("SELECT id, path_key FROM photos WHERE folder_id=?")) {
            statement.setLong(1, folderId);
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    String key = results.getString("path_key");
                    if (key.equals(prefix) || key.startsWith(PathUtil.prefix(prefix))) {
                        ids.add(results.getLong("id"));
                    }
                }
            }
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM photos WHERE id=?")) {
                for (long id : ids) {
                    delete.setLong(1, id);
                    delete.addBatch();
                }
                if (!ids.isEmpty()) {
                    delete.executeBatch();
                }
            }
            return ids.size();
        } catch (SQLException e) {
            throw new LibraryException("Failed to remove photos below " + directory, e);
        }
    }

    /**
     * Sets the favorite flag.
     *
     * @param photoId a photo identifier
     * @param favorite the new value
     */
    public synchronized void setFavorite(long photoId, boolean favorite) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET favorite=? WHERE id=?")) {
            statement.setInt(1, favorite ? 1 : 0);
            statement.setLong(2, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the favorite flag", e);
        }
    }

    /**
     * Sets the star rating.
     *
     * @param photoId a photo identifier
     * @param rating a value from 0 to 5
     */
    public synchronized void setRating(long photoId, int rating) {
        assertOffUiThread();
        int value = Math.max(0, Math.min(5, rating));
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET rating=? WHERE id=?")) {
            statement.setInt(1, value);
            statement.setLong(2, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the rating", e);
        }
    }

    /**
     * Sets the caption.
     *
     * @param photoId a photo identifier
     * @param caption the caption, or null to clear it
     */
    public synchronized void setCaption(long photoId, String caption) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("UPDATE photos SET caption=? WHERE id=?")) {
            statement.setString(1, caption == null || caption.isBlank() ? null : caption.trim());
            statement.setLong(2, photoId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to update the caption", e);
        }
    }

    /**
     * Reads an application setting.
     *
     * @param key the setting name
     * @return the stored value, if any
     */
    public Optional<String> setting(String key) {
        assertOffUiThread();
        synchronized (readerLock) {
            return settingInternal(key);
        }
    }

    private Optional<String> settingInternal(String key) {
        try (PreparedStatement statement = reader.prepareStatement("SELECT value FROM settings WHERE key=?")) {
            statement.setString(1, key);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(results.getString(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new LibraryException("Failed to read the setting " + key, e);
        }
    }

    /**
     * Stores an application setting.
     *
     * @param key the setting name
     * @param value the value
     */
    public synchronized void setting(String key, String value) {
        assertOffUiThread();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO settings(key, value) VALUES(?,?)
                ON CONFLICT(key) DO UPDATE SET value=excluded.value
                """)) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new LibraryException("Failed to store the setting " + key, e);
        }
    }

    private Photo mapPhoto(ResultSet results) throws SQLException {
        Double aperture = nullableDouble(results, "aperture");
        Double focalLength = nullableDouble(results, "focal_length");
        Integer iso = nullableInteger(results, "iso");
        return new Photo(results.getLong("id"), results.getLong("folder_id"), results.getString("folder_path"), Path.of(results.getString("path")), results.getString("file_name"), results.getString("extension"), results.getLong("byte_size"), results.getLong("modified_at"), results.getInt("width"), results.getInt("height"), results.getLong("captured_at"), results.getString("camera_make"), results.getString("camera_model"), results.getString("lens"), results.getString("exposure"), aperture, iso, focalLength, results.getInt("orientation"), results.getInt("favorite") != 0, results.getInt("rating"), results.getString("caption"), results.getLong("imported_at"), results.getString("archive_path"), results
                .getString("archive_type"), results.getString("entry_name"), results.getLong("duration_ms"));
    }

    private static Double nullableDouble(ResultSet results, String column) throws SQLException {
        double value = results.getDouble(column);
        return results.wasNull() ? null : value;
    }

    private static Integer nullableInteger(ResultSet results, String column) throws SQLException {
        int value = results.getInt(column);
        return results.wasNull() ? null : value;
    }

    private static void setDouble(PreparedStatement statement, int index, Double value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.REAL);
        } else {
            statement.setDouble(index, value);
        }
    }

    private static void setInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }

    @FunctionalInterface
    private interface SqlWork<T> {

        T run() throws SQLException;
    }

    /** Runs several statements as one commit, rolling back and restoring auto-commit on failure. */
    private <T> T inTransaction(SqlWork<T> work) {
        try {
            connection.setAutoCommit(false);
            T result = work.run();
            connection.commit();
            return result;
        } catch (SQLException e) {
            rollback();
            throw new LibraryException("Failed to commit catalog changes", e);
        } finally {
            autoCommit(true);
        }
    }

    /** Returns the non-null, unique identifiers in a stable order. */
    private static List<Long> normalizedIds(Collection<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                unique.add(id);
            }
        }
        return new ArrayList<>(unique);
    }

    private static List<List<Long>> chunks(List<Long> ids, int size) {
        List<List<Long>> result = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += size) {
            result.add(ids.subList(start, Math.min(start + size, ids.size())));
        }
        return result;
    }

    private static String placeholders(int count) {
        StringBuilder text = new StringBuilder(Math.max(1, count * 2 - 1));
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append('?');
        }
        return text.toString();
    }

    private void rollback() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    @Override
    public synchronized void close() {
        assertOffUiThread();
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA optimize");
            statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
        } catch (SQLException ignored) {
        }
        try {
            if (reader != connection) {
                reader.close();
            }
            connection.close();
        } catch (SQLException ignored) {
        }
    }
}
