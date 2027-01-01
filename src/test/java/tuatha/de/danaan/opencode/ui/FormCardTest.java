/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JRadioButton;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.component.ARXButton;
import laevatain.preference.Theme;
import tuatha.de.danaan.opencode.FormRequest;
import tuatha.de.danaan.opencode.FormRequest.Option;

class FormCardTest {

    @Test
    void questionOptionsSelectAnAnswerAndSubmitIt() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        AtomicReference<Map<String, Object>> submitted = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                FormRequest.Field field = new FormRequest.Field("q0", "入力UIの対象", "どこを指していますか？", "string",
                        null, false, false, true, null, null, null, null, null, null, null,
                        List.of(new Option("ランチャー", "ランチャー", "検索欄"), new Option("ファイル", "ファイル", "一覧")));
                FormRequest form = new FormRequest("form_1", "ses_1", "question",
                        List.of(field, new FormRequest.Field("q1", "複数", null, "multiselect", null, false, false, false,
                                null, null, null, null, null, 1, 2,
                                List.of(new Option("a", "A", null), new Option("b", "B", null)))));
                FormCard card = new FormCard(form, new FormCard.Listener() {
                    @Override
                    public void submit(Map<String, Object> answer) {
                        submitted.set(answer);
                    }

                    @Override
                    public void cancel() {
                    }
                });
                card.setSize(640, 480);
                card.doLayout();
                List<JRadioButton> radios = collectJRadioButtons(card);
                assertTrue(radios.get(0).isSelected(), "the first option is selected by default");
                radios.get(1).doClick();
                collectCheckBoxes(card).get(0).doClick();
                ARXButton submit = (ARXButton) field(card, "submit");
                submit.doClick();
                assertEquals("ファイル", submitted.get().get("q0"));
                assertEquals(List.of("a"), submitted.get().get("q1"));
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    @Test
    void customChoiceAndMultipleChecksAreSubmitted() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        AtomicReference<Map<String, Object>> submitted = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                FormRequest.Field choice = new FormRequest.Field("q0", "選択", null, "string", null, false, false,
                        true, null, null, null, null, null, null, null, List.of(new Option("A", "A", null)));
                FormRequest.Field multiple = new FormRequest.Field("q1", "複数", null, "multiselect", null, false,
                        false, false, null, null, null, null, null, 1, 2,
                        List.of(new Option("a", "A", null), new Option("b", "B", null)));
                FormCard card = new FormCard(new FormRequest("form_1", "ses_1", "question",
                        List.of(choice, multiple)), new FormCard.Listener() {
                            @Override
                            public void submit(Map<String, Object> answer) {
                                submitted.set(answer);
                            }

                            @Override
                            public void cancel() {
                            }
                        });
                card.setSize(640, 480);
                card.doLayout();
                List<JRadioButton> radios = collectJRadioButtons(card);
                radios.get(1).doClick();
                javax.swing.JTextField custom = collectTextFields(card).get(0);
                custom.setText("自由入力");
                List<javax.swing.JCheckBox> boxes = collectCheckBoxes(card);
                boxes.get(0).doClick();
                ((ARXButton) field(card, "submit")).doClick();
                assertEquals("自由入力", submitted.get().get("q0"));
                assertEquals(List.of("a"), submitted.get().get("q1"));
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void collect(Container container, Class<?> type, List<Component> found) {
        for (Component child : container.getComponents()) {
            if (type.isInstance(child)) {
                found.add(child);
            }
            if (child instanceof Container nested) {
                collect(nested, type, found);
            }
        }
    }

    private static List<JRadioButton> collectJRadioButtons(Container container) {
        java.util.ArrayList<Component> found = new java.util.ArrayList<>();
        collect(container, JRadioButton.class, found);
        return found.stream().map(JRadioButton.class::cast).toList();
    }

    private static List<javax.swing.JCheckBox> collectCheckBoxes(Container container) {
        java.util.ArrayList<Component> found = new java.util.ArrayList<>();
        collect(container, javax.swing.JCheckBox.class, found);
        return found.stream().map(javax.swing.JCheckBox.class::cast).toList();
    }

    private static List<javax.swing.JTextField> collectTextFields(Container container) {
        java.util.ArrayList<Component> found = new java.util.ArrayList<>();
        collect(container, javax.swing.JTextField.class, found);
        return found.stream().map(javax.swing.JTextField.class::cast).toList();
    }
}
