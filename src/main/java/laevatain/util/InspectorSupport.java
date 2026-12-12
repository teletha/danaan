/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.util;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;
import java.util.regex.Pattern;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JMenuBar;
import javax.swing.JToolBar;
import javax.swing.RootPaneContainer;
import javax.swing.border.Border;
import javax.swing.text.JTextComponent;
import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.extras.FlatInspector;
import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.extras.FlatInspector.InfoProvider;
import com.formdev.flatlaf.extras.FlatInspector.InfoRows;

/**
 * Records where a component was declared so FlatInspector can show it while hovering the UI. Call
 * {@link #register(Object)} at the end of a constructor which owns component fields; the helper
 * walks the fields of the owner and labels each component with {@code DeclaringClass#fieldName}.
 * <p>
 * While the UI inspector is active, pressing {@code D} dumps the hovered component: first the
 * definition as {@code identifier  at pkg.Class.method(File.java:line)}, which Eclipse's console
 * turns into a clickable link, then the same properties the inspector tooltip shows. The key
 * listener is installed once with the info provider and needs no change to FlatInspector itself.
 * </p>
 */
public final class InspectorSupport {
    /** Key used to print the definition; Ctrl/Shift/Alt are reserved by FlatInspector. */
    private static final int PRINT_KEY = KeyEvent.VK_D;
    private static final int KEY_MODIFIERS_MASK = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK
            | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;

    private static final Map<Component, Definition> DEFINITIONS = Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Map<String, String> SOURCE_CACHE = Collections.synchronizedMap(new java.util.HashMap<>());
    private static volatile InfoProvider provider;
    private static volatile java.lang.ref.WeakReference<Component> hovered = new java.lang.ref.WeakReference<>(null);

    private InspectorSupport() {
    }

    /**
     * Registers the component fields of the given owner and, when the owner is itself a component,
     * the place where the owner was created.
     *
     * @param owner the object whose fields hold components; null is ignored
     */
    public static void register(Object owner) {
        if (owner == null) {
            return;
        }
        install();
        for (Class<?> type = owner.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !Component.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(owner);
                    if (value instanceof Component component) {
                        DEFINITIONS.put(component,
                                new Definition(type.getSimpleName() + "#" + field.getName(), type.getName(),
                                        field.getName(), null, 0, "<init>"));
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // A field we cannot read simply gets no inspection label.
                }
            }
        }
        if (owner instanceof Component component) {
            StackTraceElement[] trace = new Throwable().getStackTrace();
            if (trace.length > 1) {
                StackTraceElement caller = trace[1];
                DEFINITIONS.put(component, new Definition(
                        caller.getFileName() + ":" + caller.getLineNumber(), owner.getClass().getName(), null,
                        caller.getFileName(), caller.getLineNumber(), caller.getMethodName()));
            }
        }
    }

    /**
     * Returns the definition label registered for a component.
     *
     * @param component the hovered component
     * @return the label, or null when nothing was registered
     */
    public static String definitionOf(Component component) {
        Definition definition = component == null ? null : DEFINITIONS.get(component);
        return definition == null ? null : definition.label;
    }

    /** Installs the single info provider and the print-key listener on first use. */
    private static void install() {
        if (provider != null) {
            return;
        }
        synchronized (InspectorSupport.class) {
            if (provider == null) {
                InfoProvider created = (component, rows) -> addRow(component, rows);
                FlatInspector.addInfoProvider(created);
                provider = created;
                Toolkit.getDefaultToolkit().addAWTEventListener(printKeyListener(), AWTEvent.KEY_EVENT_MASK);
            }
        }
    }

    private static void addRow(Component component, InfoRows rows) {
        hovered = new java.lang.ref.WeakReference<>(component);
        String definition = definitionOf(component);
        if (definition != null) {
            rows.add("Defined at", definition);
        }
    }

    /** Prints the hovered component's definition when D is pressed and the inspector is active. */
    private static AWTEventListener printKeyListener() {
        return event -> {
            if (!(event instanceof KeyEvent key) || key.getID() != KeyEvent.KEY_RELEASED
                    || key.getKeyCode() != PRINT_KEY || (key.getModifiersEx() & KEY_MODIFIERS_MASK) != 0
                    || !inspectorActive()) {
                return;
            }
            if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof JTextComponent) {
                return;
            }
            Component last = hovered.get();
            Component target = last != null && DEFINITIONS.containsKey(last) ? last
                    : KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            Definition definition = DEFINITIONS.get(target);
            if (definition != null) {
                dump(target, definition);
            }
        };
    }

    /** Prints the definition link followed by the properties FlatInspector shows in its tooltip. */
    private static void dump(Component component, Definition definition) {
        // The trailing "at ..." still matches Eclipse's stack trace link pattern.
        System.out.println(definition.label + "  " + definition.consoleLink());
        if (component == null) {
            return;
        }
        row("Class", component.getClass());
        row("Size", component.getWidth() + ", " + component.getHeight() + " @ " + component.getX() + ", " + component.getY());
        if (component instanceof Container container) {
            row("Insets", container.getInsets());
        }
        Insets margin = null;
        if (component instanceof AbstractButton button) {
            margin = button.getMargin();
        } else if (component instanceof JTextComponent text) {
            margin = text.getMargin();
        } else if (component instanceof JMenuBar bar) {
            margin = bar.getMargin();
        } else if (component instanceof JToolBar bar) {
            margin = bar.getMargin();
        }
        if (margin != null) {
            row("Margin", margin);
        }
        row("Pref size", component.getPreferredSize());
        row("Min size", component.getMinimumSize());
        row("Max size", component.getMaximumSize());
        if (component instanceof JComponent pane) {
            Border border = pane.getBorder();
            if (border != null) {
                row("Border", border);
            }
        }
        row("Background", value(component.getBackground()) + (component.isBackgroundSet() ? "" : "  NOT SET"));
        row("Foreground", value(component.getForeground()) + (component.isForegroundSet() ? "" : "  NOT SET"));
        row("Font", value(component.getFont()) + (component.isFontSet() ? "" : "  NOT SET"));
        if (component instanceof JComponent pane) {
            Object ui = pane.getUI();
            row("UI", ui == null ? "null" : ui.getClass());
        }
        if (component instanceof Container container) {
            LayoutManager layout = container.getLayout();
            if (layout != null) {
                row("Layout", layout.getClass());
            }
        }
        row("Enabled", component.isEnabled());
        row("Opaque", component.isOpaque()
                + (component instanceof JComponent pane && FlatUIUtils.hasOpaqueBeenExplicitlySet(pane) ? " EXPLICIT" : ""));
        if (component instanceof AbstractButton button) {
            row("ContentAreaFilled", button.isContentAreaFilled());
        }
        row("Focusable", component.isFocusable());
        row("Left-to-right", component.getComponentOrientation().isLeftToRight());
        row("Parent", component.getParent() == null ? "null" : component.getParent().getClass());
        if (component instanceof JComponent pane) {
            Object style = pane.getClientProperty(FlatClientProperties.STYLE);
            if (style != null) {
                row("FlatLaf Style", style);
            }
        }
    }

    private static void row(String key, Object value) {
        System.out.println("\t" + key + ": " + value(value));
    }

    private static String value(Object value) {
        if (value instanceof Color color) {
            return String.format("#%06x", color.getRGB() & 0xffffff)
                    + (color.getAlpha() == 255 ? "" : String.format(" (%d%% alpha)", color.getAlpha() * 100 / 255));
        }
        if (value instanceof Font font) {
            return font.getFamily() + " " + font.getSize() + " " + font.getStyle();
        }
        return String.valueOf(value);
    }

    /** The inspector keeps its glass pane visible while enabled, which is our activation check. */
    private static boolean inspectorActive() {
        Window window = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        if (!(window instanceof RootPaneContainer container)) {
            return false;
        }
        Component glassPane = container.getRootPane().getGlassPane();
        return glassPane instanceof JComponent pane && pane.isVisible();
    }

    /** A stable definition of one component, with a lazily resolved source link. */
    private static final class Definition {
        final String label;
        final String className;
        final String fieldName;
        final String fileName;
        final int line;
        final String methodName;

        Definition(String label, String className, String fieldName, String fileName, int line, String methodName) {
            this.label = label;
            this.className = className;
            this.fieldName = fieldName;
            this.fileName = fileName;
            this.line = line;
            this.methodName = methodName;
        }

        /** Eclipse links a Java stack trace row, so print the definition in exactly that shape. */
        String consoleLink() {
            String simpleFile = fileName != null ? fileName
                    : className.substring(className.lastIndexOf('.') + 1) + ".java";
            int sourceLine = line > 0 ? line : findFieldLine(sourcePath());
            return "at " + className + "." + (methodName == null ? "<init>" : methodName)
                    + "(" + simpleFile + ":" + Math.max(1, sourceLine) + ")";
        }

        private String sourcePath() {
            String relative = className.replace('.', '/') + ".java";
            for (String root : new String[] {"src/main/java", "src/test/java"}) {
                File candidate = new File(root, relative);
                if (candidate.isFile()) {
                    return candidate.getAbsolutePath();
                }
            }
            String cached = SOURCE_CACHE.get(relative);
            return cached != null ? cached : (fileName == null ? relative : fileName);
        }

        private int findFieldLine(String path) {
            if (fieldName == null) {
                return 1;
            }
            String cached = SOURCE_CACHE.get(path);
            if (cached == null) {
                try {
                    cached = String.join("\n", Files.readAllLines(new File(path).toPath()));
                } catch (Exception ignored) {
                    cached = "";
                }
                SOURCE_CACHE.put(path, cached);
            }
            Pattern pattern = Pattern.compile("\\b" + Pattern.quote(fieldName) + "\\b");
            String[] lines = cached.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (pattern.matcher(lines[i]).find() && (lines[i].contains("=") || lines[i].contains(";"))) {
                    return i + 1;
                }
            }
            return 1;
        }
    }
}
