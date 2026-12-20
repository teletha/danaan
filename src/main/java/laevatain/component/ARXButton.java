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

import static laevatain.preference.Theme.Key.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.awt.geom.RoundRectangle2D;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.UIManager;

import com.formdev.flatlaf.ui.FlatButtonUI;
import com.formdev.flatlaf.ui.FlatLineBorder;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A reusable FlatLaf button with rounded corners and fills adapted to the surrounding surface.
 */
public class ARXButton extends JButton implements ComponentHelper<ARXButton>, ButtonHelper<ARXButton>, LiveTextHelper<ARXButton> {

    /** Predefined button roles, each mapped to FlatLaf UI defaults. */
    public enum Variant {
        PRIMARY, SECONDARY, TINTED, DANGER
    }

    /** Large enough that FlatLaf always clamps it to half the button height. */
    private static final int PILL_ARC = 999;

    /** A comfortable width so a short label still reads as a pill rather than a tiny capsule. */
    private static final int PILL_MIN_WIDTH = 88;

    /** Extra horizontal breathing room between a pill's label and its rounded ends. */
    private static final int PILL_HORIZONTAL_PADDING = 16;

    private static final double RESTING_CONTRAST = 1.5;

    private static final double HOVER_CONTRAST = 1.8;

    private static final double TEXT_CONTRAST = 4.5;

    private Variant variant;

    /** -1 follows the theme; a non-negative value overrides the corner diameter in pixels. */
    private int arc = -1;

    /** -1 follows the label; a non-negative value becomes the lower bound of the button width. */
    private int minWidth = -1;

    /** -1 keeps the theme's horizontal padding; a non-negative value overrides it. */
    private int horizontalPadding = -1;

    /**
     * When true, holding focus does not promote the button to the theme's default-button colours.
     */
    /** -1 follows the theme; a non-negative value becomes the padding, not merely its lower bound. */
    private int exactPadding = -1;

    /**
     * When true, the resting state blends into the enclosing panel and only hover paints a colour.
     */
    private final boolean blendWithParent;

    private boolean hovering;

    /** Toggle buttons use a soft accent fill instead of a check mark to show their active state. */
    private boolean selected;

    /**
     * @param text the button label, or null for an icon-only button
     * @param icon the icon, or null for a text-only button
     * @param variant the role whose FlatLaf colours are used
     * @param action invoked on click
     */
    public ARXButton(String text, Icon icon, Variant variant, Runnable action) {
        this(text, icon, variant, action, false);
        InspectorSupport.register(this);
    }

    /**
     * @param text the button label, or null for an icon-only button
     * @param icon the icon, or null for a text-only button
     * @param variant the role whose FlatLaf colours are used
     * @param action invoked on click
     */
    public ARXButton(Variable<String> text, Icon icon, Variant variant, Runnable action) {
        this(text, icon, variant, action, false);
        InspectorSupport.register(this);
    }

    /**
     * @param blendWithParent whether the resting background matches the enclosing panel instead of
     *            the FlatLaf button background
     */
    public ARXButton(String text, Icon icon, Variant variant, Runnable action, boolean blendWithParent) {
        this(text == null ? null : Variable.of(text), icon, variant, action, blendWithParent);
        InspectorSupport.register(this);
    }

    /**
     * @param blendWithParent whether the resting background matches the enclosing panel instead of
     *            the FlatLaf button background
     */
    public ARXButton(Variable<String> text, Icon icon, Variant variant, Runnable action, boolean blendWithParent) {
        super(text == null ? null : text.get(), icon);
        setText(text);
        this.variant = variant;
        this.blendWithParent = blendWithParent;
        focusable(false).opaque(true).contentAreaFilled(true).borderPainted(true);
        handCursor();
        onAction(action).onEntered(event -> {
            hovering = true;
            applyStyle();
        }).onExited(event -> {
            hovering = false;
            applyStyle();
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                applyStyle();
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                applyStyle();
                repaint();
            }
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.PARENT_CHANGED) != 0) {
                applyStyle();
            }
        });
        applyStyle();
        InspectorSupport.register(this);
    }

    /**
     * Overrides the corner diameter in pixels; -1 restores the active theme's {@code Button.arc}.
     */
    public ARXButton arc(int arc) {
        this.arc = arc;
        applyStyle();
        return this;
    }

    /**
     * Makes the button fully rounded and gives it a comfortable minimum width, so a short label
     * does not collapse the pill to the text width.
     */
    public ARXButton pill() {
        return pill(PILL_MIN_WIDTH);
    }

    /** Makes the button fully rounded with the given minimum width in pixels. */
    public ARXButton pill(int minWidth) {
        horizontalPadding = PILL_HORIZONTAL_PADDING;
        // Let the dialog surface show through outside the rounded button fill.
        setOpaque(false);
        arc(PILL_ARC);
        return minWidth(minWidth);
    }

    /** Changes the button's role, e.g. to paint a destructive action in the danger colours. */
    public ARXButton variant(Variant variant) {
        this.variant = variant;
        applyStyle();
        return this;
    }

    /** @return the role whose colours this button paints with. */
    public Variant variant() {
        return variant;
    }

    /**
     * <p>
     * Whether this is the button a keyboard Enter would activate, which is the only button worth
     * painting in the theme's accent colours.
     * </p>
     * <p>
     * Merely holding focus used to be enough, which made every button a click landed on become the
     * loudest thing in its row - a toolbar icon, a notice toggle - long after the pointer moved away.
     * A dialog's real default button keeps its emphasis, because that one does answer Enter.
     * </p>
     */
    boolean defaultAction() {
        if (getClientProperty("Button.isDefaultButton") == Boolean.TRUE) {
            return true;
        }
        JRootPane root = getRootPane();

        return root != null && root.getDefaultButton() == this;
    }

    /**
     * An icon-only button in the quiet idiom the settings panel uses: a fixed square so a row of them
     * lines up, the words carried by the tooltip instead of a label, and padding small enough that the
     * icon, not the button, is what you see.
     *
     * @param icon    The icon.
     * @param tooltip The words, which may arrive with the language.
     * @param action  Invoked on click.
     * @return
     */
    public static ARXButton icon(Icon icon, Variable<String> tooltip, Runnable action) {
        ARXButton button = new ARXButton((String) null, icon, Variant.SECONDARY, action).padding(ICON_PADDING);
        return button.bindTooltip(tooltip).preferredSize(ICON_SIZE, ICON_SIZE);
    }

    /** The side of a quiet icon button, matching the settings panel. */
    private static final int ICON_SIZE = 30;

    /** Horizontal padding for an icon button, so the icon is not lost in a wide pill. */
    private static final int ICON_PADDING = 6;

    /**
     * Sets the horizontal padding exactly rather than at least, for a control which must not grow the
     * row it sits in. A negative value follows the active theme again.
     */
    public ARXButton padding(int horizontal) {
        this.exactPadding = horizontal;
        applyStyle();
        return this;
    }

    /** Ensures the button is at least {@code width} pixels wide, whatever the label needs. */
    public ARXButton minWidth(int width) {
        this.minWidth = width;
        revalidate();
        repaint();
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        return withMinWidth(super.getPreferredSize());
    }

    @Override
    public Dimension getMinimumSize() {
        return withMinWidth(super.getMinimumSize());
    }

    private Dimension withMinWidth(Dimension size) {
        if (minWidth > size.width) {
            size.width = minWidth;
        }
        return size;
    }

    /** Whether this button is in its active state, painted with the soft accent fill. */
    @Override
    public boolean isSelected() {
        return selected;
    }

    /** Changes the active state and repaints with the corresponding style. */
    @Override
    public void setSelected(boolean selected) {
        if (this.selected == selected) {
            return;
        }
        this.selected = selected;
        applyStyle();
    }

    private final ARXTextBinding textBinding = new ARXTextBinding();

    private final ARXTextBinding tipBinding = new ARXTextBinding();

    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, this::setText);
    }

    /** Binds the tooltip to a live value; passing null clears it. */
    public void setToolTipText(Variable<String> text) {
        tipBinding.bindOrClear(text, this::setToolTipText);
    }

    /** Follows a live tooltip value. Null clears the tooltip and binding. */
    public ARXButton bindTooltip(Variable<String> text) {
        setToolTipText(text);
        return this;
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (getUI() instanceof FlatButtonUI) {
            setUI(new PaletteButtonUI());
        }
        // The superclass constructor calls updateUI() before 'variant' is assigned.
        if (variant != null) {
            applyStyle();
        }
    }

    private void applyStyle() {
        Color surface = enclosingBackground();
        Color fill = fillAgainst(surface);
        background(fill).color(readableForeground(foreground(), fill));
        // A zero-width flat line border supplies the arc FlatLaf paints the background with.
        Insets padding = buttonPadding();
        if (exactPadding >= 0) {
            padding = new Insets(padding.top, exactPadding, padding.bottom, exactPadding);
        } else if (horizontalPadding >= 0) {
            padding = new Insets(padding.top, Math.max(padding.left, horizontalPadding), padding.bottom,
                    Math.max(padding.right, horizontalPadding));
        }
        border(new FlatLineBorder(padding, fill, 0, themeArc()));
    }

    /** Uses the active theme's button padding, with a sensible fallback for other look and feels. */
    private static Insets buttonPadding() {
        Insets padding = UIManager.getInsets(BUTTON_PADDING);
        if (padding == null) {
            padding = UIManager.getInsets("Button.margin");
        }
        return padding != null ? padding : new Insets(7, 6, 7, 6);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (variant != null) {
            applyStyle();
        }
    }

    /**
     * Paints a ring inside the outline while the button holds focus, so keyboard users can see
     * where they are. The theme's focus colour is used, except that a danger button keeps its
     * error hue rather than switching to the accent.
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (!isFocusOwner()) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(focusRing());
            float stroke = 1.2f;
            g.setStroke(new BasicStroke(stroke));
            // Center the stroke half a pixel inward: drawing on the component edge would clip
            // its outer half. The zero-width FlatLineBorder above paints the fill to that edge.
            float inset = stroke / 2f;
            float width = Math.max(0f, getWidth() - stroke);
            float height = Math.max(0f, getHeight() - stroke);
            float outerArc = Math.min(themeArc(), Math.min(getWidth(), getHeight()));
            float diameter = Math.max(0f, outerArc - stroke);
            if (width > 0f && height > 0f) {
                g.draw(new RoundRectangle2D.Float(inset, inset, width, height, diameter, diameter));
            }
        } finally {
            g.dispose();
        }
    }

    /** The colour of the focus ring: the role's focus hue, or its accent when the theme has none. */
    private Color focusRing() {
        boolean danger = variant == Variant.DANGER;
        Color ring = UIManager.getColor(danger ? "Component.error.focusedBorderColor" : "Button.focusedBorderColor");
        return ring != null ? ring : (danger ? Theme.DANGER : Theme.ACCENT_DARK);
    }

    /** The corner diameter the theme uses for buttons, honouring an explicit {@link #arc(int)}. */
    private int themeArc() {
        return arc >= 0 ? arc : UIManager.getInt("Button.arc");
    }

    private Color fillAgainst(Color surface) {
        if (!selected && defaultAction()) {
            Color primary = color("Button.defaultBackground", "Button.background");
            return backgroundForSurface(primary, surface, RESTING_CONTRAST);
        }
        if (blendWithParent && !selected && !hovering) {
            return surface;
        }
        if (!selected && !hovering) {
            return backgroundForSurface(color("Button.background", "Button.background"), surface,
                    neutralContrast(BUTTON_NEUTRAL_RESTING_CONTRAST, RESTING_CONTRAST));
        }
        double restingContrast = neutralContrast(BUTTON_NEUTRAL_RESTING_CONTRAST, RESTING_CONTRAST);
        double minimum = hovering ? neutralContrast(BUTTON_NEUTRAL_HOVER_CONTRAST, HOVER_CONTRAST) : restingContrast;
        Color fill = backgroundForSurface(themedFill(surface, hovering), surface, minimum);
        if (hovering) {
            Color resting = blendWithParent && !selected ? surface : backgroundForSurface(themedFill(surface, false), surface, restingContrast);
            if (contrast(fill, resting) < 1.12) {
                return backgroundForSurface(Theme.mix(resting, highContrastNeutral(resting), 0.15), surface, minimum);
            }
        }
        return fill;
    }

    private double neutralContrast(String key, double fallback) {
        if (!selected && UIManager.get(key) instanceof Number contrast) {
            return contrast.doubleValue();
        }
        return fallback;
    }

    private Color themedFill(Color surface, boolean hover) {
        if (selected) {
            return color(hover ? BUTTON_SELECTED_HOVER_BACKGROUND : BUTTON_SELECTED_BACKGROUND, BUTTON_TINTED_BACKGROUND);
        }
        if (variant == Variant.PRIMARY) {
            return color(hover ? "Button.hoverBackground" : "Button.background", "Button.background");
        }
        if (variant == Variant.TINTED) {
            return color(hover ? BUTTON_TINTED_HOVER_BACKGROUND : BUTTON_TINTED_BACKGROUND, "Button.background");
        }
        if (blendWithParent) {
            Color themed = UIManager.getColor(BUTTON_HOVER_BACKGROUND);
            return hover && themed != null ? themed : surface;
        }
        return color(hover ? "Button.hoverBackground" : "Button.background", "Button.background");
    }

    private Color foreground() {
        if (selected) {
            return color(BUTTON_SELECTED_FOREGROUND, BUTTON_TINTED_FOREGROUND);
        }
        if (defaultAction()) {
            return color("Button.defaultForeground", "Button.foreground");
        }
        if (!hovering && variant != Variant.DANGER) {
            return color("Button.foreground", "Button.foreground");
        }
        if (variant == Variant.DANGER) {
            return color("Component.error.borderColor", "Button.foreground");
        }
        if (variant == Variant.PRIMARY) {
            return color(hovering ? "Button.defaultHoverForeground" : "Button.defaultForeground", "Button.foreground");
        }
        if (variant == Variant.TINTED) {
            return color(hovering ? BUTTON_TINTED_HOVER_FOREGROUND : BUTTON_TINTED_FOREGROUND, "Button.foreground");
        }
        return color(hovering ? "Button.hoverForeground" : "Button.foreground", "Button.foreground");
    }

    /** Finds the surface visible through any transparent layout panels. */
    private Color enclosingBackground() {
        for (Container parent = getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof ARXLayer.Surface overlay) {
                Color fill = overlay.paintedBackground();
                if (fill.getAlpha() == 255) {
                    return fill;
                }
            }
            if (parent.isOpaque() && parent.getBackground() != null) {
                return parent.getBackground();
            }
        }
        return color("Panel.background", "Button.background");
    }

    /** Keeps the theme hue where possible, correcting only fills that merge with the surface. */
    private static Color backgroundForSurface(Color fill, Color surface, double minimum) {
        Color adjusted = new Color(fill.getRGB());
        if (contrast(adjusted, surface) < minimum) {
            Color neutral = highContrastNeutral(surface);
            for (int step = 1; step <= 20 && contrast(adjusted, surface) < minimum; step++) {
                adjusted = Theme.mix(fill, neutral, step / 20.0);
            }
        }
        return adjusted;
    }

    private static Color readableForeground(Color preferred, Color fill) {
        return contrast(preferred, fill) >= TEXT_CONTRAST ? preferred : highContrastNeutral(fill);
    }

    private static Color highContrastNeutral(Color color) {
        return contrast(Color.BLACK, color) >= contrast(Color.WHITE, color) ? Color.BLACK : Color.WHITE;
    }

    private static double contrast(Color first, Color second) {
        double firstLight = luminance(first) + 0.05;
        double secondLight = luminance(second) + 0.05;
        return Math.max(firstLight, secondLight) / Math.min(firstLight, secondLight);
    }

    private static double luminance(Color color) {
        return 0.2126 * linear(color.getRed()) + 0.7152 * linear(color.getGreen()) + 0.0722 * linear(color.getBlue());
    }

    private static double linear(int channel) {
        double srgb = channel / 255.0;
        return srgb <= 0.04045 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }

    /** FlatLaf otherwise substitutes its own hover and selected fills when painting. */
    private static final class PaletteButtonUI extends FlatButtonUI {

        private PaletteButtonUI() {
            super(false);
        }

        @Override
        protected Color getBackground(JComponent component) {
            if (!component.isEnabled()) {
                return super.getBackground(component);
            }
            ARXButton button = (ARXButton) component;
            Color fill = button.getBackground();
            return button.getModel().isPressed() ? Theme.mix(fill, button.getForeground(), 0.12) : fill;
        }

        @Override
        protected Color getForeground(JComponent component) {
            if (!component.isEnabled()) {
                return super.getForeground(component);
            }
            Color text = component.getForeground();
            return ((ARXButton) component).getModel().isPressed() ? readableForeground(text, getBackground(component)) : text;
        }
    }

    private static Color color(String key, String fallbackKey) {
        Color value = UIManager.getColor(key);
        if (value == null) {
            value = UIManager.getColor(fallbackKey);
        }
        return value != null ? value : ("Button.foreground".equals(fallbackKey) ? Color.BLACK : Color.WHITE);
    }
}
