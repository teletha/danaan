/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import laevatain.preference.Preferences;

/**
 * Bulk export and import of the application's settings. A backup is a zip holding one JSON file per
 * {@link Preferences} class under {@code preferences/}, plus a format marker. Restoring replaces the
 * whole preference directory so stale values from the current machine cannot survive an import.
 */
public final class SettingsBackup {

    /** The format marker written to every export. */
    private static final String VERSION = "3";

    private static final String VERSION_ENTRY = "version.txt";

    private static final String PREFERENCES_ENTRY = "preferences/";

    private SettingsBackup() {
    }

    /** Writes every application setting to a portable zip file. */
    public static void exportTo(Path file) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            put(zip, VERSION_ENTRY, VERSION.getBytes(StandardCharsets.UTF_8));
            Path directory = Preferences.directory();
            if (Files.isDirectory(directory)) {
                try (Stream<Path> files = Files.list(directory)) {
                    for (Path path : files.filter(SettingsBackup::isJson).sorted().toList()) {
                        put(zip, PREFERENCES_ENTRY + path.getFileName(), Files.readAllBytes(path));
                    }
                }
            }
        }
    }

    /** Replaces the current settings with the contents of a backup file. */
    public static void importFrom(Path file) throws IOException {
        String version = null;
        List<Map.Entry<String, byte[]>> json = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) {
                    continue;
                }
                if (VERSION_ENTRY.equals(name)) {
                    version = new String(zip.readAllBytes(), StandardCharsets.UTF_8).trim();
                } else if (name.startsWith(PREFERENCES_ENTRY) && safeName(name.substring(PREFERENCES_ENTRY
                        .length())) != null) {
                    json.add(Map.entry(name.substring(PREFERENCES_ENTRY.length()), zip.readAllBytes()));
                }
            }
        }
        if (!VERSION.equals(version)) {
            throw new IOException("This file is not a ToyBox settings backup");
        }

        Path directory = Preferences.directory();
        Files.createDirectories(directory);
        try (Stream<Path> files = Files.list(directory)) {
            for (Path path : files.filter(SettingsBackup::isJson).toList()) {
                Files.deleteIfExists(path);
            }
        }
        for (Map.Entry<String, byte[]> entry : json) {
            Files.write(directory.resolve(entry.getKey()), entry.getValue());
        }
        FileListSettings.migrateFromTheme();
        FileListSettings fileList = FileListSettings.get();
        if (Files.notExists(fileList.locate())) {
            fileList.reset();
        }
        AppIconSettings appIcon = AppIconSettings.get();
        if (Files.notExists(appIcon.locate())) {
            appIcon.reset();
        }
        NushellSettings nushell = NushellSettings.get();
        if (Files.notExists(nushell.locate())) {
            nushell.reset();
        }
        Preferences.reload();
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static boolean isJson(Path path) {
        return path.getFileName().toString().endsWith(".json");
    }

    /** Returns the entry name only when it is a plain file name, never a path. */
    private static String safeName(String name) {
        return name != null && !name.isBlank() && !name.contains("/") && !name.contains("\\") && !name.contains("..") && Path
                .of(name).getFileName().toString().equals(name) ? name : null;
    }
}
