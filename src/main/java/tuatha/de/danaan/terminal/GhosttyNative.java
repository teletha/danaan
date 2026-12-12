/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Provisions the official Ghostty VT DLL on first use; only verified bytes reach FFM. */
final class GhosttyNative {

    static final String VERSION = "1.0.2";
    static final String LIBRARY = "ghostty-vt.dll";

    private static final String RELEASE = "https://release.files.ghostty.org/libghostty-vt/" + VERSION + "/";

    // ZIP hashes from the official release SHA256SUMS; DLL hashes computed from those ZIPs.
    private static final Asset X64 = new Asset("x86_64", 6_811_598,
            "f16ec4c167631e7feb24b9793d1f4b8e9b922e959c900dee984b111bb94a8fa8", 2_574_336,
            "45e329af07f076808694cb82aea44495a7bf72cba94d7217b288a2b7dedf29f3");
    private static final Asset ARM64 = new Asset("aarch64", 6_083_148,
            "463f092cd94540580b1e4d3b3e57661b60eceafbf9f74f53ecb2db5eb05cbdd9", 2_077_184,
            "888d3f52d13c1994361ae496f0de3b15e1b82bc8fd2f06b33263d76fc1e1e3c8");

    private static GhosttyBindings bindings;

    private GhosttyNative() {
    }

    /** Only successful loads are cached in memory so a failed download can be retried. */
    static synchronized GhosttyBindings bindings() throws IOException {
        if (bindings == null) {
            Asset asset = platform();
            if (asset == null) {
                throw new IOException("ターミナルは Windows x64 / ARM64 に対応しています。");
            }
            Path library;
            try {
                library = provision(cacheDirectory(asset), asset, GhosttyNative::download);
            } catch (IOException e) {
                throw new IOException("libghostty-vt " + VERSION + " を準備できません: " + e.getMessage(), e);
            }
            try {
                bindings = new GhosttyBindings(library);
            } catch (IllegalCallerException e) {
                throw new IOException("--enable-native-access=ALL-UNNAMED を指定して Danaan を起動してください。", e);
            } catch (IllegalArgumentException | LinkageError e) {
                throw new IOException("libghostty-vt " + VERSION + " を読み込めません。", e);
            }
        }
        return bindings;
    }

    static boolean supported() {
        return platform() != null;
    }

    private static Asset platform() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return null;
        }
        return switch (System.getProperty("os.arch", "").toLowerCase(Locale.ROOT)) {
        case "amd64", "x86_64" -> X64;
        case "aarch64", "arm64" -> ARM64;
        default -> null;
        };
    }

    private static Path cacheDirectory(Asset asset) {
        return laevatain.preference.Preferences.directory().resolve("native").resolve("ghostty-vt").resolve(VERSION)
                .resolve(asset.architecture());
    }

    static Path provision(Path directory, Asset asset, Download source) throws IOException {
        Files.createDirectories(directory);
        Path library = directory.resolve(LIBRARY);
        if (matches(library, asset.librarySize(), asset.libraryHash())) {
            return library;
        }
        Path archive = Files.createTempFile(directory, "ghostty-vt-", ".zip");
        try {
            try (InputStream input = source.open(URI.create(RELEASE + asset.archiveName()))) {
                copyVerified(input, archive, asset.archiveSize(), asset.archiveHash());
            }
            Path extracted = Files.createTempFile(directory, "ghostty-vt-", ".dll");
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                ZipEntry entry = zip.getEntry(asset.directoryName() + "/bin/" + LIBRARY);
                if (entry == null || entry.isDirectory() || entry.getSize() != asset.librarySize()) {
                    throw new IOException("配布 ZIP に所定の " + LIBRARY + " がありません。");
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    copyVerified(input, extracted, asset.librarySize(), asset.libraryHash());
                }
                try {
                    Files.move(extracted, library, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(extracted, library, StandardCopyOption.REPLACE_EXISTING);
                }
                return library;
            } finally {
                Files.deleteIfExists(extracted);
            }
        } finally {
            Files.deleteIfExists(archive);
        }
    }

    private static InputStream download(URI uri) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        return connection.getInputStream();
    }

    private static void copyVerified(InputStream source, Path target, long size, String hash) throws IOException {
        DigestInputStream digest = new DigestInputStream(source, sha256());
        try (OutputStream output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[32 * 1024];
            long remaining = size;
            while (remaining > 0) {
                int read = digest.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    break;
                }
                output.write(buffer, 0, read);
                remaining -= read;
            }
            if (remaining != 0 || digest.read() != -1 || !hash.equals(hex(digest))) {
                throw new IOException("libghostty-vt のサイズまたは SHA-256 が一致しません。");
            }
        }
    }

    private static boolean matches(Path path, long size, String hash) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) != size) {
            return false;
        }
        try (DigestInputStream digest = new DigestInputStream(Files.newInputStream(path), sha256())) {
            return digest.transferTo(OutputStream.nullOutputStream()) == size && hash.equals(hex(digest));
        }
    }

    private static String hex(DigestInputStream digest) {
        return HexFormat.of().formatHex(digest.getMessageDigest().digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    record Asset(String architecture, long archiveSize, String archiveHash, long librarySize, String libraryHash) {
        String directoryName() {
            return "ghostty-vt-" + VERSION + "-" + architecture + "-windows-gnu";
        }

        String archiveName() {
            return directoryName() + ".zip";
        }
    }

    @FunctionalInterface
    interface Download {
        InputStream open(URI uri) throws IOException;
    }
}
