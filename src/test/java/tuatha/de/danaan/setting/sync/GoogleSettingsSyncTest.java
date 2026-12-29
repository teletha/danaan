/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Color;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.DanaanActions;
import tuatha.de.danaan.launcher.LauncherWindow;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.FileListSettings;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.GoogleSyncSettings;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.setting.NotificationSettings;
import tuatha.de.danaan.setting.SettingsBackup;
import tuatha.de.danaan.setting.sync.GoogleDrive.Account;
import tuatha.de.danaan.setting.sync.GoogleDrive.Session;

class GoogleSettingsSyncTest {

    @TempDir
    Path directory;

    private final MemoryDrive drive = new MemoryDrive();

    private String previousDirectory;

    private int previousFont;

    private int previousHeight;

    private String previousLightImage;

    private String previousDarkImage;

    private boolean previousImageSync;

    @BeforeEach
    void isolatePreferences() throws Exception {
        previousDirectory = System.getProperty("PreferenceDirectory");
        System.setProperty("PreferenceDirectory", directory.resolve("prefs").toString());
        previousFont = FileListSettings.get().fileListFontSize.get();
        previousHeight = FileListSettings.get().fileListRowHeight.get();
        ConsoleSettings console = ConsoleSettings.get();
        previousLightImage = console.backgroundImageLight.get();
        previousDarkImage = console.backgroundImageDark.get();
        previousImageSync = GoogleSyncSettings.get().syncBackgroundImages.get();
        SwingUtilities.invokeAndWait(() -> {
            FileListSettings.get().fileListFontSize.set(12);
            FileListSettings.get().fileListRowHeight.set(30);
            console.backgroundImageLight.set(BackgroundAssets.DEFAULT_SOURCE);
            console.backgroundImageDark.set("");
            GoogleSyncSettings.get().syncBackgroundImages.set(false);
        });
    }

    @AfterEach
    void restorePreferences() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FileListSettings.get().fileListFontSize.set(previousFont);
            FileListSettings.get().fileListRowHeight.set(previousHeight);
            FileListSettings.get().store();
            ConsoleSettings console = ConsoleSettings.get();
            console.backgroundImageLight.set(previousLightImage);
            console.backgroundImageDark.set(previousDarkImage);
            GoogleSyncSettings.get().syncBackgroundImages.set(previousImageSync);
            GoogleSyncSettings.get().store();
            console.store();
        });
        if (previousDirectory == null) {
            System.clearProperty("PreferenceDirectory");
        } else {
            System.setProperty("PreferenceDirectory", previousDirectory);
        }
    }

    @Test
    void offlineEditsToDifferentSettingsAreMergedAfterRestart() throws Exception {
        connect().synchronize();
        drive.remote("file-list-row-height", "40");
        SwingUtilities.invokeAndWait(() -> FileListSettings.get().fileListFontSize.set(16));

        GoogleSettingsSync.Result result = newSync().synchronize();

        assertTrue(result.conflicts().isEmpty());
        assertTrue(result.changed());
        assertEquals(40, FileListSettings.get().fileListRowHeight.get());
        assertEquals("16", drive.heads("file-list-font-size").getFirst().value());
    }

    @Test
    void concurrentEditsStayDivergedUntilTheUserChooses() throws Exception {
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        drive.remote("file-list-font-size", "18");
        SwingUtilities.invokeAndWait(() -> FileListSettings.get().fileListFontSize.set(16));

        GoogleSettingsSync.Conflict conflict = sync.synchronize().conflicts().getFirst();

        assertEquals("16", conflict.local());
        assertEquals(Set.of("16", "18"), Set.copyOf(conflict.remote()));
        assertEquals(2, drive.heads("file-list-font-size").size());
        assertTrue(sync.resolve(conflict, "18").conflicts().isEmpty());
        assertEquals(18, FileListSettings.get().fileListFontSize.get());
        assertEquals("18", drive.heads("file-list-font-size").getFirst().value());
        assertTrue(newSync().synchronize().conflicts().isEmpty());
    }

    @Test
    void retriesLostResolutionResponseWithoutPublishingTheOldLocalValue() throws Exception {
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        drive.remote("file-list-font-size", "18");
        SwingUtilities.invokeAndWait(() -> FileListSettings.get().fileListFontSize.set(16));
        GoogleSettingsSync.Conflict conflict = sync.synchronize().conflicts().getFirst();
        drive.loseResponse = true;

        assertThrows(IOException.class, () -> sync.resolve(conflict, "18"));
        assertEquals(16, FileListSettings.get().fileListFontSize.get());
        int uploaded = drive.content.size();

        assertTrue(newSync().synchronize().conflicts().isEmpty());
        assertEquals(uploaded, drive.content.size());
        assertEquals(18, FileListSettings.get().fileListFontSize.get());
        assertEquals("18", drive.heads("file-list-font-size").getFirst().value());
    }

    @Test
    void firstConnectionRequiresReviewBeforeReplacingADifferentLocalValue() throws Exception {
        drive.add(SettingRevision.create("file-list-font-size", "18", Set.of()));
        GoogleSettingsSync sync = connect();
        GoogleSettingsSync.Conflict conflict = sync.synchronize().conflicts().getFirst();

        assertEquals("12", conflict.local());
        assertEquals(12, FileListSettings.get().fileListFontSize.get());
        assertEquals("18", drive.heads("file-list-font-size").getFirst().value());
        assertTrue(sync.resolve(conflict, conflict.local()).conflicts().isEmpty());
        assertEquals("12", drive.heads("file-list-font-size").getFirst().value());
    }

    @Test
    void changingAccountsDoesNotUploadUntilTheSecondAccountIsEnabled() throws Exception {
        GoogleSettingsSync first = connect();
        first.synchronize();
        assertTrue(newSync().hasSavedLogin());
        first.disconnect();
        assertFalse(newSync().hasSavedLogin());

        MemoryDrive secondDrive = new MemoryDrive("user-2");
        GoogleSettingsSync second = new GoogleSettingsSync(secondDrive, directory.resolve("sync"));
        second.signIn();

        assertFalse(second.hasSavedLogin());
        assertNull(second.synchronize());
        assertTrue(secondDrive.content.isEmpty());
        assertFalse(drive.content.isEmpty());

        second.enable();
        assertTrue(second.hasSavedLogin());
        assertTrue(second.synchronize().conflicts().isEmpty());
        assertEquals("12", secondDrive.heads("file-list-font-size").getFirst().value());
    }

    @Test
    void profilePhotoFollowsTheSignedInAccountAndIsNotRetrievedOnEveryPoll() throws Exception {
        drive.avatar = new BufferedImage(24, 24, BufferedImage.TYPE_INT_RGB);
        GoogleSettingsSync sync = connect();
        assertSame(drive.avatar, sync.accountAvatar());
        assertSame(drive.avatar, sync.accountAvatar());
        assertEquals(1, drive.avatarRequests);

        sync.disconnect();
        assertNull(sync.accountAvatar());
        assertEquals(1, drive.avatarRequests);
    }

    @Test
    void profilePhotoMustUseAnHttpsGoogleImageHost() {
        String avatar = "https://lh3.googleusercontent.com/profile";
        assertEquals(URI.create(avatar), GoogleDrive.avatarUri(avatar));
        assertNull(GoogleDrive.avatarUri("http://lh3.googleusercontent.com/profile"));
        assertNull(GoogleDrive.avatarUri("https://lh3.googleusercontent.com.example.com/profile"));
        assertNull(GoogleDrive.avatarUri("https://lh3.googleusercontent.com:8080/profile"));
    }

    @Test
    void downloadsAdditionalSettingsWithoutChangingLocalConsolePaths() throws Exception {
        Map<SharedSettings, String> saved = new LinkedHashMap<>();
        for (SharedSettings setting : List.of(SharedSettings.FILE_HIDE_HIDDEN, SharedSettings.FILE_SIZE_UNIT,
                SharedSettings.CONSOLE_FONT_SIZE, SharedSettings.CONSOLE_FIT_DARK, SharedSettings.NOTIFICATION_DURATION,
                SharedSettings.NOTIFICATION_TERMINAL, SharedSettings.SHORTCUTS)) {
            saved.put(setting, setting.read.get());
        }
        String localBackground = ConsoleSettings.get().backgroundImageDark.get();
        try {
            GoogleSettingsSync sync = connect();
            sync.synchronize();
            boolean hide = !FileSettings.hideHidden();
            boolean terminal = !NotificationSettings.get().terminal.get();
            KeyStroke shortcut = KeyStroke.getKeyStroke(KeyEvent.VK_F6, InputEvent.CTRL_DOWN_MASK);
            String profile = ActionId.FILE_OPEN_TERMINAL.id() + "=" + KeyEvent.VK_F6 + ":" + InputEvent.CTRL_DOWN_MASK;
            drive.remote("file-hide-hidden", Boolean.toString(hide));
            drive.remote("file-size-unit", "DECIMAL");
            drive.remote("console-font-size", "32");
            drive.remote("console-fit-dark", "CONTAIN");
            drive.remote("notification-duration", "21");
            drive.remote("notification-terminal", Boolean.toString(terminal));
            drive.remote("shortcut-profile", profile);
            drive.add(SettingRevision.create("console-background-image-dark", "/another-machine/background.jpg", Set.of()));

            assertTrue(sync.synchronize().conflicts().isEmpty());
            assertEquals(hide, FileSettings.hideHidden());
            assertEquals(FileSettings.SizeUnit.DECIMAL, FileSettings.sizeUnit());
            assertEquals(32, ConsoleSettings.get().fontSize.get());
            assertEquals(ConsoleSettings.Fit.CONTAIN, ConsoleSettings.get().backgroundFitDark.get());
            assertEquals(21, NotificationSettings.get().timeoutSeconds.get());
            assertEquals(terminal, NotificationSettings.get().terminal.get());
            assertEquals(List.of(shortcut), DanaanActions.SHORTCUTS.shortcuts(ActionId.FILE_OPEN_TERMINAL));
            assertEquals(localBackground, ConsoleSettings.get().backgroundImageDark.get());

            SwingUtilities.invokeAndWait(() -> DanaanActions.SHORTCUTS.setShortcuts(ActionId.FILE_OPEN_TERMINAL, List.of()));
            assertTrue(sync.synchronize().conflicts().isEmpty());
            assertEquals("", drive.heads("shortcut-profile").getFirst().value());
        } finally {
            SwingUtilities.invokeAndWait(() -> saved.forEach((setting, value) -> setting.apply.accept(value)));
        }
    }

    @Test
    void aCollidingCloudShortcutProfileDoesNotOverwriteLocalBindings() throws Exception {
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        String before = DanaanActions.shortcutProfile();
        String collision = ActionId.FILE_OPEN_TERMINAL.id() + "=" + KeyEvent.VK_Q + ":" + InputEvent.CTRL_DOWN_MASK;
        drive.remote("shortcut-profile", collision);

        assertThrows(IOException.class, sync::synchronize);
        assertEquals(before, DanaanActions.shortcutProfile());
    }

    @Test
    void windowsHotkeySyncUpdatesTheSharedCombinationButKeepsTheLocalOverride() throws Exception {
        assumeTrue(LauncherWindow.supported());
        LauncherSettings launcher = LauncherSettings.get();
        String previous = LauncherSettings.globalHotkeyProfile();
        boolean oldOverride = launcher.localHotkeyOverride.get();
        String oldLocalKey = launcher.localHotkeyKey.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                launcher.globalHotkey.set(true);
                launcher.modifier.set(LauncherSettings.Modifier.CTRL);
                launcher.key.set("65");
                launcher.localHotkeyOverride.set(true);
                launcher.localHotkeyKey.set("67");
            });
            String initial = LauncherSettings.globalHotkeyProfile();
            GoogleSettingsSync sync = connect();
            sync.synchronize();
            SwingUtilities.invokeAndWait(() -> {
                launcher.modifier.set(LauncherSettings.Modifier.ALT);
                launcher.key.set("66");
            });
            drive.remote("windows-launcher-hotkey", LauncherSettings.globalHotkeyProfile());
            SwingUtilities.invokeAndWait(() -> LauncherSettings.applyGlobalHotkeyProfile(initial));

            assertTrue(sync.synchronize().changed());
            assertEquals(LauncherSettings.Modifier.ALT, launcher.modifier.get());
            assertEquals("66", launcher.key.get());
            assertTrue(launcher.localHotkeyOverride.get());
            assertEquals("67", launcher.localHotkeyKey.get());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                LauncherSettings.applyGlobalHotkeyProfile(previous);
                launcher.localHotkeyOverride.set(oldOverride);
                launcher.localHotkeyKey.set(oldLocalKey);
                launcher.store();
            });
        }
    }

    @Test
    void backgroundSyncIsOptInAndSharesTheSameAssetAcrossBothThemes() throws Exception {
        GoogleSettingsSync sync = connect();
        Path image = picture();
        ConsoleSettings console = ConsoleSettings.get();
        SwingUtilities.invokeAndWait(() -> {
            console.backgroundImageLight.set(image.toString());
            console.backgroundImageDark.set(image.toString());
        });

        sync.synchronize();
        assertTrue(drive.heads("console-background-light-v1").isEmpty());
        assertTrue(drive.heads("console-background-dark-v1").isEmpty());
        assertFalse(drive.names.values().stream().anyMatch(name -> name.startsWith(GoogleDrive.BACKGROUND_PREFIX)));

        SwingUtilities.invokeAndWait(() -> GoogleSyncSettings.get().syncBackgroundImages.set(true));
        assertFalse(sync.synchronize().backgroundProblem());
        String hash = drive.heads("console-background-light-v1").getFirst().value();
        assertTrue(BackgroundAssets.isImage(hash));
        assertEquals(hash, drive.heads("console-background-dark-v1").getFirst().value());
        assertEquals(1, drive.backgroundFiles(null, hash).size());
        assertEquals(image.toString(), console.backgroundImageLight.get());

        SwingUtilities.invokeAndWait(() -> {
            console.backgroundImageLight.set("");
            console.backgroundImageDark.set("");
        });
        GoogleSettingsSync receiver = new GoogleSettingsSync(drive, directory.resolve("receiver"));
        receiver.signIn();
        receiver.enable();
        GoogleSettingsSync.Conflict conflict = receiver.synchronize().conflicts().getFirst();
        assertNotNull(receiver.backgroundPreviews(conflict).get(hash));
        assertTrue(receiver.resolve(conflict, hash).changed());
        Path received = Path.of(console.backgroundImageLight.get());
        assertTrue(Files.isRegularFile(received));
        assertNotEquals(image, received);
    }

    @Test
    void settingsBackupsDoNotTransferPermissionToUploadBackgrounds() throws Exception {
        GoogleSyncSettings settings = GoogleSyncSettings.get();
        SwingUtilities.invokeAndWait(() -> {
            settings.syncBackgroundImages.set(true);
            settings.store();
        });
        assertTrue(Files.isRegularFile(settings.locate()));

        Path backup = directory.resolve("settings.zip");
        SettingsBackup.exportTo(backup);
        try (ZipFile zip = new ZipFile(backup.toFile())) {
            assertFalse(zip.stream().anyMatch(entry -> entry.getName().endsWith("/options.json")));
        }
    }

    @Test
    void aMissingBackgroundKeepsTheCurrentImageAndRetriesWhenTheAssetArrives() throws Exception {
        ConsoleSettings console = ConsoleSettings.get();
        SwingUtilities.invokeAndWait(() -> GoogleSyncSettings.get().syncBackgroundImages.set(true));
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        BackgroundAssets remote = new BackgroundAssets(directory.resolve("remote"));
        String reference = remote.reference(picture().toString());
        drive.remote("console-background-light-v1", reference);

        assertTrue(sync.synchronize().backgroundProblem());
        assertEquals(BackgroundAssets.DEFAULT_SOURCE, console.backgroundImageLight.get());

        drive.upload(null, GoogleDrive.BACKGROUND_PREFIX + reference, remote.bytes(reference));
        assertTrue(sync.synchronize().changed());
        assertTrue(Files.isRegularFile(Path.of(console.backgroundImageLight.get())));
    }

    @Test
    void aCorruptNamedAssetIsRepairedBeforeTheRevisionIsPublished() throws Exception {
        Path image = picture();
        String hash = new BackgroundAssets(directory.resolve("prepared")).reference(image.toString());
        drive.upload(null, GoogleDrive.BACKGROUND_PREFIX + hash, new byte[] {1, 2, 3});
        SwingUtilities.invokeAndWait(() -> {
            GoogleSyncSettings.get().syncBackgroundImages.set(true);
            ConsoleSettings.get().backgroundImageLight.set(image.toString());
        });

        assertFalse(connect().synchronize().backgroundProblem());
        assertEquals(hash, drive.heads("console-background-light-v1").getFirst().value());
        assertEquals(2, drive.backgroundFiles(null, hash).size());
    }

    @Test
    void interruptedBackgroundUploadRecoversTheCachedBytesAfterTheOriginalIsRemoved() throws Exception {
        ConsoleSettings console = ConsoleSettings.get();
        SwingUtilities.invokeAndWait(() -> GoogleSyncSettings.get().syncBackgroundImages.set(true));
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        Path image = picture();
        SwingUtilities.invokeAndWait(() -> console.backgroundImageLight.set(image.toString()));
        drive.loseResponse = true;
        assertTrue(sync.synchronize().backgroundProblem());
        assertEquals(BackgroundAssets.DEFAULT, drive.heads("console-background-light-v1").getFirst().value());
        Files.delete(image);

        newSync().synchronize();
        String hash = drive.heads("console-background-light-v1").getFirst().value();
        assertTrue(BackgroundAssets.isImage(hash));
        assertEquals(1, drive.backgroundFiles(null, hash).size());
    }

    @Test
    void anImageSelectedDuringDownloadIsNotOverwritten() throws Exception {
        ConsoleSettings console = ConsoleSettings.get();
        SwingUtilities.invokeAndWait(() -> GoogleSyncSettings.get().syncBackgroundImages.set(true));
        GoogleSettingsSync sync = connect();
        sync.synchronize();
        BackgroundAssets remote = new BackgroundAssets(directory.resolve("remote"));
        Path nextLocal = picture();
        String reference = remote.reference(picture("remote.png", Color.BLUE).toString());
        drive.upload(null, GoogleDrive.BACKGROUND_PREFIX + reference, remote.bytes(reference));
        drive.remote("console-background-light-v1", reference);
        drive.onBackgroundDownload = () -> {
            try {
                SwingUtilities.invokeAndWait(() -> console.backgroundImageLight.set(nextLocal.toString()));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        };

        assertFalse(sync.synchronize().changed());
        assertEquals(nextLocal.toString(), console.backgroundImageLight.get());
    }

    private Path picture() throws IOException {
        return picture("picture.png", Color.ORANGE);
    }

    private Path picture(String name, Color color) throws IOException {
        Path file = directory.resolve(name);
        BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, 24, 24);
        } finally {
            graphics.dispose();
        }
        assertTrue(ImageIO.write(image, "png", file.toFile()));
        return file;
    }

    private GoogleSettingsSync newSync() {
        return new GoogleSettingsSync(drive, directory.resolve("sync"));
    }

    private GoogleSettingsSync connect() throws Exception {
        GoogleSettingsSync sync = newSync();
        sync.signIn();
        sync.enable();
        return sync;
    }

    private static final class MemoryDrive implements GoogleSettingsSync.Drive {

        private final String accountId;

        private final Map<String, byte[]> content = new LinkedHashMap<>();

        private final Map<String, String> names = new LinkedHashMap<>();

        private boolean loseResponse;

        private Runnable onBackgroundDownload;

        private BufferedImage avatar;

        private int avatarRequests;

        private MemoryDrive() {
            this("user-1");
        }

        private MemoryDrive(String accountId) {
            this.accountId = accountId;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public String clientId() {
            return "desktop-client";
        }

        @Override
        public Session signIn() {
            return new Session("access", "refresh", Long.MAX_VALUE);
        }

        @Override
        public Session refresh(String token) {
            assertEquals("refresh", token);
            return signIn();
        }

        @Override
        public Account account(Session session) {
            return new Account(accountId, accountId, null);
        }

        @Override
        public BufferedImage avatar(Account account) {
            avatarRequests++;
            return avatar;
        }

        @Override
        public Map<String, String> files(Session session) {
            Map<String, String> settings = new LinkedHashMap<>();
            names.forEach((id, name) -> {
                if (name.startsWith(GoogleDrive.PREFIX)) {
                    settings.put(id, name);
                }
            });
            return settings;
        }

        @Override
        public List<String> backgroundFiles(Session session, String hash) {
            String filename = GoogleDrive.BACKGROUND_PREFIX + hash;
            return names.entrySet().stream().filter(entry -> entry.getValue().equals(filename)).map(Map.Entry::getKey).toList();
        }

        @Override
        public byte[] download(Session session, String id) {
            if (onBackgroundDownload != null && names.get(id).startsWith(GoogleDrive.BACKGROUND_PREFIX)) {
                Runnable callback = onBackgroundDownload;
                onBackgroundDownload = null;
                callback.run();
            }
            return content.get(id);
        }

        @Override
        public void upload(Session session, String name, byte[] bytes) throws IOException {
            String id = Integer.toString(names.size());
            names.put(id, name);
            content.put(id, bytes);
            if (loseResponse) {
                loseResponse = false;
                throw new IOException("Simulated loss after Drive accepted upload");
            }
        }

        private void remote(String key, String value) throws IOException {
            add(SettingRevision.create(key, value, Set.of(heads(key).getFirst().id())));
        }

        private void add(SettingRevision revision) throws IOException {
            upload(signIn(), GoogleDrive.PREFIX + revision.id(), revision.encode().getBytes(UTF_8));
        }

        private List<SettingRevision> heads(String key) throws IOException {
            List<SettingRevision> revisions = new ArrayList<>();
            for (String id : files(null).keySet()) {
                revisions.add(SettingRevision.decode(new String(content.get(id), UTF_8)));
            }
            return SettingRevision.heads(key, revisions, Set.of());
        }
    }
}
