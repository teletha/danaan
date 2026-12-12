/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import laevatain.preference.Theme;
import laevatain.preference.ThemeSettings;

/**
 * Selects a Noto Sans face for the active interface language when the user has not chosen a font.
 * <p>
 * An installed copy is always preferred. Otherwise the face is downloaded once from Google Fonts
 * and
 * cached under the application's data directory, so later starts are offline. Every font found in
 * that cache is registered before a decision is made: a family the user later picked explicitly
 * must
 * still exist after a restart. All of this runs off the event dispatch thread before any window is
 * built, and a network or font error simply falls back to the host's own fonts.
 * </p>
 * <p>
 * The Google Fonts CJK files are variable fonts whose default instance Java reports with a "Thin"
 * suffix, for example {@code Noto Sans JP Thin}. Java renders that instance at regular weight — the
 * same ink as an installed Noto Sans JP — so only the name shown in the settings list differs.
 * </p>
 * <p>
 * Fonts come from the Google Fonts repository under the SIL Open Font License. The licence is
 * stored next to each downloaded file.
 * </p>
 */
public final class AutoFont {

    /** Fixed, allow-listed source; no user input reaches the URL. */
    private static final String BASE = "https://raw.githubusercontent.com/google/fonts/main/ofl/";

    private static final int CONNECT_MS = 4_000;

    private static final int READ_MS = 10_000;

    /** A slow trickle must not hold up the window: give up and fall back to the host's fonts. */
    private static final int TOTAL_MS = 20_000;

    /** Noto Sans SC is the largest face offered here; leave room for future updates. */
    private static final long MAX_BYTES = 32L * 1024 * 1024;

    /** A face to try for the interface language, plus the glyph which proves it can render it. */
    private record Source(String directory, String fontFile, String prefix, String family, char sample) {
    }

    private static final Map<String, Source> SOURCES = Map
            .of("ja", new Source("notosansjp", "NotoSansJP%5Bwght%5D.ttf", "NotoSansJP", "Noto Sans JP", '日'), "ko", new Source("notosanskr", "NotoSansKR%5Bwght%5D.ttf", "NotoSansKR", "Noto Sans KR", '한'), "zh-CN", new Source("notosanssc", "NotoSansSC%5Bwght%5D.ttf", "NotoSansSC", "Noto Sans SC", '中'), "zh-TW", new Source("notosanstc", "NotoSansTC%5Bwght%5D.ttf", "NotoSansTC", "Noto Sans TC", '中'));

    /**
     * Latin, Greek and Cyrillic interface languages all use the regular Noto Sans variable font.
     */
    private static final Source LATIN = new Source("notosans", "NotoSans%5Bwdth,wght%5D.ttf", "NotoSans", "Noto Sans", 'A');

    private AutoFont() {
    }

    /**
     * Installs the face matching {@code language} and returns the family to use, or null when the
     * user has an explicit font or neither an installed nor a downloadable face was available. Call
     * this before {@link Theme#install()} and off the event dispatch thread.
     */
    public static String install(String language) {
        registerCached();

        if (!ThemeSettings.get().fontFamily.get().isBlank()) {
            return null; // An explicit choice always wins.
        }

        Source source = sourceFor(language);
        String installed = installed(source);
        if (installed != null) {
            return installed;
        }

        String cached = cached(source);
        if (cached != null) {
            return cached;
        }

        Path file = file(source);
        try {
            download(source, file);
            Font font = load(file);
            if (font == null || !font.canDisplay(source.sample())) {
                Files.deleteIfExists(file);
                return null;
            }
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
            return font.getFamily(Locale.ROOT);
        } catch (IOException | FontFormatException | RuntimeException e) {
            System.err.println("AutoFont: " + e);
            return null;
        }
    }

    /**
     * Accepts both the exact codes from {@code Language.SUPPORTS} and locale tags such as
     * {@code ja-JP} or {@code zh-Hant}.
     */
    private static Source sourceFor(String language) {
        if (language == null) {
            return LATIN;
        }
        Source exact = SOURCES.get(language);
        if (exact != null) {
            return exact;
        }
        if (language.regionMatches(true, 0, "zh", 0, 2)) {
            return language.regionMatches(true, 0, "zh-TW", 0, 5) || language.regionMatches(true, 0, "zh-Hant", 0, 7) || language
                    .regionMatches(true, 0, "zh-HK", 0, 5) ? SOURCES.get("zh-TW") : SOURCES.get("zh-CN");
        }
        for (Map.Entry<String, Source> entry : SOURCES.entrySet()) {
            if (language.regionMatches(true, 0, entry.getKey(), 0, entry.getKey().length())) {
                return entry.getValue();
            }
        }
        return LATIN;
    }

    /** Makes every previously downloaded face available again, whatever the saved preference is. */
    private static void registerCached() {
        Path directory = directory();
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var files = Files.list(directory)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                String name = path.getFileName().toString();
                if (!name.endsWith(".ttf") && !name.endsWith(".otf")) {
                    continue;
                }
                try {
                    Font font = load(path);
                    if (font != null) {
                        GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
                    }
                } catch (IOException | FontFormatException | RuntimeException e) {
                    System.err.println("AutoFont: cannot use cached " + name + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("AutoFont: cannot read font cache: " + e.getMessage());
        }
    }

    /** Reuses an installed face when it actually has the glyphs of the interface language. */
    private static String installed(Source source) {
        Set<String> families = new HashSet<>(Arrays
                .asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT)));
        if (!families.contains(source.family())) {
            return null;
        }
        return new Font(source.family(), Font.PLAIN, 13).canDisplay(source.sample()) ? source.family() : null;
    }

    /** Returns the family of an already downloaded face, discarding a corrupt cache file. */
    private static String cached(Source source) {
        Path path = file(source);
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            Font font = load(path);
            if (font != null && font.canDisplay(source.sample())) {
                GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
                return font.getFamily(Locale.ROOT);
            }
            Files.deleteIfExists(path);
        } catch (IOException | FontFormatException e) {
            System.err.println("AutoFont: discarding corrupt cache: " + e.getMessage());
        }
        return null;
    }

    private static Path file(Source source) {
        return directory().resolve(source.prefix() + ".ttf");
    }

    private static Font load(Path file) throws IOException, FontFormatException {
        return Font.createFont(Font.TRUETYPE_FONT, file.toFile());
    }

    /** Downloads a face to a temporary file, checks it, then puts it in place with its licence. */
    private static void download(Source source, Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling(file.getFileName() + ".part");
        try {
            try (InputStream in = open(BASE + source.directory() + "/" + source.fontFile()).getInputStream();
                    OutputStream out = Files.newOutputStream(part)) {
                byte[] buffer = new byte[16_384];
                long deadline = System.currentTimeMillis() + TOTAL_MS;
                long total = 0;
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    total += read;
                    if (total > MAX_BYTES) {
                        throw new IOException("font is too large: " + total + " bytes");
                    }
                    if (System.currentTimeMillis() > deadline) {
                        throw new IOException("font download timed out after " + total + " bytes");
                    }
                    out.write(buffer, 0, read);
                }
            }
            try (InputStream check = Files.newInputStream(part)) {
                byte[] magic = check.readNBytes(4);
                if (magic.length < 4 || !isFont(magic)) {
                    throw new IOException("downloaded file is not a font");
                }
            }
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
        try {
            Path license = directory().resolve(source.prefix() + "-OFL.txt");
            if (!Files.exists(license)) {
                try (InputStream in = open(BASE + source.directory() + "/OFL.txt").getInputStream();
                        OutputStream out = Files.newOutputStream(license)) {
                    in.transferTo(out);
                }
            }
        } catch (IOException e) {
            // The font is usable; a missing local copy of the licence is worth a warning only.
            System.err.println("AutoFont: licence was not saved: " + e.getMessage());
        }
    }

    private static URLConnection open(String url) throws IOException {
        URLConnection connection = URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(CONNECT_MS);
        connection.setReadTimeout(READ_MS);
        connection.setUseCaches(false);
        return connection;
    }

    /** TrueType, OpenType/CFF and the old {@code true} signature all start with a known magic. */
    private static boolean isFont(byte[] magic) {
        return magic[0] == 0 && (magic[1] & 0xff) == 1 && magic[2] == 0 && magic[3] == 0 || magic[0] == 'O' && magic[1] == 'T' && magic[2] == 'T' && magic[3] == 'O' || magic[0] == 't' && magic[1] == 'r' && magic[2] == 'u' && magic[3] == 'e';
    }

    /** Shares the application's data directory with the library database. */
    private static Path directory() {
        return laevatain.preference.Preferences.directory().resolve("fonts");
    }
}
