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

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.CubicBezierEasing;

/**
 * A reusable home for lightweight overlays such as popups, toasts and dialogs.
 * <p>
 * The layer hosts a component in the owning window's {@link JLayeredPane}, animates it in and
 * out, and owns every listener and key binding it installs. All of that lives in a per-opening
 * {@code Session} that is created on {@link #show()} and discarded when the overlay is gone, so
 * a dismissal always leaves the layer able to open again. Everything runs on the calling (EDT)
 * thread.
 * </p>
 * <p>
 * {@link #isShowing()} turns {@code false} as soon as {@link #close()} is called, even while the
 * close animation is still running. Calling {@link #show()} in that window reverses the animation
 * from where it currently is.
 * </p>
 * <p>
 * The animation is driven by a single position {@code slide} in [-1, 1]: -1 is the "enter" pose
 * (offset by {@link #enterFrom(int, int)}, transparent), 0 is the resting pose, and +1 is the
 * "exit" pose (offset by {@link #exitTo(int, int)}, transparent). Opening travels -1 → 0, closing
 * travels toward +1, so enter and exit may use different directions and the motion stays continuous
 * when interrupted. If both offsets are equal, a close issued while still entering simply reverses.
 * The surface is moved by changing its bounds rather than by painting with a translation, so it is
 * never clipped by its own edges while sliding.
 * </p>
 * <p>
 * Look: a soft Gaussian shadow that falls on all sides (cut out beneath the panel, so translucent
 * backgrounds stay clean), a hairline outline, and a slight scale-up while fading in. The bounds
 * given to {@link #bounds(Supplier)} describe the visible panel; the shadow is drawn around it.
 * </p>
 */
public final class ARXLayer {

    private static final AtomicLong IDS = new AtomicLong();

    /** Share of the opening time spent fading in; the rest runs fully opaque. */
    private static final float FADE_IN_SHARE = 0.4f;

    /**
     * Share of the closing time, at its end, spent fading out; before that it stays fully opaque.
     */
    private static final float FADE_OUT_SHARE = 0.4f;

    private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    /** Presets for the soft shadow around the panel; the number is its reach in pixels. */
    public enum Shadow {
        NONE(0), SMALL(10), MEDIUM(18), LARGE(28);

        private final int size;

        Shadow(int size) {
            this.size = size;
        }

        int size() {
            return size;
        }
    }

    /** Presets for the timing curve of the open/close animation. */
    public enum Easing {
        /** Constant speed. */
        LINEAR(fraction -> fraction),
        /** The default: quick start, long gentle settle. */
        STANDARD(CubicBezierEasing.STANDARD_EASING),
        /** CSS {@code ease}. */
        EASE(new CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)),
        /** Starts slowly and accelerates; suits things leaving. */
        EASE_IN(new CubicBezierEasing(0.42f, 0f, 1f, 1f)),
        /** Starts fast and decelerates; suits things arriving. */
        EASE_OUT(new CubicBezierEasing(0f, 0f, 0.58f, 1f)),
        /** Slow at both ends. */
        EASE_IN_OUT(new CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
        /** Fast start and a very long, soft landing; a good modern default for arrivals. */
        EASE_OUT_QUART(new CubicBezierEasing(0.165f, 0.84f, 0.44f, 1f)),
        /** Slow start and a brisk finish; a good modern default for departures. */
        EASE_IN_QUART(new CubicBezierEasing(0.5f, 0f, 0.75f, 0f)),
        /** A more pronounced version of {@link #STANDARD}. */
        EMPHASIZED(new CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f));

        private final Animator.Interpolator interpolator;

        Easing(Animator.Interpolator interpolator) {
            this.interpolator = interpolator;
        }

        Animator.Interpolator interpolator() {
            return interpolator;
        }
    }

    private final Component owner;

    private final JComponent content;

    private final String actionKey = "arx-layer-escape-" + IDS.incrementAndGet();

    // ---- configuration ----

    private Supplier<Rectangle> bounds = () -> null;

    private int layer = JLayeredPane.POPUP_LAYER;

    private int enterDuration = 200;

    private int exitDuration = 140;

    private int enterX;

    private int enterY;

    private int exitX;

    private int exitY;

    private int round = 16;

    private Animator.Interpolator enterEasing = Easing.EASE_OUT_QUART.interpolator();

    private Animator.Interpolator exitEasing = Easing.EASE_IN_QUART.interpolator();

    private Shadow shadow = Shadow.NONE;

    private float scale = 1f;

    private float originX = 0.5f;

    private float originY = 0.5f;

    private Color outline;

    private Color backdrop;

    private Color background = new Color(24, 24, 24);

    private boolean outsideClick = true;

    private boolean closeOnEscape = true;

    /** Whether the overlay grabs pointer input; toasts leave the window interactive. */
    private boolean blocking = true;

    /** Whether showing the overlay moves focus into its content. */
    private boolean focusOnShow = true;

    // ---- runtime state ----

    /** User intent: true from show() until close(). */
    private boolean showing;

    /** Animation position: -1 = entering pose, 0 = shown, +1 = exit pose. */
    private float slide = -1f;

    /**
     * Surface opacity, 0..1. It follows its own linear-time curve rather than the slide: text is
     * only
     * drawn with sharp sub-pixel (LCD) antialiasing at full opacity, so the fade is squeezed into
     * the
     * start of opening and the end of closing, keeping the panel fully opaque for most of its life.
     */
    private float opacity;

    /**
     * Highest opacity reached while the layer is open, so hosts can render translucent overlays.
     */
    private float maximumOpacity = 1f;

    /** Non-null while the overlay is attached to a window (including the close animation). */
    private Session session;

    private Animator animator;

    /** Invalidates callbacks of animations that were superseded. */
    private int generation;

    /**
     * @param owner the component whose window hosts the overlay
     * @param content the component drawn inside the overlay
     */
    public ARXLayer(Component owner, JComponent content) {
        if (owner == null || content == null) {
            throw new IllegalArgumentException("owner and content are required");
        }
        this.owner = owner;
        this.content = content;
        // The surface paints the background; an opaque child would hide it.
        content.setOpaque(false);
    }

    // ------------------------------------------------------------------
    // configuration
    // ------------------------------------------------------------------

    /**
     * Supplies the panel bounds in layered-pane coordinates, recomputed on show and resize. These
     * are the bounds of the visible rounded panel; the shadow is drawn outside them. When the
     * supplier is absent or returns {@code null} the content is centered at its preferred size.
     */
    public ARXLayer bounds(Supplier<Rectangle> supplier) {
        bounds = supplier == null ? () -> null : supplier;
        return this;
    }

    /** Sets the JLayeredPane layer used by the surface (the click shield sits just below it). */
    public ARXLayer layer(int layer) {
        this.layer = layer;
        return this;
    }

    /** Sets the same open and close animation duration in milliseconds; 0 disables animation. */
    public ARXLayer duration(int milliseconds) {
        return duration(milliseconds, milliseconds);
    }

    /**
     * Sets separate open and close durations in milliseconds; closing is usually quicker. 0
     * disables that animation.
     */
    public ARXLayer duration(int enter, int exit) {
        enterDuration = Math.max(0, enter);
        exitDuration = Math.max(0, exit);
        return this;
    }

    /**
     * Sets how far the surface travels while animating; it enters from and leaves toward the same
     * offset.
     */
    public ARXLayer animateDistance(int x, int y) {
        enterFrom(x, y);
        return exitTo(x, y);
    }

    /** Sets the offset the surface slides in from while fading in. */
    public ARXLayer enterFrom(int x, int y) {
        enterX = x;
        enterY = y;
        return this;
    }

    /** Sets the offset the surface slides out to while fading out. */
    public ARXLayer exitTo(int x, int y) {
        exitX = x;
        exitY = y;
        return this;
    }

    /**
     * Uses the same timing curve for opening and closing; {@code null} means
     * {@link Easing#STANDARD}.
     */
    public ARXLayer easing(Easing easing) {
        return easing(easing, easing);
    }

    /**
     * Sets separate timing curves for opening and closing; {@code null} means
     * {@link Easing#STANDARD}.
     */
    public ARXLayer easing(Easing enter, Easing exit) {
        enterEasing = (enter == null ? Easing.STANDARD : enter).interpolator();
        exitEasing = (exit == null ? Easing.STANDARD : exit).interpolator();
        return this;
    }

    /**
     * Uses a custom cubic-bezier timing curve (the same four numbers as CSS {@code cubic-bezier})
     * for opening and closing. Results are clamped to [0, 1], so overshooting curves do not
     * overshoot here.
     */
    public ARXLayer easing(float x1, float y1, float x2, float y2) {
        Animator.Interpolator curve = new CubicBezierEasing(x1, y1, x2, y2);
        enterEasing = curve;
        exitEasing = curve;
        return this;
    }

    /**
     * Sets the scale the panel grows from while opening and shrinks to while closing, e.g. 0.96.
     * 1 disables scaling; values are clamped to [0.5, 1].
     */
    public ARXLayer scale(float scale) {
        this.scale = Math.max(0.5f, Math.min(1f, scale));
        return this;
    }

    /**
     * Sets the point the panel scales around, as fractions of its size: (0.5, 0.5) is the centre,
     * (0.5, 1) the middle of the bottom edge. Anchoring the scale at the edge nearest the trigger
     * makes a popup look like it grows out of it.
     */
    public ARXLayer scaleOrigin(float x, float y) {
        originX = Math.max(0f, Math.min(1f, x));
        originY = Math.max(0f, Math.min(1f, y));
        return this;
    }

    /**
     * Sets a scrim drawn over the whole window behind the surface, e.g.
     * {@code new Color(0, 0, 0, 115)}
     * for a dimmed modal backdrop. It fades in and out with the slide animation. {@code null} (the
     * default) draws nothing; the window is blocked from input either way.
     */
    public ARXLayer backdrop(Color color) {
        backdrop = color;
        return this;
    }

    /**
     * Sets the 1px outline colour. {@code null} (the default) derives a faint light or dark outline
     * from the background; a fully transparent colour removes it.
     */
    public ARXLayer outline(Color color) {
        outline = color;
        return this;
    }

    /** Sets the corner rounding of the panel (the arc size, as with FlatLaf's {@code arc}). */
    public ARXLayer round(int pixels) {
        round = Math.max(0, pixels);
        return this;
    }

    /** Sets the shadow preset drawn around the surface. */
    public ARXLayer shadow(Shadow shadow) {
        this.shadow = shadow == null ? Shadow.NONE : shadow;
        return this;
    }

    /** Sets the highest opacity the surface reaches while open; {@code 1} is fully opaque. */
    public ARXLayer maximumOpacity(float value) {
        maximumOpacity = Math.max(0f, Math.min(1f, value));
        if (showing && session != null) {
            opacity = maximumOpacity;
            refresh();
        }
        return this;
    }

    /** Sets the surface background colour; alpha is honoured for translucent overlays. */
    public ARXLayer background(Color color) {
        background = color == null ? new Color(0, 0, 0, 0) : color;
        return this;
    }

    /** Sets whether a click outside the surface dismisses the overlay. */
    public ARXLayer dismissOnOutsideClick(boolean dismiss) {
        outsideClick = dismiss;
        return this;
    }

    /** Sets whether Escape dismisses the overlay. */
    public ARXLayer closeOnEscape(boolean close) {
        closeOnEscape = close;
        return this;
    }

    /** Sets whether the overlay blocks pointer input; pass false for non-modal notices. */
    public ARXLayer blocking(boolean value) {
        blocking = value;
        return this;
    }

    /** Sets whether showing the overlay moves focus into its content. */
    public ARXLayer focusOnShow(boolean value) {
        focusOnShow = value;
        return this;
    }

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------

    /** Shows the overlay. Does nothing if it is already open or the owner is not in a window. */
    public void show() {
        if (showing) {
            return;
        }
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return;
        }
        showing = true;
        if (session == null) {
            session = new Session(root);
        }
        run(0f);
    }

    /** Closes the overlay with its close animation. Safe to call when it is not open. */
    public void close() {
        if (!showing) {
            return;
        }
        showing = false;
        // With one shared offset the exit simply replays the entrance backwards; with different
        // offsets (e.g. in from the left, out to the right) it continues through the resting pose.
        boolean mirrored = enterX == exitX && enterY == exitY;
        run(mirrored && slide < 0 ? -1f : 1f);
    }

    /** Closes the overlay immediately, without waiting for the animation. */
    public void closeImmediately() {
        if (session == null) {
            return;
        }
        showing = false;
        dispose();
    }

    /** @return true from {@link #show()} until {@link #close()} is called */
    public boolean isShowing() {
        return showing;
    }

    /** @return the content component held by this layer */
    public JComponent content() {
        return content;
    }

    /** Recomputes the panel bounds from the supplier, e.g. after a stacked neighbour closed. */
    public void relayout() {
        if (session != null) {
            session.layout();
        }
    }

    // ------------------------------------------------------------------
    // animation
    // ------------------------------------------------------------------

    private void run(float target) {
        cancelAnimation();

        float start = slide;
        float startOpacity = opacity;
        boolean opening = showing;
        float targetOpacity = opening ? maximumOpacity : 0f;
        int duration = opening ? enterDuration : exitDuration;
        if (duration == 0 || start == target) {
            slide = target;
            opacity = targetOpacity;
            refresh();
            settle();
            return;
        }

        int token = generation;
        // A partial trip only needs part of the time, so scale it by the distance left.
        int time = Math.max(1, Math.round(duration * Math.abs(target - start)));

        long startNanos = System.nanoTime();
        Animator created = new Animator(time, new Animator.TimingTarget() {
            @Override
            public void begin() {
            }

            @Override
            public void timingEvent(float fraction) {
                if (token == generation) {
                    slide = start + (target - start) * Math.max(0f, Math.min(1f, fraction));

                    // Opacity runs on plain elapsed time, independent of the easing curve.
                    float elapsed = Math.min(1f, (System.nanoTime() - startNanos) / (time * 1_000_000f));
                    float shaped = opening ? Math.min(1f, elapsed / FADE_IN_SHARE)
                            : Math.max(0f, (elapsed - (1f - FADE_OUT_SHARE)) / FADE_OUT_SHARE);
                    opacity = startOpacity + (targetOpacity - startOpacity) * shaped;
                    refresh();
                }
            }

            @Override
            public void end() {
                if (token == generation) {
                    animator = null;
                    slide = target;
                    opacity = targetOpacity;
                    refresh();
                    settle();
                }
            }
        });
        created.setInterpolator(showing ? enterEasing : exitEasing);
        animator = created;
        created.start();
    }

    /** Stops the running animation; its callbacks become no-ops even if stop() fires end(). */
    private void cancelAnimation() {
        generation++;
        Animator running = animator;
        animator = null;
        if (running != null && running.isRunning()) {
            running.stop();
        }
    }

    /** Called once an animation has reached its target. */
    private void settle() {
        if (!showing) {
            dispose();
        }
    }

    private void dispose() {
        cancelAnimation();
        Session old = session;
        session = null;
        slide = -1f;
        opacity = 0f;
        if (old != null) {
            old.uninstall();
        }
    }

    /** Applies the current slide position: moves the surface and repaints it with the new alpha. */
    private void refresh() {
        if (session != null) {
            session.place();
            session.surface.repaint();
            if (backdrop != null) {
                session.shield.repaint();
            }
        }
    }

    // ------------------------------------------------------------------
    // per-opening resources
    // ------------------------------------------------------------------

    /** Everything that exists only while the overlay is attached to a window. */
    private final class Session {

        private final JRootPane root;

        private final JLayeredPane layeredPane;

        private final Surface surface = new Surface();

        private final JComponent shield = new JComponent() {
            @Override
            public boolean contains(int x, int y) {
                return true;
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                Color scrim = backdrop;
                float level = 1f - Math.min(1f, Math.abs(slide));
                if (scrim == null || level <= 0f) {
                    return;
                }
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setColor(new Color(scrim.getRed(), scrim.getGreen(), scrim.getBlue(), Math.round(scrim.getAlpha() * level)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                } finally {
                    g.dispose();
                }
            }
        };

        private final ComponentAdapter resizeListener = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                layout();
            }
        };

        /**
         * The surface's resting bounds (panel plus shadow margin); the animated offset is added on
         * top.
         */
        private Rectangle base = new Rectangle();

        /** The visible panel's resting bounds. */
        private Rectangle panel = new Rectangle();

        private final Component previousFocus;

        /** The Escape binding that was in place before ours, restored on uninstall. */
        private final Object previousBinding;

        Session(JRootPane root) {
            this.root = root;
            this.layeredPane = root.getLayeredPane();

            shield.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    if (outsideClick && !panel.contains(event.getPoint())) {
                        close();
                        event.consume();
                    }
                }
            });

            layout();
            if (blocking) {
                layeredPane.add(shield, Integer.valueOf(layer - 1));
            }
            layeredPane.add(surface, Integer.valueOf(layer));
            layeredPane.addComponentListener(resizeListener);

            InputMap inputs = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            previousBinding = closeOnEscape ? inputs.get(ESCAPE) : null;
            if (closeOnEscape) {
                inputs.put(ESCAPE, actionKey);
                root.getActionMap().put(actionKey, new AbstractAction() {
                    @Override
                    public boolean isEnabled() {
                        return closeOnEscape;
                    }

                    @Override
                    public void actionPerformed(ActionEvent event) {
                        close();
                    }
                });
            }

            previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (focusOnShow) {
                content.requestFocusInWindow();
            }
        }

        void layout() {
            Rectangle area = bounds.get();
            if (area == null) {
                Dimension size = content.getPreferredSize();
                area = new Rectangle((layeredPane.getWidth() - size.width) / 2, (layeredPane
                        .getHeight() - size.height) / 2, size.width, size.height);
            }
            int margin = shadow.size();
            panel = area;
            base = new Rectangle(area.x - margin, area.y - margin, area.width + 2 * margin, area.height + 2 * margin);
            surface.setBounds(base);
            surface.doLayout();
            place();
            if (shield != null) {
                shield.setBounds(0, 0, layeredPane.getWidth(), layeredPane.getHeight());
            }
        }

        /** Moves the surface to its resting bounds plus the offset for the current slide. */
        void place() {
            float s = slide;
            float weight = Math.abs(s);
            int dx = Math.round((s < 0 ? enterX : exitX) * weight);
            int dy = Math.round((s < 0 ? enterY : exitY) * weight);
            surface.setLocation(base.x + dx, base.y + dy);
        }

        void uninstall() {
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean restoreFocus = focusOnShow && focus != null && SwingUtilities.isDescendingFrom(focus, content);

            layeredPane.removeComponentListener(resizeListener);
            surface.remove(content); // leave the content reusable
            layeredPane.remove(surface);
            layeredPane.remove(shield);
            layeredPane.revalidate();
            layeredPane.repaint();

            InputMap inputs = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            ActionMap actions = root.getActionMap();
            if (actionKey.equals(inputs.get(ESCAPE))) {
                // Hand Escape back to whichever layer (if any) was underneath us.
                if (previousBinding != null && actions.get(previousBinding) != null) {
                    inputs.put(ESCAPE, previousBinding);
                } else {
                    inputs.remove(ESCAPE);
                }
            }
            actions.remove(actionKey);

            // Only pull focus back if the user had not already moved it elsewhere.
            if (restoreFocus && previousFocus != null && previousFocus.isShowing()) {
                previousFocus.requestFocusInWindow();
            }
        }
    }

    // ------------------------------------------------------------------
    // surface
    // ------------------------------------------------------------------

    /** The animated, rounded panel. Painting is done directly so alpha reaches the children too. */
    final class Surface extends JComponent {

        private BufferedImage shadowImage;

        private int shadowWidth;

        private int shadowHeight;

        private int shadowMargin;

        private int shadowRound;

        private boolean shadowDark;

        private boolean darkBackground() {
            double luminance = (0.299 * background.getRed() + 0.587 * background.getGreen() + 0.114 * background.getBlue()) / 255d;
            return luminance < 0.5;
        }

        Surface() {
            setOpaque(false);
            add(content);
        }

        Color paintedBackground() {
            return background;
        }

        @Override
        protected boolean isPaintingOrigin() {
            return slide != 0f || opacity < 1f;
        }

        @Override
        public boolean contains(int x, int y) {
            return (showing || blocking) && super.contains(x, y);
        }

        @Override
        public void doLayout() {
            int margin = shadow.size();
            content.setBounds(margin, margin, Math.max(0, getWidth() - 2 * margin), Math.max(0, getHeight() - 2 * margin));
        }

        @Override
        public void paint(Graphics graphics) {
            float weight = Math.min(1f, Math.abs(slide));
            float alpha = opacity;
            if (alpha <= 0f) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                if (alpha < 1f) {
                    g.setComposite(AlphaComposite.SrcOver.derive(alpha));
                }
                if (scale < 1f && weight > 0f) {
                    // Scale around the origin; the surface is only ever scaled down, so it never
                    // clips.
                    double factor = 1d - (1d - scale) * weight;
                    int margin = shadow.size();
                    double cx = margin + (getWidth() - 2 * margin) * originX;
                    double cy = margin + (getHeight() - 2 * margin) * originY;
                    g.translate(cx, cy);
                    g.scale(factor, factor);
                    g.translate(-cx, -cy);
                }
                super.paint(g);
            } finally {
                g.dispose();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            int margin = shadow.size();
            int width = getWidth() - 2 * margin;
            int height = getHeight() - 2 * margin;
            if (width <= 0 || height <= 0) {
                return;
            }

            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                if (margin > 0) {
                    g.drawImage(shadowImage(width, height, margin), 0, 0, null);
                }

                g.setColor(background);
                g.fill(new RoundRectangle2D.Float(margin, margin, width, height, round, round));

                g.setColor(outlineColor());
                g.draw(new RoundRectangle2D.Float(margin + 0.5f, margin + 0.5f, width - 1, height - 1, Math.max(0, round - 1), Math
                        .max(0, round - 1)));
            } finally {
                g.dispose();
            }
        }

        private Color outlineColor() {
            if (outline != null) {
                return outline;
            }
            return darkBackground() ? new Color(255, 255, 255, 26) : new Color(0, 0, 0, 26);
        }

        /** The blurred shadow, rebuilt only when the size or style changes. */
        private BufferedImage shadowImage(int width, int height, int margin) {
            if (shadowImage == null || shadowWidth != width || shadowHeight != height || shadowMargin != margin || shadowRound != round || shadowDark != darkBackground()) {
                shadowDark = darkBackground();
                shadowImage = createShadow(width, height, margin, round, shadowDark);
                shadowWidth = width;
                shadowHeight = height;
                shadowMargin = margin;
                shadowRound = round;
            }
            return shadowImage;
        }
    }

    /**
     * Renders a two-layer shadow: a wide, faint ambient glow plus a tight, darker contact shadow
     * just below the edge, which reads as real depth rather than a flat halo. A light panel gets a
     * gentler shadow than a dark one. The area under the panel is cut out so that a translucent
     * background is not darkened by its own shadow.
     */
    private static BufferedImage createShadow(int width, int height, int margin, int round, boolean dark) {
        float strength = dark ? 1f : 0.6f;

        BufferedImage image = shadowLayer(width, height, margin, round, margin / 4f, Math.max(1, margin * 3 / 4), Math
                .round(80 * strength));
        BufferedImage contact = shadowLayer(width, height, margin, round, Math.max(1f, margin / 8f), Math.max(1, margin / 4), Math
                .round(70 * strength));

        Graphics2D g = image.createGraphics();
        try {
            g.drawImage(contact, 0, 0, null);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setComposite(AlphaComposite.DstOut);
            g.setColor(Color.BLACK);
            g.fill(new RoundRectangle2D.Float(margin, margin, width, height, round, round));
        } finally {
            g.dispose();
        }
        return image;
    }

    /** One blurred, downward-shifted silhouette of the panel. */
    private static BufferedImage shadowLayer(int width, int height, int margin, int round, float offsetY, int radius, int alpha) {
        BufferedImage image = new BufferedImage(width + 2 * margin, height + 2 * margin, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0, 0, 0, Math.max(0, Math.min(255, alpha))));
            g.fill(new RoundRectangle2D.Float(margin, margin + offsetY, width, height, round, round));
        } finally {
            g.dispose();
        }
        return blur(image, radius);
    }

    /** Separable Gaussian blur. */
    private static BufferedImage blur(BufferedImage source, int radius) {
        int size = radius * 2 + 1;
        float sigma = Math.max(0.5f, radius / 2f);
        float[] weights = new float[size];
        float sum = 0;
        for (int i = 0; i < size; i++) {
            float distance = i - radius;
            weights[i] = (float) Math.exp(-(distance * distance) / (2 * sigma * sigma));
            sum += weights[i];
        }
        for (int i = 0; i < size; i++) {
            weights[i] /= sum;
        }
        BufferedImage horizontal = new ConvolveOp(new Kernel(size, 1, weights), ConvolveOp.EDGE_NO_OP, null).filter(source, null);
        return new ConvolveOp(new Kernel(1, size, weights), ConvolveOp.EDGE_NO_OP, null).filter(horizontal, null);
    }
}
