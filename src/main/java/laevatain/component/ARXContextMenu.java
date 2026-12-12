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
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRootPane;
import javax.swing.JSeparator;
import javax.swing.MenuElement;
import javax.swing.Popup;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

import com.formdev.flatlaf.ui.FlatPopupMenuUI;
import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import kiss.Disposable;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.preference.Icons;
import laevatain.preference.Theme;

/**
 * A Swing context menu displayed through {@link ARXPopup}, with a declarative builder API.
 * <p>
 * Every item is declared with its own statement and configured fluently, so a menu reads like a
 * list of entries rather than one long chain. Submenus are rebuilt when opened by default; pass
 * {@code rebuildable=false} to keep the first build.
 * </p>
 */
public final class ARXContextMenu extends JPopupMenu {

    private static final int MINIMUM_WIDTH = 280;

    private final List<Entry<?>> entries = new ArrayList<>();

    private Consumer<ARXContextMenu> builder;

    private boolean rebuildable = true;

    private boolean built;

    private boolean preparedForOpening;

    public ARXContextMenu() {
        addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                if (!preparedForOpening) {
                    rebuild();
                }
                preparedForOpening = false;
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
            }
        });
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        size.width = Math.max(size.width, UIScale.scale(MINIMUM_WIDTH));
        return size;
    }

    /** Creates a menu from a builder which runs again whenever the menu opens. */
    public static ARXContextMenu of(Consumer<ARXContextMenu> builder) {
        return new ARXContextMenu().define(builder);
    }

    /** Creates a menu, optionally building its entries only once. */
    public static ARXContextMenu of(boolean rebuildable, Consumer<ARXContextMenu> builder) {
        return new ARXContextMenu().define(rebuildable, builder);
    }

    /** Sets the builder; entries are recreated on every opening by default. */
    public ARXContextMenu define(Consumer<ARXContextMenu> builder) {
        return define(true, builder);
    }

    /** Sets the builder and whether it should run again on every opening. */
    public ARXContextMenu define(boolean rebuildable, Consumer<ARXContextMenu> builder) {
        this.builder = builder;
        this.rebuildable = rebuildable;
        built = false;
        preparedForOpening = false;
        return this;
    }

    /** Declares a plain item. */
    public MenuEntry menu(Object text) {
        return register(new MenuEntry(new ARXMenuItem(resolve(text)))).text(text);
    }

    /** Declares a plain item with an icon. */
    public MenuEntry menu(Object text, Icon icon) {
        return menu(text).icon(icon);
    }

    /** Declares a submenu, rebuilt on every opening. */
    public ARXContextMenu menu(Object text, Consumer<ARXContextMenu> sub) {
        return menu(text, true, sub);
    }

    /** Declares a submenu with an icon, rebuilt on every opening. */
    public ARXContextMenu menu(Object text, Icon icon, Consumer<ARXContextMenu> sub) {
        return menu(text, icon, true, sub);
    }

    /** Declares a submenu, optionally built only once. */
    public ARXContextMenu menu(Object text, boolean rebuildable, Consumer<ARXContextMenu> sub) {
        return menu(text, null, rebuildable, sub);
    }

    /** Declares a submenu with an icon, optionally built only once. */
    public ARXContextMenu menu(Object text, Icon icon, boolean rebuildable, Consumer<ARXContextMenu> sub) {
        register(new MenuEntry(createSubMenu(text, rebuildable, sub))).text(text).icon(icon);
        return this;
    }

    /** Declares a checkable item. */
    public CheckEntry check(Object text) {
        ARXCheckBoxMenuItem item = new ARXCheckBoxMenuItem(resolve(text), null, Icons.check(14, Theme.ACCENT), false);
        return register(new CheckEntry(item)).text(text);
    }

    /** Declares a checkable item with an icon. */
    public CheckEntry check(Object text, Icon icon) {
        return check(text).icon(icon);
    }

    /** Declares a radio item. */
    public RadioEntry radio(Object text) {
        return register(new RadioEntry(new ARXRadioButtonMenuItem(resolve(text)))).text(text);
    }

    /** Declares a radio item with an icon. */
    public RadioEntry radio(Object text, Icon icon) {
        return radio(text).icon(icon);
    }

    /** Adds a separator. */
    public ARXContextMenu separator() {
        add(new JSeparator());
        return this;
    }

    private JMenu createSubMenu(Object text, boolean rebuildable, Consumer<ARXContextMenu> sub) {
        ARXContextMenu popup = of(rebuildable, sub);
        // Build once now, like Viewtify does, so the submenu already has items before it opens.
        popup.rebuild();
        JMenu menu = new JMenu(resolve(text)) {
            @Override
            public JPopupMenu getPopupMenu() {
                return popup;
            }

            @Override
            public MenuElement[] getSubElements() {
                return new MenuElement[] {popup};
            }

            @Override
            public void menuSelectionChanged(boolean included) {
                super.menuSelectionChanged(included);
                if (!included) {
                    popup.preparedForOpening = false;
                }
            }

            @Override
            public boolean isPopupMenuVisible() {
                return popup.isVisible();
            }

            @Override
            public void setPopupMenuVisible(boolean visible) {
                if (visible == isPopupMenuVisible()) {
                    return;
                }
                if (visible) {
                    if (!isEnabled() || !isShowing()) {
                        return;
                    }
                    Point origin = getPopupMenuOrigin();
                    popup.show(this, origin.x, origin.y);
                } else {
                    popup.setVisible(false);
                }
            }
        };
        // Swing's selection path can open the popup before show() has set its invoker.
        popup.setInvoker(menu);
        return menu;
    }

    @Override
    public MenuElement[] getSubElements() {
        if (!isVisible() && !preparedForOpening && getInvoker() instanceof JMenu menu && menu.isSelected()) {
            // Swing chooses the first keyboard target before it makes the submenu visible.
            rebuild();
            preparedForOpening = true;
        }
        return super.getSubElements();
    }

    private <E extends Entry<?>> E register(E entry) {
        entries.add(entry);
        add(entry.item());
        return entry;
    }

    private static String resolve(Object text) {
        if (text instanceof Variable<?> variable) {
            return String.valueOf(variable.get());
        }
        return String.valueOf(text);
    }

    private void rebuild() {
        if (builder == null || (built && !rebuildable)) {
            return;
        }
        for (Entry<?> entry : entries) {
            entry.dispose();
        }
        entries.clear();
        removeAll();
        builder.accept(this);
        built = true;
    }

    /** Base of the per-item fluent configuration. */
    public static class Entry<E extends Entry<E>> {

        private final JMenuItem item;

        private Disposable textBinding;

        Entry(JMenuItem item) {
            this.item = item;
        }

        JMenuItem item() {
            return item;
        }

        @SuppressWarnings("unchecked")
        protected E self() {
            return (E) this;
        }

        /** Sets the caption, following a {@link Variable} when one is given. */
        public E text(Object text) {
            if (text instanceof Variable<?> variable) {
                @SuppressWarnings("unchecked")
                Variable<String> live = (Variable<String>) variable;
                textBinding = ARXTextBinding.onEDT(live, item::setText);
            } else {
                item.setText(resolve(text));
            }
            return self();
        }

        /** Sets the leading icon. */
        public E icon(Icon icon) {
            item.setIcon(icon);
            return self();
        }

        /** Displays the shortcut in a separate column without registering a key binding. */
        public E shortcut(String text) {
            Border border = item.getBorder();
            if (border instanceof ShortcutBorder shortcut) {
                border = shortcut.base;
            }
            boolean present = text != null && !text.isBlank();
            item.setBorder(present ? new ShortcutBorder(border, text) : border);
            if (present) {
                item.setBorderPainted(true);
            }
            item.getAccessibleContext().setAccessibleDescription(present ? text : null);
            return self();
        }

        /** Registers the action. */
        public E action(Runnable action) {
            item.addActionListener(event -> action.run());
            return self();
        }

        /** Disables the item when the condition holds at build time. */
        public E disableWhen(boolean disabled) {
            item.setEnabled(!disabled);
            return self();
        }

        /** Disables the item when the condition holds at build time. */
        public E disableWhen(BooleanSupplier condition) {
            return disableWhen(condition.getAsBoolean());
        }

        /** Hides the item when the condition holds at build time. */
        public E visibleWhen(boolean visible) {
            item.setVisible(visible);
            return self();
        }

        /** Hides the item when the condition holds at build time. */
        public E visibleWhen(BooleanSupplier condition) {
            return visibleWhen(condition.getAsBoolean());
        }

        /** Sets the tooltip. */
        public E tooltip(Object text) {
            item.setToolTipText(resolve(text));
            return self();
        }

        void dispose() {
            if (textBinding != null) {
                textBinding.dispose();
                textBinding = null;
            }
        }
    }

    /** Configuration of a plain item. */
    public static final class MenuEntry extends Entry<MenuEntry> {

        MenuEntry(JMenuItem item) {
            super(item);
        }
    }

    /** Configuration of a checkable item. */
    public static final class CheckEntry extends Entry<CheckEntry> {

        private final ARXCheckBoxMenuItem item;

        private Disposable valueBinding;

        CheckEntry(ARXCheckBoxMenuItem item) {
            super(item);
            this.item = item;
        }

        /** Sets the checked state. */
        public CheckEntry selected(boolean selected) {
            item.setSelected(selected);
            return this;
        }

        /** Sets the checked state from the current value. */
        public CheckEntry selected(BooleanSupplier selected) {
            return selected(selected.getAsBoolean());
        }

        /** Keeps the checked state in sync with a variable. */
        public CheckEntry value(Variable<Boolean> value) {
            valueBinding = ARXTextBinding.onChange(value, this::selected);
            return this;
        }

        /** Registers an action which receives the new checked state. */
        public CheckEntry action(java.util.function.Consumer<Boolean> action) {
            item.addActionListener(event -> action.accept(item.isSelected()));
            return this;
        }

        @Override
        void dispose() {
            super.dispose();
            if (valueBinding != null) {
                valueBinding.dispose();
                valueBinding = null;
            }
        }
    }

    /** Configuration of a radio item. */
    public static final class RadioEntry extends Entry<RadioEntry> {

        private final ARXRadioButtonMenuItem item;

        RadioEntry(ARXRadioButtonMenuItem item) {
            super(item);
            this.item = item;
        }

        /** Sets the selected state. */
        public RadioEntry selected(boolean selected) {
            item.setSelected(selected);
            return this;
        }

        /** Sets the selected state from the current value. */
        public RadioEntry selected(BooleanSupplier selected) {
            return selected(selected.getAsBoolean());
        }
    }

    /** Reserves trailing room in the native menu item layout and paints the shortcut there. */
    private static final class ShortcutBorder extends AbstractBorder {

        private static final int GAP = 28;

        private static final int RIGHT_PADDING = 8;

        private final Border base;

        private final String text;

        ShortcutBorder(Border base, String text) {
            this.base = base;
            this.text = text;
        }

        private Insets baseInsets(Component component) {
            return base == null ? new Insets(0, 0, 0, 0) : base.getBorderInsets(component);
        }

        @Override
        public Insets getBorderInsets(Component component, Insets insets) {
            Insets margin = baseInsets(component);
            int captionWidth = component.getFontMetrics(component.getFont()).stringWidth(text);
            insets.set(margin.top, margin.left, margin.bottom,
                    margin.right + UIScale.scale(GAP + RIGHT_PADDING) + captionWidth);
            return insets;
        }

        @Override
        public void paintBorder(Component component, Graphics graphics, int x, int y, int width, int height) {
            if (base != null) {
                base.paintBorder(component, graphics, x, y, width, height);
            }
            JMenuItem item = (JMenuItem) component;
            Insets margin = baseInsets(item);
            Graphics g = graphics.create();
            g.setFont(item.getFont());
            FontMetrics metrics = g.getFontMetrics();
            Color disabled = UIManager.getColor("MenuItem.disabledForeground");
            g.setColor(item.isEnabled() && item.isArmed() ? Theme.TEXT
                    : !item.isEnabled() && disabled != null ? disabled : Theme.MUTED);
            int right = x + width - margin.right - UIScale.scale(RIGHT_PADDING);
            int baseline = y + margin.top + (height - margin.top - margin.bottom - metrics.getHeight()) / 2 + metrics.getAscent();
            FlatUIUtils.drawString(item, g, text, right - metrics.stringWidth(text), baseline);
            g.dispose();
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (getUI() instanceof FlatPopupMenuUI) {
            setUI(new LayerMenuUI());
        }
    }

    private static final class LayerMenuUI extends FlatPopupMenuUI {

        private static final String CLOSING_POPUP = "ARXContextMenu.closingPopup";

        @Override
        public Popup getPopup(JPopupMenu menu, int x, int y) {
            Component owner = menu.getInvoker();
            JRootPane root = owner == null ? null : SwingUtilities.getRootPane(owner);
            if (root == null || !owner.isShowing()) {
                return super.getPopup(menu, x, y);
            }
            if (menu.getClientProperty(CLOSING_POPUP) instanceof WeakReference<?> closing && closing.get() instanceof ARXPopup previous) {
                previous.closeImmediately();
            }
            menu.putClientProperty(CLOSING_POPUP, null);
            for (Component child : menu.getComponents()) {
                if (child instanceof JMenu submenu) {
                    JPopupMenu childPopup = submenu.getPopupMenu();
                    if (!(childPopup.getUI() instanceof LayerMenuUI)) {
                        childPopup.setUI(new LayerMenuUI());
                    }
                }
            }

            int depth = 0;
            for (Component ancestor = owner; ancestor instanceof JMenu;) {
                if (!(ancestor.getParent() instanceof JPopupMenu parent)) {
                    break;
                }
                depth++;
                ancestor = parent.getInvoker();
            }
            Point position = new Point(x, y);
            SwingUtilities.convertPointFromScreen(position, owner);
            if (depth > 0) {
                var pane = root.getLayeredPane();
                Point inPane = SwingUtilities.convertPoint(owner, position, pane);
                int width = menu.getPreferredSize().width;
                if (inPane.x + width > pane.getWidth()) {
                    position.x = -width;
                }
            }

            JPanel holder = new JPanel(new BorderLayout());
            ARXPopup popup = new ARXPopup(owner, () -> holder).hostMenu(depth)
                    .border(12, ARXPopup.Shadow.SMALL)
                    .backgroundOpacity(0.9f)
                    .duration(280, 140)
                    .animation(ARXPopup.Animation.HORIZONTAL)
                    .animateDistance(20, 0);
            return new Popup() {
                private boolean opaque;

                private Border border;

                @Override
                public void show() {
                    opaque = menu.isOpaque();
                    border = menu.getBorder();
                    Insets insets = menu.getInsets();
                    menu.setOpaque(false);
                    menu.setBorder(BorderFactory.createEmptyBorder(insets.top, 0, insets.bottom, 0));
                    holder.add(menu);
                    popup.showAt(position.x, position.y);
                    holder.doLayout();
                    menu.doLayout();
                }

                @Override
                public void hide() {
                    BufferedImage frame = null;
                    if (popup.isShowing() && menu.getWidth() > 0 && menu.getHeight() > 0) {
                        frame = new BufferedImage(menu.getWidth(), menu.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        var graphics = frame.createGraphics();
                        try {
                            menu.printAll(graphics);
                        } finally {
                            graphics.dispose();
                        }
                    }
                    holder.remove(menu);
                    menu.setOpaque(opaque);
                    menu.setBorder(border);
                    if (frame == null) {
                        popup.closeImmediately();
                        return;
                    }
                    // Swing releases the live menu immediately; animate a non-interactive copy.
                    holder.add(new JLabel(new ImageIcon(frame)));
                    holder.doLayout();
                    menu.putClientProperty(CLOSING_POPUP, new WeakReference<>(popup));
                    popup.close();
                }
            };
        }
    }
}
