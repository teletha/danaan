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
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.border.Border;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.sync.GitSyncService;
import tuatha.de.danaan.sync.GitSyncEngine.Conflict;
import tuatha.de.danaan.sync.GitSyncEngine.Side;
import tuatha.de.danaan.sync.GitSyncService.RepositoryStatus;
import tuatha.de.danaan.sync.ui.GitRepositoryDetails.State;
import tuatha.de.danaan.util.Translations;

/** Browses the configured root and shows pending conflict decisions. */
final class GitRepositoriesPanel extends JPanel {

    private static final int NEEDS_ATTENTION_FILTER = 1;

    record Activity(String text, String detail, boolean running, boolean failed) {
    }

    private final CardLayout cards = new CardLayout();

    private final CardLayout detailCards = new CardLayout();

    private final DefaultListModel<RepositoryStatus> visible = new DefaultListModel<>();

    private final JList<RepositoryStatus> list = new ARXList<>(visible) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };

    private final ARXSearchField search = new ARXSearchField(I.translate("Search by name or branch"), null);

    private final ARXComboBox<String> filter = new ARXComboBox<>();

    private final ARXLabel counts = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final JPanel conflictFiles = new ARXPanel(new MigLayout("insets 6 8, gap 4 4, wrap 1", "[grow,fill]"))
            .opaque(false);

    private final ARXLabel emptyTitle = new ARXLabel().font(Theme.font(Font.BOLD, 18)).color(Theme.TEXT);

    private final ARXLabel emptyHint = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton settings;

    private final GitRepositoryDetails details;

    private final JPanel detailPane = new ARXPanel(detailCards).opaque(false);

    private final Consumer<Activity> onActivity;

    private List<RepositoryStatus> repositories = List.of();

    private Path root;

    private Task<List<RepositoryStatus>> scan;

    GitRepositoriesPanel(Runnable openSettings, Consumer<Activity> onActivity) {
        this.onActivity = onActivity;
        setLayout(cards);
        setOpaque(false);

        details = new GitRepositoryDetails(this::openFolder, this::choose);
        search.getAccessibleContext().setAccessibleName(Translations.text("Search by name or branch"));
        search.onTextChanged(this::filterRepositories);
        filter.setSources("All repositories", "Needs attention", "Up to date");
        filter.setSelectedIndex(NEEDS_ATTENTION_FILTER);
        filter.getAccessibleContext().setAccessibleName(Translations.text("Status"));
        filter.addActionListener(event -> filterRepositories());
        list.getAccessibleContext().setAccessibleName(Translations.text("Repositories"));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.SURFACE);
        list.setFont(Theme.font(Font.PLAIN, 13));
        list.setCellRenderer(new RepositoryRow());
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateSelection();
            }
        });

        ARXButton clear = new ARXButton(I.translate("Clear filters"), null, ARXButton.Variant.SECONDARY, () -> {
            search.setText("");
            if (filter.getSelectedIndex() == 0) {
                filterRepositories();
            } else {
                filter.setSelectedIndex(0);
            }
        }).focusable(true);
        detailPane.add(new ARXScrollPane(details).background(Theme.BACKGROUND), "details");
        detailPane.add(emptyPane(new ARXLabel(I.translate("No matching repositories")).font(Theme.font(Font.BOLD, 18))
                .color(Theme.TEXT), new ARXLabel(I.translate("Try another search or status filter.")).color(Theme.MUTED),
                clear), "no matches");

        JPanel workspace = new ARXPanel(new MigLayout("insets 12 0 0 0, gap 16 0, fill",
                "[240:310:340,fill][0:520,grow,fill]", "[grow,fill]")).opaque(false);
        workspace.add(repositoryList(), "grow");
        workspace.add(detailPane, "grow");
        add(workspace, "workspace");

        settings = new ARXButton(I.translate("Settings"), Icons.settings(), ARXButton.Variant.SECONDARY, openSettings)
                .focusable(true);
        add(new ARXFlexPanel().vertical().padding(12, 0, 0, 0).fill(emptyPane(emptyTitle, emptyHint, settings)), "empty");
        showUnconfiguredRoot();
    }

    private JPanel repositoryList() {
        JPanel controls = new ARXPanel(new MigLayout("insets 12, gap 0 8, wrap, fillx", "[grow,fill]")).opaque(false)
                .border(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        controls.add(search, "wmin 0");
        controls.add(filter, "wmin 0");

        counts.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        JPanel panel = new ARXPanel(new BorderLayout()).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));
        panel.add(controls, BorderLayout.NORTH);
        panel.add(new ARXScrollPane(list).background(Theme.SURFACE), BorderLayout.CENTER);
        JPanel south = new ARXPanel(new BorderLayout()).opaque(false);
        south.add(conflictFiles, BorderLayout.CENTER);
        south.add(counts, BorderLayout.SOUTH);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    private static JPanel emptyPane(ARXLabel title, ARXLabel hint, ARXButton action) {
        JPanel panel = new ARXPanel(new MigLayout("insets 24, gap 0 8, wrap, fill",
                "[grow,center]", "[grow][][][][][grow]")).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));
        panel.add(new ARXLabel(Icons.of("mdi:source-branch", 24, Theme.ACCENT_DARK)).padding(9)
                .background(Theme.ACCENT_SOFT).opaque(true), "cell 0 1");
        panel.add(title, "wmin 0");
        panel.add(hint, "wmin 0");
        panel.add(action, "gaptop 4");
        return panel;
    }

    void refresh(String configured) {
        if (scan != null) {
            scan.cancel();
            scan = null;
        }
        try {
            Path next = configured == null || configured.isBlank() ? null : Path.of(configured).toAbsolutePath().normalize();
            if (!Objects.equals(root, next)) {
                repositories = List.of();
                visible.clear();
                root = next;
            }
        } catch (InvalidPathException error) {
            root = null;
            repositories = List.of();
            visible.clear();
            showUnavailableRoot();
            return;
        }
        if (root == null) {
            showUnconfiguredRoot();
            return;
        }
        Path directory = root;
        Task<List<RepositoryStatus>> next = Task.of("Git リポジトリを走査", context -> {
            context.message("Checking branches and local changes.");
            try {
                return GitSyncService.scan(directory, context);
            } catch (IOException error) {
                throw new RuntimeException(error);
            }
        });
        scan = next;
        next.onDone(done -> {
            if (scan != done) {
                return;
            }
            scan = null;
            if (done.state() == TaskState.SUCCEEDED) {
                repositories = done.result().join();
                if (repositories.isEmpty()) {
                    visible.clear();
                    showEmpty("No repositories found.", "Choose a Git repository or a folder containing repositories.", true);
                } else {
                    cards.show(GitRepositoriesPanel.this, "workspace");
                    filterRepositories();
                }
            } else {
                repositories = List.of();
                visible.clear();
                showUnavailableRoot();
            }
            updateCounts();
            updateSelection();
        });
        if (repositories.isEmpty()) {
            showEmpty("Scanning repositories…", "Checking branches and local changes.", false);
        } else {
            updateSelection();
            updateCounts();
        }
        VirtualThreadPool.shared().submit(next);
    }

    boolean isScanning() {
        return scan != null && !scan.isDone();
    }

    void showInitialState(boolean configured) {
        if (configured) {
            showEmpty("Waiting for the initial load…", "Use Reload to check now.", false);
        } else {
            showUnconfiguredRoot();
        }
    }

    private void showUnconfiguredRoot() {
        showEmpty("No repository folder selected.", "Choose a repository folder under Git management in Settings.", true);
    }

    private void showUnavailableRoot() {
        showEmpty("Could not read the repository folder.", "Check the repository folder under Git management in Settings.", true);
    }

    private void showEmpty(String title, String hint, boolean showSettings) {
        emptyTitle.setText(I.translate(title));
        emptyHint.setText(I.translate(hint));
        settings.setVisible(showSettings);
        cards.show(this, "empty");
    }

    private void filterRepositories() {
        RepositoryStatus selected = list.getSelectedValue();
        String query = search.query().toLowerCase(Locale.ROOT);
        int scope = filter.getSelectedIndex();
        int selection = -1;
        List<RepositoryStatus> matches = new ArrayList<>();
        for (RepositoryStatus repository : repositories) {
            if (!matchesScope(repository, scope) || !matchesQuery(repository, query)) {
                continue;
            }
            if (selected != null && selected.path().equals(repository.path())) {
                selection = matches.size();
            }
            matches.add(repository);
        }
        list.getSelectionModel().setValueIsAdjusting(true);
        visible.clear();
        visible.addAll(matches);
        if (!matches.isEmpty()) {
            int target = selection >= 0 ? selection : -1;
            if (target < 0) {
                for (int i = 0; i < matches.size(); i++) {
                    if (matches.get(i).needsDecision()) {
                        target = i;
                        break;
                    }
                }
            }
            list.setSelectedIndex(Math.max(0, target));
            list.ensureIndexIsVisible(list.getSelectedIndex());
        }
        list.getSelectionModel().setValueIsAdjusting(false);
        updateSelection();
        updateCounts();
    }

    private static boolean matchesScope(RepositoryStatus repository, int scope) {
        return switch (scope) {
        case NEEDS_ATTENTION_FILTER -> State.of(repository) != State.CURRENT;
        case 2 -> State.of(repository) == State.CURRENT;
        default -> true;
        };
    }

    private static boolean matchesQuery(RepositoryStatus repository, String query) {
        return GitRepositoryDetails.nameOf(repository).toLowerCase(Locale.ROOT).contains(query)
                || repository.branch().toLowerCase(Locale.ROOT).contains(query);
    }

    private void updateCounts() {
        if (isScanning()) {
            counts.setText(Translations.text("Scanning repositories…"));
        } else if (visible.size() < repositories.size()) {
            counts.setText(Translations.text("Showing {0} of {1} repositories", visible.size(), repositories.size()));
        } else {
            long attention = repositories.stream().filter(repository -> State.of(repository) != State.CURRENT).count();
            counts.setText(Translations.text("{0} repositories, {1} need attention", repositories.size(), attention));
        }
    }

    void updateSelection() {
        RepositoryStatus selected = list.getSelectedValue();
        if (selected == null) {
            detailCards.show(detailPane, "no matches");
        } else {
            details.showRepository(selected, GitSyncService.isRunning(), isScanning());
            detailCards.show(detailPane, "details");
        }
        showConflictFiles(selected);
    }

    /** Lists the conflicting files of the selected repository directly beside the repository list. */
    private void showConflictFiles(RepositoryStatus repository) {
        conflictFiles.removeAll();
        if (repository != null && repository.needsDecision()) {
            conflictFiles.add(new ARXLabel(I.translate("Conflicting files")).font(Theme.font(Font.BOLD, 12))
                    .color(Theme.DANGER), "growx, wmin 0");
            for (Conflict conflict : repository.conflicts()) {
                ARXButton view = new ARXButton(I.translate("View diff"), null, ARXButton.Variant.SECONDARY,
                        () -> showDiff(conflict)).focusable(true);
                ARXFlexPanel row = new ARXFlexPanel().gap(6)
                        .add(new ARXLabel(conflict.path()).color(Theme.TEXT), "growx, wmin 0").add(view);
                conflictFiles.add(row, "growx, wmin 0");
            }
        }
        conflictFiles.revalidate();
        conflictFiles.repaint();
    }

    private void showDiff(Conflict conflict) {
        JOptionPane.showMessageDialog(this, GitRepositoryDetails.diffPane(conflict),
                Translations.text("Diff: {0}", conflict.path()), JOptionPane.PLAIN_MESSAGE);
    }

    private void choose(String path, Side side) {
        RepositoryStatus selected = list.getSelectedValue();
        if (selected == null || GitSyncService.isRunning()) {
            return;
        }
        onActivity.accept(new Activity(Translations.text("Applying your choice for {0}…", path), null, true, false));
        GitSyncService.choose(selected.path(), path, side);
    }

    private void openFolder() {
        RepositoryStatus selected = list.getSelectedValue();
        if (selected == null) {
            return;
        }
        try {
            Desktop.getDesktop().open(selected.path().toFile());
        } catch (IOException | RuntimeException error) {
            javax.swing.JOptionPane.showMessageDialog(this, selected.path().toString(),
                    Translations.text("Could not open the folder."), javax.swing.JOptionPane.WARNING_MESSAGE);
        }
    }

    private static final class RepositoryRow extends JPanel implements ListCellRenderer<RepositoryStatus> {

        private static final Border PADDING = BorderFactory.createEmptyBorder(6, 9, 6, 10);

        private static final Border DIVIDER = BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BACKGROUND);

        private static final Border PLAIN = BorderFactory.createCompoundBorder(DIVIDER,
                BorderFactory.createEmptyBorder(6, 12, 6, 10));

        private static final Border SELECTED = BorderFactory.createCompoundBorder(
                BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.ACCENT_SOFT),
                        DIVIDER), PADDING);

        private static final Border FOCUSED = BorderFactory.createCompoundBorder(
                BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.ACCENT), DIVIDER),
                PADDING);

        private final ARXLabel name = new ARXLabel().color(Theme.TEXT);

        private final ARXLabel branch = new ARXLabel().color(Theme.MUTED);

        private final ARXLabel status = new ARXLabel();

        RepositoryRow() {
            super(new BorderLayout(8, 0));
            name.putClientProperty("html.disable", Boolean.TRUE);
            branch.putClientProperty("html.disable", Boolean.TRUE);
            status.putClientProperty("html.disable", Boolean.TRUE);
            ARXFlexPanel text = new ARXFlexPanel().vertical().gap(2).add(name).add(branch);
            add(text, BorderLayout.CENTER);
            add(status, BorderLayout.EAST);
            setBorder(PLAIN);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends RepositoryStatus> list, RepositoryStatus value,
                int index, boolean selected, boolean focused) {
            if (value == null) {
                name.setText("");
                branch.setText("");
                status.setText("");
            } else {
                State state = State.of(value);
                name.setText(GitRepositoryDetails.nameOf(value));
                branch.setText(GitRepositoryDetails.branchOf(value));
                if (value.needsDecision()) {
                    int count = value.conflicts().size();
                    status.setText(Translations.text("{0} ({1} files)", state.label(), count));
                    StringBuilder paths = new StringBuilder();
                    for (var conflict : value.conflicts()) {
                        if (paths.length() > 0) {
                            paths.append('\n');
                        }
                        paths.append(conflict.path());
                    }
                    status.setToolTipText(paths.toString());
                } else {
                    status.setText(state.label());
                    status.setToolTipText((String) null);
                }
                status.setForeground(state.color);
                status.setIcon(state.icon);
            }
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            setBorder(focused ? FOCUSED : selected ? SELECTED : PLAIN);
            return this;
        }
    }
}
