/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.ui;

import java.awt.AlphaComposite;
import java.awt.Dimension;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.KeyStroke;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;

import kiss.Disposable;
import kiss.Variable;
import laevatain.action.ActionPresentation;
import laevatain.component.ARXButton;
import laevatain.component.ARXFlexPanel;
import laevatain.composite.ARXSettingsPane;
import laevatain.composite.PreferenceControls;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.Language;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.DanaanActions;
import tuatha.de.danaan.setting.GoogleSyncSettings;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.setting.sync.GoogleDrive.AuthorizationException;
import tuatha.de.danaan.setting.sync.GoogleSettingsSync;
import tuatha.de.danaan.setting.sync.GoogleSettingsSync.Conflict;
import tuatha.de.danaan.setting.sync.GoogleSettingsSync.Result;

/** Settings actions and status; account and Drive operations always run off the Swing thread. */
final class GoogleSettingsControls {

    private static final int AVATAR_SIZE = 34;

    private final GoogleSettingsSync sync = new GoogleSettingsSync();

    private final Variable<String> status = Variable.of("");

    private final ARXButton signIn = button("Sign in with Google", this::signIn);

    private final ARXButton syncNow = button("Sync now", this::sync);

    private final ARXButton resolve = button("Review conflicts", this::resolve);

    private final ARXButton disconnect = button("Disconnect Google", this::disconnect);

    private final JComponent backgroundOptIn = PreferenceControls.input(GoogleSyncSettings.get().syncBackgroundImages);

    private final JComponent parent;

    private final Runnable applied;

    private ARXButton accountIndicator;

    private BufferedImage accountAvatar;

    private ImageIcon accountAvatarIcon;

    private boolean busy;

    private boolean connected;

    private boolean reconnect;

    private boolean prompting;

    private List<Conflict> conflicts = List.of();

    GoogleSettingsControls(JComponent parent, Runnable applied) {
        this.parent = parent;
        this.applied = applied;
        updateStatus(null);
        if (sync.available()) {
            Timer timer = new Timer(60_000, event -> {
                if (!reconnect) {
                    sync();
                }
            });
            timer.start();
            SwingUtilities.invokeLater(this::sync);
        }
    }

    ARXSettingsPane.Text status() {
        return new ARXSettingsPane.Text("", status);
    }

    JComponent buttons() {
        ARXFlexPanel panel = new ARXFlexPanel().gap(6).spacer();
        panel.add(signIn);
        panel.add(syncNow);
        panel.add(resolve);
        panel.add(disconnect);
        return panel;
    }

    ARXSettingsPane.Row backgroundRow() {
        return ARXSettingsPane.row(ARXSettingsPane.Text.of("Sync console background images"),
                ARXSettingsPane.Text.of("Upload this device's console background images to your Google Drive when settings sync is enabled."),
                backgroundOptIn)
                .keywords("google", "drive", "sync", "console", "background", "image", "upload");
    }

    JComponent accountIndicator(Runnable openSettings) {
        accountIndicator = new AccountButton(openSettings);
        updateAccountIndicator();
        return accountIndicator;
    }

    /** An icon-only account control with no opaque button background. */
    private static final class AccountButton extends ARXButton {

        AccountButton(Runnable action) {
            super((String) null, null, Variant.SECONDARY, action, true);
            setFocusable(true);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setBorder(null);
            setBackground(null);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            // ARXButton.applyStyle() reinstalls a border and fill; remove them after each theme update.
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setBorder(null);
            setBackground(null);
        }

        @Override
        protected void paintComponent(java.awt.Graphics graphics) {
            // Draw only the icon; no square button fill or focus ring.
            if (getIcon() != null) {
                var icon = getIcon();
                icon.paintIcon(this, graphics, (getWidth() - icon.getIconWidth()) / 2,
                        (getHeight() - icon.getIconHeight()) / 2);
            }
        }
    }

    private void signIn() {
        run(sync::signIn, account -> {
            int confirm = prompt(() -> JOptionPane.showConfirmDialog(parent,
                    text("Sync with {0}? Shared settings without a saved value will be uploaded to this account.", account),
                    text("Settings sync"), JOptionPane.OK_CANCEL_OPTION));
            if (confirm == JOptionPane.OK_OPTION) {
                run(() -> {
                    try {
                        sync.enable();
                        SwingUtilities.invokeLater(() -> {
                            updateAvatar(null);
                            markSignedIn();
                        });
                        return synchronizeWithAvatar();
                    } finally {
                        sync.cancel();
                    }
                }, this::updateStatus);
            } else {
                sync.cancel();
            }
        });
    }

    private void sync() {
        boolean restoreLogin = !connected && !reconnect;
        run(() -> {
            if (restoreLogin && sync.hasSavedLogin()) {
                SwingUtilities.invokeLater(this::markSignedIn);
            }
            return synchronizeWithAvatar();
        }, this::updateStatus);
    }

    private Result synchronizeWithAvatar() throws IOException, InterruptedException {
        try {
            return sync.synchronize();
        } finally {
            BufferedImage image = sync.accountAvatar();
            SwingUtilities.invokeLater(() -> updateAvatar(image));
        }
    }

    private void markSignedIn() {
        connected = true;
        reconnect = false;
        updateButtons();
    }

    private void disconnect() {
        run(() -> {
            sync.disconnect();
            return null;
        }, ignored -> updateStatus(null));
    }

    private void resolve() {
        if (conflicts.isEmpty()) {
            return;
        }
        Conflict conflict = conflicts.getFirst();
        if (conflict.isBackground()) {
            run(() -> sync.backgroundPreviews(conflict), images -> resolveBackground(conflict, images));
            return;
        }
        record Choice(String value, String caption) {
            @Override
            public String toString() {
                return caption;
            }
        }
        String differentRemote = conflict.remote().stream().filter(value -> !value.equals(conflict.local())).findFirst().orElse(conflict.local());
        Choice local = new Choice(conflict.local(), text("This device: {0}", display(conflict, conflict.local(), differentRemote)));
        List<Choice> options = new ArrayList<>();
        options.add(local);
        for (String value : conflict.remote()) {
            if (!value.equals(conflict.local())) {
                options.add(new Choice(value, text("Google Drive: {0}", display(conflict, value, conflict.local()))));
            }
        }
        Choice choice = (Choice) prompt(() -> JOptionPane.showInputDialog(parent,
                text("Choose the value to keep on every device for {0}.", text(conflict.label())),
                text("Review conflicts"), JOptionPane.QUESTION_MESSAGE, null, options.toArray(), local));
        if (choice != null) {
            run(() -> sync.resolve(conflict, choice.value()), this::updateStatus);
        }
    }

    private void resolveBackground(Conflict conflict, Map<String, BufferedImage> images) {
        List<String> values = List.copyOf(images.keySet());
        JComboBox<String> choices = new JComboBox<>();
        for (int index = 0; index < values.size(); index++) {
            choices.addItem(index == 0 ? text("This device") : text("Google Drive image {0}", index));
        }
        JLabel preview = new JLabel("", JLabel.CENTER);
        preview.setPreferredSize(new Dimension(270, 270));
        Runnable show = () -> {
            BufferedImage image = images.get(values.get(choices.getSelectedIndex()));
            preview.setIcon(image == null ? null : new ImageIcon(image));
            preview.setText(image == null ? text("No background image") : "");
        };
        choices.addActionListener(event -> show.run());
        show.run();
        ARXFlexPanel panel = new ARXFlexPanel().vertical().gap(8);
        panel.add(choices);
        panel.add(preview);
        int result = prompt(() -> JOptionPane.showConfirmDialog(parent, panel, text(conflict.label()), JOptionPane.OK_CANCEL_OPTION));
        if (result == JOptionPane.OK_OPTION) {
            String chosen = values.get(choices.getSelectedIndex());
            run(() -> sync.resolve(conflict, chosen), this::updateStatus);
        }
    }

    private static String display(Conflict conflict, String value, String other) {
        if (conflict.isLauncherHotkey()) {
            String keys = LauncherSettings.globalHotkeyCaption(value);
            return keys.isEmpty() ? text("Off") : keys;
        }
        if (!conflict.isShortcutProfile()) {
            return value.isEmpty() ? text("System default") : value;
        }
        Map<ActionId, List<KeyStroke>> profile = DanaanActions.shortcutProfileSnapshot(value);
        Map<ActionId, List<KeyStroke>> comparison = DanaanActions.shortcutProfileSnapshot(other);
        List<ActionId> different = DanaanActions.SHORTCUTS.actions().stream()
                .filter(action -> !profile.get(action).equals(comparison.get(action))).toList();
        if (different.isEmpty()) {
            return text("Shortcuts");
        }
        List<String> summary = new ArrayList<>();
        for (ActionId action : different.stream().limit(3).toList()) {
            String keys = ActionPresentation.shortcutsText(profile.get(action));
            summary.add(text(action.label()) + ": " + (keys.isEmpty() ? text("Unassigned") : keys));
        }
        return String.join(", ", summary) + (different.size() > 3 ? "…" : "");
    }

    private void updateStatus(Result result) {
        connected = result != null;
        reconnect = false;
        conflicts = result == null ? List.of() : result.conflicts();
        if (!connected) {
            updateAvatar(null);
        }
        if (!sync.available()) {
            status.set(text("Google sign-in is not configured in this build."));
        } else if (!connected) {
            status.set(text("Not connected to Google Drive."));
        } else if (!conflicts.isEmpty()) {
            status.set(text("Settings need review: {0}", conflicts.size()));
        } else if (result.backgroundProblem()) {
            status.set(text("A console background could not be synchronized. The current image is still in use."));
        } else if (result.waitingForHistory()) {
            status.set(text("Waiting for Google Drive to list recent changes."));
        } else {
            status.set(text("Synced with {0}", result.account()));
        }
        if (result != null && result.changed()) {
            applied.run();
        }
        updateButtons();
    }

    private void updateButtons() {
        backgroundOptIn.setEnabled(!busy);
        signIn.setEnabled(sync.available() && !busy && (!connected || reconnect));
        syncNow.setEnabled(sync.available() && !busy && connected && !reconnect);
        resolve.setEnabled(!busy && !reconnect && !conflicts.isEmpty());
        disconnect.setEnabled(!busy && (connected || reconnect));
        signIn.setVisible(!connected || reconnect);
        syncNow.setVisible(connected && !reconnect);
        resolve.setVisible(!conflicts.isEmpty());
        disconnect.setVisible(connected || reconnect);
        updateAccountIndicator();
    }

    private void updateAccountIndicator() {
        if (accountIndicator == null) {
            return;
        }
        String caption;
        if (!sync.available()) {
            caption = "Google sign-in is not configured in this build.";
        } else if (reconnect) {
            caption = "Sign in with Google again to resume sync.";
        } else if (connected) {
            caption = "Signed in to Google";
        } else {
            caption = "Not signed in to Google";
        }
        boolean signedIn = connected && !reconnect;
        // Show a thin generic person icon until the signed-in Google profile picture has been loaded.
        Icon icon = signedIn && accountAvatarIcon != null
                ? accountAvatarIcon
                : Icons.of(signedIn ? "material-symbols-light:account-circle"
                        : "material-symbols-light:account-circle-outline",
                        AVATAR_SIZE, Theme.MUTED);
        accountIndicator.setIcon(icon);
        String label = text(caption);
        accountIndicator.setToolTipText(label);
        accountIndicator.getAccessibleContext().setAccessibleName(label);
    }

    private void updateAvatar(BufferedImage image) {
        if (accountAvatar != image) {
            accountAvatar = image;
            accountAvatarIcon = image == null ? null : circularAvatar(image);
            updateAccountIndicator();
        }
    }

    static ImageIcon circularAvatar(BufferedImage source) {
        BufferedImage circle = new BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_ARGB);
        var graphics = circle.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.fillOval(0, 0, AVATAR_SIZE, AVATAR_SIZE);
            graphics.setComposite(AlphaComposite.SrcIn);
            double scale = (double) AVATAR_SIZE / Math.min(source.getWidth(), source.getHeight());
            int width = (int) Math.ceil(source.getWidth() * scale);
            int height = (int) Math.ceil(source.getHeight() * scale);
            graphics.drawImage(source, (AVATAR_SIZE - width) / 2, (AVATAR_SIZE - height) / 2, width, height, null);
        } finally {
            graphics.dispose();
        }
        return new ImageIcon(circle);
    }

    private <T> T prompt(Supplier<T> dialog) {
        prompting = true;
        try {
            return dialog.get();
        } finally {
            prompting = false;
        }
    }

    private <T> void run(Callable<T> operation, Consumer<T> finished) {
        if (busy || prompting) {
            return;
        }
        busy = true;
        updateButtons();
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return operation.call();
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    finished.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    reconnect = cause instanceof AuthorizationException;
                    status.set(reconnect ? text("Sign in with Google again to resume sync.")
                            : text("Settings sync unavailable: {0}", cause.getMessage()));
                } finally {
                    updateButtons();
                }
            }
        }.execute();
    }

    private static String text(String source, Object... arguments) {
        Disposable disposer = Disposable.empty();
        try {
            return Language.translate(disposer, source, arguments).get();
        } finally {
            disposer.dispose();
        }
    }

    private static ARXButton button(String label, Runnable action) {
        return new ARXButton(Language.translate(label), null, ARXButton.Variant.SECONDARY, action);
    }
}
