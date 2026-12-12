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
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;

import laevatain.util.ThemedColor;

/**
 * An animated popup built on {@link ARXLayer}.
 * <p>
 * The layer owns the overlay lifecycle, animation and input handling; this class only decides where
 * the popup sits and exposes a small builder-style configuration API. Content is created lazily on
 * the first {@link #show()}, so a popup which is never opened never builds its controls.
 * </p>
 * <p>
 * Placement: the popup is attached to an <em>anchor</em> component on one of its four
 * {@link Side sides}, {@link #gap(int) gap} pixels away and centred along that side. By default the
 * anchor is the owner and the side is {@link Side#TOP}. When the popup does not fit on the chosen
 * side it flips to the opposite side if that one fits, and it is finally kept inside the window.
 * </p>
 * <p>
 * Animation, chosen with {@link #animation(Animation)}: {@link Animation#DIRECTIONAL} (the default)
 * grows out of the anchor, fading in while sliding away from it and scaling up from the edge that
 * faces it, then shrinks back toward it when closing; {@link Animation#HORIZONTAL} fades in while
 * sliding from the left to its place and fades out while sliding to the right.
 * </p>
 */
public final class ARXPopup {

    /** The side of the anchor on which the popup appears. */
    public enum Side {
        TOP, BOTTOM, LEFT, RIGHT;

        Side opposite() {
            return switch (this) {
            case TOP -> BOTTOM;
            case BOTTOM -> TOP;
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            };
        }
    }

    /** Presets for the soft shadow drawn around the popup. */
    public enum Shadow {
        NONE, SMALL, MEDIUM, LARGE
    }

    /** The motion used when the popup opens and closes; both patterns fade as they slide. */
    public enum Animation {
        /** Slides in from the left and out to the right. */
        HORIZONTAL,
        /**
         * Slides in away from the anchor along the placement side, and back toward it when closing.
         */
        DIRECTIONAL
    }

    private static final String BACKGROUND_KEY = "PopupMenu.background";

    private static final Color BACKGROUND_FALLBACK = new Color(24, 24, 24);

    private static final int TRAVEL = 24;

    private static final int SHIFT = 15;

    private static final float OPACITY = 0.95f;

    private final Component owner;

    private final Supplier<JComponent> contentSource;

    /** Configuration collected before the first show, then applied to the created layer. */
    private final List<Consumer<ARXLayer>> configuration = new ArrayList<>();

    private ARXLayer layer;

    private JComponent content;

    private Component anchor;

    private Point ownerPoint;

    private Side side = Side.TOP;

    private Animation animation = Animation.DIRECTIONAL;

    private int travelX = TRAVEL;

    private int travelY;

    private int shift = SHIFT;

    private int gap = 10;

    private int width = -1;

    private int height = -1;

    /**
     * Creates a popup whose content is created on first show. Building the controls only when the
     * popup is actually requested keeps the owner cheap to construct.
     *
     * @param owner the component the popup belongs to
     * @param content supplies the content, once, on first show
     */
    public ARXPopup(Component owner, Supplier<JComponent> content) {
        if (owner == null || content == null) {
            throw new IllegalArgumentException("owner and content are required");
        }
        this.owner = owner;
        this.contentSource = content;
        configure(l -> l.layer(JLayeredPane.POPUP_LAYER)
                .bounds(this::bounds)
                .duration(360, 180)
                .easing(ARXLayer.Easing.EASE_OUT_QUART, ARXLayer.Easing.EASE_IN_QUART)
                .scale(1)
                .round(6)
                .background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK, OPACITY))
                .dismissOnOutsideClick(true)
                .closeOnEscape(true));
        applyAnimation(side);
    }

    /** Creates the content and layer on first use, applying every configured option. */
    private ARXLayer ensureLayer() {
        if (layer == null) {
            content = contentSource.get();
            if (content == null) {
                throw new IllegalStateException("Popup content supplier returned null");
            }
            layer = new ARXLayer(owner, content);
            for (Consumer<ARXLayer> configuration : this.configuration) {
                configuration.accept(layer);
            }
            applyAnimation(side);
        }
        return layer;
    }

    /** Applies a setting now when the layer exists, or remembers it until the layer is created. */
    private ARXPopup configure(Consumer<ARXLayer> action) {
        configuration.add(action);
        if (layer != null) {
            action.accept(layer);
        }
        return this;
    }

    /** Shows the popup next to its anchor, on the opposite side when the chosen one has no room. */
    public void show() {
        ownerPoint = null;
        showPositioned();
    }

    /** Opens at a point in the owner's coordinates, keeping the popup inside its window. */
    public void showAt(int x, int y) {
        ownerPoint = new Point(x, y);
        showPositioned();
    }

    private void showPositioned() {
        if (layer != null && layer.isShowing()) {
            layer.relayout();
        }
        ensureLayer().show();
    }

    /** Closes the popup with its close animation. */
    public void close() {
        if (layer != null) {
            layer.close();
        }
    }

    /** Closes the popup at once, so it can be reopened immediately with new settings. */
    public void closeImmediately() {
        if (layer != null) {
            layer.closeImmediately();
        }
    }

    /** @return true while the popup is showing */
    public boolean isShowing() {
        return layer != null && layer.isShowing();
    }

    /** Sets the component the popup is attached to; {@code null} means the owner. */
    public ARXPopup anchor(Component anchor) {
        this.anchor = anchor;
        return this;
    }

    /** Sets the side of the anchor the popup appears on; {@code null} means {@link Side#TOP}. */
    public ARXPopup side(Side side) {
        this.side = side == null ? Side.TOP : side;
        applyAnimation(this.side);
        return this;
    }

    /** Attaches the popup to {@code anchor} on the given side. */
    public ARXPopup anchor(Component anchor, Side side) {
        return anchor(anchor).side(side);
    }

    /** Sets the distance between the anchor and the popup. */
    public ARXPopup gap(int pixels) {
        gap = Math.max(0, pixels);
        return this;
    }

    /** Pins the popup to an explicit size; -1 uses the content's preferred size. */
    public ARXPopup size(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    /** Sets the same open and close duration in milliseconds. */
    public ARXPopup duration(int milliseconds) {
        return duration(milliseconds, milliseconds);
    }

    /** Sets separate open and close durations in milliseconds; closing is usually quicker. */
    public ARXPopup duration(int enter, int exit) {
        return configure(l -> l.duration(enter, exit));
    }

    /** Uses the same timing curve for opening and closing. */
    public ARXPopup easing(ARXLayer.Easing easing) {
        return easing(easing, easing);
    }

    /**
     * Sets separate timing curves for opening and closing, e.g. {@code EASE_OUT} then
     * {@code EASE_IN}.
     */
    public ARXPopup easing(ARXLayer.Easing enter, ARXLayer.Easing exit) {
        return configure(l -> l.easing(enter, exit));
    }

    /**
     * Uses a custom cubic-bezier timing curve (CSS {@code cubic-bezier} values) in both directions.
     */
    public ARXPopup easing(float x1, float y1, float x2, float y2) {
        return configure(l -> l.easing(x1, y1, x2, y2));
    }

    /** Chooses how the popup appears and disappears. */
    public ARXPopup animation(Animation animation) {
        this.animation = animation == null ? Animation.DIRECTIONAL : animation;
        applyAnimation(side);
        return this;
    }

    /**
     * Sets how far a {@link Animation#HORIZONTAL} popup travels. It slides in from {@code (-x, -y)}
     * and out to {@code (x, y)}, so the default horizontal travel enters from the left and leaves
     * to the right.
     */
    public ARXPopup animateDistance(int x, int y) {
        travelX = x;
        travelY = y;
        applyAnimation(side);
        return this;
    }

    /** Sets how far a {@link Animation#DIRECTIONAL} popup travels along its placement axis. */
    public ARXPopup animateDistance(int pixels) {
        shift = Math.max(0, pixels);
        applyAnimation(side);
        return this;
    }

    /** Sets the corner radius and the shadow preset. */
    public ARXPopup border(int round, Shadow shadow) {
        return configure(l -> l.round(round).shadow(map(shadow)));
    }

    /** Sets the scale the popup grows from while opening (e.g. 0.96); 1 disables scaling. */
    public ARXPopup scale(float scale) {
        return configure(l -> l.scale(scale));
    }

    /** Sets the 1px outline colour; {@code null} derives a faint one from the background. */
    public ARXPopup outline(Color color) {
        return configure(l -> l.outline(color));
    }

    /** Sets an explicit panel background, including its opacity. */
    public ARXPopup background(Color color) {
        return configure(l -> l.background(color));
    }

    /** Swing menus handle dismissal and keyboard focus through their own selection manager. */
    ARXPopup hostMenu(int depth) {
        return configure(l -> l.layer(JLayeredPane.POPUP_LAYER + depth).blocking(false).focusOnShow(false).closeOnEscape(false));
    }

    /** Sets whether an outside click dismisses the popup. */
    public ARXPopup dismissOnOutsideClick(boolean dismiss) {
        return configure(l -> l.dismissOnOutsideClick(dismiss));
    }

    /** Sets whether Escape dismisses the popup. */
    public ARXPopup closeOnEscape(boolean close) {
        return configure(l -> l.closeOnEscape(close));
    }

    /** Sets the panel's background opacity; 0 is fully transparent, 1 is opaque. */
    public ARXPopup backgroundOpacity(float opacity) {
        return background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK, opacity));
    }

    /** Returns the popup's content component, creating it if the popup has not been shown yet. */
    public JComponent content() {
        return ensureLayer().content();
    }

    /**
     * Configures the layer's entrance and exit offsets for the chosen pattern and placement side.
     */
    private void applyAnimation(Side placed) {
        if (layer != null) {
            applyAnimationTo(layer, placed);
        } else {
            configuration.add(l -> applyAnimationTo(l, placed));
        }
    }

    private void applyAnimationTo(ARXLayer layer, Side placed) {
        if (animation == Animation.HORIZONTAL) {
            layer.enterFrom(-travelX, -travelY).exitTo(travelX, travelY).scaleOrigin(0.5f, 0.5f);
            return;
        }
        // Start next to the anchor and move away from it; closing returns the same way.
        int dx = 0;
        int dy = 0;
        switch (placed) {
        case TOP -> dy = shift;
        case BOTTOM -> dy = -shift;
        case LEFT -> dx = shift;
        case RIGHT -> dx = -shift;
        }
        layer.enterFrom(dx, dy).exitTo(dx, dy);
        // Grow out of the edge that faces the anchor, like it is attached to it.
        switch (placed) {
        case TOP -> layer.scaleOrigin(0.5f, 1f);
        case BOTTOM -> layer.scaleOrigin(0.5f, 0f);
        case LEFT -> layer.scaleOrigin(1f, 0.5f);
        case RIGHT -> layer.scaleOrigin(0f, 0.5f);
        }
    }

    /** The size of the visible panel; the shadow is drawn around it by the layer. */
    private Dimension size() {
        Dimension preferred = content.getPreferredSize();
        return new Dimension(width >= 0 ? width : preferred.width, height >= 0 ? height : preferred.height);
    }

    /** Computes the surface rectangle in layered-pane coordinates. */
    private Rectangle bounds() {
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return null;
        }
        JLayeredPane pane = root.getLayeredPane();
        Dimension size = size();
        if (ownerPoint != null) {
            Point point = SwingUtilities.convertPoint(owner, ownerPoint, pane);
            int width = Math.min(size.width, pane.getWidth());
            int height = Math.min(size.height, pane.getHeight());
            int x = point.x + width <= pane.getWidth() ? point.x : point.x - width;
            boolean below = point.y + height <= pane.getHeight();
            int y = below ? point.y : point.y - height;
            applyAnimationTo(layer, below ? Side.BOTTOM : Side.TOP);
            return new Rectangle(Math.max(0, Math.min(x, pane.getWidth() - width)), Math
                    .max(0, Math.min(y, pane.getHeight() - height)), width, height);
        }
        Component target = anchor != null ? anchor : owner;
        Rectangle area = SwingUtilities.convertRectangle(target, new Rectangle(target.getSize()), pane);

        Side placed = side;
        Point point = place(placed, area, size);
        if (!fits(placed, point, size, pane)) {
            Side flipped = placed.opposite();
            Point other = place(flipped, area, size);
            if (fits(flipped, other, size, pane)) {
                placed = flipped;
                point = other;
            }
        }
        // The slide direction follows the side actually used, which may have been flipped above.
        applyAnimationTo(layer, placed);

        // Last resort: never leave the window (the left/top edge wins when the pane is too small).
        int x = Math.max(0, Math.min(point.x, pane.getWidth() - size.width));
        int y = Math.max(0, Math.min(point.y, pane.getHeight() - size.height));

        // The layer draws the shadow outside these bounds.
        return new Rectangle(x, y, size.width, size.height);
    }

    private Point place(Side side, Rectangle anchor, Dimension size) {
        return switch (side) {
        case TOP -> new Point(anchor.x + (anchor.width - size.width) / 2, anchor.y - gap - size.height);
        case BOTTOM -> new Point(anchor.x + (anchor.width - size.width) / 2, anchor.y + anchor.height + gap);
        case LEFT -> new Point(anchor.x - gap - size.width, anchor.y + (anchor.height - size.height) / 2);
        case RIGHT -> new Point(anchor.x + anchor.width + gap, anchor.y + (anchor.height - size.height) / 2);
        };
    }

    /** Only the axis the popup was pushed along matters; the other axis is handled by clamping. */
    private static boolean fits(Side side, Point point, Dimension size, JLayeredPane pane) {
        return switch (side) {
        case TOP -> point.y >= 0;
        case BOTTOM -> point.y + size.height <= pane.getHeight();
        case LEFT -> point.x >= 0;
        case RIGHT -> point.x + size.width <= pane.getWidth();
        };
    }

    private static ARXLayer.Shadow map(Shadow shadow) {
        if (shadow == null) {
            return ARXLayer.Shadow.NONE;
        }
        return switch (shadow) {
        case NONE -> ARXLayer.Shadow.NONE;
        case SMALL -> ARXLayer.Shadow.SMALL;
        case MEDIUM -> ARXLayer.Shadow.MEDIUM;
        case LARGE -> ARXLayer.Shadow.LARGE;
        };
    }
}
