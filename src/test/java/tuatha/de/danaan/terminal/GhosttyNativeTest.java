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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.terminal.GhosttyNative;
import tuatha.de.danaan.terminal.GhosttyNative.Asset;

class GhosttyNativeTest {

    private static final byte[] DLL = {2, 3, 5, 7};

    @TempDir
    Path directory;

    @Test
    void replacesCorruptCacheAndReusesVerifiedFileWithoutDownloading() throws IOException {
        byte[] archive = archive(DLL);
        Asset asset = asset(archive);
        Path dll = directory.resolve(GhosttyNative.LIBRARY);
        Files.write(dll, new byte[DLL.length]);

        assertEquals(dll, GhosttyNative.provision(directory, asset, url -> {
            assertEquals("https", url.getScheme());
            assertEquals("release.files.ghostty.org", url.getHost());
            assertEquals("/libghostty-vt/1.0.2/ghostty-vt-1.0.2-x86_64-windows-gnu.zip", url.getPath());
            return new ByteArrayInputStream(archive);
        }));
        assertArrayEquals(DLL, Files.readAllBytes(dll));
        assertEquals(dll, GhosttyNative.provision(directory, asset, url -> fail("verified cache should be reused")));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void rejectsChangedArchiveWithoutInstallingAnything() throws IOException {
        byte[] archive = archive(DLL);
        Asset asset = asset(archive);
        archive[0] ^= 1;
        assertThrows(IOException.class,
                () -> GhosttyNative.provision(directory, asset, url -> new ByteArrayInputStream(archive)));
        assertEmpty();
    }

    @Test
    void rejectsWrongLibraryEvenWhenItsArchiveHashMatches() throws IOException {
        byte[] archive = archive(new byte[DLL.length]);
        assertThrows(IOException.class,
                () -> GhosttyNative.provision(directory, asset(archive), url -> new ByteArrayInputStream(archive)));
        assertEmpty();
    }

    private void assertEmpty() throws IOException {
        assertFalse(Files.exists(directory.resolve(GhosttyNative.LIBRARY)));
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    private static Asset asset(byte[] archive) {
        return new Asset("x86_64", archive.length, hash(archive), DLL.length, hash(DLL));
    }

    private static byte[] archive(byte[] dll) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("ghostty-vt-1.0.2-x86_64-windows-gnu/bin/" + GhosttyNative.LIBRARY));
            zip.write(dll);
        }
        return bytes.toByteArray();
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
