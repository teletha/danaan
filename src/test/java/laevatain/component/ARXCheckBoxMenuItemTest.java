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

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.Icon;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import kiss.Variable;

class ARXCheckBoxMenuItemTest {

    @Test
    void constructorsAndLiveCaptionFollowSelectionAndBinding() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Icon icon = new FixedIcon(12, 12);
            Variable<String> caption = Variable.of("Word wrap");
            ARXCheckBoxMenuItem live = new ARXCheckBoxMenuItem(caption, true);
            assertEquals("Word wrap", live.getText());
            assertTrue(live.isSelected());
            caption.set("折り返し");
            assertEquals("折り返し", live.getText());

            assertSame(live, live.selected(false));
            assertFalse(live.isSelected());
            assertSame(live, live.selected(true));
            assertTrue(live.isSelected());

            ARXCheckBoxMenuItem withIcon = new ARXCheckBoxMenuItem(Variable.of("Icon"), icon, false);
            assertSame(icon, withIcon.getIcon());
            assertEquals("Icon", withIcon.getText());
            assertFalse(withIcon.isSelected());

            ARXCheckBoxMenuItem plain = new ARXCheckBoxMenuItem("Plain", icon, true);
            assertSame(icon, plain.getIcon());
            assertTrue(plain.isSelected());
            Variable<String> next = Variable.of("Next");
            assertSame(plain, plain.bindText(next));
            next.set("Updated");
            assertEquals("Updated", plain.getText());
            plain.bindText(null);
            assertNull(plain.getText());
            next.set("Ignored");
            assertNull(plain.getText());
        });
    }

    @Test
    void trailingCheckReservesSpaceAndPaintsOnlyWhileSelected() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var previousLaf = UIManager.getLookAndFeel();
            Map<String, Object> previousDefaults = new LinkedHashMap<>();
            try {
                FlatLightLaf.setup();
                CountingIcon check = new CountingIcon(12, 12, Color.MAGENTA);
                ARXCheckBoxMenuItem plain = new ARXCheckBoxMenuItem("Item", null, false);
                plain.setIconTextGap(5);
                Insets base = plain.getInsets();
                int baseTop = base.top;
                int baseRight = base.right;
                int baseBottom = base.bottom;
                int baseLeft = base.left;

                ARXCheckBoxMenuItem marked = new ARXCheckBoxMenuItem("Item", null, check, false);
                marked.setIconTextGap(5);
                Insets reserved = marked.getInsets();
                assertEquals(baseTop, reserved.top);
                assertEquals(baseBottom, reserved.bottom);
                assertEquals(baseLeft, reserved.left);
                assertEquals(baseRight + check.getIconWidth() + 5, reserved.right);
                assertEquals(reserved, marked.getInsets(new Insets(0, 0, 0, 0)));

                marked.setSize(180, 28);
                marked.setSelected(true);
                BufferedImage selectedImage = paint(marked);
                assertEquals(check.getIconWidth() * check.getIconHeight(),
                        countMagenta(selectedImage, marked.getWidth(), marked.getHeight()));
                assertEquals(1, check.paints);
                assertTrue(firstMagentaX(selectedImage, marked.getWidth(), marked.getHeight()) > marked
                        .getWidth() / 2, "the trailing check sits at the right edge");

                marked.setSelected(false);
                BufferedImage unselectedImage = paint(marked);
                assertEquals(0, countMagenta(unselectedImage, marked.getWidth(), marked.getHeight()));
                assertEquals(1, check.paints);
            } finally {
                previousDefaults.forEach(UIManager::put);
                try {
                    if (previousLaf != null) {
                        UIManager.setLookAndFeel(previousLaf);
                    }
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }
        });
    }

    private static BufferedImage paint(ARXCheckBoxMenuItem item) {
        BufferedImage image = new BufferedImage(item.getWidth(), item.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            item.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static int countMagenta(BufferedImage image, int width, int height) {
        int target = Color.MAGENTA.getRGB();
        int count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (image.getRGB(x, y) == target) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int firstMagentaX(BufferedImage image, int width, int height) {
        int target = Color.MAGENTA.getRGB();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if (image.getRGB(x, y) == target) {
                    return x;
                }
            }
        }
        return -1;
    }

    private static class FixedIcon implements Icon {

        private final int width;

        private final int height;

        FixedIcon(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
        }

        @Override
        public int getIconWidth() {
            return width;
        }

        @Override
        public int getIconHeight() {
            return height;
        }
    }

    private static final class CountingIcon extends FixedIcon {

        private final Color color;

        private int paints;

        CountingIcon(int width, int height, Color color) {
            super(width, height);
            this.color = color;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            paints++;
            Color previous = graphics.getColor();
            graphics.setColor(color);
            graphics.fillRect(x, y, getIconWidth(), getIconHeight());
            graphics.setColor(previous);
        }
    }
}
