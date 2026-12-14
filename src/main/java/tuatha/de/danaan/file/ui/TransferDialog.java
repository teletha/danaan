/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import com.formdev.flatlaf.ui.FlatLineBorder;

import laevatain.component.ARXButton;
import laevatain.composite.ARXSettingsPane;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggle;
import laevatain.component.ARXToggleButton;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import psychopath.Locator;
import tuatha.de.danaan.file.FileBrowser;
import tuatha.de.danaan.file.FileTransfer;
import tuatha.de.danaan.file.FileTransfer.Conflict;
import tuatha.de.danaan.file.FileTransfer.Mode;
import tuatha.de.danaan.file.FileTransfer.Row;
import tuatha.de.danaan.file.FileTransfer.Status;
import tuatha.de.danaan.setting.FavoriteFolders;
import tuatha.de.danaan.setting.RecentDestinations;
import tuatha.de.danaan.setting.TransferSettings;
import tuatha.de.danaan.util.FileIcons;
import tuatha.de.danaan.util.SizeFormat;

/**
 * The copy/move prompt of the file manager, laid out like a settings page: section labels over
 * their controls, and label-left/control-right rows with a wide label column. Destinations are
 * picked by typing, browsing, or clicking a favourite/recent folder tag. A background pass keeps
 * the error line honest while the destination changes; confirming recomputes the plan
 * synchronously and hands it to the caller, which runs it as a background task.
 */
final class TransferDialog {

    private static final String CHOOSER_KEY = "fileManagerTarget";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    /** The outcome of resolving the typed destination path. */
    private record Parsed(Path destination, String problem, boolean createFolder) {
    }

    /** The outcome of one background planning pass, used only for the error line. */
    private record Calculation(List<Row> rows, String problem, String note) {
    }

    private final List<FileTransfer.Item> items;

    private final Mode mode;

    private final Consumer<FileTransfer.Plan> onConfirm;

    private final ARXDialog dialog;

    private final ARXTextField destinationField = new ARXTextField(24);

    /** The destination the field is showing, kept as a path because an archive entry has no spelling. */
    private Path shown;

    /**
     * The browse button living inside the destination field's right edge, blended into the field.
     * It never takes keyboard focus, so it cannot flash its solid focused fill inside the field.
     */
    private final ARXButton browseButton = new ARXButton("参照", Icons.folder(14, Theme.MUTED),
            ARXButton.Variant.SECONDARY, this::browse, true);

    private final int browseReserve;

    private final ARXToggleButton<Conflict> conflictToggle = new ARXToggleButton<>(Conflict.values());

    private final ARXToggle openAfterToggle = new ARXToggle(false);

    private final ARXLabel error = new ARXLabel(" ").font(Theme.font(Font.PLAIN, 11)).color(Theme.DANGER);

    private final Timer debounce = new Timer(150, event -> calculate());

    private SwingWorker<Calculation, Void> calculation;

    /** The latest planned rows, shown in the file list. */
    private List<Row> currentRows = List.of();

    private final TransferModel model = new TransferModel();

    private ARXScrollPane tableScroll;

    private boolean submitted;

    /**
     * @param owner the component whose window hosts the overlay dialog
     * @param entries the selected file-manager entries to transfer
     * @param move whether the transfer moves (removes the originals) instead of copying
     * @param currentFolder the folder being browsed, offered as a recent destination
     * @param onConfirm receives the executable plan when the user confirms
     */
    static void show(Component owner, List<FileBrowser.Entry> entries, boolean move, Path currentFolder,
            Consumer<FileTransfer.Plan> onConfirm) {
        new TransferDialog(owner, entries, move, currentFolder, onConfirm).open();
    }

    private TransferDialog(Component owner, List<FileBrowser.Entry> entries, boolean move, Path currentFolder,
            Consumer<FileTransfer.Plan> onConfirm) {
        this.items = entries.stream()
                .map(entry -> new FileTransfer.Item(entry.path(), entry.name(), entry.directory(), entry.size(),
                        entry.modified()))
                .toList();
        this.mode = move ? Mode.MOVE : Mode.COPY;
        this.onConfirm = onConfirm;

        conflictToggle.setSelectedItem(TransferSettings.conflict());
        conflictToggle.onSelected(policy -> {
            TransferSettings.conflict(policy);
            queueReplan();
        });
        // Natural width only, and no keyboard focus: the segmented control stays compact on the
        // right and never draws its inner focus frame.
        conflictToggle.setMaximumSize(conflictToggle.getPreferredSize());
        conflictToggle.setFocusable(false);

        JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);

        // The browse button sits inside the field's right edge: the field keeps its native border,
        // an inner empty border reserves the button's strip, and the button rides as a child.
        browseReserve = browseButton.getPreferredSize().width + 32;
        destinationField.setLayout(null);
        destinationField.add(browseButton);
        destinationField.setBorder(BorderFactory.createCompoundBorder(destinationField.getBorder(),
                BorderFactory.createEmptyBorder(0, 0, 0, browseReserve)));
        destinationField.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                positionBrowseButton();
            }
        });
        destinationField.setPreferredSize(new Dimension(300, 34));

        JPanel destinationControl = new JPanel(new MigLayout("insets 0, fillx, wrap 1, gap 6 4", "[grow,fill]"));
        destinationControl.setOpaque(false);
        destinationControl.add(destinationField, "hmin 34, growx, wmin 0");
        destinationControl.add(subLabel("お気に入り"), "growx, wmin 0, gaptop 4");
        destinationControl.add(tagStrip(favoriteTags()), "growx, wmin 0");
        destinationControl.add(subLabel("最近使用した場所"), "growx, wmin 0, gaptop 4");
        destinationControl.add(tagStrip(recentTags()), "growx, wmin 0");

        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        var tableColumns = table.getColumnModel();
        tableColumns.getColumn(0).setPreferredWidth(320);
        tableColumns.getColumn(1).setPreferredWidth(90);
        tableColumns.getColumn(2).setPreferredWidth(120);
        tableColumns.getColumn(0).setCellRenderer(new NameRenderer());
        tableColumns.getColumn(1).setCellRenderer(new SizeRenderer());
        tableColumns.getColumn(2).setCellRenderer(new DateRenderer());
        tableScroll = new ARXScrollPane(table);
        tableScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        updateTableHeight();

        SettingsCard card = new SettingsCard();
        var destinationRow = ARXSettingsPane.row(ARXSettingsPane.Text.of(mode == Mode.MOVE ? "移動先" : "コピー先"),
                (String) null, destinationControl);
        centerCaptionOnControl(destinationRow, destinationField.getPreferredSize().height);
        card.add(destinationRow, "growx");
        card.add(ARXSettingsPane.divider(), "growx");
        var conflictRow = ARXSettingsPane.row(ARXSettingsPane.Text.of("競合時の動作"), (String) null, conflictToggle);
        centerCaptionOnControl(conflictRow, conflictToggle.getPreferredSize().height);
        card.add(conflictRow, "growx");
        card.add(ARXSettingsPane.divider(), "growx");
        // The switch itself is a fixed 20px pill; left unwrapped it alone would set this row's
        // height, shrinking the row below the button rows. The holder gives it the segmented
        // toggle's height (the pill stays centred inside), so every row lines up.
        JPanel openAfterControl = new JPanel(new BorderLayout());
        openAfterControl.setOpaque(false);
        openAfterControl.add(openAfterToggle, BorderLayout.CENTER);
        openAfterControl.setPreferredSize(
                new Dimension(openAfterToggle.getPreferredSize().width, conflictToggle.getPreferredSize().height));
        var openAfterRow = ARXSettingsPane.row(ARXSettingsPane.Text.of("完了後に開く"), (String) null,
                openAfterControl);
        centerCaptionOnControl(openAfterRow, openAfterControl.getPreferredSize().height);
        card.add(openAfterRow, "growx");
        JPanel headingRow = new JPanel(new MigLayout("insets 0, fillx, gap 10", "[grow,fill][]"));
        headingRow.setOpaque(false);
        headingRow.add(new ARXLabel("対象ファイル").font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT));
        headingRow.add(new ARXLabel(move ? items.size() + "件を移動します。"
                : items.size() + "件をコピーします。元のファイルは残ります。")
                .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED));
        content.add(headingRow, "growx, wmin 0");
        content.add(tableScroll, "growx, wmin 0");
        content.add(card, "growx, gaptop 10");
        error.setVisible(false);
        content.add(error, "growx, wmin 0, hidemode 3");

        dialog = new ARXDialog(owner, content)
                .title(move ? "ファイルを移動" : "ファイルをコピー")
                .icon(move ? Icons.of("mdi:export") : Icons.clipboard())
                .topAligned()
                .gap(8)
                .size(560, -1)
                .confirmIf(move ? "移動" : "コピー", Icons.check(16, null), this::submit);

        shown = preselectedDestination(currentFolder);
        destinationField.setText(shown.toString());
        destinationField.selectAll();

        destinationField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                queueReplan();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                queueReplan();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                queueReplan();
            }
        });
        destinationField.addActionListener(event -> dialog.acceptConfirmation());
        debounce.setRepeats(false);
        queueReplan();
    }

    private void open() {
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            dialog.relayout();
            positionBrowseButton();
            destinationField.requestFocusInWindow();
            destinationField.selectAll();
        });
    }

    /** Places the browse button against the field's right border, inset by a few pixels. */
    private void positionBrowseButton() {
        int width = Math.max(browseReserve - 12, browseButton.getPreferredSize().width);
        browseButton.setBounds(destinationField.getWidth() - 6 - width, 4, width,
                Math.max(0, destinationField.getHeight() - 8));
    }

    /** The folder the destination field starts with: most recently used, then last browsed. */
    private static Path preselectedDestination(Path currentFolder) {
        Path recent = RecentDestinations.list().stream().filter(Files::isDirectory).findFirst().orElse(null);
        if (recent != null) {
            return recent;
        }
        File browsed = ARXFileChooser.ChooserLocations.getOrNull(CHOOSER_KEY);
        if (browsed != null) {
            return browsed.toPath();
        }
        return currentFolder != null ? currentFolder : Path.of(System.getProperty("user.home"));
    }

    /** Nudges a top-aligned settings row's caption down to the control's vertical middle. */
    private static void centerCaptionOnControl(ARXSettingsPane.Row row, int controlHeight) {
        if (row.getComponentCount() > 0 && row.getComponent(0) instanceof Container text
                && text.getComponentCount() > 0 && text.getComponent(0) instanceof JComponent caption) {
            int offset = Math.max(0, (controlHeight - caption.getPreferredSize().height) / 2);
            caption.setBorder(BorderFactory.createEmptyBorder(offset, 0, 0, 0));
        }
    }

    /** A small muted caption above a tag strip inside the destination control. */
    private static ARXLabel subLabel(String text) {
        return new ARXLabel(text).font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
    }

    /** Favourite folders as tag labels, in registration order. */
    private static List<Map.Entry<String, Path>> favoriteTags() {
        List<Map.Entry<String, Path>> tags = new ArrayList<>();
        for (Path folder : FavoriteFolders.folders()) {
            if (Files.isDirectory(folder)) {
                tags.add(Map.entry(folderName(folder), folder));
            }
        }
        return tags;
    }

    /** Recently used destinations as tag labels, newest first, without duplicates. */
    private static List<Map.Entry<String, Path>> recentTags() {
        Map<Path, String> tags = new LinkedHashMap<>();
        for (Path folder : RecentDestinations.list()) {
            if (Files.isDirectory(folder)) {
                tags.putIfAbsent(folder.toAbsolutePath().normalize(), folderName(folder));
            }
        }
        List<Map.Entry<String, Path>> result = new ArrayList<>();
        tags.forEach((path, label) -> result.add(Map.entry(label, path)));
        return result;
    }

    private static String folderName(Path folder) {
        Path name = folder.getFileName();
        return name == null ? folder.toString() : name.toString();
    }

    /** One line of compact tags; whatever does not fit is simply not shown (no scrolling). */
    private JPanel tagStrip(List<Map.Entry<String, Path>> tags) {
        JPanel panel = new JPanel(new TagStripLayout());
        panel.setOpaque(false);
        if (tags.isEmpty()) {
            panel.add(new ARXLabel("登録されていません").font(Theme.font(Font.PLAIN, 11)).color(Theme.FAINT));
            return panel;
        }
        for (var tag : tags) {
            panel.add(chip(tag.getKey(), tag.getValue()));
        }
        return panel;
    }

    private ARXButton chip(String label, Path path) {
        ARXButton button = new ARXButton(label, null, ARXButton.Variant.SECONDARY, () -> {
            show(path);
        }).font(Theme.font(Font.PLAIN, 11)).pill(0).focusable(true);
        button.setToolTipText(path.toString());
        return button;
    }

    private void browse() {
        Path current = parseDestination(destinationField.getText().strip()).destination();
        ARXFileChooser chooser = new ARXFileChooser(CHOOSER_KEY, current == null ? null : current.toFile());
        chooser.setFileSelectionMode(ARXFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle(mode == Mode.MOVE ? "移動先フォルダを選択" : "コピー先フォルダを選択");
        if (chooser.showOpenDialog(destinationField) == ARXFileChooser.APPROVE_OPTION) {
            show(chooser.getSelectedFile().toPath());
        }
    }

    /** Resolves the typed destination text to a folder, or explains why it cannot be used. */
    private Parsed parseDestination(String text) {
        if (text.isBlank()) {
            return new Parsed(null, mode == Mode.MOVE ? "移動先フォルダを選んでください。" : "コピー先フォルダを選んでください。",
                    false);
        }
        // A mounted archive entry has no spelling which reads back as one, so a typed path containing an
        // archive boundary would only make a folder with that odd name on the disk.
        if (!(shown != null && text.equals(shown.toString())) && (text.contains("!\\") || text.contains("!/"))) {
            return new Parsed(null, "アーカイブ内を宛先にするには、そのアーカイブを開いてから指定してください。", false);
        }
        // A field which still shows the path it was given keeps that path: an entry inside a mounted
        // archive has no spelling which can be read back as one.
        Path target = shown != null && text.equals(shown.toString()) ? shown : Path.of(text).toAbsolutePath().normalize();
        FileBrowser.ArchiveLocation inside = FileBrowser.archiveLocation(target);
        if (inside != null && !Locator.file(inside.file()).archiveWritable()) {
            return new Parsed(target, "このアーカイブは読み取り専用です。", false);
        }
        if (!Files.isDirectory(target)) {
            // A missing folder is created by the transfer; an existing file cannot become one.
            return Files.exists(target) ? new Parsed(target, "フォルダではありません: " + target, false)
                    : new Parsed(target, null, true);
        }
        return new Parsed(target, null, false);
    }

    /** Puts a destination in the field, remembering the path itself rather than only its spelling. */
    private void show(Path destination) {
        shown = destination;
        destinationField.setText(destination.toString());
        destinationField.selectAll();
        queueReplan();
    }

    private void queueReplan() {
        if (!submitted) {
            debounce.restart();
        }
    }

    private void calculate() {
        if (calculation != null) {
            calculation.cancel(true);
        }
        String text = destinationField.getText().strip();
        Conflict policy = conflictToggle.getSelectedItem();
        calculation = new SwingWorker<>() {
            @Override
            protected Calculation doInBackground() {
                Parsed parsed = parseDestination(text);
                if (parsed.problem() != null) {
                    return new Calculation(List.of(), parsed.problem(), null);
                }
                return new Calculation(
                        FileTransfer.plan(mode, items, parsed.destination(), policy, Map.of(), Map.of()), null,
                        parsed.createFolder() ? "フォルダを作成します: " + parsed.destination() : null);
            }

            @Override
            protected void done() {
                if (calculation != this) {
                    return;
                }
                calculation = null;
                try {
                    showPreview(get());
                } catch (Exception e) {
                    if (e instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        };
        calculation.execute();
    }

    /** Shows the message line only while it carries a message, so a clean dialog stays compact. */
    private void setError(String message) {
        setMessage(message, true);
    }

    private void setMessage(String message, boolean alert) {
        boolean show = message != null && !message.isBlank();
        error.setForeground(alert ? Theme.DANGER : Theme.MUTED);
        error.setText(show ? message : " ");
        if (error.isVisible() != show) {
            error.setVisible(show);
            if (dialog != null) {
                dialog.relayout();
            }
        }
    }

    private void showPreview(Calculation result) {
        currentRows = result.problem() == null ? result.rows() : List.of();
        model.fireTableDataChanged();
        updateTableHeight();
        if (dialog != null) {
            dialog.relayout();
        }
        if (result.problem() != null) {
            setError(result.problem());
            return;
        }
        var problemRow = result.rows().stream().filter(row -> row.status() == Status.ERROR).findFirst()
                .orElse(null);
        if (problemRow != null && problemRow.problem() != null) {
            setError(problemRow.problem().label());
        } else {
            setMessage(result.note(), false);
        }
    }

    private boolean submit() {
        if (submitted) {
            return false;
        }
        debounce.stop();
        if (calculation != null) {
            calculation.cancel(true);
            calculation = null;
        }
        Parsed parsed = parseDestination(destinationField.getText().strip());
        if (parsed.problem() != null) {
            setError(parsed.problem());
            destinationField.requestFocusInWindow();
            return false;
        }
        List<Row> rows = FileTransfer.plan(mode, items, parsed.destination(), conflictToggle.getSelectedItem(),
                Map.of(), Map.of());
        var problemRow = rows.stream().filter(row -> row.status() == Status.ERROR).findFirst().orElse(null);
        if (problemRow != null) {
            setError(problemRow.problem() == null ? null : problemRow.problem().label());
            return false;
        }
        FileTransfer.Plan plan = FileTransfer.toPlan(mode, parsed.destination(), rows, Set.of(),
                openAfterToggle.isSelected());
        if (plan.sources().isEmpty()) {
            setError("実行する項目がありません。");
            return false;
        }
        submitted = true;
        ARXFileChooser.ChooserLocations.remember(CHOOSER_KEY, parsed.destination().toFile());
        RecentDestinations.remember(parsed.destination());
        TransferSettings.conflict(conflictToggle.getSelectedItem());
        onConfirm.accept(plan);
        return true;
    }

    /** Sizes the file list to at least five rows (and at most eight; further rows scroll). */
    private void updateTableHeight() {
        int visible = Math.max(5, Math.min(8, currentRows.size()));
        var size = new Dimension(520, 30 + visible * 28 + 4);
        tableScroll.setPreferredSize(size);
        // MigLayout caches component sizes; without a revalidate the stale one-row height sticks,
        // and the minimum keeps the layout from shrinking the list when the dialog is clamped.
        tableScroll.setMinimumSize(size);
        if (tableScroll.getParent() != null) {
            tableScroll.getParent().revalidate();
        }
    }

    /** The planned rows, shown by source name, size and last-modified time. */
    private final class TransferModel extends AbstractTableModel {

        private final String[] columns = {"名前", "サイズ", "最終更新日"};

        @Override
        public int getRowCount() {
            return currentRows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? String.class : Long.class;
        }

        @Override
        public Object getValueAt(int index, int column) {
            Row row = currentRows.get(index);
            return switch (column) {
            case 0 -> row.item().name();
            case 1 -> row.item().directory() ? null : row.item().size();
            default -> row.item().modified();
            };
        }
    }

    /** Applies the row's muted look when the plan will not run it. */
    private abstract class MetadataRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int rowIndex, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, rowIndex, column);
            Row row = currentRows.get(table.convertRowIndexToModel(rowIndex));
            if (!selected) {
                setForeground(row.executable() ? Theme.TEXT : Theme.MUTED);
            }
            return this;
        }
    }

    /** The raw byte count, right-aligned; directories keep their size cell blank. */
    private final class SizeRenderer extends MetadataRenderer {
        private SizeRenderer() {
            setHorizontalAlignment(SwingConstants.RIGHT);
        }

        @Override
        protected void setValue(Object value) {
            setText(value instanceof Number number ? SizeFormat.format(number.longValue()) : "");
        }
    }

    /** The raw timestamp, formatted like the file manager's details view. */
    private final class DateRenderer extends MetadataRenderer {
        @Override
        protected void setValue(Object value) {
            setText(value instanceof Number number && number.longValue() > 0 ? date(number.longValue()) : "");
        }
    }

    private static String date(long millis) {
        return DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    /** The source name with its icon; rows that will not run are muted. */
    private final class NameRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int rowIndex, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, rowIndex, column);
            Row row = currentRows.get(table.convertRowIndexToModel(rowIndex));
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
            setIcon(row.item().directory() ? Icons.folder(16, Theme.MUTED)
                    : FileIcons.icon(row.item().source(), 16));
            if (!selected) {
                setForeground(row.executable() ? Theme.TEXT : Theme.MUTED);
            }
            setToolTipText(row.item().source().toString());
            return this;
        }
    }

    /** The settings card chrome: surface fill, hairline outline, rows stacked with hairlines between. */
    private static final class SettingsCard extends JPanel {

        private SettingsCard() {
            setOpaque(true);
            setBackground(Theme.SURFACE);
            setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), Theme.BORDER, 1, 8));
            setLayout(new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3"));
        }

        /** FlatLaf's line border is a UIResource, so a theme update replaces it; put it back. */
        @Override
        public void updateUI() {
            super.updateUI();
            setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), Theme.BORDER, 1, 8));
        }
    }

    /** Lays tags out in a single row; tags past the right edge keep their bounds and are clipped. */
    private static final class TagStripLayout implements LayoutManager {

        private static final int GAP = 6;

        private static final int MAX_WIDTH = 320;

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public java.awt.Dimension preferredLayoutSize(Container parent) {
            int width = 0;
            int height = 0;
            for (Component comp : parent.getComponents()) {
                var size = comp.getPreferredSize();
                width += size.width + GAP;
                height = Math.max(height, size.height);
            }
            // The strip reports a capped width so the settings row keeps its caption room; tags
            // beyond the cap are laid out past the right edge and clipped.
            return new java.awt.Dimension(Math.min(MAX_WIDTH, Math.max(0, width - GAP)), height);
        }

        @Override
        public java.awt.Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            int x = 0;
            int height = parent.getHeight();
            for (Component comp : parent.getComponents()) {
                var size = comp.getPreferredSize();
                comp.setBounds(x, 0, size.width, height);
                x += size.width + GAP;
            }
        }
    }
}
