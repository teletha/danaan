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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class DisableHelperTest {

    static final class Panel extends JPanel implements DisableHelper<Panel> {
    }

    static final class Button extends JButton implements DisableHelper<Button> {
    }

    @Test
    void enabledAndDisabledToggleTheSameStateAndKeepTheConcreteType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            assertTrue(panel.isEnabled());

            assertSame(panel, panel.disabled(true));
            assertFalse(panel.isEnabled());

            assertSame(panel, panel.disabled(false));
            assertTrue(panel.isEnabled());

            assertSame(panel, panel.enabled(false));
            assertFalse(panel.isEnabled());

            assertSame(panel, panel.enabled(true));
            assertTrue(panel.isEnabled());
        });
    }

    @Test
    void disablingAContainerLeavesItsChildrenStateAlone() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel parent = new Panel();
            Button child = new Button();
            parent.add(child);

            assertSame(parent, parent.disabled(true));
            assertFalse(parent.isEnabled());
            assertTrue(child.isEnabled());

            assertSame(child, child.disabled(true));
            assertFalse(child.isEnabled());

            assertSame(parent, parent.disabled(false));
            assertTrue(parent.isEnabled());
            assertFalse(child.isEnabled());
        });
    }
}
