/*
 * Copyright (C) 2026 The DANAAN Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.nio.file.Path;
import java.util.Collections;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;

import kiss.I;
import laevatain.component.ARXButton;
import tuatha.de.danaan.setting.LauncherSettings;
import tuatha.de.danaan.setting.LauncherSettings.ScanLocation;
import tuatha.de.danaan.util.Translations;

/** Edits the launcher's search folders and the recursion depth of each one. */
final class LauncherFoldersDialog extends JDialog {

    private final DefaultListModel<ScanLocation> model = new DefaultListModel<>();

    private final JList<ScanLocation> list = new JList<>(model);

    private final JSpinner depth = new JSpinner(new SpinnerNumberModel(2, 1, 8, 1));

    private boolean adjusting;

    LauncherFoldersDialog(Window owner) {
        super(owner, Translations.text("Launcher scan folders"), Dialog.ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        LauncherSettings.get().locations().forEach(model::addElement);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
                ScanLocation root = (ScanLocation) value;
                return super.getListCellRendererComponent(list, root.path() + "  (" + root.depth() + ")", index, selected, focused);
            }
        });
        list.addListSelectionListener(event -> {
            ScanLocation selected = list.getSelectedValue();
            if (selected != null) {
                adjusting = true;
                depth.setValue(selected.depth());
                adjusting = false;
            }
        });
        depth.addChangeListener(event -> {
            int row = list.getSelectedIndex();
            if (!adjusting && row >= 0) {
                model.set(row, new ScanLocation(model.get(row).path(), (int) depth.getValue()));
            }
        });

        JPanel edits = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        edits.add(button("Add folder…", this::addFolder));
        edits.add(button("Remove", () -> {
            int row = list.getSelectedIndex();
            if (row >= 0) {
                model.remove(row);
            }
        }));
        edits.add(new JLabel(Translations.text("Scan depth")));
        edits.add(depth);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        actions.add(button("Cancel", this::dispose));
        ARXButton save = button("Save", () -> {
            LauncherSettings.get().locations(Collections.list(model.elements()));
            dispose();
        });
        actions.add(save);
        getRootPane().setDefaultButton(save);

        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.add(edits, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(new JLabel(Translations.text("Folders searched for .exe, .lnk, .bat and .cmd files.")), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(520, 240));
        content.add(scroll, BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        pack();
        setLocationRelativeTo(owner);
    }

    private void addFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path path = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            for (int row = 0; row < model.size(); row++) {
                if (model.get(row).path().equals(path)) {
                    list.setSelectedIndex(row);
                    return;
                }
            }
            model.addElement(new ScanLocation(path, (int) depth.getValue()));
            list.setSelectedIndex(model.size() - 1);
        }
    }

    private static ARXButton button(String text, Runnable action) {
        return new ARXButton(I.translate(text), null, ARXButton.Variant.SECONDARY, action);
    }
}
