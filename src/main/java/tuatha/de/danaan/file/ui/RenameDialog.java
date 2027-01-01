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
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.RowFilter;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import javax.swing.text.DefaultFormatter;

import com.formdev.flatlaf.ui.FlatLineBorder;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSplitPane;
import laevatain.component.ARXTable;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.file.FileRename;
import tuatha.de.danaan.file.FileRename.Change;
import tuatha.de.danaan.file.FileRename.Item;
import tuatha.de.danaan.file.FileRename.LetterCase;
import tuatha.de.danaan.file.FileRename.Preview;
import tuatha.de.danaan.file.FileRename.Row;
import tuatha.de.danaan.file.FileRename.Rules;
import tuatha.de.danaan.file.FileRename.Scope;
import tuatha.de.danaan.file.FileRename.Width;
import tuatha.de.danaan.util.Translations;

/** Edits naming rules and returns only the changes shown in a valid preview. */
final class RenameDialog extends JDialog {

    private final List<Item> items;

    private final Set<Path> excluded = new HashSet<>();

    private final ARXTextField newName = new ARXTextField(16);

    private final ARXTextField search = new ARXTextField(16);

    private final ARXTextField replacement = new ARXTextField(16);

    private final ARXCheckBox regex = new ARXCheckBox(I.translate("Use regular expressions"));

    private final ARXCheckBox matchCase = new ARXCheckBox(I.translate("Match case"));

    private final ARXCheckBox allMatches = new ARXCheckBox(I.translate("Replace all matches"), true);

    private final ARXComboBox<String> scope = new ARXComboBox<>();

    private final ARXComboBox<String> alphanumericWidth = new ARXComboBox<>();

    private final ARXComboBox<String> kanaWidth = new ARXComboBox<>();

    private final ARXComboBox<String> letterCase = new ARXComboBox<>();

    private final ARXCheckBox numbering = new ARXCheckBox(I.translate("Append a sequence number"));

    private final JSpinner start = number(1, 0, 999999999);

    private final JSpinner digits = number(2, 1, 9);

    private final ARXCheckBox changedOnly = new ARXCheckBox(I.translate("Show changes only"));

    private final ARXLabel summary = new ARXLabel();

    private final ARXButton apply = new ARXButton(I.translate("Rename"), Icons.check(16, null), ARXButton.Variant.PRIMARY,
            this::apply).focusable(true);

    private final PreviewModel model;

    private final JTable table;

    private final TableRowSorter<PreviewModel> sorter;

    private final Timer debounce = new Timer(150, event -> calculatePreview());

    private SwingWorker<Preview, Void> calculation;

    private List<Change> ready = List.of();

    private List<Change> result = List.of();

    static List<Change> show(Component parent, List<Item> items) {
        RenameDialog dialog = new RenameDialog(SwingUtilities.getWindowAncestor(parent), items);
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        return dialog.result;
    }

    private RenameDialog(Window owner, List<Item> items) {
        super(owner, Translations.text("Rename"), ModalityType.APPLICATION_MODAL);
        this.items = List.copyOf(items);
        model = new PreviewModel();
        model.rows = items.stream().map(item -> new Row(item, item.name(), true, null)).toList();
        table = new ARXTable(model);
        sorter = new TableRowSorter<>(model);
        if (items.size() == 1) {
            newName.setText(items.getFirst().name());
        }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new MigLayout("insets 18, fill, wrap 1, gap 14", "[grow,fill]", "[grow,fill][]"));
        getContentPane().setBackground(Theme.BACKGROUND);
        var editor = editorScroll();
        var preview = previewPanel();
        editor.setMinimumSize(new Dimension(285, 0));
        preview.setMinimumSize(new Dimension(330, 0));
        var split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, editor, preview).lineDivider();
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setOpaque(false);
        split.setContinuousLayout(true);
        split.setDividerSize(12);
        split.setResizeWeight(0.15);
        add(split, "grow");
        add(footer(), "growx");
        getRootPane().setDefaultButton(apply);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getRootPane().getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
        var screen = getGraphicsConfiguration();
        var bounds = screen.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        int width = bounds.width - insets.left - insets.right;
        int height = bounds.height - insets.top - insets.bottom;
        setMinimumSize(new Dimension(Math.min(840, width), Math.min(500, height)));
        setSize(Math.min(1120, width), Math.min(704, height));
        split.setDividerLocation(372);
        debounce.setRepeats(false);
        wireRules();
        queuePreview();
        SwingUtilities.invokeLater(() -> {
            if (items.size() == 1) {
                newName.requestFocusInWindow();
                newName.select(0, items.getFirst().stemLength());
            } else {
                search.requestFocusInWindow();
            }
        });
    }

    private ARXScrollPane editorScroll() {
        JPanel editor = new JPanel(new MigLayout("insets 14, wrap 1, fillx, gap 8 6", "[grow,fill]"));
        editor.setBackground(Theme.SURFACE);
        if (items.size() == 1) {
            addField(editor, "New name", newName);
        }
        editor.add(heading("Find and replace"), "gaptop 6, gapbottom 3");
        addField(editor, "Search text", search);
        addField(editor, "Replace with", replacement);
        var regexHelp = Translations.text("Use $1, $2, … to insert captured groups.");
        regex.setToolTipText(regexHelp);
        replacement.setToolTipText(regexHelp);
        editor.add(regex);
        editor.add(matchCase);
        editor.add(allMatches);
        scope.setSources(Arrays.stream(Scope.values()).map(Scope::label).toList());
        scope.setToolTipText(Translations.text("Match the extension without its leading dot."));
        addField(editor, "Apply to", scope);

        editor.add(heading("Name formatting"), "gaptop 12, gapbottom 3");
        var widthLabels = Arrays.stream(Width.values()).map(Width::label).toList();
        alphanumericWidth.setSources(widthLabels);
        kanaWidth.setSources(widthLabels);
        letterCase.setSources(Arrays.stream(LetterCase.values()).map(LetterCase::label).toList());

        JPanel conversions = new JPanel(new MigLayout("insets 0, fillx, wrap 2, gap 10 6", "[][grow,fill]"));
        conversions.setOpaque(false);
        addLabel(conversions, "Letters, digits, symbols", alphanumericWidth, "");
        conversions.add(alphanumericWidth, "hmin 32");
        addLabel(conversions, "Katakana width", kanaWidth, "");
        conversions.add(kanaWidth, "hmin 32");
        addLabel(conversions, "Letter case", letterCase, "");
        conversions.add(letterCase, "hmin 32");
        editor.add(conversions, "growx");

        editor.add(numbering, "gaptop 4");
        JPanel sequence = new JPanel(new MigLayout("insets 0, fillx, wrap 2, gap 10 6", "[grow,fill][grow,fill]"));
        sequence.setOpaque(false);
        addLabel(sequence, "Start at", start, "");
        addLabel(sequence, "Minimum digits", digits, "");
        sequence.add(start, "hmin 30");
        sequence.add(digits, "hmin 30");
        editor.add(sequence, "growx");
        start.setEnabled(false);
        digits.setEnabled(false);

        ARXScrollPane scroll = new ARXScrollPane(editor);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setBorder(cardBorder());
        return scroll;
    }

    private JPanel previewPanel() {
        JPanel panel = new JPanel(new MigLayout("insets 0, gap 0, fill, wrap 1", "[grow,fill]", "[][grow,fill]"));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(cardBorder());
        JPanel header = new JPanel(new MigLayout("insets 9 13, fillx, gap 10", "[grow,fill][]"));
        header.setOpaque(false);
        header.add(heading("Preview"));
        header.add(changedOnly);
        panel.add(header);

        table.setRowSorter(sorter);
        table.setRowHeight(Math.max(32, table.getFontMetrics(table.getFont()).getHeight() + 10));
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.putClientProperty("terminateEditOnFocusLost", true);
        table.getTableHeader().setReorderingAllowed(false);
        var columns = table.getColumnModel();
        int checkWidth = Math.max(49, table.getFontMetrics(table.getFont()).stringWidth(model.getColumnName(0)) + 12);
        columns.getColumn(0).setMinWidth(checkWidth);
        columns.getColumn(0).setMaxWidth(checkWidth);
        columns.getColumn(1).setPreferredWidth(210);
        columns.getColumn(2).setPreferredWidth(215);
        columns.getColumn(3).setPreferredWidth(124);
        for (int column = 0; column < model.getColumnCount(); column++) {
            sorter.setSortable(column, false);
        }
        table.setDefaultRenderer(String.class, new NameRenderer());
        ARXScrollPane scroll = new ARXScrollPane(table);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        panel.add(scroll, "grow");
        changedOnly.addActionListener(event -> filter());
        return panel;
    }

    private JPanel footer() {
        JPanel panel = new JPanel(new MigLayout("insets 0, gap 8, fillx", "[grow,fill][][]"));
        panel.setOpaque(false);
        panel.add(summary, "wmin 0");
        panel.add(new ARXButton(I.translate("Cancel"), null, ARXButton.Variant.SECONDARY, this::dispose).focusable(true));
        panel.add(apply, "wmin 90");
        return panel;
    }

    private void wireRules() {
        DocumentListener edits = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                queuePreview();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                queuePreview();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                queuePreview();
            }
        };
        for (ARXTextField field : List.of(newName, search, replacement)) {
            field.getDocument().addDocumentListener(edits);
        }
        for (ARXCheckBox option : List.of(regex, matchCase, allMatches, numbering)) {
            option.addActionListener(event -> {
                start.setEnabled(numbering.isSelected());
                digits.setEnabled(numbering.isSelected());
                queuePreview();
            });
        }
        scope.addActionListener(event -> queuePreview());
        alphanumericWidth.addActionListener(event -> queuePreview());
        kanaWidth.addActionListener(event -> queuePreview());
        letterCase.addActionListener(event -> queuePreview());
        start.addChangeListener(event -> queuePreview());
        digits.addChangeListener(event -> queuePreview());
    }

    private void queuePreview() {
        stopCalculation();
        ready = List.of();
        apply.setEnabled(false);
        status(Translations.text("Updating preview…"), null, false);
        debounce.restart();
    }

    private void calculatePreview() {
        Rules rules = new Rules(items.size() == 1 ? newName.getText() : null, search.getText(), replacement.getText(),
                regex.isSelected(), matchCase.isSelected(), allMatches.isSelected(), Scope.values()[scope.getSelectedIndex()],
                Width.values()[alphanumericWidth.getSelectedIndex()], Width.values()[kanaWidth.getSelectedIndex()],
                LetterCase.values()[letterCase.getSelectedIndex()], numbering.isSelected(), (int) start.getValue(), (int) digits.getValue());
        Set<Path> skipped = Set.copyOf(excluded);
        calculation = new SwingWorker<>() {
            @Override
            protected Preview doInBackground() {
                return FileRename.preview(items, skipped, rules);
            }

            @Override
            protected void done() {
                if (calculation != this) {
                    return;
                }
                calculation = null;
                try {
                    showPreview(get());
                } catch (ExecutionException e) {
                    status(Translations.text("Could not build the rename preview"), e.getCause().getMessage(), true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        calculation.execute();
    }

    private void showPreview(Preview preview) {
        model.rows = preview.rows();
        model.fireTableDataChanged();
        filter();
        ready = preview.changes();
        apply.setEnabled(!ready.isEmpty());
        if (preview.problem() != null) {
            status(Translations.text(preview.problem().label()), preview.detail(), true);
            return;
        }
        long errors = preview.rows().stream().filter(row -> row.problem() != null).count();
        long changes = preview.rows().stream().filter(Row::changed).count();
        String text = errors == 0 ? Translations.text("{0} of {1} items will change", changes, items.size())
                : Translations.text("{0} of {1} names changed in the preview", changes, items.size());
        if (errors != 0) {
            text += "  ·  " + Translations.text("{0} items need attention", errors);
        }
        status(text, null, errors != 0);
    }

    private void status(String text, String detail, boolean error) {
        summary.setText(detail == null || detail.isBlank() ? text : text + "  ·  " + detail);
        summary.setToolTipText(detail);
        summary.setForeground(error ? Theme.DANGER : Theme.MUTED);
    }

    private void filter() {
        sorter.setRowFilter(changedOnly.isSelected() ? new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends PreviewModel, ? extends Integer> entry) {
                Row row = model.rows.get(entry.getIdentifier());
                return row.changed() || row.problem() != null;
            }
        } : null);
    }

    private void apply() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        if (!ready.isEmpty()) {
            result = ready;
            dispose();
        }
    }

    private void stopCalculation() {
        if (calculation != null) {
            var previous = calculation;
            calculation = null;
            previous.cancel(true);
        }
    }

    @Override
    public void dispose() {
        debounce.stop();
        stopCalculation();
        super.dispose();
    }

    private static FlatLineBorder cardBorder() {
        return new FlatLineBorder(new Insets(1, 1, 1, 1), Theme.BORDER, 1, 9);
    }

    private static ARXLabel heading(String title) {
        return new ARXLabel(I.translate(title)).font(Theme.font(Font.BOLD, 14)).color(Theme.TEXT);
    }

    private static void addField(JPanel panel, String name, JComponent field) {
        addLabel(panel, name, field, "gaptop 4");
        panel.add(field, "hmin 32");
    }

    private static void addLabel(JPanel panel, String name, JComponent field, String constraints) {
        JLabel label = new ARXLabel(I.translate(name)).color(Theme.MUTED);
        label.setLabelFor(field);
        panel.add(label, constraints);
    }

    private static JSpinner number(int value, int min, int max) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, min, max, 1));
        var editor = new JSpinner.NumberEditor(spinner, "0");
        ((DefaultFormatter) editor.getTextField().getFormatter()).setCommitsOnValidEdit(true);
        spinner.setEditor(editor);
        return spinner;
    }

    private final class NameRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            Row item = model.rows.get(table.convertRowIndexToModel(row));
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
            setToolTipText(value.toString());
            if (!selected) {
                setForeground(item.problem() != null && column >= 2 ? Theme.DANGER
                        : item.changed() && column == 2 ? Theme.ACCENT_DARK
                        : item.included() && column < 3 ? Theme.TEXT : Theme.MUTED);
            }
            return this;
        }
    }

    private final class PreviewModel extends AbstractTableModel {

        private final String[] columns = {"Apply", "Original name", "New name", "Status"};

        private List<Row> rows = List.of();

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return Translations.text(columns[column]);
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0;
        }

        @Override
        public Object getValueAt(int index, int column) {
            Row row = rows.get(index);
            return switch (column) {
            case 0 -> !excluded.contains(row.item().path());
            case 1 -> row.item().name();
            case 2 -> row.name();
            default -> Translations.text(row.problem() != null ? row.problem().label()
                    : !row.included() ? "Excluded" : row.changed() ? "Will change" : "Unchanged");
            };
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            Path path = rows.get(row).item().path();
            if (Boolean.TRUE.equals(value)) {
                excluded.remove(path);
            } else {
                excluded.add(path);
            }
            fireTableCellUpdated(row, column);
            queuePreview();
        }
    }
}
