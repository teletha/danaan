/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter;
import javax.swing.ScrollPaneConstants;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;

import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTable;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.ArtificialAnalysis;
import tuatha.de.danaan.opencode.ModelOption;
import tuatha.de.danaan.opencode.ModelOption.Cost;

/** Modal model browser rendered as a compact table with search, capability icons and pricing. */
final class ModelPickerDialog {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private final List<ModelOption> allModels;

    private final Map<String, ArtificialAnalysis.Score> scores;

    private final ModelOption initial;

    private final Consumer<ModelOption> onSelect;

    private final ARXSearchField search = new ARXSearchField("モデル名・プロバイダー・IDで検索", Icons.search(14, Theme.MUTED),
            120);

    private final ModelTableModel tableModel = new ModelTableModel();

    private final ARXTable table;

    private ARXDialog dialog;

    static void show(Component owner, List<ModelOption> models, Map<String, ArtificialAnalysis.Score> scores,
            ModelOption selected, Consumer<ModelOption> onSelect) {
        new ModelPickerDialog(owner, models, scores, selected, onSelect).open();
    }

    private ModelPickerDialog(Component owner, List<ModelOption> models, Map<String, ArtificialAnalysis.Score> scores,
            ModelOption selected, Consumer<ModelOption> onSelect) {
        this.allModels = models == null ? List.of()
                : models.stream().filter(ModelOption::usable).distinct().toList();
        this.scores = scores == null ? Map.of() : scores;
        this.initial = selected;
        this.onSelect = onSelect == null ? option -> {
        } : onSelect;

        JPanel content = new JPanel(new MigLayout("insets 0, gap 10, wrap 1, fill, fillx", "[grow,fill]", "[][grow,fill]"));
        content.setOpaque(false);

        search.setMinimumSize(new Dimension(0, search.getPreferredSize().height));
        search.onQueryChanged(this::applyFilter);
        search.addActionListener(event -> {
            if (tableModel.getRowCount() == 1) {
                selectRow(0);
                dialog.acceptConfirmation();
            }
        });
        content.add(search, "growx, wmin 0");

        table = new ARXTable(tableModel);
        TableRowSorter<ModelTableModel> sorter = new TableRowSorter<>(tableModel);
        sorter.setComparator(0, Comparator.comparing((ModelOption option) -> option.displayName().toLowerCase(Locale.ROOT))
                .thenComparing(option -> option.providerID(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(option -> option.modelID(), String.CASE_INSENSITIVE_ORDER));
        sorter.setComparator(1, Comparator.comparingDouble((ModelOption option) -> {
            ArtificialAnalysis.Score score = ArtificialAnalysis.findScore(scores, option);
            return score == null ? -1 : score.intelligenceIndex();
        }));
        sorter.setComparator(2, Comparator.comparingDouble(
                (ModelOption option) -> option.cost() == null ? Double.POSITIVE_INFINITY
                        : option.cost().input() + option.cost().output()));
        sorter.setComparator(3, Comparator.comparingLong(ModelOption::contextLimit));
        sorter.setComparator(4, Comparator.comparingLong(ModelOption::released));
        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(34);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setBackground(Theme.SURFACE);
        table.setForeground(Theme.TEXT);
        table.setSelectionBackground(Theme.ACCENT_SOFT);
        table.setSelectionForeground(Theme.TEXT);
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setDefaultRenderer(new HeaderCell());
        table.getTableHeader().setPreferredSize(new Dimension(0, 28));

        int[] widths = { 370, 90, 150, 120, 100 };
        TableCellRenderer[] renderers = {
                new ModelCell(),
                new TextCell(this::scoreText, Theme.TEXT, Font.BOLD),
                new PriceCell(),
                new TextCell(ModelPickerDialog::contextText, Theme.TEXT, Font.PLAIN),
                new TextCell(option -> dateText(option.released()), Theme.TEXT, Font.PLAIN)
        };
        for (int i = 0; i < widths.length; i++) {
            var column = table.getColumnModel().getColumn(i);
            column.setPreferredWidth(widths[i]);
            column.setWidth(widths[i]);
            column.setCellRenderer(renderers[i]);
        }

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int viewRow = table.rowAtPoint(event.getPoint());
                if (event.getClickCount() == 2 && viewRow >= 0) {
                    table.setRowSelectionInterval(viewRow, viewRow);
                    dialog.acceptConfirmation();
                }
            }
        });
        table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "choose-model");
        table.getActionMap().put("choose-model", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (selectedOption() != null) {
                    dialog.acceptConfirmation();
                }
            }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setPreferredSize(new Dimension(880, 420));
        content.add(scroll, "grow, push, wmin 0");

        dialog = new ARXDialog(owner, content)
                .title("モデルを選択")
                .subtitle("現在のセッションで使用するモデルを選択してください")
                .gap(10)
                .size(940, 580)
                .dismissOnOutsideClick(true)
                .confirmIf("このモデルを選択", Icons.check(16, null), () -> {
                    ModelOption selectedModel = selectedOption();
                    if (selectedModel == null) {
                        return false;
                    }
                    onSelect.accept(selectedModel);
                    return true;
                });

        applyFilter("");
    }

    private void open() {
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            int row = table.getSelectedRow();
            if (row >= 0) {
                table.scrollRectToVisible(table.getCellRect(row, 0, true));
            }
            dialog.relayout();
        });
    }

    private void applyFilter(String query) {
        ModelOption previous = selectedOption();
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<ModelOption> filtered = new ArrayList<>();
        for (ModelOption option : allModels) {
            if (needle.isEmpty() || matches(option, needle)) {
                filtered.add(option);
            }
        }
        tableModel.setRows(filtered);
        if (filtered.isEmpty()) {
            return;
        }
        int index = previous == null ? -1 : indexOf(filtered, previous);
        if (index < 0 && initial != null) {
            index = indexOf(filtered, initial);
        }
        if (index < 0) {
            index = 0;
        }
        selectRow(index);
    }

    private void selectRow(int modelIndex) {
        if (modelIndex < 0 || modelIndex >= tableModel.getRowCount()) {
            return;
        }
        int viewIndex = table.convertRowIndexToView(modelIndex);
        if (viewIndex < 0) {
            return;
        }
        table.setRowSelectionInterval(viewIndex, viewIndex);
        if (dialog != null && dialog.isShowing()) {
            table.scrollRectToVisible(table.getCellRect(viewIndex, 0, true));
        }
    }

    private ModelOption selectedOption() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        return tableModel.row(table.convertRowIndexToModel(viewRow));
    }

    private static int indexOf(List<ModelOption> options, ModelOption wanted) {
        for (int i = 0; i < options.size(); i++) {
            ModelOption candidate = options.get(i);
            if (run(wanted.modelID()).equals(run(candidate.modelID()))
                    && run(wanted.providerID()).equals(run(candidate.providerID()))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matches(ModelOption option, String needle) {
        String haystack = (option.displayName() + " " + option.modelID() + " " + option.providerID() + " "
                + option.type() + " " + option.label() + " " + String.join(" ", option.variants()) + " "
                + option.status()).toLowerCase(Locale.ROOT);
        return haystack.contains(needle);
    }

    private String scoreText(ModelOption option) {
        ArtificialAnalysis.Score score = ArtificialAnalysis.findScore(scores, option);
        if (score == null) {
            return "—";
        }
        return BigDecimal.valueOf(score.intelligenceIndex()).setScale(1, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    private static String pricePrimary(ModelOption option) {
        Cost cost = option.cost();
        if (cost == null) {
            return "情報なし";
        }
        if (cost.input() == 0 && cost.output() == 0 && cost.cacheRead() == 0 && cost.cacheWrite() == 0) {
            return "無料";
        }
        boolean embedding = option.type() != null && option.type().toLowerCase(Locale.ROOT).contains("embed");
        if (embedding || cost.output() == 0 && cost.input() > 0) {
            return "$" + price(cost.input()) + " / 1M";
        }
        return "$" + price(cost.input()) + " / $" + price(cost.output());
    }

    private static String priceSecondary(ModelOption option) {
        Cost cost = option.cost();
        if (cost == null) {
            return "";
        }
        if (cost.cacheRead() > 0) {
            return "$" + price(cost.cacheRead());
        }
        if (cost.cacheWrite() > 0) {
            return "書込 $" + price(cost.cacheWrite());
        }
        return "";
    }

    private static String contextText(ModelOption option) {
        if (option.contextLimit() <= 0) {
            return "—";
        }
        String context = shortTokens(option.contextLimit());
        long output = option.outputLimit() > 0 ? option.outputLimit() : option.inputLimit();
        return output > 0 ? context + " / " + shortTokens(output) : context;
    }

    private static String dateText(long released) {
        if (released <= 0) {
            return "—";
        }
        return DATE_FORMAT.format(Instant.ofEpochMilli(released).atZone(ZoneId.systemDefault()));
    }

    private static String statusBadge(ModelOption option) {
        if (!option.enabled()) {
            return "無効";
        }
        String status = option.status();
        if (status == null || status.isBlank()) {
            return "";
        }
        return switch (status.toLowerCase(Locale.ROOT)) {
        case "beta" -> "ベータ";
        case "experimental" -> "実験的";
        case "deprecated" -> "非推奨";
        default -> "";
        };
    }

    private static Color statusColor(ModelOption option) {
        if (!option.enabled()) {
            return Theme.DANGER;
        }
        String status = option.status() == null ? "" : option.status().toLowerCase(Locale.ROOT);
        return switch (status) {
        case "beta", "experimental" -> Theme.GOLD;
        case "deprecated" -> Theme.DANGER;
        default -> Theme.MUTED;
        };
    }

    private static String price(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String shortTokens(long value) {
        if (value >= 1_000_000) {
            return trimNumber(value / 1_000_000.0) + "M";
        }
        if (value >= 1_000) {
            return trimNumber(value / 1_000.0) + "K";
        }
        return Long.toString(value);
    }

    private static String trimNumber(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String run(String value) {
        return value == null ? "" : value;
    }

    private static Color rowBackground(int row, boolean selected) {
        if (selected) {
            return Theme.ACCENT_SOFT;
        }
        return (row & 1) == 1 ? Theme.mix(Theme.SURFACE, Theme.TEXT, 0.025) : Theme.SURFACE;
    }

    private static void styleCell(JPanel cell, boolean selected, int row) {
        cell.setBackground(rowBackground(row, selected));
        cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(4, 10, 4, 8)));
    }

    private static final class ModelTableModel extends AbstractTableModel {

        private static final String[] COLUMNS = { "モデル", "AA指数", "価格", "コンテキスト", "公開日" };

        private List<ModelOption> rows = List.of();

        void setRows(List<ModelOption> next) {
            rows = next == null ? List.of() : List.copyOf(next);
            fireTableDataChanged();
        }

        ModelOption row(int index) {
            return index >= 0 && index < rows.size() ? rows.get(index) : null;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return ModelOption.class;
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows.get(row);
        }
    }

    private static final class HeaderCell extends DefaultTableCellRenderer {

        private final Icon ascendingIcon = Icons.foreground("fluent:arrow-sort-up-20-filled", 14);

        private final Icon descendingIcon = Icons.foreground("fluent:arrow-sort-down-20-filled", 14);

        HeaderCell() {
            setOpaque(true);
            setFont(Theme.font(Font.BOLD, 11));
            setForeground(Theme.MUTED);
            setVerticalAlignment(SwingConstants.CENTER);
            setIconTextGap(4);
            setHorizontalTextPosition(SwingConstants.LEFT);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                    BorderFactory.createEmptyBorder(0, 10, 0, 10)));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            SortOrder order = SortOrder.UNSORTED;
            if (table.getRowSorter() != null) {
                int modelColumn = table.convertColumnIndexToModel(column);
                for (RowSorter.SortKey key : table.getRowSorter().getSortKeys()) {
                    if (key.getColumn() == modelColumn) {
                        order = key.getSortOrder();
                        break;
                    }
                }
            }
            setText(value == null ? "" : value.toString());
            setIcon(order == SortOrder.ASCENDING ? ascendingIcon
                    : order == SortOrder.DESCENDING ? descendingIcon : null);
            setBackground(Theme.BACKGROUND);
            setForeground(order == SortOrder.UNSORTED ? Theme.MUTED : Theme.TEXT);
            setHorizontalAlignment(SwingConstants.LEFT);
            return this;
        }
    }

    private static final class ModelCell extends JPanel implements TableCellRenderer {

        private final ARXLabel name = new ARXLabel();

        private final ARXLabel id = new ARXLabel();

        private final ARXLabel status = new ARXLabel();

        ModelCell() {
            super(new MigLayout("insets 0, gap 6, fillx, aligny center", "[shrink 0]6[grow,fill]6[]"));
            setOpaque(true);
            name.font(Theme.font(Font.BOLD, 11)).color(Theme.TEXT);
            id.font(Theme.font(Font.PLAIN, 10)).color(Theme.MUTED);
            status.font(Theme.font(Font.BOLD, 9));
            for (ARXLabel label : new ARXLabel[] { name, id, status }) {
                label.setVerticalAlignment(SwingConstants.CENTER);
            }
            add(name, "shrinkx 0, aligny center");
            add(id, "growx, wmin 0, aligny center");
            add(status, "shrinkx 0, aligny center");
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int row, int column) {
            if (value instanceof ModelOption option) {
                name.setText(option.displayName());
                String provider = run(option.providerID());
                id.setText(provider.isEmpty() ? option.modelID() : provider + " / " + option.modelID());
                String badgeText = statusBadge(option);
                status.setText(badgeText);
                status.setForeground(statusColor(option));
                status.setVisible(!badgeText.isEmpty());
            }
            styleCell(this, selected, row);
            return this;
        }
    }

    private static final class PriceCell extends JPanel implements TableCellRenderer {

        private final ARXLabel primary = new ARXLabel();

        private final ARXLabel secondary = new ARXLabel();

        PriceCell() {
            super(new MigLayout("insets 0, gap 4, fillx, aligny center", "[shrink 0]4[shrink 0]"));
            setOpaque(true);
            primary.font(Theme.font(Font.PLAIN, 11)).color(Theme.TEXT);
            secondary.font(Theme.font(Font.PLAIN, 10)).color(Theme.MUTED);
            primary.setVerticalAlignment(SwingConstants.CENTER);
            secondary.setVerticalAlignment(SwingConstants.CENTER);
            add(primary, "shrinkx 0, aligny center");
            add(secondary, "shrinkx 0, aligny center");
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int row, int column) {
            if (value instanceof ModelOption option) {
                primary.setText(pricePrimary(option));
                String second = priceSecondary(option);
                secondary.setText(second.isEmpty() ? "" : "· " + second);
                secondary.setVisible(!second.isEmpty());
            }
            styleCell(this, selected, row);
            return this;
        }
    }

    private static final class TextCell extends JPanel implements TableCellRenderer {

        private final ARXLabel label = new ARXLabel();

        private final Function<ModelOption, String> text;

        TextCell(Function<ModelOption, String> text, Color color, int style) {
            super(new MigLayout("insets 0, fillx, aligny center", "[grow,fill]"));
            setOpaque(true);
            this.text = text;
            label.font(Theme.font(style, 11)).color(color);
            label.setVerticalAlignment(SwingConstants.CENTER);
            add(label, "growx, wmin 0, aligny center");
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                int row, int column) {
            label.setText(value instanceof ModelOption option ? text.apply(option) : "");
            styleCell(this, selected, row);
            return this;
        }
    }
}
