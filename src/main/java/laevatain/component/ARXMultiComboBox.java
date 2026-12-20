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

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.ComboBoxEditor;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.SwingUtilities;

import laevatain.api.ComponentHelper;
import laevatain.preference.Icons;
import laevatain.preference.Theme;

/**
 * A combo box that lets the user select several items at once. Uses FlatLaf's combo styling (border,
 * arrow button, hover/pressed) and an animated {@link ARXPopup} drop-down with click-to-toggle
 * selection. Selected items are shown as removable pills inside the combo.
 */
public final class ARXMultiComboBox<E> extends JComboBox<E> implements ComponentHelper<ARXMultiComboBox<E>> {

    private static final String SELECTED_ITEMS = "selectedItems";

    private final List<E> selected = new ArrayList<>();

    private final JPanel pillPanel;

    private final ComboBoxEditor editor;

    private Consumer<List<E>> selectionListener;

    public ARXMultiComboBox(E[] items) {
        this(List.of(items));
    }

    public ARXMultiComboBox(List<E> items) {
        super();
        DefaultComboBoxModel<E> model = new DefaultComboBoxModel<>();
        items.forEach(model::addElement);
        setModel(model);

        pillPanel = new JPanel();
        pillPanel.setLayout(new javax.swing.BoxLayout(pillPanel, javax.swing.BoxLayout.X_AXIS));
        pillPanel.setOpaque(false);
        pillPanel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        editor = new ComboBoxEditor() {
            @Override
            public java.awt.Component getEditorComponent() {
                return pillPanel;
            }

            @Override
            public Object getItem() {
                return null;
            }

            @Override
            public void setItem(Object anObject) {
                // Selection is managed by the drop-down; nothing to do here.
            }

            @Override
            public void selectAll() {
            }

            @Override
            public void addActionListener(ActionListener l) {
            }

            @Override
            public void removeActionListener(ActionListener l) {
            }
        };
        setEditor(editor);
        setEditable(true);
        setUI(new ARXMultiComboBoxUI());

        rebuildPills();
    }

    /** Called by the drop-down when its selection changes. */
    void updateSelection(List<?> values) {
        List<E> previous = getSelectedItems();
        selected.clear();
        for (Object value : values) {
            selected.add((E) value);
        }
        List<E> current = getSelectedItems();
        if (previous.equals(current)) {
            return;
        }
        rebuildPills();
        if (selectionListener != null) {
            selectionListener.accept(current);
        }
        firePropertyChange(SELECTED_ITEMS, previous, current);
    }

    public List<E> getSelectedItems() {
        return List.copyOf(selected);
    }

    public void setSelectedItems(Collection<? extends E> values) {
        ARXMultiComboPopup popup = (ARXMultiComboPopup) ((ARXMultiComboBoxUI) getUI()).getComboPopup();
        javax.swing.JList<?> list = popup.getList();
        list.clearSelection();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (values.contains(list.getModel().getElementAt(i))) {
                list.addSelectionInterval(i, i);
            }
        }
    }

    /** Selects the supplied values using the order of the items in the combo box. */
    public ARXMultiComboBox<E> selectedItems(Collection<? extends E> values) {
        setSelectedItems(values);
        return this;
    }

    /** Listens for changes to the list of selected items. The supplied list is read-only. */
    @SuppressWarnings("unchecked")
    public ARXMultiComboBox<E> onSelected(Consumer<? super List<E>> listener) {
        if (listener != null) {
            addPropertyChangeListener(SELECTED_ITEMS, event -> listener.accept((List<E>) event.getNewValue()));
        }
        return this;
    }

    /** Replaces the callback used by callers of this method. */
    public void onSelectionChange(Consumer<List<E>> listener) {
        this.selectionListener = listener;
    }

    @Override
    public void updateUI() {
        if (getUI() == null) {
            super.updateUI();
            return;
        }
        super.updateUI();
        if (!(getUI() instanceof ARXMultiComboBoxUI)) {
            setUI(new ARXMultiComboBoxUI());
        }
        if (pillPanel != null) {
            rebuildPills();
        }
    }

    public void showPopup() {
        setPopupVisible(true);
    }

    public void closePopup() {
        setPopupVisible(false);
    }

    public boolean isPopupVisible() {
        return super.isPopupVisible();
    }

    @Override
    public Object getSelectedItem() {
        // Keep the combo's value area empty; pills render the selection instead.
        return null;
    }

    @Override
    public void setSelectedItem(Object anObject) {
        // Intentionally ignored: selection is tracked by the drop-down.
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        java.awt.Font font = getFont();
        if (font == null) {
            font = UIManager.getFont("ComboBox.font");
        }
        if (font != null) {
            size.height = Theme.buttonHeight(font);
        }
        if (size.width < 160) {
            size.width = 160;
        }
        return size;
    }

    @Override
    public Dimension getMinimumSize() {
        Dimension size = super.getMinimumSize();
        java.awt.Font font = getFont();
        if (font == null) {
            font = UIManager.getFont("ComboBox.font");
        }
        if (font != null) {
            size.height = Theme.buttonHeight(font);
        }
        return size;
    }

    private void rebuildPills() {
        pillPanel.removeAll();
        if (selected.isEmpty()) {
            JLabel placeholder = new JLabel("未選択");
            placeholder.setFont(Theme.font(java.awt.Font.PLAIN, 13));
            placeholder.setForeground(Theme.MUTED);
            placeholder.setAlignmentY(java.awt.Component.CENTER_ALIGNMENT);
            pillPanel.add(placeholder);
        } else {
            for (int i = 0; i < selected.size(); i++) {
                if (i > 0) {
                    pillPanel.add(javax.swing.Box.createHorizontalStrut(4));
                }
                javax.swing.JComponent pill = createPill(selected.get(i));
                pill.setAlignmentY(java.awt.Component.CENTER_ALIGNMENT);
                pillPanel.add(pill);
            }
        }
        pillPanel.revalidate();
        pillPanel.repaint();
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> {
            pillPanel.doLayout();
            pillPanel.repaint();
        });
    }

    private javax.swing.JComponent createPill(E item) {
        JPanel pill = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    float arc = Math.min(getWidth(), getHeight()) - 1f;
                    RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, arc, arc);
                    g.setColor(Theme.HOVER);
                    g.fill(shape);
                    g.setColor(Theme.BORDER);
                    g.draw(shape);
                } finally {
                    g.dispose();
                }
            }
        };
        pill.setOpaque(false);
        pill.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 4));

        JLabel label = new JLabel(String.valueOf(item));
        label.setFont(Theme.font(java.awt.Font.PLAIN, 12));
        label.setForeground(Theme.TEXT);
        pill.add(label);

        JButton remove = new JButton();
        remove.setIcon(Icons.close(10, Theme.MUTED));
        remove.setMargin(new Insets(0, 0, 0, 0));
        remove.setBorderPainted(false);
        remove.setContentAreaFilled(false);
        remove.setFocusPainted(false);
        remove.setRolloverEnabled(true);
        remove.addActionListener(e -> {
            ARXMultiComboPopup popup = (ARXMultiComboPopup) ((ARXMultiComboBoxUI) getUI()).getComboPopup();
            javax.swing.JList<?> list = popup.getList();
            int idx = -1;
            for (int selectedIndex : list.getSelectedIndices()) {
                if (selectedIndex < list.getModel().getSize()
                        && java.util.Objects.equals(list.getModel().getElementAt(selectedIndex), item)) {
                    idx = selectedIndex;
                    break;
                }
            }
            if (idx >= 0) {
                // The list listener synchronises both the tracked state and notifications.
                list.removeSelectionInterval(idx, idx);
            } else {
                List<E> remaining = new ArrayList<>(selected);
                remaining.remove(item);
                updateSelection(remaining);
            }
        });
        pill.add(remove);

        pill.setMaximumSize(pill.getPreferredSize());
        pill.setAlignmentY(java.awt.Component.CENTER_ALIGNMENT);
        return pill;
    }
}
