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

import kiss.Variable;
import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** Preferences for the Windows application launcher, including its scan roots. */
public final class LauncherSettings extends Preferences {

    /** Whether the effective launcher shortcut could be registered on this PC. */
    public static final Variable<Boolean> GLOBAL_HOTKEY_AVAILABLE = Variable.of(true);

    private static final int DEFAULT_KEY = 0x1C;

    private static final int MIN_KEY = 1;

    private static final int MAX_KEY = 254;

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

    public final Preference<Boolean> localHotkeyOverride = initialize(false)
            .label("Use a shortcut specific to this PC")
            .description("Ignore the shared launcher shortcut on this PC and use the local shortcut below.");

    public final Preference<Boolean> localHotkeyEnabled = initialize(true).label("Local launcher shortcut")
            .description("Open the launcher even when another application is active.");

    public final Preference<Modifier> localHotkeyModifier = initialize(Modifier.SHIFT)
            .label("Local launcher shortcut modifier");

    public final Preference<String> localHotkeyKey = initialize("28").label("Local launcher shortcut key");

    public final IntPreference width = initialize(420).requireMin(240).requireMax(1200);

    public final Preference<Boolean> showFullPath = initialize(true).label("Show full paths")
            .description("Display the whole path instead of just the file name.");

    public final Preference<String> scanLocations = initialize(encode(defaultLocations()));

    private LauncherSettings() {
        title("Launcher");
        description("Find and open Windows applications and shortcuts.");
        width.label("Launcher width");
        key.literalOptions(keyNames());
        localHotkeyKey.literalOptions(keyNames());
    }

    public static LauncherSettings get() {
        return of(LauncherSettings.class);
    }

    public int virtualKey() {
        return Math.clamp(number(key.get(), DEFAULT_KEY), MIN_KEY, MAX_KEY);
    }

    public int localVirtualKey() {
        return Math.clamp(number(localHotkeyKey.get(), DEFAULT_KEY), MIN_KEY, MAX_KEY);
    }

    /** The shared global launcher shortcut profile, encoding its enabled state, modifier and key together. */
    public static String globalHotkeyProfile() {
        LauncherSettings settings = get();
        synchronized (LauncherSettings.class) {
            return "enabled=" + settings.globalHotkey.get() + ";modifier=" + settings.modifier.get().name()
                    + ";key=" + settings.virtualKey();
        }
    }

    /** An empty profile is valid and means the default launcher shortcut. */
    public static boolean validGlobalHotkeyProfile(String profile) {
        return profile != null && (profile.isEmpty() || parseGlobalHotkeyProfile(profile) != null);
    }

    /** A key caption for the sync conflict dialog; an empty caption means disabled. */
    public static String globalHotkeyCaption(String profile) {
        LauncherSettings settings = get();
        Profile binding = profile.isEmpty()
                ? new Profile(settings.globalHotkey.defaultValue(), settings.modifier.defaultValue(), DEFAULT_KEY)
                : parseGlobalHotkeyProfile(profile);
        if (binding == null || !binding.enabled()) {
            return "";
        }
        String code = Integer.toString(binding.key());
        String key = keyNames().getOrDefault(code, code);
        return binding.modifier() == Modifier.NONE ? key : binding.modifier().label() + "+" + key;
    }

    /** Applies a shared launcher shortcut profile to the existing global shortcut preferences. */
    public static void applyGlobalHotkeyProfile(String profile) {
        if (!validGlobalHotkeyProfile(profile)) {
            throw new IllegalArgumentException("Invalid global hotkey profile");
        }
        LauncherSettings settings = get();
        boolean enabled;
        Modifier modifier;
        int key;
        if (profile.isEmpty()) {
            enabled = settings.globalHotkey.defaultValue();
            modifier = settings.modifier.defaultValue();
            key = Math.clamp(number(settings.key.defaultValue(), DEFAULT_KEY), MIN_KEY, MAX_KEY);
        } else {
            Profile parsed = parseGlobalHotkeyProfile(profile);
            enabled = parsed.enabled();
            modifier = parsed.modifier();
            key = parsed.key();
        }
        synchronized (LauncherSettings.class) {
            settings.globalHotkey.set(enabled);
            settings.modifier.set(modifier);
            settings.key.set(Integer.toString(key));
            settings.store();
        }
    }

    private record Profile(boolean enabled, Modifier modifier, int key) {
    }

    /** Returns the parsed profile, or null when the profile is empty or invalid. */
    private static Profile parseGlobalHotkeyProfile(String profile) {
        if (profile == null || profile.isEmpty()) {
            return null;
        }
        String[] parts = profile.split(";", -1);
        if (parts.length != 3) {
            return null;
        }
        Boolean enabled = null;
        Modifier modifier = null;
        Integer key = null;
        for (String part : parts) {
            String[] entry = part.split("=", -1);
            if (entry.length != 2) {
                return null;
            }
            switch (entry[0]) {
            case "enabled" -> {
                if (enabled != null || !(entry[1].equals("true") || entry[1].equals("false"))) {
                    return null;
                }
                enabled = Boolean.parseBoolean(entry[1]);
            }
            case "modifier" -> {
                if (modifier != null || !validModifier(entry[1])) {
                    return null;
                }
                modifier = Modifier.valueOf(entry[1]);
            }
            case "key" -> {
                if (key != null || !entry[1].matches("[1-9][0-9]{0,2}")) {
                    return null;
                }
                int code = Integer.parseInt(entry[1]);
                if (code < MIN_KEY || code > MAX_KEY) {
                    return null;
                }
                key = code;
            }
            default -> {
                return null;
            }
            }
        }
        return enabled != null && modifier != null && key != null ? new Profile(enabled, modifier, key) : null;
    }

    private static boolean validModifier(String value) {
        try {
            Modifier.valueOf(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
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
