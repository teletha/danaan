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

import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

import javax.swing.BorderFactory;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultCaret;

import laevatain.api.ComponentHelper;
import laevatain.api.TextHelper;
import laevatain.util.InspectorSupport;

/**
 * A label which breaks its text into lines instead of asking for as much width as the longest line
 * needs. A plain {@code JLabel} never wraps, so a long sentence widens the whole column without
 * limit.
 * <p>
 * The breaking itself is left to Swing: this is a read-only text area with word wrapping turned on,
 * which measures its height against the width it actually has. The component is only dressed up as
 * a label - transparent, borderless, unfocusable - its maximum height pinned, because a vertical
 * {@code BoxLayout} would otherwise stretch it across the leftover room in the row, and its caret
 * made deaf to the viewport, because a caret otherwise drags the scroll pane around.
 */
public final class ARXWrapLabel extends JTextArea
        implements ComponentHelper<ARXWrapLabel>, TextHelper<ARXWrapLabel> {

    /** The width asked for before the label knows how much room it will actually get. */
    private static final int CAPPED_WIDTH = 460;

    /** The last measured preferred size and the width it was measured at. */
    private Dimension cachedPreferredSize;

    private int cachedForWidth = Integer.MIN_VALUE;

    /**
     * A caret which never asks the enclosing scroll pane to follow it. {@code DefaultCaret} calls
     * {@code scrollRectToVisible} every time it is repainted, and {@code BasicTextUI} switches the
     * {@code autoscrolls} client property back on whenever a look and feel is (re)installed, so a
     * read-only label dragged the settings document around - straight to the last wrapped
     * description - whenever the theme changed. A caret which is not a {@code UIResource} survives
     * that re-install, which is what keeps the fix in place.
     */
    private static final class StillCaret extends DefaultCaret {

        @Override
        protected void adjustVisibility(Rectangle n) {
            // Deliberately empty: this label is never edited, so its caret has no reason to move
            // the viewport anywhere.
        }

        @Override
        public void paint(Graphics graphics) {
            // Nothing to draw: a caption does not show a caret.
        }
    }

    public ARXWrapLabel() {
        lineWrap(true).wrapStyleWord(true).editable(false).focusable(false).opaque(false)
                .border(BorderFactory.createEmptyBorder())
                .cursor(Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR))
                .alignmentX(Component.LEFT_ALIGNMENT);
        DefaultCaret caret = new StillCaret();
        caret.setBlinkRate(0);
        caret.setVisible(false);
        caret.setSelectionVisible(false);
        caret(caret);
        addComponentListener(new ComponentAdapter() {
            private int measuredWidth = -1;

            @Override
            public void componentResized(ComponentEvent event) {
                // A change of width changes how many lines the text wraps into, so the row must
                // re-measure. A height-only resize is the layout's own doing and needs no pass.
                int width = getWidth();
                if (width != measuredWidth) {
                    measuredWidth = width;
                    forgetPreferredSize();
                    revalidate();
                    repaint();
                }
            }
        });
        InspectorSupport.register(this);
    }

    /**
     * Counts the lines a plain string needs when wrapped at {@code width} pixels. Swing's own text
     * area preferred size is based on its column count, not on the width it was actually given, so a
     * caller which sizes an overlay from that preference gets a wrong height and broken line breaks.
     *
     * @param text    The text; a newline starts a new paragraph.
     * @param metrics The font metrics in use.
     * @param width   The available text width in pixels.
     * @return
     */
    public static int lineCount(String text, FontMetrics metrics, int width) {
        if (text == null || text.isEmpty()) {
            return 1;
        }
        int total = 0;
        for (String paragraph : text.split("\n", -1)) {
            int lines = 1;
            int start = 0;
            int contentWidth = Math.max(1, width);
            while (start < paragraph.length()) {
                int end = start + 1;
                while (end <= paragraph.length() && metrics.stringWidth(paragraph.substring(start, end)) <= contentWidth) {
                    end++;
                }
                int next = Math.max(start + 1, end - 1);
                if (next >= paragraph.length()) {
                    break;
                }
                lines++;
                start = next;
            }
            total += lines;
        }

        return Math.max(1, total);
    }

    /** Replaces the wording. */
    public void setSource(String text) {
        setText(text == null ? "" : text);
        revalidate();
        repaint();
    }

    /** The wording as it was given. */
    public String source() {
        return getText();
    }

    /** Width needed to display the longest line without wrapping, including the border. */
    public int unwrappedWidth() {
        Insets insets = getInsets();
        FontMetrics metrics = getFontMetrics(getFont());
        return getText().lines().mapToInt(metrics::stringWidth).max().orElse(0) + insets.left + insets.right;
    }

    /**
     * Measures the wrapped text at the current width. MigLayout asks for preferred sizes many
     * times while laying out a window, and measuring a wrapped text area is expensive, so the
     * result is reused until the width, the text or the font changes.
     */
    @Override
    public Dimension getPreferredSize() {
        int width = getWidth();
        if (cachedPreferredSize != null && cachedForWidth == width) {
            return new Dimension(cachedPreferredSize);
        }
        Dimension size = super.getPreferredSize();
        if (width <= 0 && size.width > CAPPED_WIDTH) {
            // Not measured yet: do not ask for more width than a settings column will ever give.
            size.width = CAPPED_WIDTH;
        }
        cachedPreferredSize = new Dimension(size);
        cachedForWidth = width;
        return size;
    }

    /** Drops the cached measurement after anything which changes the wrapped size. */
    private void forgetPreferredSize() {
        cachedPreferredSize = null;
        cachedForWidth = Integer.MIN_VALUE;
    }

    @Override
    public void setText(String text) {
        super.setText(text);
        forgetPreferredSize();
    }

    @Override
    public void setBorder(javax.swing.border.Border border) {
        super.setBorder(border);
        forgetPreferredSize();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        // A look-and-feel switch can change the font, margin and insets without a setFont call.
        forgetPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        // BoxLayout Y_AXIS stretches a child up to its maximum height, which would leave the text
        // floating in an empty box. Keep the height rigid and let the width grow.
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    /**
     * A wrapped label can always become narrower; its height follows the preferred wrapped height.
     * Without this the text area reports the width it currently happens to have as its minimum,
     * which makes a font change quietly grow the enclosing card and never shrink back.
     */
    @Override
    public Dimension getMinimumSize() {
        return new Dimension(0, getPreferredSize().height);
    }

    /**
     * Re-measures after a font change. {@code JTextArea} caches its size, and the settings rows set
     * the font after construction.
     */
    @Override
    public void setFont(java.awt.Font font) {
        super.setFont(font);
        forgetPreferredSize();
        if (SwingUtilities.isEventDispatchThread()) {
            revalidate();
            repaint();
        }
    }
}
