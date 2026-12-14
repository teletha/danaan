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
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import laevatain.component.ARXScrollPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import tuatha.de.danaan.util.FileIcons;
import tuatha.de.danaan.util.SizeFormat;

/**
 * Shared, six-row preview of the files targeted by a file operation.
 */
public final class TargetFilesTable {

    public record Entry(Path path, String name, boolean directory, long size, long modified, boolean muted) {
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private final List<Entry> entries = new ArrayList<>();

    private final AbstractTableModel model = new AbstractTableModel() {

        private final String[] columns = {"名前", "サイズ", "最終更新日"};

        @Override
        public int getRowCount() {
            return entries.size();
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
        public Object getValueAt(int row, int column) {
            Entry entry = entries.get(row);
            return switch (column) {
            case 0 -> entry.name();
            case 1 -> entry.directory() ? null : entry.size();
            default -> entry.modified();
            };
        }
    };

    private final ARXScrollPane scroll;

    public TargetFilesTable() {
        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(320);
        table.getColumnModel().getColumn(1).setPreferredWidth(90);
        table.getColumnModel().getColumn(2).setPreferredWidth(120);

        for (int column = 0; column < 3; column++) {
            table.getColumnModel().getColumn(column).setCellRenderer(new DefaultTableCellRenderer() {

                @Override
                public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                        boolean focused, int rowIndex, int columnIndex) {
                    super.getTableCellRendererComponent(table, value, selected, focused, rowIndex, columnIndex);
                    Entry entry = entries.get(table.convertRowIndexToModel(rowIndex));
                    if (!selected) {
                        setForeground(entry.muted() ? Theme.MUTED : Theme.TEXT);
                    }
                    if (columnIndex == 0) {
                        setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
                        setIcon(entry.directory() ? Icons.folder(16, Theme.MUTED) : FileIcons.icon(entry.path(), 16));
                        setToolTipText(entry.path().toString());
                    } else if (columnIndex == 1) {
                        setHorizontalAlignment(SwingConstants.RIGHT);
                        setText(value instanceof Number number ? SizeFormat.format(number.longValue()) : "");
                    } else {
                        setText(value instanceof Number number && number.longValue() > 0
                                ? DATE.format(Instant.ofEpochMilli(number.longValue())
                                        .atZone(ZoneId.systemDefault()))
                                : "");
                    }
                    return this;
                }
            });
        }

        scroll = new ARXScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        Dimension fixedSize = new Dimension(520, 30 + 6 * 28 + 4);
        scroll.setPreferredSize(fixedSize);
        scroll.setMinimumSize(fixedSize);
    }

    public ARXScrollPane component() {
        return scroll;
    }

    public void setRows(List<Entry> rows) {
        entries.clear();
        entries.addAll(rows);
        model.fireTableDataChanged();
    }
}
