/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.component;

import java.awt.Component;
import java.util.Locale;

import javax.swing.Box;
import javax.swing.JPanel;

import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * A {@link JPanel} which arranges its children along one axis with MigLayout, written in the same
 * fluent chain which builds the panel.
 * <p>
 * The defaults are tuned for nesting inside other layouts: the panel is transparent, reserves no
 * insets of its own, does not fill its bounds, spaces the children with MigLayout's font-relative
 * gap, and skips invisible children the way the Swing layouts do, so a hidden row leaves no hole.
 * {@link #padding(int)} feeds MigLayout's insets, keeping all spacing inside the layout; a Swing
 * border is still free for {@link #border(javax.swing.border.Border)} and {@link #margin(int)}. A
 * panel is a row by default; {@link #vertical()} turns it into a column whose children are aligned
 * to the left edge, while a row centres children of different heights, which is how a run of labels
 * and buttons reads naturally.
 * </p>
 * <p>
 * A plain {@link #add(Component)} is all a row of naturally sized children needs. When a child has
 * to take the leftover room, say so in flex terms: {@link #grow(Component...)} along the flow,
 * {@link #stretch(Component...)} across it, or {@link #fill(Component...)} in both directions, and
 * {@link #spacer()} for the flexible space which pushes or centres the rest. Those helpers also make
 * the layout fill the panel, which MigLayout otherwise only does when asked. Anything else it can do
 * stays one {@link #add(Component, String)} away.
 * </p>
 * <p>
 * A header row with an icon, a two-line caption and a trailing action:
 * </p>
 * <pre>{@code
 * new ARXFlexPanel().gap(10).padding(12)
 *         .add(icon)
 *         .add(new ARXFlexPanel().vertical().gap(2).add(title).add(subtitle))
 *         .spacer()
 *         .add(button);
 * }</pre>
 */
public class ARXFlexPanel extends JPanel implements ComponentHelper<ARXFlexPanel> {

    /** Marks {@link #gap} as unset, which keeps MigLayout's own font-relative gap. */
    private static final int DEFAULT_GAP = -1;

    private final MigLayout layout = new MigLayout();

    private boolean vertical;

    private int gap = DEFAULT_GAP;

    /** MigLayout insets between the panel edge and the layout area. */
    private int top;

    private int right;

    private int bottom;

    private int left;

    /** Whether the layout claims the panel's leftover room in each direction. */
    private boolean fillX;

    private boolean fillY;

    public ARXFlexPanel() {
        setLayout(layout);
        // A layout container should let the surrounding surface show through; the panel is not a
        // card of its own. Call opaque(true) when it really paints a background.
        opaque(false);
        update();
        InspectorSupport.register(this);
    }

    /**
     * Arranges the children left to right. This is the default direction; call this only when a
     * previous {@link #vertical()} has to be undone. A row centres children with different heights.
     * Call it before adding children.
     *
     * @return this panel
     */
    public ARXFlexPanel horizontal() {
        vertical = false;
        return update();
    }

    /**
     * Arranges the children top to bottom and aligns them to the left edge, so captions and fields
     * start on the same line. Call it before adding children.
     *
     * @return this panel
     */
    public ARXFlexPanel vertical() {
        vertical = true;
        return update();
    }

    /**
     * Sets the gap between neighbouring children in pixels. A negative value restores MigLayout's
     * default, which is expressed in font-relative units and therefore keeps the rhythm when the UI
     * is scaled; pass zero for a tight run of buttons.
     *
     * @param gap the gap in pixels, or a negative value for the default
     * @return this panel
     */
    public ARXFlexPanel gap(int gap) {
        this.gap = gap;
        return update();
    }

    /**
     * Sets the same padding on all four sides.
     *
     * @param padding the padding in pixels
     * @return this panel
     */
    @Override
    public ARXFlexPanel padding(int padding) {
        return padding(padding, padding, padding, padding);
    }

    /**
     * Sets the padding between the panel edge and the layout area as MigLayout insets, so the
     * children are laid out inside it rather than around a Swing border. The order follows {@link
     * java.awt.Insets}, matching the other ARX components.
     *
     * @param top the top padding in pixels
     * @param right the right padding in pixels
     * @param bottom the bottom padding in pixels
     * @param left the left padding in pixels
     * @return this panel
     */
    @Override
    public ARXFlexPanel padding(int top, int right, int bottom, int left) {
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.left = left;
        return update();
    }

    /**
     * Adds a child at its preferred size, using the panel's default alignment for the direction.
     *
     * @param component the child
     * @return this panel
     */
    @Override
    public ARXFlexPanel add(Component component) {
        if (vertical) {
            super.add(component, "align left");
        } else {
            super.add(component);
        }
        return this;
    }

    /**
     * Adds a child with MigLayout cell constraints, e.g. {@code "aligny top"} or
     * {@code "growx, pushx"}. These replace the panel's own defaults for this child, and the
     * matching fill is switched on automatically so MigLayout's grow and push constraints take
     * effect in a panel which is larger than its content. Unlike {@link #grow(Component...)},
     * nothing is added to the constraints: {@code push} is what claims the leftover room.
     *
     * @param component the child
     * @param constraints the MigLayout cell constraints, or null for none
     * @return this panel
     */
    public ARXFlexPanel add(Component component, String constraints) {
        applyFill(constraints);
        super.add(component, constraints);
        return this;
    }

    /**
     * Adds children which take the leftover room along the flow: the width in a row, the height in
     * a column. Several growing children share that room evenly.
     *
     * @param components the children to grow
     * @return this panel
     */
    public ARXFlexPanel grow(Component... components) {
        return addGrowing(vertical ? "growy, pushy" : "growx, pushx", !vertical, vertical, components);
    }

    /**
     * Adds children which fill the panel across the flow: the height in a row, the width in a
     * column. Use this for fields which should span a form column, or for controls which should be
     * as tall as the row.
     *
     * @param components the children to stretch
     * @return this panel
     */
    public ARXFlexPanel stretch(Component... components) {
        return addGrowing(vertical ? "growx" : "growy", vertical, !vertical, components);
    }

    /**
     * Adds children which fill their cell in both directions.
     *
     * @param components the children to fill
     * @return this panel
     */
    public ARXFlexPanel fill(Component... components) {
        return addGrowing("growx, growy, pushx, pushy", true, true, components);
    }

    /**
     * Adds an invisible filler which absorbs the leftover room along the flow. After a spacer the
     * remaining children are pushed to the far edge; a spacer on both sides centres the child
     * between them.
     *
     * @return this panel
     */
    public ARXFlexPanel spacer() {
        return addGrowing(vertical ? "pushy, growy" : "pushx, growx", !vertical, vertical, Box.createGlue());
    }

    /** Adds growing children and switches on the fill their axis needs. */
    private ARXFlexPanel addGrowing(String constraints, boolean needsFillX, boolean needsFillY,
            Component... components) {
        requireFill(needsFillX, needsFillY);
        // A column keeps its left edge, even for a child which only grows in height; the horizontal
        // grow of stretch() and fill() still wins over this alignment.
        String cell = vertical ? constraints + ", align left" : constraints;
        for (Component component : components) {
            super.add(component, cell);
        }
        return this;
    }

    /** Turns on fill for the requested axes; the layout constraints only have to be refreshed once. */
    private void requireFill(boolean needsFillX, boolean needsFillY) {
        boolean changed = false;
        if (needsFillX && !fillX) {
            fillX = true;
            changed = true;
        }
        if (needsFillY && !fillY) {
            fillY = true;
            changed = true;
        }
        if (changed) {
            update();
        }
    }

    /**
     * Reads a hand-written constraint and switches on the fill it implies, mirroring the grow
     * helpers for callers who prefer MigLayout's own syntax.
     */
    private void applyFill(String constraints) {
        if (constraints == null) {
            return;
        }
        for (String token : constraints.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
            switch (token) {
                case "grow", "fill" -> requireFill(true, true);
                case "growx", "pushx", "fillx" -> requireFill(true, false);
                case "growy", "pushy", "filly" -> requireFill(false, true);
                default -> {
                    // A value, an alignment or any other MigLayout keyword: nothing to fill.
                }
            }
        }
    }

    /** Rebuilds the layout constraints from the fluent settings. */
    private ARXFlexPanel update() {
        // MigLayout expects the insets in top, left, bottom, right order.
        StringBuilder constraints = new StringBuilder("insets ")
                .append(top).append(' ')
                .append(left).append(' ')
                .append(bottom).append(' ')
                .append(right);
        if (vertical) {
            constraints.append(", flowy");
        } else {
            // A row in a taller container reads better on the centre line, the way a toolbar does;
            // the cell alignment already keeps children of different heights centred on each other.
            constraints.append(", aligny center");
        }
        if (gap >= 0) {
            constraints.append(", gap ").append(gap);
        }
        if (fillX) {
            constraints.append(", fillx");
        }
        if (fillY) {
            constraints.append(", filly");
        }
        // Swing layouts ignore invisible components; MigLayout keeps their cells unless told
        // otherwise. A hidden row must not leave a gap, so follow the Swing behaviour by default.
        constraints.append(", hideMode 3");
        layout.setLayoutConstraints(constraints.toString());
        // The constraints can change after the panel is on screen, e.g. gap() in a resize handler.
        revalidate();
        return this;
    }
}
