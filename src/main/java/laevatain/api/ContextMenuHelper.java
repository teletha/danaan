/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.api;

import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

import laevatain.component.ARXContextMenu;

/**
 * Attaches declarative context menus to any Swing component.
 * <p>
 * A menu is created on first use. Definitions are grouped by id, so separate features can add their
 * own entries and remove them again without touching the others. By default a definition is rebuilt
 * whenever the menu opens; pass {@code rebuildable=false} to build it only once.
 * </p>
 *
 * @param <C> the concrete component type returned by every helper
 */
public interface ContextMenuHelper<C extends JComponent> {

    String CONTEXT_MENU = "ARX.contextMenu";

    /** Defines a context menu which is rebuilt every time it opens. */
    default C context(Consumer<ARXContextMenu> builder) {
        return context(this, true, builder);
    }

    /** Defines a context menu with an id which is rebuilt every time it opens. */
    default C context(Object id, Consumer<ARXContextMenu> builder) {
        return context(id, true, builder);
    }

    /** Defines a context menu with the option to build it only once. */
    default C context(boolean rebuildable, Consumer<ARXContextMenu> builder) {
        return context(this, rebuildable, builder);
    }

    /**
     * Defines a context menu with an id and optional rebuild. An existing definition with the same id
     * is replaced, and a separator is inserted between groups.
     */
    default C context(Object id, boolean rebuildable, Consumer<ARXContextMenu> builder) {
        menuSet().add(id, rebuildable, builder);
        return self();
    }

    /** Removes all context menu definitions. */
    default C removeContext() {
        menuSet().clear();
        return self();
    }

    /** Removes the definitions registered under the given id. */
    default C removeContext(Object id) {
        menuSet().remove(id);
        return self();
    }

    /** Shows the context menu at the component's bottom-left corner. */
    default C showContext() {
        JComponent component = (JComponent) this;
        return showContext(0, component.getHeight());
    }

    /** Shows the context menu at a point in the component's coordinates. */
    default C showContext(int x, int y) {
        menuSet().menu().show((JComponent) this, x, y);
        return self();
    }

    /** Shows the context menu at the point of a mouse event. */
    default C showContext(MouseEvent event) {
        return showContext(event.getX(), event.getY());
    }

    /** Hides the context menu. */
    default C hideContext() {
        menuSet().menu().setVisible(false);
        return self();
    }

    /** Shows or hides the context menu. */
    default C toggleContext() {
        return isContextShowing() ? hideContext() : showContext();
    }

    /** Whether the context menu is currently showing. */
    default boolean isContextShowing() {
        return menuSet().menu().isVisible();
    }

    /** Registers callbacks around the menu's visibility. */
    default C hookContext(Runnable beforeShowing, Runnable afterHidden) {
        menuSet().menu().addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                if (beforeShowing != null) {
                    beforeShowing.run();
                }
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                if (afterHidden != null) {
                    afterHidden.run();
                }
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
            }
        });
        return self();
    }

    /** Stops the helper from opening the menu on a native popup trigger. */
    default C disableNativeContextRequest() {
        menuSet().nativeEnabled = false;
        return self();
    }

    /** Restores opening the menu on a native popup trigger. */
    default C enableNativeContextRequest() {
        menuSet().nativeEnabled = true;
        return self();
    }

    private MenuSet menuSet() {
        JComponent component = (JComponent) this;
        MenuSet set = (MenuSet) component.getClientProperty(CONTEXT_MENU);
        if (set == null) {
            set = new MenuSet(component);
            component.putClientProperty(CONTEXT_MENU, set);
        }
        return set;
    }

    @SuppressWarnings("unchecked")
    private C self() {
        return (C) this;
    }

    /** The menu definitions attached to one component. */
    final class MenuSet {

        private final JComponent owner;

        private final Map<Object, Definition> definitions = new LinkedHashMap<>();

        private ARXContextMenu menu;

        private boolean nativeEnabled = true;

        private boolean installed;

        MenuSet(JComponent owner) {
            this.owner = owner;
        }

        void add(Object id, boolean rebuildable, Consumer<ARXContextMenu> builder) {
            definitions.put(id, new Definition(rebuildable, builder));
            menu = null;
            install();
        }

        void remove(Object id) {
            if (definitions.remove(id) != null) {
                menu = null;
            }
        }

        void clear() {
            definitions.clear();
            menu = null;
        }

        public ARXContextMenu menu() {
            if (menu == null) {
                menu = ARXContextMenu.of(this::build);
            }
            return menu;
        }

        private void build(ARXContextMenu target) {
            int group = 0;
            for (Definition definition : definitions.values()) {
                if (group++ > 0) {
                    target.separator();
                }
                definition.build(target);
            }
        }

        private void install() {
            if (installed) {
                return;
            }
            installed = true;
            owner.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    popup(event);
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    popup(event);
                }

                private void popup(MouseEvent event) {
                    if (nativeEnabled && event.isPopupTrigger()) {
                        if (menu != null && menu.isVisible()) {
                            menu.setVisible(false);
                        }
                        menu().show(owner, event.getX(), event.getY());
                        event.consume();
                    }
                }
            });
        }
    }

    /** One contribution to a context menu. */
    final class Definition {

        private final boolean rebuildable;

        private final Consumer<ARXContextMenu> builder;

        private List<Component> fixed;

        Definition(boolean rebuildable, Consumer<ARXContextMenu> builder) {
            this.rebuildable = rebuildable;
            this.builder = builder;
        }

        void build(ARXContextMenu target) {
            if (rebuildable || fixed == null) {
                int before = target.getComponentCount();
                builder.accept(target);
                if (!rebuildable) {
                    fixed = new ArrayList<>();
                    for (int index = before; index < target.getComponentCount(); index++) {
                        fixed.add(target.getComponent(index));
                    }
                }
            } else {
                for (Component component : fixed) {
                    target.add(component);
                }
            }
        }
    }
}
