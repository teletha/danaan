/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import java.awt.Color;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.beans.PropertyChangeListener;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.DefaultListSelectionModel;
import javax.swing.InputMap;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.ComboPopup;

import laevatain.preference.Theme;

/**
 * Drop-down for {@link ARXMultiComboBox}: a multi-select list hosted by an {@link ARXPopup}, with
 * click-to-toggle selection.
 */
final class ARXMultiComboPopup implements ComboPopup {

    private static final int MAX_HEIGHT = 280;

    private static final String PREVIOUS = "arx.multi.previous";

    private static final String NEXT = "arx.multi.next";

    private static final String TOGGLE = "arx.multi.toggle";

    private final JComboBox<Object> combo;

    private final JList<Object> list;

    private final ARXPopup popup;

    private final PropertyChangeListener watcher;

    private final ARXComboItemRenderer renderer = new ARXComboItemRenderer();

    /** Installed on both the combo and its arrow button by BasicComboBoxUI. */
    private final MouseAdapter mouse = new MouseAdapter() {
        @Override
        public void mousePressed(MouseEvent event) {
            if (SwingUtilities.isLeftMouseButton(event) && combo.isEnabled() && combo.isShowing()) {
                combo.setPopupVisible(!isVisible());
            }
        }
    };

    ARXMultiComboPopup(JComboBox<Object> combo) {
        this.combo = combo;
        this.list = new JList<Object>(combo.getModel()) {
            @Override
            protected void processMouseEvent(MouseEvent e) {
                if (e.getID() == MouseEvent.MOUSE_PRESSED
                        && (SwingUtilities.isLeftMouseButton(e) || e.getButton() == MouseEvent.BUTTON1)
                        && (e.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK
                                | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) == 0) {
                    int index = locationToIndex(e.getPoint());
                    if (index >= 0 && index < getModel().getSize()) {
                        ListSelectionModel sm = getSelectionModel();
                        if (sm.isSelectedIndex(index)) {
                            sm.removeSelectionInterval(index, index);
                        } else {
                            sm.addSelectionInterval(index, index);
                        }
                        e.consume();
                        return;
                    }
                }
                super.processMouseEvent(e);
            }
        };
        list.setName("ComboBox.list");
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setFocusable(true);
        list.setOpaque(false);
        list.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
        list.setSelectionBackground(color("ARX.selection", "Component.selectionBackground", new Color(46, 107, 230, 80)));
        list.setCellRenderer(renderer);
        renderer.delegate(new javax.swing.DefaultListCellRenderer());

        // Sync selection from the combo's tracked selection when the popup opens.
        list.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) {
                return;
            }
            if (combo instanceof ARXMultiComboBox) {
                ARXMultiComboBox<?> mc = (ARXMultiComboBox<?>) combo;
                mc.updateSelection(list.getSelectedValuesList());
            }
        });

        JScrollPane scroller = new JScrollPane(list,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setBorder(BorderFactory.createEmptyBorder());
        scroller.setFocusable(false);
        scroller.getViewport().setOpaque(false);

        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent event) {
                renderer.hover(-1);
                list.repaint();
            }
        });
        list.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                renderer.hover(index);
                list.repaint();
            }
        });

        InputMap inputs = list.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap actions = list.getActionMap();
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), PREVIOUS);
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), NEXT);
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), TOGGLE);
        actions.put(PREVIOUS, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                move(-1);
            }
        });
        actions.put(NEXT, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                move(1);
            }
        });
        actions.put(TOGGLE, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                int index = list.getSelectedIndex();
                if (index < 0) {
                    index = list.getLeadSelectionIndex();
                }
                if (index >= 0) {
                    ListSelectionModel sm = list.getSelectionModel();
                    if (sm.isSelectedIndex(index)) {
                        sm.removeSelectionInterval(index, index);
                    } else {
                        sm.addSelectionInterval(index, index);
                    }
                }
            }
        });

        watcher = event -> {
            switch (event.getPropertyName()) {
            case "renderer" -> renderer.delegate(combo.getRenderer() == null ? new javax.swing.DefaultListCellRenderer() : combo.getRenderer());
            case "font" -> list.setFont(combo.getFont());
            case "model" -> list.setModel(combo.getModel());
            default -> {
            }
            }
        };
        combo.addPropertyChangeListener(watcher);

        this.popup = new ARXPopup(combo, () -> scroller)
                .anchor(combo, ARXPopup.Side.BOTTOM)
                .gap(2)
                .duration(160, 110)
                .border(8, ARXPopup.Shadow.NONE)
                .animation(ARXPopup.Animation.DIRECTIONAL);
    }

    private void move(int delta) {
        int size = list.getModel().getSize();
        if (size == 0) {
            return;
        }
        int lead = list.isSelectionEmpty() ? -1 : list.getLeadSelectionIndex();
        int next = lead < 0 ? (delta > 0 ? 0 : size - 1) : Math.max(0, Math.min(size - 1, lead + delta));
        list.addSelectionInterval(next, next);
        list.ensureIndexIsVisible(next);
    }

    @Override
    public void show() {
        // Capture the combo's tracked selection FIRST: setModel/clearSelection below notify the
        // combo and would otherwise wipe it before we get a chance to restore it.
        java.util.List<Object> current = (combo instanceof ARXMultiComboBox)
                ? new java.util.ArrayList<>(((ARXMultiComboBox<?>) combo).getSelectedItems())
                : new java.util.ArrayList<>();
        if (!combo.isEnabled() || !combo.isShowing()) {
            return;
        }
        list.setModel(combo.getModel());
        renderer.delegate(combo.getRenderer() == null ? new javax.swing.DefaultListCellRenderer() : combo.getRenderer());
        list.setFont(combo.getFont());
        list.clearSelection();
        for (Object value : current) {
            for (int i = 0; i < list.getModel().getSize(); i++) {
                if (java.util.Objects.equals(list.getModel().getElementAt(i), value)) {
                    list.addSelectionInterval(i, i);
                }
            }
        }
        int rowHeight = Theme.buttonHeight(list.getFont());
        if (list.getFixedCellHeight() != rowHeight) {
            list.setFixedCellHeight(rowHeight);
        }
        int width = Math.max(combo.getWidth(), 80);
        int height = Math.max(46, Math.min(list.getPreferredSize().height, MAX_HEIGHT));
        popup.size(width, height);
        popup.show();
        SwingUtilities.invokeLater(list::requestFocusInWindow);
    }

    @Override
    public void hide() {
        popup.close();
    }

    @Override
    public boolean isVisible() {
        return popup.isShowing();
    }

    @Override
    public JList<Object> getList() {
        return list;
    }

    @Override
    public MouseListener getMouseListener() {
        return mouse;
    }

    @Override
    public MouseMotionListener getMouseMotionListener() {
        return null;
    }

    @Override
    public KeyListener getKeyListener() {
        return null;
    }

    @Override
    public void uninstallingUI() {
        combo.removePropertyChangeListener(watcher);
        popup.closeImmediately();
    }

    private static Color color(String key, String fallback, Color defaultValue) {
        Color value = UIManager.getColor(key);
        if (value == null) {
            value = UIManager.getColor(fallback);
        }
        return value == null ? defaultValue : value;
    }
}
