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
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.util.function.BooleanSupplier;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.text.JTextComponent;

import kiss.I;
import kiss.Variable;
import laevatain.preference.Theme.Key;
import laevatain.util.ThemedColor;

/**
 * A centred modal-style dialog drawn on the owning window's overlay layer.
 * <p>
 * Built on {@link ARXLayer}: the layer owns the backdrop, animation, Escape handling and cleanup.
 * Unlike {@code JOptionPane} it stays inside the window, can be restyled through the builder API
 * and
 * can be closed and reopened without recreating the dialog.
 * </p>
 * <p>
 * Look: a dimmed backdrop, a generously padded rounded panel with a large title and a quiet close
 * button, sitting slightly above the optical centre. It fades and scales in from a small upward
 * drift. The dialog has a minimum width so short content never looks cramped, and it always keeps a
 * margin to the window edges.
 * </p>
 */
public final class ARXDialog {

    private static final String BACKGROUND_KEY = "Panel.background";

    private static final String FOREGROUND_KEY = "Label.foreground";

    private static final Color BACKGROUND_FALLBACK = new Color(30, 30, 30);

    private static final Color BACKDROP = new Color(0, 0, 0, 115);

    private static final int MIN_WIDTH = 300;

    private static final int MARGIN = 24;

    private final Component owner;

    private final ARXLayer layer;

    private final JLabel titleLabel = new JLabel();

    private JLabel titleIcon;

    private final JPanel titleRow = new JPanel(new BorderLayout(12, 0));

    private final JLabel subtitleLabel = new JLabel();

    private final JPanel header = new JPanel(new BorderLayout(0, 1));

    private final CloseButton closeButton;

    private final JPanel body = new JPanel(new BorderLayout());

    private JComponent bodyContent;

    private final JPanel panel = new JPanel(new BorderLayout(0, 12));

    private final JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));

    private final ARXButton cancelButton = new ARXButton(I.translate("Cancel"), null, ARXButton.Variant.SECONDARY, this::close).pill();

    private final ARXButton confirmButton = new ARXButton(I.translate("OK"), null, ARXButton.Variant.PRIMARY, this::acceptConfirmation)
            .pill();

    private BooleanSupplier confirmation = () -> true;

    private boolean footerInstalled;

    private boolean focusConfirmation;

    private boolean focusCancellation;

    private boolean closable = true;

    private int width = -1;

    private int height = -1;

    /**
     * @param owner the component whose window hosts the dialog
     * @param content the content shown below the title
     */
    public ARXDialog(Component owner, JComponent content) {
        if (owner == null || content == null) {
            throw new IllegalArgumentException("owner and content are required");
        }

        Font base = UIManager.getFont("Label.font");
        titleLabel.setHorizontalAlignment(SwingConstants.LEFT);
        titleLabel.setFont(base == null ? new Font(Font.DIALOG, Font.BOLD, 17) : base.deriveFont(Font.BOLD, base.getSize2D() + 3f));
        titleLabel.setForeground(ThemedColor.of(FOREGROUND_KEY, Color.WHITE));

        closeButton = new CloseButton(this::close);

        titleRow.setOpaque(false);
        titleRow.add(titleLabel, BorderLayout.CENTER);
        titleRow.add(closeButton, BorderLayout.EAST);

        subtitleLabel.setFont(base == null ? new Font(Font.DIALOG, Font.PLAIN, 12)
                : base.deriveFont(Font.PLAIN, base.getSize2D() - 1f));
        subtitleLabel.setForeground(ThemedColor.of(FOREGROUND_KEY, Color.WHITE));

        header.setOpaque(false);
        header.add(titleRow, BorderLayout.NORTH);
        header.add(subtitleLabel, BorderLayout.SOUTH);
        updateHeader();

        body.setOpaque(false);
        bodyContent = content;
        body.add(content, BorderLayout.CENTER);

        panel.setOpaque(false);
        panel.setFocusable(true);
        panel.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        panel.add(header, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);

        this.owner = owner;
        layer = new ARXLayer(owner, panel).layer(JLayeredPane.MODAL_LAYER)
                .bounds(this::bounds)
                .backdrop(BACKDROP)
                .duration(360, 260)
                .easing(ARXLayer.Easing.EASE_OUT_QUART, ARXLayer.Easing.EASE_IN_QUART)
                .enterFrom(-65, 0)
                .exitTo(65, 0)
                .round(12)
                .shadow(ARXLayer.Shadow.LARGE)
                .background(ThemedColor.of(Key.SURFACE, ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK)))
                .dismissOnOutsideClick(false)
                .closeOnEscape(true);
    }

    /** Sets the dialog caption; an empty caption hides the title. */
    public ARXDialog title(String text) {
        titleLabel.setText(text == null ? "" : text);
        updateHeader();
        return this;
    }

    /** Places an icon to the left of the caption on the same header line. */
    public ARXDialog icon(javax.swing.Icon icon) {
        if (titleIcon == null) {
            titleIcon = new JLabel();
            titleIcon.setVerticalAlignment(SwingConstants.CENTER);
            titleRow.add(titleIcon, BorderLayout.WEST);
        }
        titleIcon.setIcon(icon);
        titleIcon.setVisible(icon != null);
        titleRow.revalidate();
        return this;
    }

    /** Sets a second line under the caption; an empty subtitle hides it. */
    public ARXDialog subtitle(String text) {
        subtitleLabel.setText(text == null ? "" : text);
        updateHeader();
        return this;
    }

    /**
     * Sets the dialog size; -1 uses the content's preferred size. A value smaller than what the
     * content needs is treated as a minimum, so the buttons and other children are never clipped.
     */
    public ARXDialog size(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    /** Keeps the content at its natural height instead of stretching it into the body area. */
    public ARXDialog topAligned() {
        body.removeAll();
        body.add(bodyContent, BorderLayout.NORTH);
        body.revalidate();
        return this;
    }

    /** Adjusts the vertical space between the header, body and footer. */
    public ARXDialog gap(int pixels) {
        ((BorderLayout) panel.getLayout()).setVgap(pixels);
        panel.revalidate();
        return this;
    }

    /** Sets separate open and close durations in milliseconds. */
    public ARXDialog duration(int enter, int exit) {
        layer.duration(enter, exit);
        return this;
    }

    /** Sets whether Escape closes the dialog. */
    public ARXDialog closeOnEscape(boolean close) {
        layer.closeOnEscape(close);
        return this;
    }

    /** Sets whether the close button is shown in the top-right corner. */
    public ARXDialog closable(boolean closable) {
        this.closable = closable;
        updateHeader();
        return this;
    }

    /** Sets whether a click on the backdrop closes the dialog; off by default, as for a modal. */
    public ARXDialog dismissOnOutsideClick(boolean dismiss) {
        layer.dismissOnOutsideClick(dismiss);
        return this;
    }

    /** Sets the backdrop colour; {@code null} removes the dimming. */
    public ARXDialog backdrop(Color color) {
        layer.backdrop(color);
        return this;
    }

    /** Focuses the confirm button rather than Cancel when the dialog opens. */
    public ARXDialog focusConfirmation() {
        focusConfirmation = true;
        return this;
    }

    /** Focuses Cancel when the dialog opens, keeping destructive confirmations one step away. */
    public ARXDialog focusCancellation() {
        focusCancellation = true;
        return this;
    }

    /** Opens the dialog. */
    public void show() {
        if (isShowing()) {
            return;
        }
        layer.show();
        // The surface has only just entered the hierarchy. Deferring gives it a chance to become
        // displayable before a focus request, which Swing otherwise silently drops.
        SwingUtilities.invokeLater(() -> {
            if (isShowing()) {
                initialFocus().requestFocusInWindow();
            }
        });
    }

    /**
     * Prefers an interactive control in the content, then a footer button. An explicit
     * {@link #focusConfirmation()} or {@link #focusCancellation()} request still wins over the
     * content.
     */
    private Component initialFocus() {
        if (focusConfirmation && footerInstalled) {
            return confirmButton;
        }
        if (focusCancellation && footerInstalled) {
            return cancelButton.isVisible() ? cancelButton : confirmButton;
        }
        Component content = firstFocusable(body);
        if (content != null) {
            return content;
        }
        if (footerInstalled) {
            return cancelButton.isVisible() ? cancelButton : confirmButton;
        }
        return panel;
    }

    private static Component firstFocusable(Component component) {
        if (!component.isVisible() || !component.isEnabled()) {
            return null;
        }
        if (component.isFocusable() && isControl(component)) {
            return component;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                Component found = firstFocusable(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Every Swing control is a {@link Container}, and labels and panels report focusable by default,
     * so neither {@code Container} nor {@link Component#isFocusable()} alone identifies a control
     * worth focusing. Only interactive widgets count; plain containers are still traversed for them.
     */
    private static boolean isControl(Component component) {
        return component instanceof JTextComponent || component instanceof JComboBox
                || component instanceof AbstractButton || component instanceof JList
                || component instanceof JTable || component instanceof JTree
                || component instanceof JSlider || component instanceof JSpinner;
    }

    /** Closes the dialog with its close animation. */
    public void close() {
        layer.close();
    }

    /** Closes the dialog at once. */
    public void closeImmediately() {
        layer.closeImmediately();
    }

    /** @return true while the dialog is showing */
    public boolean isShowing() {
        return layer.isShowing();
    }

    /** @return the dialog's content component */
    public JComponent content() {
        return layer.content();
    }

    /** Recomputes the dialog size after its content has grown or shrunk. */
    public ARXDialog relayout() {
        layer.relayout();
        return this;
    }

    /**
     * Adds the standard Cancel and OK buttons to the dialog. OK runs the action and then closes the
     * dialog.
     */
    public ARXDialog confirm(Runnable action) {
        return installFooter(true, I.translate("OK"), null, () -> {
            action.run();
            return true;
        });
    }

    /**
     * Adds the standard Cancel button and a confirm button with a custom label. The confirm button
     * runs the action and then closes the dialog.
     */
    public ARXDialog confirm(String label, Icon icon, Runnable action) {
        return installFooter(true, Variable.of(label), icon, () -> {
            action.run();
            return true;
        });
    }

    /**
     * Adds the standard Cancel button and a confirm button which closes the dialog only when the
     * action returns true. Returning false keeps it open, e.g. while an input still needs fixing.
     */
    public ARXDialog confirmIf(String label, Icon icon, BooleanSupplier action) {
        return installFooter(true, Variable.of(label), icon, action);
    }

    /** Paints the confirm button in the given role, e.g. danger for a destructive confirmation. */
    public ARXDialog confirmVariant(ARXButton.Variant variant) {
        confirmButton.variant(variant);
        return this;
    }

    /** Adds a single OK button. OK runs the action and then closes the dialog. */
    public ARXDialog acknowledge(Runnable action) {
        return installFooter(false, I.translate("OK"), null, () -> {
            action.run();
            return true;
        });
    }

    private ARXDialog installFooter(boolean showCancel, Variable<String> label, Icon icon, BooleanSupplier action) {
        confirmation = action;
        confirmButton.setText(label);
        confirmButton.setIcon(icon);
        cancelButton.setVisible(showCancel);
        if (!footerInstalled) {
            footerInstalled = true;
            footer.setOpaque(false);
            panel.setFocusCycleRoot(true);
            enableFooterKeys(cancelButton, KeyEvent.VK_RIGHT, confirmButton);
            enableFooterKeys(confirmButton, KeyEvent.VK_LEFT, cancelButton);
            footer.add(cancelButton);
            footer.add(confirmButton);
            panel.add(footer, BorderLayout.SOUTH);
            panel.revalidate();
        }
        return this;
    }

    private static void enableFooterKeys(ARXButton button, int direction, ARXButton otherButton) {
        button.setFocusable(true);
        var keys = button.getInputMap(JComponent.WHEN_FOCUSED);
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0, true), "activate");
        keys.put(KeyStroke.getKeyStroke(direction, 0), "switchButton");
        button.getActionMap().put("activate", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                button.doClick(0);
            }
        });
        button.getActionMap().put("switchButton", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (otherButton.isVisible()) {
                    otherButton.requestFocusInWindow();
                }
            }
        });
    }

    /** Runs the confirm button's action for an open dialog, closing it if the action succeeds. */
    public void acceptConfirmation() {
        if (isShowing() && footerInstalled && confirmation.getAsBoolean()) {
            close();
        }
    }

    /** The header is only worth its space when it carries a title, a subtitle or a close button. */
    private void updateHeader() {
        boolean hasTitle = titleLabel.getText() != null && !titleLabel.getText().isEmpty();
        boolean hasSubtitle = subtitleLabel.getText() != null && !subtitleLabel.getText().isEmpty();
        titleLabel.setVisible(hasTitle);
        subtitleLabel.setVisible(hasSubtitle);
        closeButton.setVisible(closable);
        header.setVisible(hasTitle || hasSubtitle || closable);
    }

    /**
     * The panel rectangle: centred a little above the middle, and never wider than the window
     * allows.
     */
    private Rectangle bounds() {
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return null;
        }
        JLayeredPane pane = root.getLayeredPane();
        Dimension size = size();
        int w = Math.min(size.width, Math.max(0, pane.getWidth() - 2 * MARGIN));
        int h = Math.min(size.height, Math.max(0, pane.getHeight() - 2 * MARGIN));
        int x = (pane.getWidth() - w) / 2;
        int y = Math.max(0, (pane.getHeight() - h) / 2 - Math.round(pane.getHeight() * 0.04f));
        return new Rectangle(x, y, w, h);
    }

    private Dimension size() {
        Dimension preferred = layer.content().getPreferredSize();
        int resultWidth = Math.max(preferred.width, MIN_WIDTH);
        int resultHeight = preferred.height;
        if (width >= 0) {
            resultWidth = Math.max(resultWidth, width);
        }
        if (height >= 0) {
            resultHeight = Math.max(resultHeight, height);
        }
        return new Dimension(resultWidth, resultHeight);
    }

    /** A round, quiet "×" that only shows a hover plate when the pointer is over it. */
    private static final class CloseButton extends JComponent {

        private static final int DIAMETER = 28;

        private boolean hover;

        private boolean pressed;

        CloseButton(Runnable action) {
            setPreferredSize(new Dimension(DIAMETER, DIAMETER));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(false);
            setForeground(ThemedColor.of(Key.TEXT_MUTED, ThemedColor.of(FOREGROUND_KEY, Color.WHITE, 0.6f)));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hover = false;
                    pressed = false;
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    pressed = true;
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    boolean click = pressed && hover;
                    pressed = false;
                    repaint();
                    if (click) {
                        action.run();
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

                float size = Math.min(getWidth(), getHeight());
                float left = (getWidth() - size) / 2f;
                float top = (getHeight() - size) / 2f;

                if (hover) {
                    g.setColor(ThemedColor.of(FOREGROUND_KEY, Color.WHITE, pressed ? 0.20f : 0.12f));
                    g.fill(new Ellipse2D.Float(left, top, size, size));
                }

                g.setColor(getForeground());
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                float inset = size * 0.35f;
                g.draw(new Line2D.Float(left + inset, top + inset, left + size - inset, top + size - inset));
                g.draw(new Line2D.Float(left + size - inset, top + inset, left + inset, top + size - inset));
            } finally {
                g.dispose();
            }
        }
    }
}
