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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

class ARXPopupTest {

    private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    private javax.swing.LookAndFeel previousLookAndFeel;

    @BeforeEach
    void installLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            previousLookAndFeel = UIManager.getLookAndFeel();
            FlatLightLaf.setup();
        });
    }

    @AfterEach
    void restoreLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                if (previousLookAndFeel != null) {
                    UIManager.setLookAndFeel(previousLookAndFeel);
                }
            } catch (Exception e) {
                fail("Could not restore the previous look and feel", e);
            }
        });
    }

    /** Content is built lazily once, its surface is removed on close and reused when reopened. */
    @Test
    void contentIsBuiltOnceOnFirstShowAndReusedAfterCloseAndReopen() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            AtomicInteger built = new AtomicInteger();
            JComponent created = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(root.getContentPane(), () -> {
                built.incrementAndGet();
                return created;
            }).duration(0, 0);
            try {
                assertEquals(0, built.get(), "constructing a popup does not build its content");
                assertFalse(popup.isShowing());

                popup.show();
                assertTrue(popup.isShowing());
                assertEquals(1, built.get());
                assertNotNull(surface(root, created), "first show installs the popup surface");
                assertSame(created, popup.content());

                popup.close();
                assertFalse(popup.isShowing());
                assertNull(surface(root, created), "zero-duration close removes the surface at once");

                popup.show();
                assertTrue(popup.isShowing(), "a closed popup can be shown again");
                assertEquals(1, built.get(), "the content supplier is not called again");
                assertSame(created, popup.content());
                assertNotNull(surface(root, created));
            } finally {
                popup.closeImmediately();
            }
        });
    }

    /** An outside press closes the popup, an inside press does not, and dismissal can be disabled. */
    @Test
    void outsideClickDismissesUnlessDisabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            JComponent content = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(root.getContentPane(), () -> content).duration(0, 0);
            try {
                popup.show();
                Component surface = surface(root, content);
                assertNotNull(surface);
                Rectangle panel = surface.getBounds();
                Component shield = shield(root);
                assertNotNull(shield, "a blocking popup installs a click shield behind it");
                assertEquals(0, shield.getX());
                assertEquals(0, shield.getY());
                assertEquals(600, shield.getWidth());
                assertEquals(400, shield.getHeight());

                press(shield, panel.x + 5, panel.y + 5);
                assertTrue(popup.isShowing(), "a press on the popup itself does not dismiss it");

                Point outside = new Point(10, 200);
                assertFalse(panel.contains(outside));
                press(shield, outside.x, outside.y);
                assertFalse(popup.isShowing(), "a press outside the panel dismisses the popup");
                assertNull(surface(root, content));
                assertNull(shield(root), "the shield is removed with the popup");
            } finally {
                popup.closeImmediately();
            }

            JRootPane otherRoot = rootPane();
            JComponent otherContent = sizedContent(120, 60);
            ARXPopup persistent = new ARXPopup(otherRoot.getContentPane(), () -> otherContent).duration(0, 0)
                    .dismissOnOutsideClick(false);
            try {
                persistent.show();
                Component otherShield = shield(otherRoot);
                assertNotNull(otherShield);
                press(otherShield, 10, 200);
                assertTrue(persistent.isShowing(), "outside dismissal can be disabled");

                Rectangle otherPanel = surface(otherRoot, otherContent).getBounds();
                press(otherShield, otherPanel.x + 5, otherPanel.y + 5);
                assertTrue(persistent.isShowing());
            } finally {
                persistent.closeImmediately();
            }
        });
    }

    /** Escape closes the popup and unbinds itself; the binding is absent when Escape is disabled. */
    @Test
    void escapeClosesThePopupUnlessDisabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            JComponent content = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(root.getContentPane(), () -> content).duration(0, 0);
            try {
                popup.show();
                assertTrue(popup.isShowing());

                Object binding = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE);
                assertNotNull(binding, "an open popup binds Escape on its root pane");
                Action action = root.getActionMap().get(binding);
                assertNotNull(action);

                action.actionPerformed(new ActionEvent(root, ActionEvent.ACTION_PERFORMED, "escape"));
                assertFalse(popup.isShowing());
                assertNull(surface(root, content));
                assertNull(root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE),
                        "the Escape binding is removed on close");
            } finally {
                popup.closeImmediately();
            }

            JRootPane otherRoot = rootPane();
            JComponent otherContent = sizedContent(120, 60);
            ARXPopup persistent = new ARXPopup(otherRoot.getContentPane(), () -> otherContent).duration(0, 0)
                    .closeOnEscape(false);
            try {
                persistent.show();
                assertTrue(persistent.isShowing());
                assertNull(otherRoot.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE),
                        "Escape is left unbound when the popup disables it");
            } finally {
                persistent.closeImmediately();
            }
        });
    }

    /** The popup is centred on TOP or BOTTOM of its anchor, separated by the configured gap. */
    @Test
    void placesThePopupCentredOnTheChosenSideOfItsAnchor() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = new JRootPane();
            root.setSize(600, 400);
            Container contentPane = root.getContentPane();
            contentPane.setLayout(null);
            JPanel anchor = new JPanel();
            anchor.setBounds(250, 180, 100, 30);
            contentPane.add(anchor);
            root.doLayout();

            JComponent body = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(contentPane, () -> body).anchor(anchor, ARXPopup.Side.TOP).gap(10)
                    .duration(0, 0);
            try {
                popup.show();
                Component surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(240, 110, 120, 60), surface.getBounds(),
                        "above the anchor and horizontally centred");

                popup.closeImmediately();
                popup.side(ARXPopup.Side.BOTTOM);
                popup.show();
                surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(240, 220, 120, 60), surface.getBounds(),
                        "below the anchor and horizontally centred");
            } finally {
                popup.closeImmediately();
            }
        });
    }

    /** A side without room flips to the opposite side when that side fits. */
    @Test
    void flipsToTheOppositeSideWhenTheChosenSideHasNoRoom() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = new JRootPane();
            root.setSize(600, 400);
            Container contentPane = root.getContentPane();
            contentPane.setLayout(null);
            JPanel anchor = new JPanel();
            anchor.setBounds(250, 5, 100, 30);
            contentPane.add(anchor);
            root.doLayout();

            JComponent body = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(contentPane, () -> body).anchor(anchor, ARXPopup.Side.TOP).gap(10)
                    .duration(0, 0);
            try {
                popup.show();
                Component surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(240, 45, 120, 60), surface.getBounds(),
                        "TOP has no room, so the popup flips below the anchor");

                popup.closeImmediately();
                anchor.setBounds(5, 180, 100, 30);
                popup.side(ARXPopup.Side.LEFT);
                popup.show();
                surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(115, 165, 120, 60), surface.getBounds(),
                        "LEFT has no room, so the popup flips to the right of the anchor");
            } finally {
                popup.closeImmediately();
            }
        });
    }

    /** Anchored popups clamp to the window edges, and showAt places and clamps at owner points. */
    @Test
    void clampsToWindowEdgesAndShowAtUsesOwnerCoordinates() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = new JRootPane();
            root.setSize(600, 400);
            Container contentPane = root.getContentPane();
            contentPane.setLayout(null);
            JPanel anchor = new JPanel();
            anchor.setBounds(500, 100, 90, 30);
            contentPane.add(anchor);
            root.doLayout();

            JComponent body = sizedContent(120, 60);
            ARXPopup popup = new ARXPopup(contentPane, () -> body).anchor(anchor, ARXPopup.Side.TOP).gap(10)
                    .duration(0, 0);
            try {
                popup.show();
                Component surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(480, 30, 120, 60), surface.getBounds(),
                        "a centred popup overflowing the right edge is clamped inside the window");

                popup.closeImmediately();
                popup.showAt(450, 350);
                surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(450, 290, 120, 60), surface.getBounds(),
                        "showAt opens above when there is no room below");

                popup.closeImmediately();
                popup.showAt(10, 10);
                surface = surface(root, body);
                assertNotNull(surface);
                assertEquals(new Rectangle(10, 10, 120, 60), surface.getBounds(),
                        "showAt opens at the given owner point");
                assertTrue(surface.getBounds().x >= 0 && surface.getBounds().y >= 0
                        && surface.getBounds().x + surface.getBounds().width <= 600
                        && surface.getBounds().y + surface.getBounds().height <= 400);
            } finally {
                popup.closeImmediately();
            }
        });
    }

    private static JRootPane rootPane() {
        JRootPane root = new JRootPane();
        root.setSize(600, 400);
        root.doLayout();
        return root;
    }

    private static JComponent sizedContent(int width, int height) {
        JPanel content = new JPanel();
        content.setPreferredSize(new Dimension(width, height));
        return content;
    }

    private static Component surface(JRootPane root, JComponent content) {
        for (Component component : root.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER)) {
            if (SwingUtilities.isDescendingFrom(content, component)) {
                return component;
            }
        }
        return null;
    }

    private static Component shield(JRootPane root) {
        Component[] shields = root.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER - 1);
        return shields.length == 0 ? null : shields[0];
    }

    private static void press(Component target, int x, int y) {
        MouseEvent event = new MouseEvent(target, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, y, 1,
                false, MouseEvent.BUTTON1);
        for (MouseListener listener : target.getMouseListeners()) {
            listener.mousePressed(event);
        }
    }
}
