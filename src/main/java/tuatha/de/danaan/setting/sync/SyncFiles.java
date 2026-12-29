/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.List;
import java.util.Properties;

/** State lives outside settings export. In particular the Google refresh token is owner-only. */
final class SyncFiles {

    private final Path directory;

    SyncFiles(Path directory) {
        this.directory = directory;
    }

    Properties read(String name) throws IOException {
        Path file = path(name);
        Properties result = new Properties();
        if (Files.exists(file, NOFOLLOW_LINKS)) {
            try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
                result.load(input);
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid local synchronization state.", e);
            }
        }
        return result;
    }

    void write(String name, Properties values) throws IOException {
        Path file = path(name);
        Path temporary = Files.createTempFile(directory, ".sync-", ".tmp");
        try {
            ownerOnly(temporary, false);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE, NOFOLLOW_LINKS)) {
                values.store(Channels.newOutputStream(channel), null);
                channel.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    FileChannel lock() throws IOException {
        FileChannel channel = FileChannel.open(path("sync.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE, NOFOLLOW_LINKS);
        try {
            if (channel.tryLock() != null) {
                return channel;
            }
        } catch (OverlappingFileLockException ignored) {
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
        channel.close();
        throw new IOException("Another ToyBox instance is synchronizing settings.");
    }

    private Path path(String name) throws IOException {
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            throw new IOException("Invalid local synchronization directory.");
        }
        ownerOnly(directory, true);
        return directory.resolve(name);
    }

    private static void ownerOnly(Path path, boolean directory) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class, NOFOLLOW_LINKS) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
        } else {
            AclFileAttributeView acl = Files.getFileAttributeView(path, AclFileAttributeView.class, NOFOLLOW_LINKS);
            if (acl == null) {
                throw new IOException("The filesystem cannot protect synchronization credentials.");
            }
            acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
        }
    }
}
