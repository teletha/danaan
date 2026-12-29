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

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import tuatha.de.danaan.setting.GoogleSyncSettings;
import tuatha.de.danaan.setting.sync.GoogleDrive.Account;
import tuatha.de.danaan.setting.sync.GoogleDrive.AuthorizationException;
import tuatha.de.danaan.setting.sync.GoogleDrive.Session;
import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;
import tuatha.de.danaan.util.ImageTransforms;

/** One worker at a time owns the network session and the two local recovery journals. */
public final class GoogleSettingsSync {

    interface Drive {
        boolean available();

        String clientId();

        Session signIn() throws IOException, InterruptedException;

        Session refresh(String token) throws IOException, InterruptedException;

        Account account(Session session) throws IOException, InterruptedException;

        BufferedImage avatar(Account account) throws IOException, InterruptedException;

        Map<String, String> files(Session session) throws IOException, InterruptedException;

        List<String> backgroundFiles(Session session, String hash) throws IOException, InterruptedException;

        byte[] download(Session session, String id) throws IOException, InterruptedException;

        void upload(Session session, String name, byte[] bytes) throws IOException, InterruptedException;
    }

    private final Drive drive;

    private final SyncFiles files;

    private final BackgroundAssets backgrounds;

    private final Map<String, SettingRevision> downloaded = new HashMap<>();

    private static final String CONNECTION = "connection.properties";

    private Session session;

    private String sessionRefresh;

    private Session candidate;

    private Account candidateAccount;

    private Account avatarAccount;

    private BufferedImage avatar;

    private long nextAvatarCheck;

    public GoogleSettingsSync() {
        this(GoogleDrive.configured(), Path.of(System.getProperty("user.home"), ".toybox", "google-settings"));
    }

    GoogleSettingsSync(Drive drive, Path stateDirectory) {
        this.drive = drive;
        this.files = new SyncFiles(stateDirectory);
        this.backgrounds = new BackgroundAssets(stateDirectory.resolve("backgrounds"));
    }

    public record Conflict(String key, String label, String local, List<String> remote, Set<String> heads) {

        public boolean isShortcutProfile() {
            return key.equals(SharedSettings.SHORTCUTS.key);
        }

        public boolean isLauncherHotkey() {
            return key.equals(SharedSettings.GLOBAL_HOTKEY.key);
        }

        public boolean isBackground() {
            return SharedSettings.CONSOLE_BACKGROUND_LIGHT.key.equals(key) || SharedSettings.CONSOLE_BACKGROUND_DARK.key.equals(key);
        }
    }

    public record Result(String account, List<Conflict> conflicts, boolean changed, boolean waitingForHistory,
            boolean backgroundProblem) {
    }

    public boolean available() {
        return drive.available();
    }

    public boolean hasSavedLogin() throws IOException {
        try (var lock = files.lock()) {
            Properties connection = files.read(CONNECTION);
            return connection.containsKey("refresh") && drive.clientId().equals(connection.getProperty("client"));
        }
    }

    public String signIn() throws IOException, InterruptedException {
        Session authenticated = drive.signIn();
        if (authenticated.refreshToken() == null || authenticated.refreshToken().isBlank()) {
            throw new IOException("Google did not grant offline access. Sign in again to enable settings sync.");
        }
        candidateAccount = drive.account(authenticated);
        candidate = authenticated;
        return candidateAccount.label();
    }

    public void enable() throws IOException, InterruptedException {
        try (var lock = files.lock()) {
            enableAccount();
        }
    }

    private void enableAccount() throws IOException, InterruptedException {
        Properties connection = files.read(CONNECTION);
        String id = candidateAccount.id();
        String client = drive.clientId();
        if (!id.equals(connection.getProperty("account")) || !client.equals(connection.getProperty("client"))) {
            if (connection.containsKey("account")) {
                onEdt(() -> {
                    GoogleSyncSettings settings = GoogleSyncSettings.get();
                    settings.syncBackgroundImages.set(false);
                    settings.store();
                    return null;
                });
            }
            // Settings currently in the application may have come from a different account.
            // Rejoining an old account must go through the initial per-item comparison again.
            String journal = journal(client, id);
            Properties state = files.read(journal);
            for (SharedSettings setting : SharedSettings.ALL) {
                if (setting.isBackground()) {
                    String imageJournal = backgroundJournal(journal, setting);
                    Properties imageState = files.read(imageJournal);
                    imageState.clear(); // Require a fresh opt-in and comparison after switching accounts.
                    files.write(imageJournal, imageState);
                    continue;
                }
                state.remove(setting.key + ".value");
                state.remove(setting.key + ".heads");
            }
            state.remove("incoming");
            files.write(journal, state);
        }
        connection.setProperty("account", id);
        connection.setProperty("client", client);
        connection.setProperty("label", candidateAccount.label());
        connection.setProperty("refresh", candidate.refreshToken());
        files.write(CONNECTION, connection);
        session = candidate;
        sessionRefresh = candidate.refreshToken();
        downloaded.clear();
        clearAvatar();
        avatarAccount = candidateAccount;
        cancel();
    }

    public void cancel() {
        candidate = null;
        candidateAccount = null;
    }

    public void disconnect() throws IOException {
        try (var lock = files.lock()) {
            Properties connection = files.read(CONNECTION);
            connection.remove("refresh");
            files.write(CONNECTION, connection);
        }
        session = null;
        sessionRefresh = null;
        downloaded.clear();
        clearAvatar();
    }

    /** Best-effort profile picture for the activity bar. Invoked on the same worker as synchronization. */
    public BufferedImage accountAvatar() throws InterruptedException {
        if (session == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now >= nextAvatarCheck) {
            nextAvatarCheck = now + 10 * 60_000;
            try {
                Account account = avatarAccount;
                avatarAccount = null;
                avatar = drive.avatar(account == null ? drive.account(session) : account);
            } catch (IOException | RuntimeException e) {
                // A profile image is optional, and a failed download must not fail settings sync.
            }
        }
        return avatar;
    }

    private void clearAvatar() {
        avatar = null;
        avatarAccount = null;
        nextAvatarCheck = 0;
    }

    /** A null result indicates an app which has not opted into sync on this machine. */
    public Result synchronize() throws IOException, InterruptedException {
        return synchronize(null, null);
    }

    public Result resolve(Conflict conflict, String value) throws IOException, InterruptedException {
        return synchronize(conflict, value);
    }

    public Map<String, BufferedImage> backgroundPreviews(Conflict conflict) throws IOException, InterruptedException {
        try (var lock = files.lock()) {
            if (!conflict.isBackground() || session == null
                    || !sessionRefresh.equals(files.read(CONNECTION).getProperty("refresh"))
                    || !onEdt(SharedSettings.CONSOLE_BACKGROUND_LIGHT::enabled)) {
                throw new IOException("Console background sync is unavailable.");
            }
            Set<String> values = new LinkedHashSet<>();
            values.add(conflict.local());
            values.addAll(conflict.remote());
            Map<String, BufferedImage> images = new LinkedHashMap<>();
            for (String value : values) {
                String source = backgroundSource(value);
                BufferedImage image = ConsoleBackgrounds.load(source);
                if (!source.isEmpty() && image == null) {
                    throw new IOException("A console background preview is unavailable.");
                }
                images.put(value, image == null ? null : ImageTransforms.scale(image, 260));
            }
            return images;
        }
    }

    private Result synchronize(Conflict resolution, String choice) throws IOException, InterruptedException {
        if (!available()) {
            return null;
        }
        try (var lock = files.lock()) {
            Properties connection = files.read(CONNECTION);
            if (!connection.containsKey("refresh")) {
                return null;
            }
            if (!drive.clientId().equals(connection.getProperty("client"))) {
                throw new GoogleDrive.AuthorizationException("The Google OAuth client changed.");
            }
            return exchange(connection, resolution, choice);
        } catch (GoogleDrive.AuthorizationException expired) {
            session = null;
            throw expired;
        }
    }

    private Result exchange(Properties connection, Conflict resolution, String choice) throws IOException, InterruptedException {
        String token = connection.getProperty("refresh");
        if (!token.equals(sessionRefresh)) {
            session = null;
            downloaded.clear();
            clearAvatar();
        }
        if (session == null || session.expiresAt() <= System.currentTimeMillis() + 60_000) {
            session = drive.refresh(token);
            sessionRefresh = session.refreshToken() == null ? token : session.refreshToken();
            if (!token.equals(sessionRefresh)) {
                connection.setProperty("refresh", sessionRefresh);
                files.write(CONNECTION, connection);
            }
        }
        String journal = journal(connection.getProperty("client"), connection.getProperty("account"));
        Properties state = files.read(journal);
        Map<String, SettingRevision> revisions = readRevisions();
        boolean changed = recover(journal, state, revisions);

        List<Conflict> conflicts = new ArrayList<>();
        boolean waiting = false;
        boolean backgroundProblem = false;
        for (SharedSettings setting : SharedSettings.ALL) {
            boolean enabled = onEdt(setting::enabled);
            String settingJournal = journal;
            Properties settingState = state;
            try {
                if (setting.isBackground()) {
                    settingJournal = backgroundJournal(journal, setting);
                    settingState = files.read(settingJournal);
                    if (enabled) {
                        changed |= recover(settingJournal, settingState, revisions);
                    } else {
                        discardBackgroundWork(settingJournal, settingState);
                    }
                }
                if (!enabled) {
                    continue;
                }
                SettingResult result = exchangeSetting(setting, settingJournal, settingState, revisions, resolution, choice, conflicts);
                changed |= result == SettingResult.APPLIED;
                waiting |= result == SettingResult.WAITING;
            } catch (BackgroundProblem e) {
                // Each background has its own journal, so a missing image cannot stop other settings.
                backgroundProblem = true;
            }
        }
        return new Result(connection.getProperty("label"), List.copyOf(conflicts), changed, waiting, backgroundProblem);
    }

    private enum SettingResult {
        APPLIED, WAITING, UNCHANGED
    }

    private boolean recover(String journal, Properties state, Map<String, SettingRevision> revisions) throws IOException, InterruptedException {
        SettingRevision pending = readRecord(state, "outgoing");
        if (pending != null) {
            publish(journal, state, revisions, pending);
        }
        return finishIncoming(journal, state);
    }

    private SettingResult exchangeSetting(SharedSettings setting, String journal, Properties state,
            Map<String, SettingRevision> revisions, Conflict resolution, String choice, List<Conflict> conflicts)
            throws IOException, InterruptedException {
        String key = setting.key;
        String local = readSetting(setting);
        String baseline = state.getProperty(key + ".value");
        Set<String> known = SettingRevision.ids(state.getProperty(key + ".heads", ""));
        List<SettingRevision> heads = SettingRevision.heads(key, revisions.values(), known);
        if (heads == null) {
            return SettingResult.WAITING;
        }
        Set<String> parents = new LinkedHashSet<>();
        Set<String> values = new LinkedHashSet<>();
        for (SettingRevision head : heads) {
            if (!onEdt(() -> setting.valid.test(head.value()))) {
                if (setting.isBackground()) {
                    throw new BackgroundProblem(new IOException("Invalid console background reference."));
                }
                throw new IOException("A cloud setting has a value this version of ToyBox cannot use.");
            }
            parents.add(head.id());
            values.add(head.value());
        }
        if (resolution != null && key.equals(resolution.key) && parents.equals(resolution.heads)
                && local.equals(resolution.local) && (local.equals(choice) || values.contains(choice))) {
            if (setting.isBackground()) {
                backgroundSource(choice);
            }
            // Recover the explicit choice if a restart happens after the revision reaches Drive.
            SettingRevision revision = SettingRevision.create(key, choice, parents);
            stageIncoming(state, revision, local);
            publish(journal, state, revisions, revision);
            return finishIncoming(journal, state) ? SettingResult.APPLIED : SettingResult.UNCHANGED;
        }
        if (heads.isEmpty()) {
            publishSetting(setting, journal, state, revisions, local, Set.of());
            return SettingResult.UNCHANGED;
        }
        if (baseline == null && !values.equals(Set.of(local))) {
            conflicts.add(new Conflict(key, setting.label, local, List.copyOf(values), Set.copyOf(parents)));
            return SettingResult.UNCHANGED;
        }
        if (baseline != null && !local.equals(baseline) && !values.equals(Set.of(local))) {
            // Parent a local change to the heads this machine had actually seen.
            Set<String> observed = values.equals(Set.of(baseline)) ? parents : known;
            SettingRevision revision = publishSetting(setting, journal, state, revisions, local, observed);
            if (observed.equals(parents)) {
                return SettingResult.UNCHANGED;
            }
            heads = SettingRevision.heads(key, revisions.values(), Set.of(revision.id()));
            parents.clear();
            values.clear();
            for (SettingRevision head : heads) {
                parents.add(head.id());
                values.add(head.value());
            }
        }
        if (values.size() > 1) {
            conflicts.add(new Conflict(key, setting.label, local, List.copyOf(values), Set.copyOf(parents)));
            return SettingResult.UNCHANGED;
        }
        String value = values.iterator().next();
        if (local.equals(value)) {
            if (!parents.equals(known) || !value.equals(baseline)) {
                acknowledge(state, key, value, parents);
                files.write(journal, state);
            }
            return SettingResult.UNCHANGED;
        }
        if (setting.isBackground()) {
            backgroundSource(value);
        }
        stageIncoming(state, SettingRevision.create(key, value, parents), local);
        files.write(journal, state);
        return finishIncoming(journal, state) ? SettingResult.APPLIED : SettingResult.UNCHANGED;
    }

    private SettingRevision publishSetting(SharedSettings setting, String journal, Properties state,
            Map<String, SettingRevision> revisions, String value, Set<String> parents) throws IOException, InterruptedException {
        SettingRevision revision = SettingRevision.create(setting.key, value, parents);
        publish(journal, state, revisions, revision);
        return revision;
    }

    private String readSetting(SharedSettings setting) throws IOException, InterruptedException {
        String value = onEdt(setting.read);
        return setting.isBackground() ? backgroundReference(value) : value;
    }

    private String backgroundReference(String source) throws BackgroundProblem {
        try {
            return backgrounds.reference(source);
        } catch (IOException e) {
            throw new BackgroundProblem(e);
        }
    }

    private void uploadBackground(String reference) throws IOException, InterruptedException {
        if (!BackgroundAssets.isImage(reference)) {
            return;
        }
        try {
            if (!backgrounds.contains(reference)) {
                backgroundSource(reference);
            }
            byte[] content = backgrounds.bytes(reference);
            for (String id : drive.backgroundFiles(session, reference)) {
                try {
                    if (Arrays.equals(content, drive.download(session, id))) {
                        return;
                    }
                } catch (AuthorizationException e) {
                    throw e;
                } catch (IOException ignored) {
                    // Try another copy or repair the remote asset with the verified local payload.
                }
            }
            requireBackgroundOptIn();
            drive.upload(session, GoogleDrive.BACKGROUND_PREFIX + reference, content);
        } catch (AuthorizationException e) {
            throw e;
        } catch (IOException e) {
            throw new BackgroundProblem(e);
        }
    }

    private String backgroundSource(String reference) throws IOException, InterruptedException {
        try {
            if (BackgroundAssets.isImage(reference) && !backgrounds.contains(reference)) {
                List<String> candidates = drive.backgroundFiles(session, reference);
                if (candidates.isEmpty()) {
                    throw new IOException("The console background has not reached Google Drive yet.");
                }
                // Immutable uploads can have duplicates after a retry; a valid copy is sufficient.
                IOException failure = null;
                for (String id : candidates) {
                    try {
                        backgrounds.accept(reference, drive.download(session, id));
                        failure = null;
                        break;
                    } catch (AuthorizationException e) {
                        throw e;
                    } catch (IOException e) {
                        failure = e;
                    }
                }
                if (failure != null) {
                    throw failure;
                }
            }
            return backgrounds.source(reference);
        } catch (AuthorizationException e) {
            throw e;
        } catch (IOException e) {
            throw new BackgroundProblem(e);
        }
    }

    private static final class BackgroundProblem extends IOException {
        BackgroundProblem(IOException cause) {
            super("A console background could not be synchronized.", cause);
        }
    }

    private static void requireBackgroundOptIn() throws IOException, InterruptedException {
        if (!onEdt(SharedSettings.CONSOLE_BACKGROUND_LIGHT::enabled)) {
            throw new BackgroundProblem(new IOException("Console background sync is disabled."));
        }
    }

    private Map<String, SettingRevision> readRevisions() throws IOException, InterruptedException {
        Map<String, SettingRevision> revisions = new LinkedHashMap<>();
        Map<String, String> listed = drive.files(session);
        downloaded.keySet().retainAll(listed.keySet());
        for (var file : listed.entrySet()) {
            SettingRevision revision = downloaded.get(file.getKey());
            if (revision == null) {
                revision = SettingRevision.decode(new String(drive.download(session, file.getKey()), UTF_8));
                if (!file.getValue().equals(GoogleDrive.PREFIX + revision.id())) {
                    throw new IOException("Unexpected setting revision name.");
                }
                downloaded.put(file.getKey(), revision);
            }
            SettingRevision duplicate = revisions.putIfAbsent(revision.id(), revision);
            if (duplicate != null && !duplicate.equals(revision)) {
                throw new IOException("Conflicting copies of the same setting revision.");
            }
        }
        return revisions;
    }

    private void publish(String journal, Properties state, Map<String, SettingRevision> revisions, SettingRevision revision)
            throws IOException, InterruptedException {
        String encoded = revision.encode();
        state.setProperty("outgoing", encoded);
        files.write(journal, state);
        if (!revision.equals(revisions.get(revision.id()))) {
            if (isBackground(revision)) {
                requireBackgroundOptIn();
                uploadBackground(revision.value());
                requireBackgroundOptIn();
            }
            drive.upload(session, GoogleDrive.PREFIX + revision.id(), encoded.getBytes(UTF_8));
            revisions.put(revision.id(), revision);
        }
        acknowledge(state, revision.key(), revision.value(), Set.of(revision.id()));
        state.remove("outgoing");
        files.write(journal, state);
    }

    private static void stageIncoming(Properties state, SettingRevision revision, String local) throws IOException {
        state.setProperty("incoming", revision.encode());
        state.setProperty("incoming.from", local);
    }

    private static boolean isBackground(SettingRevision revision) {
        return SharedSettings.CONSOLE_BACKGROUND_LIGHT.key.equals(revision.key())
                || SharedSettings.CONSOLE_BACKGROUND_DARK.key.equals(revision.key());
    }

    private void discardBackgroundWork(String journal, Properties state) throws IOException {
        if (state.containsKey("outgoing") || state.containsKey("incoming")) {
            state.remove("outgoing");
            state.remove("incoming");
            state.remove("incoming.from");
            files.write(journal, state);
        }
    }

    private boolean finishIncoming(String journal, Properties state) throws IOException, InterruptedException {
        if (state.containsKey("outgoing")) {
            return false; // The resolution must reach Drive before its local value is applied.
        }
        SettingRevision incoming = readRecord(state, "incoming");
        if (incoming == null) {
            return false;
        }
        SharedSettings setting = SharedSettings.ALL.stream().filter(item -> item.key.equals(incoming.key())).findFirst()
                .orElseThrow(() -> new IOException("Unknown pending setting."));
        String source = state.getProperty("incoming.from");
        if (!onEdt(() -> setting.valid.test(incoming.value()))) {
            throw new IOException("Invalid pending setting.");
        }
        String actual = setting.isBackground() ? applyIncomingBackground(setting, incoming.value(), source) : onEdt(() -> {
            String current = setting.read.get();
            if (current.equals(source) && !incoming.value().equals(source)) {
                setting.apply.accept(incoming.value());
            }
            return current;
        });
        boolean published = SettingRevision.ids(state.getProperty(setting.key + ".heads", "")).contains(incoming.id());
        if (published || source.equals(actual) || incoming.value().equals(actual)) {
            Set<String> heads = published ? Set.of(incoming.id()) : incoming.parents();
            acknowledge(state, setting.key, incoming.value(), heads);
        }
        state.remove("incoming");
        state.remove("incoming.from");
        files.write(journal, state);
        return source.equals(actual) && !source.equals(incoming.value());
    }

    private String applyIncomingBackground(SharedSettings setting, String reference, String source) throws IOException, InterruptedException {
        String localFile = backgroundSource(reference);
        String current = onEdt(setting.read);
        String actual = backgroundReference(current);
        if (!source.equals(actual) || source.equals(reference)) {
            return actual;
        }
        return onEdt(() -> {
            if (!setting.enabled() || !Objects.equals(setting.read.get(), current)) {
                return null;
            }
            setting.apply.accept(localFile);
            return actual;
        });
    }

    private static SettingRevision readRecord(Properties state, String name) throws IOException {
        String text = state.getProperty(name);
        return text == null ? null : SettingRevision.decode(text);
    }

    private static void acknowledge(Properties state, String key, String value, Set<String> heads) {
        state.setProperty(key + ".value", value);
        state.setProperty(key + ".heads", String.join(",", heads));
    }

    private static String journal(String client, String account) {
        return "state-" + UUID.nameUUIDFromBytes((client + "\n" + account).getBytes(UTF_8)) + ".properties";
    }

    private static String backgroundJournal(String accountJournal, SharedSettings setting) {
        return setting.key + "-" + accountJournal;
    }

    private static <T> T onEdt(Supplier<T> action) throws IOException, InterruptedException {
        FutureTask<T> task = new FutureTask<>(action::get);
        SwingUtilities.invokeLater(task);
        try {
            return task.get();
        } catch (ExecutionException e) {
            throw new IOException("ToyBox could not apply the shared setting.", e.getCause());
        }
    }
}
