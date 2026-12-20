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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ListSelectionEvent;

import org.junit.jupiter.api.Test;

class ActionHelperTest {

    static final class Panel extends JPanel implements ActionHelper<Panel> {
    }

    static final class Button extends JButton implements ActionHelper<Button> {
    }

    static final class Field extends JTextField implements ActionHelper<Field> {
    }

    static final class Combo extends JComboBox<String> implements ActionHelper<Combo> {
    }

    static final class Slider extends JSlider implements ActionHelper<Slider> {
    }

    static final class ListBox extends JList<String> implements ActionHelper<ListBox> {

        ListBox(String[] items) {
            super(items);
        }
    }

    @Test
    void actionHelpersBindSupportedComponentsAndIgnoreOthers() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> calls = new ArrayList<>();

            Button button = new Button();
            List<ActionEvent> buttonEvents = new ArrayList<>();
            assertSame(button, button.onAction(() -> calls.add("button")).onAction(buttonEvents::add));
            button.doClick();
            assertEquals(List.of("button"), calls);
            assertEquals(1, buttonEvents.size());
            assertSame(button, buttonEvents.get(0).getSource());

            Field field = new Field();
            List<ActionEvent> fieldEvents = new ArrayList<>();
            assertSame(field, field.onAction(() -> calls.add("field")).onAction(fieldEvents::add));
            field.postActionEvent();
            assertEquals(List.of("button", "field"), calls);
            assertEquals(1, fieldEvents.size());
            assertSame(field, fieldEvents.get(0).getSource());

            Combo combo = new Combo();
            combo.addItem("one");
            combo.addItem("two");
            List<ActionEvent> comboEvents = new ArrayList<>();
            assertSame(combo, combo.onAction(() -> calls.add("combo")).onAction(comboEvents::add));
            combo.setSelectedIndex(1);
            assertEquals(List.of("button", "field", "combo"), calls);
            assertEquals(1, comboEvents.size());
            assertSame(combo, comboEvents.get(0).getSource());

            Panel panel = new Panel();
            assertSame(panel, panel.onAction(() -> calls.add("ignored")).onAction((ActionEvent event) -> calls.add("ignored")));
            assertEquals(3, calls.size());
        });
    }

    @Test
    void mouseAndKeyHandlersFireOnlyForTheirOwnEventType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            List<String> log = new ArrayList<>();
            assertSame(panel, panel.onClick(event -> log.add("click:" + event.getClickCount()))
                    .onPressed(event -> log.add("pressed"))
                    .onReleased(event -> log.add("released"))
                    .onEntered(event -> log.add("entered"))
                    .onExited(event -> log.add("exited"))
                    .onKeyPressed(event -> log.add("keyPressed:" + event.getKeyCode()))
                    .onKeyReleased(event -> log.add("keyReleased:" + event.getKeyCode())));

            fireMouse(panel, MouseEvent.MOUSE_CLICKED, 2);
            fireMouse(panel, MouseEvent.MOUSE_PRESSED, 1);
            fireMouse(panel, MouseEvent.MOUSE_RELEASED, 1);
            fireMouse(panel, MouseEvent.MOUSE_ENTERED, 0);
            fireMouse(panel, MouseEvent.MOUSE_EXITED, 0);
            fireKey(panel, KeyEvent.KEY_PRESSED, KeyEvent.VK_A);
            fireKey(panel, KeyEvent.KEY_RELEASED, KeyEvent.VK_B);

            assertEquals(List.of("click:2", "pressed", "released", "entered", "exited", "keyPressed:65", "keyReleased:66"), log);
        });
    }

    @Test
    void changeAndSelectionHelpersDispatchOnlyOnSupportingComponents() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Slider slider = new Slider();
            List<ChangeEvent> changes = new ArrayList<>();
            assertSame(slider, slider.onChange(changes::add));
            slider.setValue(37);
            assertFalse(changes.isEmpty());
            assertEquals(37, slider.getValue());

            Panel panel = new Panel();
            assertSame(panel, panel.onChange(event -> fail("a panel has no change model")));
            assertSame(panel, panel.onSelection(event -> fail("a panel has no selection model")));

            ListBox list = new ListBox(new String[] {"one", "two"});
            List<ListSelectionEvent> selections = new ArrayList<>();
            assertSame(list, list.onSelection(selections::add));
            list.setSelectedIndex(1);
            assertEquals(1, list.getSelectedIndex());
            assertFalse(selections.isEmpty());
            ListSelectionEvent last = selections.get(selections.size() - 1);
            assertEquals(1, last.getFirstIndex());
            assertEquals(1, last.getLastIndex());
            assertTrue(!last.getValueIsAdjusting());
        });
    }

    private static void fireMouse(Panel panel, int id, int clickCount) {
        MouseEvent event = new MouseEvent(panel, id, 0, 0, 10, 10, clickCount, false);
        for (MouseListener listener : panel.getMouseListeners()) {
            switch (id) {
            case MouseEvent.MOUSE_CLICKED -> listener.mouseClicked(event);
            case MouseEvent.MOUSE_PRESSED -> listener.mousePressed(event);
            case MouseEvent.MOUSE_RELEASED -> listener.mouseReleased(event);
            case MouseEvent.MOUSE_ENTERED -> listener.mouseEntered(event);
            case MouseEvent.MOUSE_EXITED -> listener.mouseExited(event);
            default -> fail("unsupported mouse event " + id);
            }
        }
    }

    private static void fireKey(Panel panel, int id, int keyCode) {
        KeyEvent event = new KeyEvent(panel, id, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);
        for (KeyListener listener : panel.getKeyListeners()) {
            if (id == KeyEvent.KEY_PRESSED) {
                listener.keyPressed(event);
            } else {
                listener.keyReleased(event);
            }
        }
    }
}
