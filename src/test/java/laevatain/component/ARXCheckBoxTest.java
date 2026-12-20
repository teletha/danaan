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
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.ItemEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import kiss.Variable;

class ARXCheckBoxTest {

    @Test
    void liveCaptionFollowsUpdatesRebindsAndClearsWhileKeepingSelection() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Enabled");
            ARXCheckBox box = new ARXCheckBox(caption, true);
            assertTrue(box.isSelected());
            assertEquals("Enabled", box.getText());

            caption.set("Disabled");
            assertEquals("Disabled", box.getText());

            Variable<String> replacement = Variable.of("Replacement");
            assertSame(box, box.bindText(replacement));
            assertEquals("Replacement", box.getText());
            caption.set("Ignored");
            assertEquals("Replacement", box.getText());

            replacement.set("Updated");
            assertEquals("Updated", box.getText());

            assertSame(box, box.bindText(null));
            assertNull(box.getText());
            replacement.set("Ignored too");
            assertNull(box.getText());
            assertTrue(box.isSelected());
        });
    }

    @Test
    void setSelectedNotifiesItemAndChangeListenersWithoutActionWhileDoClickFiresTheAction() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXCheckBox box = new ARXCheckBox("Option", false);
            List<Integer> itemEvents = new ArrayList<>();
            List<String> actions = new ArrayList<>();
            List<ActionEvent> actionEvents = new ArrayList<>();
            int[] changes = {0};
            box.addItemListener(event -> itemEvents.add(event.getStateChange()));
            box.addChangeListener(event -> changes[0]++);
            assertSame(box, box.onAction(() -> actions.add("run")).onAction(actionEvents::add));

            box.setSelected(true);
            assertTrue(box.isSelected());
            assertEquals(List.of(ItemEvent.SELECTED), itemEvents);
            assertEquals(1, changes[0]);
            assertTrue(actions.isEmpty());
            assertTrue(actionEvents.isEmpty());

            box.setSelected(true);
            assertEquals(1, itemEvents.size());
            assertEquals(1, changes[0]);
            assertTrue(actions.isEmpty());

            box.doClick();
            assertFalse(box.isSelected());
            assertEquals(List.of(ItemEvent.SELECTED, ItemEvent.DESELECTED), itemEvents);
            assertEquals(List.of("run"), actions);
            assertEquals(1, actionEvents.size());
            assertSame(box, actionEvents.get(0).getSource());
            assertEquals("Option", actionEvents.get(0).getActionCommand());
            assertTrue(changes[0] > 1, "pressing and releasing the model should fire change events");
        });
    }

    @Test
    void themedUiIsUsedAndPaintsSelectedStateDifferently() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Map<String, Object> previousDefaults = new LinkedHashMap<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                previousDefaults.put("CheckBoxUI",
                        UIManager.put("CheckBoxUI", ARXCheckBoxUI.class.getName()));

                ARXCheckBox box = new ARXCheckBox("Choice", false);
                assertTrue(box.getUI() instanceof ARXCheckBoxUI);
                box.setOpaque(true);
                box.setBackground(Color.WHITE);
                box.setForeground(Color.BLACK);
                box.setSize(120, 30);

                box.setSelected(false);
                BufferedImage unselected = paint(box, Color.WHITE.getRGB());
                box.setSelected(true);
                BufferedImage selected = paint(box, Color.WHITE.getRGB());

                int differingPixels = 0;
                for (int y = 0; y < unselected.getHeight(); y++) {
                    for (int x = 0; x < unselected.getWidth(); x++) {
                        if (unselected.getRGB(x, y) != selected.getRGB(x, y)) {
                            differingPixels++;
                        }
                    }
                }
                assertTrue(differingPixels > 0, "selected and unselected check boxes must paint differently");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                previousDefaults.forEach(UIManager::put);
                try {
                    UIManager.setLookAndFeel(previousLaf);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    private static BufferedImage paint(ARXCheckBox box, int background) {
        BufferedImage image = new BufferedImage(box.getWidth(), box.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(background, true));
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            box.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
