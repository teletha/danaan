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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.awt.event.FocusEvent;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;

class ARXButtonTest {

    /**
     * <p>
     * Focus alone is not a reason to shout. A toolbar icon or a notice toggle keeps its neutral fill
     * after a click lands on it; only the button which Enter would actually activate - a dialog's
     * default - wears the accent.
     * </p>
     */
    @Test
    void staysNeutralWhileFocusedAndAccentsOnlyTheDefaultAction() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Map<String, Object> previousDefaults = new LinkedHashMap<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                previousDefaults.put("Button.background", UIManager.put("Button.background", Color.GRAY));
                previousDefaults.put("Button.defaultBackground", UIManager.put("Button.defaultBackground", Color.BLUE));
                previousDefaults.put(Theme.Key.BUTTON_PADDING, UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6)));
                for (ARXButton.Variant variant : ARXButton.Variant.values()) {
                    FocusableButton button = new FocusableButton(variant);
                    assertEquals(Color.GRAY, button.getBackground(), variant + " resting fill");

                    // A click lands focus here, and it must not change what the button looks like.
                    button.focused = true;
                    button.fireFocusEvent(FocusEvent.FOCUS_GAINED);
                    assertEquals(Color.GRAY, button.getBackground(), variant + " focused fill");

                    // The client property a root pane sets on its default button, and nothing else does.
                    button.putClientProperty("Button.isDefaultButton", Boolean.TRUE);
                    button.focused = false;
                    button.fireFocusEvent(FocusEvent.FOCUS_LOST);
                    assertEquals(Color.BLUE, button.getBackground(), variant + " default-action fill");

                    // The default action keeps its accent while something else holds the focus.
                    button.focused = true;
                    button.fireFocusEvent(FocusEvent.FOCUS_GAINED);
                    assertEquals(Color.BLUE, button.getBackground(), variant + " default stays accented");

                    button.putClientProperty("Button.isDefaultButton", null);
                    button.focused = false;
                    button.fireFocusEvent(FocusEvent.FOCUS_LOST);
                    assertEquals(Color.GRAY, button.getBackground(), variant + " neutral once no longer default");
                }
            });
        } finally {
            previousDefaults.forEach(UIManager::put);
            UIManager.setLookAndFeel(previousLaf);
        }
    }

    @Test
    void paintsDistinctFillsAfterSwitchingBetweenLightAndDarkSurfaces() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Map<String, Object> previousDefaults = new LinkedHashMap<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                previousDefaults.put(Theme.Key.BUTTON_PADDING, UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6)));
                previousDefaults.put("Button.background", UIManager.put("Button.background", Color.WHITE));
                previousDefaults.put("Button.hoverBackground", UIManager.put("Button.hoverBackground", Color.WHITE));
                previousDefaults.put(Theme.Key.BUTTON_SELECTED_BACKGROUND, UIManager.put(Theme.Key.BUTTON_SELECTED_BACKGROUND, Color.BLUE));

                JPanel surface = new JPanel();
                JPanel layout = new JPanel();
                layout.setOpaque(false);
                surface.add(layout);
                ARXButton button = new ARXButton("Action", null, ARXButton.Variant.SECONDARY, () -> {});
                surface.setBackground(Color.WHITE);
                layout.add(button);
                button.setSize(100, 32);
                assertTrue(paintedFill(button).getRed() <= 215, "A white theme button needs a darker fill");

                FlatDarkLaf.setup();
                Color darkSurface = new Color(32, 32, 32);
                surface.setBackground(darkSurface);
                UIManager.put("Button.background", darkSurface);
                UIManager.put("Button.hoverBackground", darkSurface);
                SwingUtilities.updateComponentTreeUI(surface);
                Color resting = paintedFill(button);
                assertTrue(resting.getRed() >= 55, "A dark theme button needs a lighter fill");

                button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_ENTERED, 0, 0, 8, 16, 0, false));
                assertNotEquals(resting, paintedFill(button));
                button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_EXITED, 0, 0, 8, 16, 0, false));
                assertEquals(resting, paintedFill(button));

                button.setSelected(true);
                assertEquals(Color.BLUE, paintedFill(button));
            });
        } finally {
            previousDefaults.forEach(UIManager::put);
            UIManager.setLookAndFeel(previousLaf);
        }
    }

    @Test
    void stylesSafelyWhenTheThemeButtonPaddingIsMissing() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Object previousPadding = UIManager.get(Theme.Key.BUTTON_PADDING);
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                UIManager.put(Theme.Key.BUTTON_PADDING, null);
                ARXButton button = new ARXButton("Fallback", null, ARXButton.Variant.SECONDARY, () -> {});
                JPanel host = new JPanel();
                host.add(button);
                host.remove(button);

                assertTrue(button.getBorder() != null);
                assertTrue(button.getBorder().getBorderInsets(button).top > 0);
            });
        } finally {
            UIManager.put(Theme.Key.BUTTON_PADDING, previousPadding);
            UIManager.setLookAndFeel(previousLaf);
        }
    }

    private static Color paintedFill(ARXButton button) {
        BufferedImage image = new BufferedImage(button.getWidth(), button.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            button.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return new Color(image.getRGB(8, button.getHeight() / 2));
    }

    private static final class FocusableButton extends ARXButton {
        private boolean focused;

        private FocusableButton(Variant variant) {
            super("Action", null, variant, () -> {});
        }

        @Override
        public boolean isFocusOwner() {
            return focused;
        }

        private void fireFocusEvent(int id) {
            FocusEvent event = new FocusEvent(this, id);
            for (var listener : getFocusListeners()) {
                if (id == FocusEvent.FOCUS_GAINED) {
                    listener.focusGained(event);
                } else {
                    listener.focusLost(event);
                }
            }
        }
    }
}
