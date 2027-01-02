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

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ItemEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXTextField;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXToggle;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.opencode.FormRequest;
import tuatha.de.danaan.opencode.FormRequest.Field;
import tuatha.de.danaan.opencode.FormRequest.Option;

/** Renders one OpenCode form or question with real controls and sends the user's answer back. */
final class FormCard extends JPanel {

    interface Listener {
        void submit(Map<String, Object> answer);

        void cancel();
    }

    private interface ValueSource {
        Object value() throws ValidationException;
    }

    private record AnswerField(String key, ValueSource source) {
    }

    /** Keeps the question tint while the picture shows through behind the conversation. */
    private static final int BACKGROUND_ALPHA = 84;

    private static final class ValidationException extends Exception {
        private static final long serialVersionUID = 1L;

        ValidationException(String message) {
            super(message);
        }
    }

    private final FormRequest form;

    private final Listener listener;

    private final List<AnswerField> answers = new ArrayList<>();

    private final ARXWrapLabel error = new ARXWrapLabel();

    private final ARXButton submit;

    private final ARXButton cancel;

    private boolean settling;

    FormCard(FormRequest form, Listener listener) {
        super(new MigLayout("insets 12 14, gap 6, wrap 1, fillx, hideMode 3"));
        this.form = form;
        this.listener = listener;
        setOpaque(false);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.mix(Theme.BORDER, Theme.ACCENT, 0.45), 1, true),
                BorderFactory.createEmptyBorder(1, 2, 1, 2)));

        String heading = form.title().isBlank() || form.title().equalsIgnoreCase("question") ? "入力が必要です"
                : form.title();
        ARXLabel title = new ARXLabel(heading);
        title.font(Theme.font(Font.BOLD, 12)).color(Theme.ACCENT_DARK);
        add(title);

        for (Field field : form.fields()) {
            buildField(field);
        }

        error.setFont(Theme.font(Font.PLAIN, 12));
        error.setForeground(Theme.DANGER);
        error.setOpaque(false);
        error.setVisible(false);
        add(error, "growx, wmin 0");

        JPanel buttons = new JPanel(new MigLayout("insets 3 0 0 0, gap 6, fillx"));
        buttons.setOpaque(false);
        cancel = new ARXButton("キャンセル", null, ARXButton.Variant.SECONDARY, this::cancel).focusable(true);
        submit = new ARXButton("回答", null, ARXButton.Variant.PRIMARY, this::submit).focusable(true);
        cancel.setFont(Theme.font(Font.PLAIN, 12));
        submit.setFont(Theme.font(Font.BOLD, 12));
        buttons.add(cancel);
        buttons.add(submit);
        add(buttons);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            Color color = Theme.mix(Theme.SURFACE, Theme.ACCENT, 0.08);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), BACKGROUND_ALPHA));
            g.fillRect(0, 0, getWidth(), getHeight());
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }

    private void buildField(Field field) {
        if (field.hidden()) {
            if (field.defaultValue() != null) {
                Object value = field.defaultValue();
                answers.add(new AnswerField(field.key(), () -> value));
            }
            return;
        }
        if ("external".equals(field.type())) {
            JPanel panel = new JPanel(new MigLayout("insets 0, gap 2, wrap 1, fillx, hideMode 3"));
            panel.setOpaque(false);
            addCaption(panel, field);
            if (field.description() != null && !field.description().isBlank()) {
                addDescription(panel, field.description());
            }
            return;
        }

        JPanel panel = new JPanel(new MigLayout("insets 3 0 0 0, gap 2, wrap 1, fillx, hideMode 3"));
        panel.setOpaque(false);
        addCaption(panel, field);
        if (field.description() != null && !field.description().isBlank()) {
            addDescription(panel, field.description());
        }
        switch (field.type()) {
        case "boolean" -> buildBoolean(panel, field);
        case "number", "integer" -> buildNumber(panel, field);
        case "multiselect" -> buildMultiselect(panel, field);
        default -> {
            if (!field.options().isEmpty()) {
                buildChoice(panel, field);
            } else {
                buildText(panel, field);
            }
        }
        }
        add(panel, "growx, wmin 0");
    }

    private void addCaption(JPanel panel, Field field) {
        ARXWrapLabel caption = new ARXWrapLabel().text(field.caption() + (field.required() ? " *" : ""));
        caption.setFont(Theme.font(Font.BOLD, 12));
        caption.setForeground(Theme.TEXT);
        caption.setOpaque(false);
        panel.add(caption, "growx, wmin 0");
    }

    private void addDescription(JPanel panel, String text) {
        ARXWrapLabel description = new ARXWrapLabel().text(text);
        description.setFont(Theme.font(Font.PLAIN, 12));
        description.setForeground(Theme.mix(Theme.TEXT, Theme.MUTED, 0.25));
        description.setOpaque(false);
        panel.add(description, "growx, wmin 0");
    }

    private void buildText(JPanel panel, Field field) {
        ARXTextArea area = new ARXTextArea(2, 28).wrapWords();
        area.setFont(Theme.font(Font.PLAIN, 12));
        area.setForeground(Theme.TEXT);
        area.setBackground(Theme.SURFACE);
        area.setCaretColor(Theme.TEXT);
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        if (field.defaultValue() != null) {
            area.setText(String.valueOf(field.defaultValue()));
        }
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.getViewport().setBackground(Theme.SURFACE);
        panel.add(scroll, "growx, wmin 0");
        answers.add(new AnswerField(field.key(), () -> validateString(field, area.getText())));
    }

    private void buildNumber(JPanel panel, Field field) {
        ARXTextField input = new ARXTextField();
        input.setFont(Theme.font(Font.PLAIN, 12));
        input.setForeground(Theme.TEXT);
        input.setBackground(Theme.SURFACE);
        input.setCaretColor(Theme.TEXT);
        input.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        if (field.defaultValue() != null) {
            if (field.defaultValue() instanceof Number number) {
                input.setText("integer".equals(field.type()) ? Long.toString(number.longValue())
                        : Double.toString(number.doubleValue()));
            } else {
                input.setText(String.valueOf(field.defaultValue()));
            }
        }
        panel.add(input, "growx, wmin 0");
        boolean integer = "integer".equals(field.type());
        answers.add(new AnswerField(field.key(), () -> {
            String text = input.getText() == null ? "" : input.getText().strip();
            if (text.isEmpty()) {
                if (field.required()) {
                    throw new ValidationException(field.caption() + " を入力してください");
                }
                return null;
            }
            try {
                if (integer) {
                    long value = Long.parseLong(text);
                    checkRange(field, value);
                    return value;
                }
                double value = Double.parseDouble(text);
                checkRange(field, value);
                return value;
            } catch (NumberFormatException e) {
                throw new ValidationException(field.caption() + " には" + (integer ? "整数" : "数値") + "を入力してください");
            }
        }));
    }

    private static void checkRange(Field field, double value) throws ValidationException {
        if (field.minimum() != null && value < field.minimum()) {
            throw new ValidationException(field.caption() + " は " + field.minimum() + " 以上にしてください");
        }
        if (field.maximum() != null && value > field.maximum()) {
            throw new ValidationException(field.caption() + " は " + field.maximum() + " 以下にしてください");
        }
    }

    private void buildBoolean(JPanel panel, Field field) {
        boolean initial = field.defaultValue() instanceof Boolean value ? value : true;
        ARXToggle toggle = new ARXToggle(initial);
        ARXLabel state = new ARXLabel(initial ? "はい" : "いいえ");
        state.setFont(Theme.font(Font.PLAIN, 12));
        state.setForeground(Theme.MUTED);
        toggle.addItemListener(event -> state.setText(event.getStateChange() == ItemEvent.SELECTED ? "はい" : "いいえ"));
        JPanel row = new JPanel(new MigLayout("insets 0, gap 8, fillx"));
        row.setOpaque(false);
        row.add(toggle);
        row.add(state);
        panel.add(row);
        answers.add(new AnswerField(field.key(), () -> toggle.isSelected()));
    }

    private void buildChoice(JPanel panel, Field field) {
        ButtonGroup group = new ButtonGroup();
        List<JRadioButton> radios = new ArrayList<>();
        List<Option> options = field.options();
        String defaultValue = field.defaultValue() == null ? null : String.valueOf(field.defaultValue());
        int selected = -1;
        for (int index = 0; index < options.size(); index++) {
            Option option = options.get(index);
            JRadioButton radio = new JRadioButton(option.label());
            radio.setOpaque(false);
            radio.setFont(Theme.font(Font.PLAIN, 12));
            radio.setForeground(Theme.TEXT);
            radio.setFocusable(true);
            group.add(radio);
            panel.add(radio, "growx, wmin 0");
            radios.add(radio);
            if (defaultValue != null && defaultValue.equals(option.value()) && selected < 0) {
                selected = index;
                radio.setSelected(true);
            }
            if (option.description() != null && !option.description().isBlank()) {
                ARXWrapLabel description = new ARXWrapLabel().text(option.description());
                description.setFont(Theme.font(Font.PLAIN, 11));
                description.setForeground(Theme.MUTED);
                description.setOpaque(false);
                description.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                description.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseClicked(java.awt.event.MouseEvent event) {
                        radio.setSelected(true);
                    }
                });
                panel.add(description, "gapleft 22, growx, wmin 0");
            }
        }
        JRadioButton customRadio = null;
        ARXTextField customField = null;
        if (field.custom()) {
            customRadio = new JRadioButton("別の回答を入力…");
            customRadio.setOpaque(false);
            customRadio.setFont(Theme.font(Font.PLAIN, 12));
            customRadio.setForeground(Theme.TEXT);
            group.add(customRadio);
            panel.add(customRadio, "growx, wmin 0");
            customField = new ARXTextField();
            customField.setFont(Theme.font(Font.PLAIN, 12));
            customField.setForeground(Theme.TEXT);
            customField.setBackground(Theme.SURFACE);
            customField.setCaretColor(Theme.TEXT);
            customField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                    BorderFactory.createEmptyBorder(6, 8, 6, 8)));
            panel.add(customField, "gapleft 22, growx, wmin 0");
            if (defaultValue != null && selected < 0) {
                customRadio.setSelected(true);
                customField.setText(defaultValue);
            }
            JRadioButton customTarget = customRadio;
            customField.addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent event) {
                    customTarget.setSelected(true);
                }
            });
            customField.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent event) {
                    customTarget.setSelected(true);
                }

                @Override
                public void removeUpdate(DocumentEvent event) {
                    customTarget.setSelected(true);
                }

                @Override
                public void changedUpdate(DocumentEvent event) {
                }
            });
        }
        if (selected < 0 && (customRadio == null || !customRadio.isSelected())) {
            if (!radios.isEmpty()) {
                radios.get(0).setSelected(true);
            } else if (customRadio != null) {
                customRadio.setSelected(true);
            }
        }
        JRadioButton other = customRadio;
        ARXTextField otherField = customField;
        answers.add(new AnswerField(field.key(), () -> {
            if (other != null && other.isSelected()) {
                String text = otherField.getText() == null ? "" : otherField.getText().strip();
                return validateString(field, text);
            }
            for (int index = 0; index < radios.size(); index++) {
                if (radios.get(index).isSelected()) {
                    return options.get(index).value();
                }
            }
            if (field.required()) {
                throw new ValidationException(field.caption() + " を選択してください");
            }
            return null;
        }));
    }

    private void buildMultiselect(JPanel panel, Field field) {
        List<ARXCheckBox> boxes = new ArrayList<>();
        List<String> initial = defaultStrings(field.defaultValue());
        Set<String> knownValues = new LinkedHashSet<>();
        for (Option option : field.options()) {
            knownValues.add(option.value());
            ARXCheckBox box = new ARXCheckBox(option.label(), initial.contains(option.value()));
            box.setOpaque(false);
            box.setFont(Theme.font(Font.PLAIN, 12));
            box.setForeground(Theme.TEXT);
            panel.add(box, "growx, wmin 0");
            boxes.add(box);
            if (option.description() != null && !option.description().isBlank()) {
                ARXWrapLabel description = new ARXWrapLabel().text(option.description());
                description.setFont(Theme.font(Font.PLAIN, 11));
                description.setForeground(Theme.MUTED);
                description.setOpaque(false);
                panel.add(description, "gapleft 24, growx, wmin 0");
            }
        }
        ARXTextField customField = null;
        if (field.custom()) {
            customField = new ARXTextField();
            customField.setFont(Theme.font(Font.PLAIN, 12));
            customField.setForeground(Theme.TEXT);
            customField.setBackground(Theme.SURFACE);
            customField.setCaretColor(Theme.TEXT);
            customField.setToolTipText("その他の値を入力");
            customField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                    BorderFactory.createEmptyBorder(6, 8, 6, 8)));
            List<String> extras = new ArrayList<>();
            for (String value : initial) {
                if (!knownValues.contains(value)) {
                    extras.add(value);
                }
            }
            if (!extras.isEmpty()) {
                customField.setText(String.join(", ", extras));
            }
            panel.add(customField, "growx, wmin 0");
        }
        ARXTextField otherField = customField;
        answers.add(new AnswerField(field.key(), () -> {
            List<String> selected = new ArrayList<>();
            for (int index = 0; index < boxes.size(); index++) {
                if (boxes.get(index).isSelected()) {
                    selected.add(field.options().get(index).value());
                }
            }
            if (otherField != null && otherField.getText() != null && !otherField.getText().isBlank()) {
                for (String item : otherField.getText().split(",")) {
                    String value = item.strip();
                    if (!value.isEmpty() && !selected.contains(value)) {
                        selected.add(value);
                    }
                }
            }
            if (field.required() && selected.isEmpty()) {
                throw new ValidationException(field.caption() + " を選択してください");
            }
            if (field.minItems() != null && selected.size() < field.minItems()) {
                throw new ValidationException(field.caption() + " は " + field.minItems() + " 件以上選択してください");
            }
            if (field.maxItems() != null && selected.size() > field.maxItems()) {
                throw new ValidationException(field.caption() + " は " + field.maxItems() + " 件以下にしてください");
            }
            return selected.isEmpty() ? null : List.copyOf(selected);
        }));
    }

    private static List<String> defaultStrings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        } else if (value != null) {
            result.add(String.valueOf(value));
        }
        return result;
    }

    private static String validateString(Field field, String value) throws ValidationException {
        String text = value == null ? "" : value;
        if (text.isEmpty()) {
            if (field.required()) {
                throw new ValidationException(field.caption() + " を入力してください");
            }
            return null;
        }
        if (field.minLength() != null && text.length() < field.minLength()) {
            throw new ValidationException(field.caption() + " は " + field.minLength() + " 文字以上にしてください");
        }
        if (field.maxLength() != null && text.length() > field.maxLength()) {
            throw new ValidationException(field.caption() + " は " + field.maxLength() + " 文字以下にしてください");
        }
        if (field.format() != null && !field.format().isBlank()) {
            if ("email".equals(field.format()) && !text.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new ValidationException(field.caption() + " にはメールアドレスを入力してください");
            }
        }
        return text;
    }

    private void submit() {
        if (settling) {
            return;
        }
        try {
            Map<String, Object> answer = new LinkedHashMap<>();
            for (AnswerField field : answers) {
                Object value = field.source().value();
                if (value != null) {
                    answer.put(field.key(), value);
                }
            }
            error.setVisible(false);
            settling = true;
            submit.setEnabled(false);
            cancel.setEnabled(false);
            submit.setText("送信中…");
            listener.submit(answer);
        } catch (ValidationException failure) {
            error.setText(failure.getMessage());
            error.setVisible(true);
            revalidate();
            repaint();
        }
    }

    private void cancel() {
        if (settling) {
            return;
        }
        settling = true;
        submit.setEnabled(false);
        cancel.setEnabled(false);
        cancel.setText("キャンセル中…");
        listener.cancel();
    }
}
