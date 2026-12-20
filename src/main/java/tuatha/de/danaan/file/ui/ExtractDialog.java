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

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.formdev.flatlaf.ui.FlatLineBorder;

import laevatain.component.ARXButton;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXLabel;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggle;
import laevatain.composite.ARXSettingsPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import psychopath.Locator;
import tuatha.de.danaan.file.FileBrowser;
import tuatha.de.danaan.setting.FavoriteFolders;
import tuatha.de.danaan.setting.RecentDestinations;

/**
 * The extraction prompt of the file manager, laid out like the copy/move dialog: the archive
 * heading and target row over a settings card with a typed/browsed destination, favourite and
 * recent tags, and an open-after switch.
 */
final class ExtractDialog {

    private static final String CHOOSER_KEY = "fileManagerTarget";

    /** The confirmed extraction: the archive, its destination folder and whether to open it after. */
    record Plan(Path archive, Path destination, boolean openDestination) {
    }

    /** The outcome of resolving the typed destination path. */
    private record Parsed(Path destination, String problem, boolean createFolder) {
    }

    /** How the archive's top-level entries are arranged. */
    enum Layout {
        SINGLE_FOLDER, SINGLE_FILE, MULTIPLE, EMPTY, UNREADABLE
    }

    /** A short description of the archive's top-level layout shown under the target table. */
    record Contents(Layout layout, String description, String detail, boolean alert) {
    }

    /** How many root names are listed inline and gathered for the tooltip. */
    private static final int VISIBLE_ROOT_NAMES = 3;

    private static final int DETAIL_ROOT_NAMES = 20;

    private final FileBrowser.Entry archive;

    private final Consumer<Plan> onConfirm;

    private final ARXDialog dialog;

    private final ARXTextField destinationField = new ARXTextField(24);

    /** The destination the field is showing, kept as a path because an archive entry has no spelling. */
    private Path shown;

    /** The browse button living inside the destination field's right edge. */
    private final ARXButton browseButton = new ARXButton("参照", Icons.folder(14, Theme.MUTED),
            ARXButton.Variant.SECONDARY, this::browse, true);

    private final int browseReserve;

    private final ARXToggle openAfterToggle = new ARXToggle(false);

    private final ARXLabel error = new ARXLabel(" ").font(Theme.font(Font.PLAIN, 11)).color(Theme.DANGER);

    private final TargetFilesTable targetTable = new TargetFilesTable();

    /** Describes whether the archive holds a single root folder or several top-level items. */
    private final ARXLabel contents = new ARXLabel("アーカイブの内容を確認中…").font(Theme.font(Font.PLAIN, 11))
            .color(Theme.MUTED);

    private boolean submitted;

    /** Whether the user changed the destination themselves, so layout defaults must not replace it. */
    private boolean destinationEdited;

    /** Guards document events fired by programmatic destination updates. */
    private boolean updatingField;

    /**
     * @param owner the component whose window hosts the overlay dialog
     * @param archive the selected archive to extract
     * @param onConfirm receives the confirmed extraction plan
     */
    static void show(Component owner, FileBrowser.Entry archive, Consumer<Plan> onConfirm) {
        new ExtractDialog(owner, archive, onConfirm).open();
    }

    private ExtractDialog(Component owner, FileBrowser.Entry archive, Consumer<Plan> onConfirm) {
        this.archive = archive;
        this.onConfirm = onConfirm;

        JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);

        // The browse button sits inside the field's right edge, blended into the border like the
        // transfer prompt.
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

        targetTable.setRows(List.of(new TargetFilesTable.Entry(archive.path(), archive.name(), archive.directory(),
                archive.size(), archive.modified(), false)));

        SettingsCard card = new SettingsCard();
        var destinationRow = ARXSettingsPane.row(ARXSettingsPane.Text.of("解凍先"), (String) null,
                destinationControl);
        centerCaptionOnControl(destinationRow, destinationField.getPreferredSize().height);
        card.add(destinationRow, "growx");
        card.add(ARXSettingsPane.divider(), "growx");
        var openAfterRow = ARXSettingsPane.row(ARXSettingsPane.Text.of("完了後に開く"), (String) null,
                openAfterToggle);
        centerCaptionOnControl(openAfterRow, openAfterToggle.getPreferredSize().height);
        card.add(openAfterRow, "growx");

        JPanel headingRow = new JPanel(new MigLayout("insets 0, fillx, gap 10", "[grow,fill][]"));
        headingRow.setOpaque(false);
        headingRow.add(new ARXLabel("対象ファイル").font(Theme.font(Font.BOLD, 12)).color(Theme.TEXT));
        headingRow.add(new ARXLabel("1件を解凍します。").font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED));
        content.add(headingRow, "growx, wmin 0");
        content.add(targetTable.component(), "growx, wmin 0");
        content.add(contents, "growx, wmin 0, gaptop 2");
        content.add(card, "growx, gaptop 8");
        error.setVisible(false);
        content.add(error, "growx, wmin 0, hidemode 3");

        dialog = new ARXDialog(owner, content)
                .title("アーカイブを解凍")
                .icon(Icons.of("mdi:import"))
                .topAligned()
                .gap(8)
                .size(560, -1)
                .focusConfirmation()
                .confirmIf("解凍", Icons.check(16, null), this::submit);

        show(destinationFor(archive.path(), archive.name(), Layout.SINGLE_FOLDER));
        destinationField.selectAll();

        destinationField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                destinationChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                destinationChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                destinationChanged();
            }
        });
        destinationField.addActionListener(event -> dialog.acceptConfirmation());
        refreshMessage();
        Thread.ofVirtual().name("danaan-archive-contents").start(() -> {
            Contents described = describeContents(archive.path());
            SwingUtilities.invokeLater(() -> applyContents(described));
        });
    }

    private void applyContents(Contents described) {
        contents.setText(described.description());
        contents.setToolTipText(described.detail());
        contents.setForeground(described.alert() ? Theme.DANGER : Theme.MUTED);
        if (!destinationEdited) {
            show(destinationFor(archive.path(), archive.name(), described.layout()));
        }
        if (dialog != null) {
            dialog.relayout();
        }
    }

    private void destinationChanged() {
        if (!updatingField) {
            destinationEdited = true;
        }
        refreshMessage();
    }

    /**
     * Inspects the archive's root entries to tell a single wrapping folder apart from several
     * top-level items. Runs off the event thread because opening a large archive may index it.
     */
    static Contents describeContents(Path archive) {
        List<String> preview = new ArrayList<>();
        String firstName = "";
        boolean firstDirectory = false;
        int count = 0;
        try {
            Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
                for (Path entry : entries) {
                    boolean directory = Files.isDirectory(entry);
                    Path fileName = entry.getFileName();
                    String name = fileName == null ? entry.toString() : fileName.toString();
                    if (count == 0) {
                        firstName = name;
                        firstDirectory = directory;
                    }
                    if (preview.size() < DETAIL_ROOT_NAMES) {
                        preview.add(directory ? name + "/" : name);
                    }
                    count++;
                }
            }
        } catch (Exception | LinkageError e) {
            return new Contents(Layout.UNREADABLE, "アーカイブの内容を読み取れませんでした。", null, true);
        }
        if (count == 0) {
            return new Contents(Layout.EMPTY, "空のアーカイブです。", null, false);
        }
        if (count == 1 && firstDirectory) {
            return new Contents(Layout.SINGLE_FOLDER,
                    "単一のルートフォルダ「" + truncate(firstName, 32) + "」が含まれています。", firstName, false);
        }
        if (count == 1) {
            return new Contents(Layout.SINGLE_FILE,
                    "1件のファイル「" + truncate(firstName, 32) + "」が含まれています。", firstName, false);
        }
        String inline = String.join("、", preview.stream().limit(VISIBLE_ROOT_NAMES)
                .map(name -> truncate(name, 12)).toList());
        String more = count > VISIBLE_ROOT_NAMES ? " ほか " + (count - VISIBLE_ROOT_NAMES) + " 件" : "";
        String detail = String.join("\n", preview) + (count > preview.size()
                ? "\nほか " + (count - preview.size()) + " 件"
                : "");
        return new Contents(Layout.MULTIPLE, "複数の項目が含まれています（" + count + "件）: " + inline + more, detail,
                false);
    }

    private static String truncate(String text, int limit) {
        if (text.codePointCount(0, text.length()) <= limit) {
            return text;
        }
        int end = text.offsetByCodePoints(0, Math.max(0, limit - 1));
        return text.substring(0, end) + "…";
    }

    /**
     * The default destination for an archive: its own folder, with a folder named after the archive
     * (without the extension) appended when the contents do not sit under a single root folder.
     */
    static Path destinationFor(Path archive, String archiveName, Layout layout) {
        Path parent = archive.getParent();
        Path base = parent == null ? Path.of(System.getProperty("user.home")) : parent;
        base = base.toAbsolutePath().normalize();
        if (layout == Layout.SINGLE_FOLDER) {
            return base;
        }
        String name = archiveName == null ? "" : archiveName;
        int dot = name.lastIndexOf('.');
        String folder = dot > 0 ? name.substring(0, dot) : name;
        return folder.isBlank() ? base : base.resolve(folder);
    }

    private void open() {
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            dialog.relayout();
            positionBrowseButton();
        });
    }

    /** Places the browse button against the field's right border, inset by a few pixels. */
    private void positionBrowseButton() {
        int width = Math.max(browseReserve - 12, browseButton.getPreferredSize().width);
        browseButton.setBounds(destinationField.getWidth() - 6 - width, 4, width,
                Math.max(0, destinationField.getHeight() - 8));
    }

    private void browse() {
        Path current = parseDestination(destinationField.getText().strip()).destination();
        ARXFileChooser chooser = new ARXFileChooser(CHOOSER_KEY, current == null ? null : current.toFile());
        chooser.setFileSelectionMode(ARXFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("解凍先フォルダを選択");
        if (chooser.showOpenDialog(destinationField) == ARXFileChooser.APPROVE_OPTION) {
            choose(chooser.getSelectedFile().toPath());
        }
    }

    /** Resolves the typed destination text to a folder, or explains why it cannot be used. */
    private Parsed parseDestination(String text) {
        if (text.isBlank()) {
            return new Parsed(null, "解凍先フォルダを選んでください。", false);
        }
        if (!(shown != null && text.equals(shown.toString())) && (text.contains("!\\") || text.contains("!/"))) {
            return new Parsed(null, "アーカイブ内を宛先にするには、そのアーカイブを開いてから指定してください。", false);
        }
        Path target;
        try {
            target = shown != null && text.equals(shown.toString()) ? shown : Path.of(text).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return new Parsed(null, "無効なパスです: " + text, false);
        }
        FileBrowser.ArchiveLocation inside = FileBrowser.archiveLocation(target);
        if (inside != null && !Locator.file(inside.file()).archiveWritable()) {
            return new Parsed(target, "このアーカイブは読み取り専用です。", false);
        }
        if (!Files.isDirectory(target)) {
            return Files.exists(target) ? new Parsed(target, "フォルダではありません: " + target, false)
                    : new Parsed(target, null, true);
        }
        return new Parsed(target, null, false);
    }

    /** Puts a destination in the field, remembering the path itself rather than only its spelling. */
    private void show(Path destination) {
        shown = destination;
        updatingField = true;
        try {
            destinationField.setText(destination.toString());
        } finally {
            updatingField = false;
        }
        destinationField.selectAll();
        refreshMessage();
    }

    /** Applies a destination the user picked from the browse dialog or a tag. */
    private void choose(Path destination) {
        destinationEdited = true;
        show(destination);
    }

    private void refreshMessage() {
        if (submitted) {
            return;
        }
        Parsed parsed = parseDestination(destinationField.getText().strip());
        if (parsed.problem() != null) {
            setMessage(parsed.problem(), true);
        } else {
            setMessage(parsed.createFolder() ? "フォルダを作成します: " + parsed.destination() : null, false);
        }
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

    private boolean submit() {
        if (submitted) {
            return false;
        }
        Parsed parsed = parseDestination(destinationField.getText().strip());
        if (parsed.problem() != null) {
            setMessage(parsed.problem(), true);
            destinationField.requestFocusInWindow();
            return false;
        }
        submitted = true;
        ARXFileChooser.ChooserLocations.remember(CHOOSER_KEY, parsed.destination().toFile());
        RecentDestinations.remember(parsed.destination());
        onConfirm.accept(new Plan(archive.path(), parsed.destination(), openAfterToggle.isSelected()));
        return true;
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
        ARXButton button = new ARXButton(label, null, ARXButton.Variant.SECONDARY, () -> choose(path))
                .font(Theme.font(Font.PLAIN, 11)).pill(0).focusable(true);
        button.setToolTipText(path.toString());
        return button;
    }

    /** Nudges a top-aligned settings row's caption down to the control's vertical middle. */
    private static void centerCaptionOnControl(ARXSettingsPane.Row row, int controlHeight) {
        if (row.getComponentCount() > 0 && row.getComponent(0) instanceof Container text
                && text.getComponentCount() > 0 && text.getComponent(0) instanceof JComponent caption) {
            int offset = Math.max(0, (controlHeight - caption.getPreferredSize().height) / 2);
            caption.setBorder(BorderFactory.createEmptyBorder(offset, 0, 0, 0));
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
        public Dimension preferredLayoutSize(Container parent) {
            int width = 0;
            int height = 0;
            for (Component comp : parent.getComponents()) {
                var size = comp.getPreferredSize();
                width += size.width + GAP;
                height = Math.max(height, size.height);
            }
            return new Dimension(Math.min(MAX_WIDTH, Math.max(0, width - GAP)), height);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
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
