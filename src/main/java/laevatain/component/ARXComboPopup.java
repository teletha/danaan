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
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.ComboPopup;

import laevatain.preference.Theme;

/**
 * The drop-down half of an {@link ARXComboBox}: a list hosted by an {@link ARXPopup} anchored below
 * the box. Selection, keyboard navigation and focus stay with the list; the combo keeps its normal
 * model, renderer and action events.
 */
final class ARXComboPopup implements ComboPopup {

    private static final int MAX_HEIGHT = 280;

    private static final String PREVIOUS = "arx.combo.previous";

    private static final String NEXT = "arx.combo.next";

    private static final String COMMIT = "arx.combo.commit";

    private final JComboBox<Object> combo;

    private final JList<Object> list;

    private final ARXPopup popup;

    private final PropertyChangeListener watcher;

    /** Paints the selected and hovered rows edge to edge, using the row renderer for the content. */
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

    ARXComboPopup(JComboBox<Object> combo) {
        this.combo = combo;
        this.list = new JList<>(combo.getModel());
        list.setName("ComboBox.list");
        list.setSelectionMode(DefaultListSelectionModel.SINGLE_SELECTION);
        list.setFocusable(true);
        list.setOpaque(false);
        // No horizontal padding: the highlight can reach both sides of the popup.
        list.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
        list.setSelectionBackground(color("ARX.selection", "Component.selectionBackground", new Color(46, 107, 230, 80)));
        list.setCellRenderer(renderer);

        JScrollPane scroller = new JScrollPane(list,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setBorder(BorderFactory.createEmptyBorder());
        scroller.setFocusable(false);
        scroller.getViewport().setOpaque(false);

        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent event) {
                if (!event.isPopupTrigger()) {
                    select(list.locationToIndex(event.getPoint()));
                }
            }

            @Override
            public void mouseExited(MouseEvent event) {
                setHover(-1);
            }
        });
        list.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                setHover(list.locationToIndex(event.getPoint()));
            }
        });

        InputMap inputs = list.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap actions = list.getActionMap();
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), PREVIOUS);
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), NEXT);
        inputs.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), COMMIT);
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
        actions.put(COMMIT, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                select(list.getSelectedIndex());
            }
        });

        watcher = event -> {
            switch (event.getPropertyName()) {
            case "renderer" -> syncLook();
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

    private void setHover(int index) {
        renderer.hover(index);
        list.repaint();
    }

    private static Color color(String key, String fallback, Color defaultValue) {
        Color value = UIManager.getColor(key);
        if (value == null) {
            value = UIManager.getColor(fallback);
        }
        return value == null ? defaultValue : value;
    }

    /** Keeps the drop-down in step with renderers assigned after construction. */
    private void syncLook() {
        if (combo.getRenderer() != null) {
            renderer.delegate(combo.getRenderer());
        }
    }

    private void move(int delta) {
        int size = list.getModel().getSize();
        if (size == 0) {
            return;
        }
        int next = Math.max(0, Math.min(size - 1, list.getSelectedIndex() + delta));
        list.setSelectedIndex(next);
        list.ensureIndexIsVisible(next);
    }

    private void select(int index) {
        if (index >= 0 && index < list.getModel().getSize()) {
            list.setSelectedIndex(index);
            combo.setSelectedIndex(index);
        }
        hide();
    }

    @Override
    public void show() {
        if (!combo.isEnabled() || !combo.isShowing()) {
            return;
        }
        list.setModel(combo.getModel());
        syncLook();
        list.setFont(combo.getFont());
        // Follow the button rhythm so rows keep their height when the font or theme changes.
        int rowHeight = Theme.buttonHeight(list.getFont());
        if (list.getFixedCellHeight() != rowHeight) {
            list.setFixedCellHeight(rowHeight);
        }
        int selected = combo.getSelectedIndex();
        if (selected >= 0 && selected < list.getModel().getSize()) {
            list.setSelectedIndex(selected);
            list.ensureIndexIsVisible(selected);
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

}
