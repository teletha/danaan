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

import java.awt.Color;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.event.KeyEvent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.InputMap;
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

class ARXLayerTest {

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

    /** An immediate close removes surface, shield and Escape binding, restoring the prior binding. */
    @Test
    void closeImmediatelyUninstallsEverythingAndRestoresThePreviousEscapeBinding() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            JComponent content = new JPanel();
            Object previousKey = "previous-escape";
            Action previousAction = new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                }
            };
            InputMap inputs = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            ActionMap actions = root.getActionMap();
            inputs.put(ESCAPE, previousKey);
            actions.put(previousKey, previousAction);

            ARXLayer layer = new ARXLayer(root.getContentPane(), content).layer(JLayeredPane.MODAL_LAYER)
                    .bounds(() -> new Rectangle(150, 100, 200, 120)).shadow(ARXLayer.Shadow.SMALL)
                    .backdrop(new Color(0, 0, 0, 100)).duration(0, 0);
            try {
                layer.show();
                assertTrue(layer.isShowing());
                assertSame(content, layer.content());

                Component surface = surface(root, JLayeredPane.MODAL_LAYER, content);
                assertNotNull(surface, "show installs the layer surface");
                assertEquals(220, surface.getWidth(), "surface includes the shadow margin");
                assertEquals(140, surface.getHeight(), "surface includes the shadow margin");
                assertEquals(1, root.getLayeredPane().getComponentsInLayer(JLayeredPane.MODAL_LAYER - 1).length,
                        "a blocking layer installs one click shield");
                assertSame(surface, content.getParent());

                Object openBinding = inputs.get(ESCAPE);
                assertNotNull(openBinding);
                assertFalse(previousKey.equals(openBinding), "the layer takes Escape while open");
                assertNotNull(actions.get(openBinding));

                layer.closeImmediately();
                assertFalse(layer.isShowing());
                assertNull(content.getParent(), "closing detaches the content from the disposed surface");
                assertEquals(0, root.getLayeredPane().getComponentsInLayer(JLayeredPane.MODAL_LAYER).length,
                        "the surface is removed from the layered pane");
                assertEquals(0, root.getLayeredPane().getComponentsInLayer(JLayeredPane.MODAL_LAYER - 1).length,
                        "the shield is removed from the layered pane");
                assertSame(previousKey, inputs.get(ESCAPE), "the previous Escape binding is restored");
                assertSame(previousAction, actions.get(previousKey));

                layer.closeImmediately();
                assertFalse(layer.isShowing());
            } finally {
                layer.closeImmediately();
            }
        });
    }

    /**
     * close() hides the layer immediately while its close animation is running, and the surface is
     * removed through a real container event once that animation finishes.
     */
    @Test
    void closeMarksHiddenImmediatelyAndRemovesTheSurfaceAfterItsAnimation() throws Exception {
        AtomicReference<JRootPane> rootRef = new AtomicReference<>();
        AtomicReference<ARXLayer> layerRef = new AtomicReference<>();
        AtomicReference<JComponent> contentRef = new AtomicReference<>();
        AtomicReference<Component> surfaceRef = new AtomicReference<>();
        CountDownLatch surfaceRemoved = new CountDownLatch(1);

        try {
            SwingUtilities.invokeAndWait(() -> {
                JRootPane root = rootPane();
                JComponent content = new JPanel();
                ARXLayer layer = new ARXLayer(root.getContentPane(), content).layer(JLayeredPane.POPUP_LAYER)
                        .bounds(() -> new Rectangle(180, 140, 160, 80)).duration(0, 160);
                rootRef.set(root);
                contentRef.set(content);
                layerRef.set(layer);

                layer.show();
                assertTrue(layer.isShowing());
                Component surface = surface(root, JLayeredPane.POPUP_LAYER, content);
                assertNotNull(surface, "zero-duration show installs the surface immediately");
                surfaceRef.set(surface);
                root.getLayeredPane().addContainerListener(new ContainerAdapter() {
                    @Override
                    public void componentRemoved(ContainerEvent event) {
                        if (event.getChild() == surfaceRef.get()) {
                            surfaceRemoved.countDown();
                        }
                    }
                });
            });

            SwingUtilities.invokeAndWait(() -> {
                JRootPane root = rootRef.get();
                ARXLayer layer = layerRef.get();
                JComponent content = contentRef.get();
                assertTrue(layer.isShowing());
                Component surface = surface(root, JLayeredPane.POPUP_LAYER, content);
                assertNotNull(surface);
                assertSame(surfaceRef.get(), surface);

                layer.close();
                assertFalse(layer.isShowing(), "close marks the layer hidden before the animation ends");
                assertSame(surface, surface(root, JLayeredPane.POPUP_LAYER, content),
                        "the surface stays attached immediately after close on the same EDT turn");
                assertSame(surface, content.getParent());
            });

            assertTrue(surfaceRemoved.await(5, TimeUnit.SECONDS), "surface removal was not signalled in time");

            SwingUtilities.invokeAndWait(() -> {
                JRootPane root = rootRef.get();
                ARXLayer layer = layerRef.get();
                JComponent content = contentRef.get();
                assertFalse(layer.isShowing());
                assertNull(surface(root, JLayeredPane.POPUP_LAYER, content),
                        "the surface is removed once the close animation ends");
                assertEquals(0, root.getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER - 1).length,
                        "the shield is removed with the overlay");
                assertNull(content.getParent(), "the content is detached from the disposed surface");
                assertNull(root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE),
                        "the Escape binding is removed with the overlay");
            });
        } finally {
            ARXLayer layer = layerRef.get();
            if (layer != null) {
                SwingUtilities.invokeAndWait(layer::closeImmediately);
            }
        }
    }

    private static JRootPane rootPane() {
        JRootPane root = new JRootPane();
        root.setSize(600, 400);
        root.doLayout();
        return root;
    }

    private static Component surface(JRootPane root, int layer, JComponent content) {
        for (Component component : root.getLayeredPane().getComponentsInLayer(layer)) {
            if (SwingUtilities.isDescendingFrom(content, component)) {
                return component;
            }
        }
        return null;
    }
}
