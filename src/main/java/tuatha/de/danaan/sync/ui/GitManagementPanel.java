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
import java.awt.Component;
import java.awt.Font;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;

import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableRowSorter;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTable;
import laevatain.component.ARXTabPanel;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.setting.GitSyncSettings;
import tuatha.de.danaan.sync.GitSyncLog;
import tuatha.de.danaan.sync.GitSyncService;
import tuatha.de.danaan.sync.GitSyncService.Outcome;
import tuatha.de.danaan.sync.GitSyncService.Report;
import tuatha.de.danaan.sync.GitSyncService.Result;
import tuatha.de.danaan.sync.ui.GitRepositoriesPanel.Activity;
import tuatha.de.danaan.util.Translations;

/** The Git management activity: repository workspace and sync history. */
public final class GitManagementPanel extends JPanel {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm").withZone(ZoneId.systemDefault());

    private final ARXTabPanel views = new ARXTabPanel();

    private final GitRepositoriesPanel repositories;

    private final DefaultListModel<Report> history = new DefaultListModel<>();

    private final JList<Report> runs = new JList<>(history);

    private final ResultModel results = new ResultModel();

    private final ARXLabel runSummary = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final JPanel historyPane = historyPane();

    private final ARXLabel lastUpdated = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXLabel activity = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton sync = new ARXButton(I.translate("Sync all"), null,
            ARXButton.Variant.TINTED, this::syncAll).focusable(true);

    private Task<List<Report>> historyRead;

    private String requestedDirectory;

    private boolean opened;

    private Report latest;

    private Activity repositoryActivity;

    private Consumer<Boolean> unreadListener = value -> {
    };

    private boolean unread;

    public GitManagementPanel(Runnable openSettings) {
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));
        setBackground(Theme.BACKGROUND);
        repositories = new GitRepositoriesPanel(openSettings, this::showActivity);

        add(toolbar(), BorderLayout.NORTH);
        views.setBackground(Theme.BACKGROUND);
        views.setFont(Theme.font(Font.BOLD, 13));
        views.uniformWidth(true).hoverBackground(false);
        addTab("Repositories", repositories);
        addTab("History", historyPane);
        add(views, BorderLayout.CENTER);

        showInitialState(configuredDirectory());
        runSummary.setText(Translations.text("Waiting for the initial load…"));
        refreshUnread();

        GitSyncService.addListener(new GitSyncService.Listener() {
            @Override
            public void syncStarted() {
                if (repositoryActivity != null && !repositoryActivity.running()) {
                    repositoryActivity = null;
                }
                updateToolbar();
                repositories.updateSelection();
            }

            @Override
            public void syncFinished(Report report) {
                latest = report;
                if (requestedDirectory == null) {
                    updateToolbar();
                } else {
                    refresh();
                }
                refreshUnread();
                if (report.conflicts() > 0) {
                    new laevatain.component.ARXToast(GitManagementPanel.this)
                            .show(laevatain.component.ARXToast.Severity.WARNING,
                                    Translations.text("Git conflicts need your decision"),
                                    Translations.text("{0} files need your decision", report.conflicts()));
                }
            }
        });
    }

    private JPanel toolbar() {
        lastUpdated.putClientProperty("html.disable", Boolean.TRUE);
        activity.putClientProperty("html.disable", Boolean.TRUE);
        sync.setToolTipText(I.translate("Run a synchronization immediately."));

        JPanel toolbar = new ARXPanel(new MigLayout("insets 0, gap 6 4, fillx", "[][grow,fill]")).opaque(false);
        toolbar.add(sync);
        toolbar.add(lastUpdated, "wmin 0");
        toolbar.add(activity, "alignx right, wmin 0, wmax 420");
        return toolbar;
    }

    private void addTab(String source, JPanel pane) {
        views.addTab(I.translate(source), pane);
    }

    /** Opens the same history tab reached from the Git management settings. */
    public void showHistory() {
        views.setSelectedComponent(historyPane);
    }

    /** Receives whether Git conflicts are still waiting outside this activity. */
    public void onUnreadChanged(Consumer<Boolean> listener) {
        unreadListener = listener == null ? value -> {
        } : listener;
        unreadListener.accept(unread);
    }

    private void refreshUnread() {
        boolean pending = GitSyncService.hasPendingDecisions(configuredDirectory());
        if (pending != unread) {
            unread = pending;
            unreadListener.accept(unread);
        }
    }

    /** Reuses the initial load on the first visit and refreshes older results on later visits. */
    public void onShown() {
        if (unread) {
            unread = false;
            unreadListener.accept(false);
        }
        String directory = configuredDirectory();
        if (requestedDirectory == null) {
            refresh();
        } else if (!requestedDirectory.equals(directory) || (opened && historyRead == null && !repositories.isScanning())) {
            refresh();
        }
        opened = true;
    }

    /** Reloads the repository state and the structured log off the event dispatch thread. */
    public void refresh() {
        String directory = configuredDirectory();
        requestedDirectory = directory;
        updateToolbar();
        repositories.refresh(directory);
        refreshHistory();
    }

    private static String configuredDirectory() {
        String configured = GitSyncSettings.get().root.get();
        return configured == null ? "" : configured.strip();
    }

    private void showInitialState(String directory) {
        repositories.showInitialState(!directory.isEmpty());
        updateToolbar();
    }

    private void syncAll() {
        GitSyncService.syncNow();
        updateToolbar();
        repositories.updateSelection();
    }

    private void showActivity(Activity operation) {
        repositoryActivity = operation;
        if (operation.running()) {
            updateToolbar();
        } else {
            refresh();
        }
    }

    private void updateToolbar() {
        boolean syncing = GitSyncService.isRunning();
        boolean working = repositoryActivity != null && repositoryActivity.running();
        String configured = GitSyncSettings.get().root.get();
        sync.setEnabled(!syncing && !working && configured != null && !configured.isBlank());

        lastUpdated.setText(latest == null ? Translations.text("Not run yet")
                : Translations.text("Last run: {0}", TIME.format(latest.startedAt())));
        lastUpdated.setToolTipText(latest == null ? null : summary(latest));

        activity.setForeground(Theme.MUTED);
        if (syncing) {
            activity.setText(Translations.text("Syncing…"));
            activity.setToolTipText(activity.getText());
        } else if (repositoryActivity != null) {
            activity.setText(repositoryActivity.text());
            activity.setToolTipText(repositoryActivity.detail());
            activity.setForeground(repositoryActivity.failed() ? Theme.DANGER : Theme.TEXT);
        } else {
            activity.setText("");
            activity.setToolTipText((String) null);
        }
    }

    private JPanel historyPane() {
        runs.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        runs.setBackground(Theme.SURFACE);
        runs.setCellRenderer(new RunRenderer());
        runs.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showRun(runs.getSelectedValue());
            }
        });
        ARXScrollPane runScroll = new ARXScrollPane(runs).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));

        JTable table = new ARXTable(results);
        table.setFont(Theme.font(Font.PLAIN, 12));
        table.setBackground(Theme.SURFACE);
        table.setForeground(Theme.TEXT);
        table.setSelectionBackground(Theme.ACCENT_SOFT);
        table.setSelectionForeground(Theme.TEXT);
        table.setRowHeight(26);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.setRowSorter(new TableRowSorter<>(results));
        table.getColumnModel().getColumn(0).setPreferredWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(240);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(320);
        ARXScrollPane resultScroll = new ARXScrollPane(table).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));

        JPanel panel = new ARXPanel(new MigLayout("insets 12 0 0 0, gap 12 8, fill",
                "[200:270:340,fill][0:520,grow,fill]", "[][grow,fill]")).opaque(false);
        panel.add(runScroll, "spany 2, grow");
        panel.add(runSummary, "cell 1 0, wmin 0");
        panel.add(resultScroll, "cell 1 1, grow");
        return panel;
    }

    private void refreshHistory() {
        if (historyRead != null) {
            historyRead.cancel();
        }
        Task<List<Report>> next = Task.of("Git 同期履歴を読込", context -> GitSyncLog.get().read());
        historyRead = next;
        next.onDone(done -> {
            if (historyRead != done) {
                return;
            }
            historyRead = null;
            if (done.state() != TaskState.SUCCEEDED) {
                history.clear();
                results.setResults(List.of());
                runSummary.setText(Translations.text("Could not read the sync log."));
                return;
            }
            List<Report> reports = done.result().join();
            Report selected = runs.getSelectedIndex() > 0 ? runs.getSelectedValue() : null;
            history.clear();
            history.addAll(reports);
            latest = reports.isEmpty() ? null : reports.getFirst();
            if (latest != null) {
                runs.setSelectedIndex(selected == null ? 0 : Math.max(0, reports.indexOf(selected)));
            } else {
                showRun(null);
            }
            updateToolbar();
        });
        VirtualThreadPool.shared().submit(next);
    }

    private void showRun(Report report) {
        results.setResults(report == null ? List.of() : report.results());
        runSummary.setText(report == null ? Translations.text("No synchronization history yet.") : summary(report));
    }

    private static String summary(Report report) {
        return Translations.text("{0} synced, {1} up to date, {2} need decision, {3} failed", report.synced(), report.upToDate(),
                report.conflicts(), report.failed());
    }

    static String status(Result result) {
        return Translations.text(switch (result.outcome()) {
        case SYNCED, PUSHED -> "Synced";
        case RESTORED -> "Restored to HEAD";
        case SKIPPED -> "Skipped";
        case UP_TO_DATE -> "Up to date";
        case CONFLICT -> "Needs decision";
        case FAILED -> "Failed";
        });
    }

    private static final class RunRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, selected, focused);
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            setFont(Theme.font(Font.PLAIN, 12));
            if (value instanceof Report report) {
                setText(TIME.format(report.startedAt()) + "  ·  " + summary(report));
            }
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            setForeground(Theme.TEXT);
            return this;
        }
    }

    private static final class ResultModel extends AbstractTableModel {

        private static final String[] COLUMNS = {"Status", "Repository", "Branch", "Detail"};

        private List<Result> values = List.of();

        void setResults(List<Result> values) {
            this.values = values;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return values.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return Translations.text(COLUMNS[column]);
        }

        @Override
        public Object getValueAt(int row, int column) {
            Result result = values.get(row);
            return switch (column) {
            case 0 -> status(result);
            case 1 -> result.repository() == null ? "" : result.repository().toString();
            case 2 -> result.branch() == null ? "" : result.branch();
            default -> result.detail() == null ? "" : result.detail();
            };
        }
    }
}
