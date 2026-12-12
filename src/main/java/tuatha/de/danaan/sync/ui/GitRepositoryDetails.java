/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.sync.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.Scrollable;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXDivider;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.sync.GitSyncEngine.Conflict;
import tuatha.de.danaan.sync.GitSyncEngine.Side;
import tuatha.de.danaan.sync.GitSyncService.RepositoryStatus;

/** The state of the selected repository and the conflict decisions it may need. */
final class GitRepositoryDetails extends JPanel implements Scrollable {

    /** How many changed files the overview lists before summarizing the rest. */
    private static final int MAX_LISTED_FILES = 50;

    private final ARXLabel name = value(22, Font.BOLD);

    private final ARXLabel path = value(12, Font.PLAIN).color(Theme.MUTED);

    private final ARXLabel status = value(12, Font.BOLD);

    private final ARXLabel branch = value(14, Font.PLAIN);

    private final ARXLabel upstream = value(14, Font.PLAIN);

    private final ARXLabel ahead = value(22, Font.BOLD);

    private final ARXLabel behind = value(22, Font.BOLD);

    private final ARXLabel changes = value(22, Font.BOLD);

    private final ARXLabel changeSummary = value(12, Font.PLAIN).color(Theme.MUTED);

    private final ARXLabel changedTitle = new ARXLabel().font(Theme.font(Font.BOLD, 13)).color(Theme.TEXT);

    private final JPanel changed = new ARXPanel(new MigLayout("insets 0, gap 3 0, fillx, wrap 1", "[grow,fill]"))
            .opaque(false);

    private final ARXWrapLabel help = new ARXWrapLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton openFolder;

    private final JPanel conflicts = new ARXPanel(new MigLayout("insets 0, gap 8 8, fillx, wrap", "[grow,fill]"))
            .opaque(false);

    private final java.util.function.BiConsumer<String, Side> onChoose;

    GitRepositoryDetails(Runnable onOpenFolder, java.util.function.BiConsumer<String, Side> onChoose) {
        super(new BorderLayout());
        setOpaque(false);
        this.onChoose = onChoose;
        openFolder = new ARXButton(I.translate("Open folder"), Icons.folder(),
                ARXButton.Variant.SECONDARY, onOpenFolder).focusable(true);

        JPanel identity = new ARXPanel(new MigLayout("insets 0, gap 10 2, fillx", "[][grow,fill][pref!]")).opaque(false);
        ARXLabel folderIcon = new ARXLabel(Icons.folder(22, Theme.ACCENT_DARK)).padding(8)
                .background(Theme.ACCENT_SOFT).opaque(true);
        identity.add(folderIcon, "cell 0 0, spany 2");
        identity.add(name, "cell 1 0, wmin 0");
        identity.add(status, "cell 2 0, alignx right");
        identity.add(path, "cell 1 1, spanx 2, wmin 0");

        JPanel refs = new ARXPanel(new GridLayout(1, 2, 12, 0)).opaque(false);
        refs.add(valuePane("Branch", branch));
        refs.add(valuePane("Upstream", upstream));

        JPanel metrics = new ARXPanel(new GridLayout(1, 3, 8, 0)).opaque(false);
        metrics.add(metric("Ahead", ahead));
        metrics.add(metric("Behind", behind));
        metrics.add(metric("Changes", changes));

        JPanel card = new ARXPanel(new MigLayout("insets 20, gap 0, fillx, wrap", "[grow,fill]"))
                .background(Theme.SURFACE).border(BorderFactory.createLineBorder(Theme.BORDER));
        card.add(identity, "wmin 0");
        card.add(new ARXDivider(), "gaptop 18, gapbottom 16");
        card.add(refs, "wmin 0, gapbottom 16");
        card.add(metrics, "wmin 0, gapbottom 8");
        card.add(changeSummary, "wmin 0");
        card.add(changedTitle, "wmin 0, gaptop 14");
        card.add(changed, "wmin 0");
        card.add(new ARXDivider(), "gaptop 18, gapbottom 14");
        card.add(conflicts, "wmin 0");
        card.add(help, "wmin 0, gaptop 8");
        card.add(openFolder, "alignx left, gaptop 14");
        add(card, BorderLayout.NORTH);
    }

    void showRepository(RepositoryStatus repository, boolean syncing, boolean scanning) {
        State state = State.of(repository);
        name.setText(nameOf(repository));
        name.setToolTipText(name.getText());
        path.setText(repository.path().toString());
        path.setToolTipText(path.getText());
        status.setText(state.label());
        status.setForeground(state.color);
        status.setIcon(state.icon);
        branch.setText(branchOf(repository));
        branch.setToolTipText(branch.getText());
        upstream.setText(repository.upstream() ? repository.upstreamBranch() : "—");
        upstream.setToolTipText(upstream.getText());

        ahead.setText(repository.trackingKnown() ? Integer.toString(repository.ahead()) : "—");
        behind.setText(repository.trackingKnown() ? Integer.toString(repository.behind()) : "—");
        behind.setForeground(repository.behind() > 0 ? Theme.ACCENT_DARK : Theme.TEXT);
        changes.setText(state == State.ERROR ? "—" : Integer.toString(repository.modified() + repository.untracked()));
        changes.setForeground(repository.clean() || state == State.ERROR ? Theme.TEXT : Theme.GOLD);
        changeSummary.setText(state == State.ERROR ? " " : I.translate("{0} modified · {1} untracked",
                repository.modified(), repository.untracked()).get());

        showChangedFiles(repository);

        conflicts.removeAll();
        if (repository.needsDecision()) {
            int count = repository.conflicts().size();
            conflicts.add(new ARXLabel(I.translate("Resolve {0} conflicting files", count))
                    .font(Theme.font(Font.BOLD, 13)).color(Theme.DANGER), "growx, wmin 0");
            conflicts.add(wrapped(I.translate(
                    "For each file, choose the version to keep. The other version is discarded and synchronization continues automatically.").get()),
                    "growx, wmin 0");
            for (Conflict conflict : repository.conflicts()) {
                conflicts.add(conflictRow(conflict), "growx, wmin 0");
            }
        }
        conflicts.revalidate();
        conflicts.repaint();

        help.setSource(scanning ? I.translate("Scanning repositories…").get() : syncing
                ? I.translate("Synchronizing…").get() : repository.error() != null ? repository.error()
                        : repository.needsDecision() ? I.translate(
                                "Choose the version to keep for each file. Synchronization continues automatically.").get()
                                : I.translate("Remote changes are pulled automatically. Use Sync all to commit and push local changes.").get());
        help.setForeground(!syncing && !scanning && state == State.ERROR ? Theme.DANGER : Theme.MUTED);
    }

    /** Lists the working-tree changes so the overview does not stop at a count. */
    private void showChangedFiles(RepositoryStatus repository) {
        List<String> modified = repository.changedPaths().stream().sorted().toList();
        List<String> untracked = repository.untrackedPaths().stream().sorted().toList();
        int total = modified.size() + untracked.size();
        changedTitle.setText(I.translate("Changed files ({0})", total).get());
        changed.removeAll();
        if (total == 0) {
            changed.add(new ARXLabel(I.translate("No local changes.")).font(Theme.font(Font.PLAIN, 12))
                    .color(Theme.MUTED), "growx, wmin 0");
        } else {
            int listed = 0;
            for (String file : modified) {
                if (listed++ >= MAX_LISTED_FILES) {
                    break;
                }
                changed.add(changedRow(file, false), "growx, wmin 0");
            }
            for (String file : untracked) {
                if (listed++ >= MAX_LISTED_FILES) {
                    break;
                }
                changed.add(changedRow(file, true), "growx, wmin 0");
            }
            int remaining = total - listed;
            if (remaining > 0) {
                changed.add(new ARXLabel(I.translate("+{0} more", remaining)).font(Theme.font(Font.PLAIN, 12))
                        .color(Theme.MUTED), "growx, wmin 0");
            }
        }
        changed.revalidate();
        changed.repaint();
    }

    /** One working-tree change: a status letter and the path, with the full path in a tooltip. */
    private static JPanel changedRow(String file, boolean untracked) {
        ARXFlexPanel row = new ARXFlexPanel().horizontal().gap(8);
        ARXLabel kind = new ARXLabel(untracked ? "U" : "M").font(Theme.font(Font.BOLD, 10))
                .color(untracked ? Theme.ACCENT_DARK : Theme.GOLD);
        kind.setPreferredSize(new Dimension(12, 14));
        kind.setToolTipText(I.translate(untracked ? "Untracked" : "Modified").get());
        ARXLabel name = new ARXLabel(shortenPath(file)).font(Theme.font(Font.PLAIN, 12)).color(Theme.TEXT);
        name.putClientProperty("html.disable", Boolean.TRUE);
        name.setToolTipText(file);
        row.add(kind, "shrinkx 0");
        row.add(name, "growx, pushx, wmin 0");
        return row;
    }

    /** Keeps the file name visible when a deep path does not fit the details column. */
    private static String shortenPath(String file) {
        return file.length() <= 56 ? file : "…" + file.substring(file.length() - 55);
    }

    private JPanel conflictRow(Conflict conflict) {
        ARXFlexPanel row = new ARXFlexPanel().vertical().gap(6).background(Theme.BACKGROUND).opaque(true)
                .padding(12, 12, 12, 12);
        row.add(new ARXLabel(I.translate("Conflict: {0}", conflict.path())).font(Theme.font(Font.BOLD, 13))
                .color(Theme.TEXT), "wmin 0");
        row.add(diffPane(conflict), "growx, wmin 0");

        ARXButton local = new ARXButton(sideAction(conflict, true), null, ARXButton.Variant.SECONDARY,
                () -> onChoose.accept(conflict.path(), Side.LOCAL)).focusable(true);
        local.setToolTipText(I.translate("The chosen side becomes the result for this path."));
        ARXButton remote = new ARXButton(sideAction(conflict, false), null, ARXButton.Variant.SECONDARY,
                () -> onChoose.accept(conflict.path(), Side.REMOTE)).focusable(true);
        remote.setToolTipText(I.translate("The chosen side becomes the result for this path."));
        row.add(new ARXFlexPanel().gap(8).add(local).add(remote), "wmin 0");
        return row;
    }

    /** Names the outcome of choosing a side, so the button never hides a deletion. */
    private static String sideAction(Conflict conflict, boolean local) {
        boolean directory = local ? conflict.localDirectory() : conflict.remoteDirectory();
        boolean exists = local ? conflict.localExists() : conflict.remoteExists();
        if (directory) {
            return I.translate(local ? "Keep the folder on this PC" : "Keep the folder on GitHub").get();
        }
        if (!exists) {
            return I.translate(local ? "Delete this file to match this PC" : "Delete this file to match GitHub").get();
        }
        if (conflict.localDirectory() || conflict.remoteDirectory()) {
            return I.translate(local ? "Keep the file on this PC" : "Keep the file on GitHub").get();
        }
        return I.translate(local ? "Keep the version on this PC" : "Keep the version on GitHub").get();
    }

    /** A read-only view of both sides of one conflict, used by the list and the dialog. */
    static JPanel diffPane(Conflict conflict) {
        JPanel content = new ARXPanel(new BorderLayout(0, 10)).opaque(false);
        content.add(wrapped(I.translate(reason(conflict)).get()), BorderLayout.NORTH);
        JPanel sides = new ARXPanel(new GridLayout(1, 2, 10, 0)).opaque(false);
        sides.add(sidePane(I.translate("This PC (current)").get(), sideText(conflict, true)));
        sides.add(sidePane(I.translate("GitHub (remote)").get(), sideText(conflict, false)));
        content.add(sides, BorderLayout.CENTER);
        return content;
    }

    private static String reason(Conflict conflict) {
        if (conflict.localDirectory() || conflict.remoteDirectory()) {
            return "One side has a folder and the other has a file at this path. Choose the one to keep.";
        }
        if (!conflict.localExists() || !conflict.remoteExists()) {
            return "This file was deleted on one side and changed on the other. Choose the version to keep, or delete it.";
        }
        if (conflict.binary()) {
            return "This file cannot be merged line by line. Choose which whole file to keep.";
        }
        return "The same lines were changed on both sides. Compare the two versions below and choose the one to keep.";
    }

    private static String sideText(Conflict conflict, boolean local) {
        String content = local ? conflict.local() : conflict.remote();
        boolean exists = local ? conflict.localExists() : conflict.remoteExists();
        boolean directory = local ? conflict.localDirectory() : conflict.remoteDirectory();
        boolean typeConflict = conflict.localDirectory() || conflict.remoteDirectory();
        if (directory) {
            return I.translate("Folder").get();
        }
        if (typeConflict) {
            // The folder/file collision never deletes either entry, so a present side is a file.
            return exists ? I.translate("File").get() : I.translate("Deleted").get();
        }
        if (!exists) {
            return I.translate("Deleted").get();
        }
        if (conflict.binary()) {
            return I.translate("Binary file").get();
        }
        return content == null || content.isBlank() ? I.translate("No changes").get() : content.strip();
    }

    private static JPanel sidePane(String caption, String text) {
        ARXFlexPanel pane = new ARXFlexPanel().vertical().gap(4).background(Theme.SURFACE).opaque(true)
                .padding(8, 10, 8, 10);
        pane.add(new ARXLabel(caption).font(Theme.font(Font.BOLD, 12)).color(Theme.MUTED), "wmin 0");
        int rows = Math.min(10, Math.max(3, text.split("\\R", -1).length));
        laevatain.component.ARXTextArea area = new laevatain.component.ARXTextArea(rows, 30).wrapWords();
        area.setText(text);
        area.setEditable(false);
        area.setCaretPosition(0);
        pane.add(area, "growx, wmin 0");
        return pane;
    }

    private static ARXWrapLabel wrapped(String text) {
        ARXWrapLabel label = new ARXWrapLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);
        label.setSource(text);
        return label;
    }

    private static ARXLabel value(int size, int style) {
        ARXLabel label = new ARXLabel().font(Theme.font(style, size)).color(Theme.TEXT);
        label.putClientProperty("html.disable", Boolean.TRUE);
        return label;
    }

    private static JPanel valuePane(String caption, ARXLabel value) {
        return new ARXFlexPanel().vertical().gap(3)
                .add(new ARXLabel(I.translate(caption)).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED))
                .add(value, "growx, wmin 0");
    }

    private static JPanel metric(String caption, ARXLabel value) {
        return new ARXFlexPanel().vertical().padding(10, 12, 9, 12).gap(2).background(Theme.BACKGROUND).opaque(true)
                .add(new ARXLabel(I.translate(caption)).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED))
                .add(value);
    }

    static String nameOf(RepositoryStatus repository) {
        Path name = repository.path().getFileName();
        return name == null ? repository.path().toString() : name.toString();
    }

    static String branchOf(RepositoryStatus repository) {
        if (repository.error() != null) {
            return "—";
        }
        return repository.branch().isEmpty() ? I.translate("Detached HEAD").get() : repository.branch();
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 28;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(28, visible.height - 28);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    enum State {
        ERROR("Error", Theme.DANGER, "mdi:alert-circle"),
        BUSY("Busy", Theme.GOLD, "mdi:clock"),
        CONFLICT("Needs decision", Theme.DANGER, "mdi:alert"),
        DETACHED("Detached HEAD", Theme.MUTED, "mdi:source-branch"),
        NO_UPSTREAM("No upstream", Theme.MUTED, "mdi:information"),
        DIVERGED("Diverged", Theme.GOLD, "mdi:source-branch"),
        DIRTY("Local changes", Theme.GOLD, "mdi:pencil"),
        NOT_FETCHED("No tracking data", Theme.MUTED, "mdi:information"),
        BEHIND("Behind", Theme.ACCENT_DARK, "mdi:download"),
        AHEAD("Ahead", Theme.ACCENT_DARK, "mdi:arrow-up"),
        CURRENT("Up to date", Theme.MUTED, "mdi:check");

        private final String caption;

        final Color color;

        final Icon icon;

        State(String caption, Color color, String icon) {
            this.caption = caption;
            this.color = color;
            this.icon = Icons.of(icon, 14, color);
        }

        String label() {
            return I.translate(caption).get();
        }

        static State of(RepositoryStatus repository) {
            if (repository.error() != null) {
                return ERROR;
            }
            if (!"SAFE".equals(repository.state())) {
                return BUSY;
            }
            if (repository.needsDecision()) {
                return CONFLICT;
            }
            if (repository.branch().isEmpty()) {
                return DETACHED;
            }
            if (!repository.upstream()) {
                return NO_UPSTREAM;
            }
            if (repository.ahead() > 0 && repository.behind() > 0) {
                return DIVERGED;
            }
            if (!repository.clean()) {
                return DIRTY;
            }
            if (!repository.trackingKnown()) {
                return NOT_FETCHED;
            }
            if (repository.behind() > 0) {
                return BEHIND;
            }
            return repository.ahead() > 0 ? AHEAD : CURRENT;
        }
    }
}
