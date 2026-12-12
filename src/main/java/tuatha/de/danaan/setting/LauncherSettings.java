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
package tuatha.de.danaan.setting;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.stream.Collectors;

import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** Preferences for the Windows application launcher, including its scan roots. */
public final class LauncherSettings extends Preferences {

    public enum Modifier implements Labeled {
        NONE("None", 0), CTRL("Ctrl", 2), ALT("Alt", 1), SHIFT("Shift", 4);

        private final String label;

        public final int mask;

        Modifier(String label, int mask) {
            this.label = label;
            this.mask = mask;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public record ScanLocation(Path path, int depth) {
        public ScanLocation {
            path = path.normalize();
            depth = Math.clamp(depth, 1, 8);
        }
    }

    public final Preference<Boolean> globalHotkey = initialize(true).label("Global launcher shortcut")
            .description("Open the launcher even when another application is active.");

    public final Preference<Modifier> modifier = initialize(Modifier.SHIFT).label("Launcher shortcut modifier");

    // Stored as text so the preference control displays the virtual key names in a combo box.
    public final Preference<String> key = initialize("28").label("Launcher shortcut key");

    public final IntPreference width = initialize(420).requireMin(240).requireMax(1200);

    public final Preference<Boolean> showFullPath = initialize(true).label("Show full paths")
            .description("Display the whole path instead of just the file name.");

    public final Preference<String> scanLocations = initialize(encode(defaultLocations()));

    private LauncherSettings() {
        title("Launcher");
        description("Find and open Windows applications and shortcuts.");
        width.label("Launcher width");
        key.literalOptions(keyNames());
    }

    public static LauncherSettings get() {
        return of(LauncherSettings.class);
    }

    public int virtualKey() {
        return number(key.get(), 0x1C);
    }

    public List<ScanLocation> locations() {
        return scanLocations.get().lines().map(LauncherSettings::parseLocation).filter(Objects::nonNull).toList();
    }

    public void locations(List<ScanLocation> roots) {
        scanLocations.set(encode(roots));
    }

    public static Path dianaDirectory() {
        return Path.of(System.getProperty("user.home"), ".diana");
    }

    /** Import the standalone launcher's preferences once, before creating the settings UI. */
    public static void migrateDiana() {
        LauncherSettings settings = get();
        if (Files.exists(settings.locate())) {
            return;
        }
        Path diana = dianaDirectory();
        Path config = diana.resolve("config.properties");
        Path locations = diana.resolve("scanpaths.txt");
        boolean imported = false;
        if (Files.isRegularFile(config)) {
            Properties old = new Properties();
            try (var input = Files.newInputStream(config)) {
                old.load(input);
                settings.width.set(number(old.getProperty("window.width"), settings.width.get()));
                settings.showFullPath.set(Boolean.parseBoolean(old.getProperty("list.fullPath", "true")));
                settings.modifier.set(switch (number(old.getProperty("hotkey.modifier"), 0x10)) {
                    case 0 -> Modifier.NONE;
                    case 0x11 -> Modifier.CTRL;
                    case 0x12 -> Modifier.ALT;
                    default -> Modifier.SHIFT;
                });
                int key = Math.clamp(number(old.getProperty("hotkey.key"), 0x1C), 1, 254);
                settings.key.set(Integer.toString(key));
                imported = true;
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("Diana config: " + e.getMessage());
            }
        }
        if (Files.isRegularFile(locations)) {
            try {
                settings.scanLocations.set(Files.readString(locations));
                imported = true;
            } catch (IOException e) {
                System.err.println("Diana scan locations: " + e.getMessage());
            }
        }
        if (imported) {
            settings.store();
        }
    }

    private static ScanLocation parseLocation(String line) {
        String[] fields = line.split("\t", 2);
        if (fields.length != 2 || fields[1].isBlank()) {
            return null;
        }
        try {
            Path path = Path.of(fields[1]);
            return path.isAbsolute() ? new ScanLocation(path, Integer.parseInt(fields[0])) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String encode(List<ScanLocation> roots) {
        return roots.stream().map(root -> root.depth() + "\t" + root.path()).collect(Collectors.joining("\n"));
    }

    private static List<ScanLocation> defaultLocations() {
        Map<Path, ScanLocation> roots = new LinkedHashMap<>();
        String path = System.getenv("PATH");
        if (path != null) {
            Arrays.stream(path.split(File.pathSeparator)).forEach(folder -> add(roots, folder, 1));
        }
        String startMenu = "\\Microsoft\\Windows\\Start Menu\\Programs";
        add(roots, System.getenv("APPDATA"), startMenu, 4);
        add(roots, System.getenv("ProgramData"), startMenu, 4);
        add(roots, System.getenv("ProgramFiles"), 2);
        add(roots, System.getenv("ProgramFiles(x86)"), 2);
        add(roots, "D:\\Application", 2);
        add(roots, System.getProperty("user.home"), "\\Desktop", 2);
        return List.copyOf(roots.values());
    }

    private static void add(Map<Path, ScanLocation> roots, String folder, String suffix, int depth) {
        if (folder != null && !folder.isBlank()) {
            add(roots, folder + suffix, depth);
        }
    }

    private static void add(Map<Path, ScanLocation> roots, String folder, int depth) {
        if (folder == null || folder.isBlank()) {
            return;
        }
        try {
            Path path = Path.of(folder).normalize();
            if (path.isAbsolute()) {
                roots.putIfAbsent(path, new ScanLocation(path, depth));
            }
        } catch (InvalidPathException ignored) {
        }
    }

    private static int number(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Map<String, String> keyNames() {
        Map<String, String> names = new LinkedHashMap<>();
        Map<Integer, String> special = Map.ofEntries(Map.entry(0x08, "Backspace"), Map.entry(0x09, "Tab"),
                Map.entry(0x0D, "Enter"), Map.entry(0x1B, "Escape"), Map.entry(0x1C, "Convert key"),
                Map.entry(0x1D, "Non-convert key"), Map.entry(0x20, "Space"), Map.entry(0x21, "Page Up"),
                Map.entry(0x22, "Page Down"), Map.entry(0x23, "End"), Map.entry(0x24, "Home"),
                Map.entry(0x25, "Left"), Map.entry(0x26, "Up"), Map.entry(0x27, "Right"), Map.entry(0x28, "Down"),
                Map.entry(0x2D, "Insert"), Map.entry(0x2E, "Delete"));
        special.forEach((code, name) -> names.put(code.toString(), name));
        for (char c = '0'; c <= '9'; c++) {
            names.put(Integer.toString(c), Character.toString(c));
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            names.put(Integer.toString(c), Character.toString(c));
        }
        for (int i = 1; i <= 24; i++) {
            if (i != 12) {
                names.put(Integer.toString(0x6F + i), "F" + i);
            }
        }
        return names;
    }
}
