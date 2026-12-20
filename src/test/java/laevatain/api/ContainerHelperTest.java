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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class ContainerHelperTest {

    static final class Panel extends JPanel implements ContainerHelper<Panel> {
    }

    @Test
    void childrenAppendsInOrderAndAnEmptyCallIsANoOp() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JLabel first = new JLabel("first");
            JButton second = new JButton("second");
            JLabel third = new JLabel("third");

            Panel panel = new Panel();
            assertSame(panel, panel.children(first, second));
            assertSame(panel, panel.children());
            assertEquals(2, panel.getComponentCount());
            assertSame(first, panel.getComponent(0));
            assertSame(second, panel.getComponent(1));

            assertSame(panel, panel.children(third));
            assertEquals(3, panel.getComponentCount());
            assertSame(third, panel.getComponent(2));
        });
    }

    @Test
    void removeChildrenClearsTheContainerAndAllowsReuse() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel().children(new JLabel("a"), new JLabel("b"));
            assertEquals(2, panel.getComponentCount());

            assertSame(panel, panel.removeChildren());
            assertEquals(0, panel.getComponentCount());

            JButton replacement = new JButton("replacement");
            assertSame(panel, panel.children(replacement));
            assertEquals(1, panel.getComponentCount());
            assertSame(replacement, panel.getComponent(0));
        });
    }
}
