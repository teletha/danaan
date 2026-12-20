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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.UIManager;

import laevatain.api.ComponentHelper;
import laevatain.preference.Labeled;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A segmented, single-choice toggle control. Every option shares one rounded frame; the selected
 * segment is filled with the accent colour and the remaining segments stay on the surface colour.
 *
 * @param <T> the option type, rendered through {@link String#valueOf(Object)}
 */
public final class ARXToggleButton<T> extends JComponent implements ComponentHelper<ARXToggleButton<T>> {

    private static final int ARC = 8;

    /** Horizontal room around the longest label in one segment. */
    private static final int LABEL_PADDING = 28;

    private final List<T> items;

    private final List<Consumer<? super T>> listeners = new ArrayList<>();

    private final List<JLabel> labels = new ArrayList<>();

    private int selectedIndex;

    private int hoverIndex = -1;

    /**
     * @param items the selectable options; the first one is selected initially
     */
    @SafeVarargs
    public ARXToggleButton(T... items) {
        this(Arrays.asList(items));
    }

    /**
     * @param items the selectable options; the first one is selected initially
     */
    public ARXToggleButton(List<T> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("items are required");
        }
        this.items = List.copyOf(items);
        setFocusable(true);
        setOpaque(false);
        setLayout(null);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFont(UIManager.getFont("Button.font"));
        for (T item : this.items) {
            JLabel label = new JLabel(caption(item), SwingConstants.CENTER);
            label.setOpaque(false);
            label.setFocusable(false);
            label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            label.setFont(getFont());
            labels.add(label);
            add(label);
        }
        updateLabels();
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (!isEnabled()) {
                    return;
                }
                requestFocusInWindow();
                selectAt(event.getX());
            }

            @Override
            public void mouseExited(MouseEvent event) {
                setHover(-1);
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                if (isEnabled()) {
                    setHover(indexAt(event.getX()));
                }
            }
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                repaint();
            }
        });
        onKeyStroke(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), () -> moveSelection(-1))
                .onKeyStroke(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), () -> moveSelection(1));
        InspectorSupport.register(this);
    }

    /** Registers a listener invoked after the selected option changes. */
    public ARXToggleButton<T> onSelected(Consumer<? super T> listener) {
        if (listener != null) {
            listeners.add(listener);
        }
        return this;
    }

    /** @return the currently selected option */
    public T getSelectedItem() {
        return items.get(selectedIndex);
    }

    /** Selects an option by value; unknown values are rejected. */
    public void setSelectedItem(T item) {
        int index = items.indexOf(item);
        if (index < 0) {
            throw new IllegalArgumentException("Unknown item: " + item);
        }
        setSelectedIndex(index);
    }

    /** Selects an option by value. */
    public ARXToggleButton<T> selectedItem(T item) {
        setSelectedItem(item);
        return this;
    }

    /** @return the selected option index */
    public int getSelectedIndex() {
        return selectedIndex;
    }

    /** Selects an option by position and notifies listeners when it changes. */
    public void setSelectedIndex(int index) {
        if (index < 0 || index >= items.size()) {
            throw new IllegalArgumentException("Invalid item index: " + index);
        }
        if (selectedIndex == index) {
            return;
        }
        selectedIndex = index;
        updateLabels();
        repaint();
        T selected = items.get(index);
        for (Consumer<? super T> listener : listeners) {
            listener.accept(selected);
        }
    }

    /** Selects an option by position. */
    public ARXToggleButton<T> selectedIndex(int index) {
        setSelectedIndex(index);
        return this;
    }

    @Override
    public void setFont(java.awt.Font font) {
        super.setFont(font);
        if (labels != null) {
            for (JLabel label : labels) {
                label.setFont(font);
            }
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        Cursor cursor = Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR);
        setCursor(cursor);
        if (labels != null) {
            for (JLabel label : labels) {
                label.setCursor(cursor);
            }
            updateLabels();
            repaint();
        }
    }

    @Override
    public void doLayout() {
        int width = getWidth();
        if (width <= 0) {
            return;
        }
        for (int index = 0; index < labels.size(); index++) {
            int left = Math.round((float) width * index / labels.size());
            int right = Math.round((float) width * (index + 1) / labels.size());
            labels.get(index).setBounds(left, 0, right - left, getHeight());
        }
    }

    @Override
    public void layout() {
        super.layout();
        doLayout();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        updateLabels();
        repaint();
    }

    private void updateLabels() {
        for (int index = 0; index < labels.size(); index++) {
            labels.get(index).setForeground(index == selectedIndex ? selectedText() : Theme.MUTED);
        }
    }

    /**
     * The caption of an option: {@link Labeled} values are translated so the segmented control
     * follows the interface language like every other settings control.
     */
    private static String caption(Object item) {
        if (item instanceof Labeled labeled) {
            String translated = kiss.I.translate(labeled.label()).get();
            if (translated != null && !translated.isBlank()) {
                return translated;
            }
        }
        return String.valueOf(item);
    }

    /** @return the number of options */
    public int getItemCount() {
        return items.size();
    }

    /** @return the option at the given index */
    public T getItemAt(int index) {
        return items.get(index);
    }

    private void moveSelection(int direction) {
        if (isEnabled()) {
            int next = (selectedIndex + direction + items.size()) % items.size();
            setSelectedIndex(next);
        }
    }

    private void selectAt(int x) {
        int index = indexAt(x);
        if (index >= 0) {
            setSelectedIndex(index);
        }
    }

    private int indexAt(int x) {
        int width = getWidth();
        if (width <= 0 || items.isEmpty()) {
            return -1;
        }
        return Math.max(0, Math.min(items.size() - 1, x * items.size() / width));
    }

    private void setHover(int index) {
        if (hoverIndex != index) {
            hoverIndex = index;
            repaint();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int segment = 0;
        for (T item : items) {
            segment = Math.max(segment, metrics.stringWidth(caption(item)));
        }
        segment += LABEL_PADDING;
        int height = Theme.buttonHeight(getFont());
        return new Dimension(segment * items.size(), height);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }

            Shape frame = new RoundRectangle2D.Float(0.5f, 0.5f, width - 1f, height - 1f, ARC, ARC);
            float segment = (float) width / items.size();
            Color surface = isEnabled() ? Theme.SURFACE : Theme.BACKGROUND;
            // A mild wash of the accent instead of a solid accent block: the selection stays
            // visible without the hard blue slab the saturated fill used to make.
            Color selectedFill = isEnabled() ? blend(Theme.ACCENT, surface, 0.30)
                    : blend(Theme.FAINT, surface, 0.35);
            Color hoverFill = blend(Theme.ACCENT, surface, 0.12);

            g.setColor(surface);
            g.fill(frame);

            if (isEnabled() && hoverIndex >= 0 && hoverIndex != selectedIndex) {
                Shape old = g.getClip();
                g.clip(frame);
                g.setColor(hoverFill);
                int hoverLeft = Math.round(segment * hoverIndex);
                int hoverRight = Math.round(segment * (hoverIndex + 1));
                g.fillRect(hoverLeft, 0, Math.max(0, hoverRight - hoverLeft), height);
                g.setClip(old);
            }

            Shape old = g.getClip();
            g.clip(frame);
            g.setColor(selectedFill);
            int selectedLeft = Math.round(segment * selectedIndex);
            int selectedRight = Math.round(segment * (selectedIndex + 1));
            g.fillRect(selectedLeft, 0, Math.max(0, selectedRight - selectedLeft), height);
            g.setClip(old);

            // Hairline dividers between segments: adjacent unselected segments share the
            // surface fill, so without them the boundaries disappear entirely.
            g.setColor(Theme.BORDER);
            g.setStroke(new BasicStroke(1f));
            for (int index = 1; index < items.size(); index++) {
                int dividerX = Math.round(segment * index);
                g.drawLine(dividerX, 1, dividerX, height - 1);
            }

            // The frame itself carries the focus: a single accent outline replaces the pale
            // hairline instead of adding a second, inset border inside it.
            boolean focused = isFocusOwner();
            float stroke = focused ? 1.8f : 1.2f;
            float inset = stroke / 2f;
            g.setColor(focused ? (isEnabled() ? Theme.ACCENT_DARK : Theme.MUTED) : Theme.BORDER);
            g.setStroke(new BasicStroke(stroke));
            g.draw(new RoundRectangle2D.Float(inset, inset, width - stroke, height - stroke, ARC, ARC));
        } finally {
            g.dispose();
        }
    }

    /** The selected segment's label color: the deep accent on its pale wash. */
    private Color selectedText() {
        return isEnabled() ? Theme.ACCENT_DARK : Theme.MUTED;
    }

    /** Mixes {@code foreground} into {@code background} by {@code fraction} (0..1). */
    private static Color blend(Color foreground, Color background, double fraction) {
        double t = Math.max(0, Math.min(1, fraction));
        return new Color((int) Math.round(foreground.getRed() * t + background.getRed() * (1 - t)),
                (int) Math.round(foreground.getGreen() * t + background.getGreen() * (1 - t)),
                (int) Math.round(foreground.getBlue() * t + background.getBlue() * (1 - t)));
    }
}
