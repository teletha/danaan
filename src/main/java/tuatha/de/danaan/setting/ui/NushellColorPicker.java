/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import kiss.I;
import laevatain.ARXTextBinding;
import laevatain.component.ARXButton;
import laevatain.component.ARXDialog;
import laevatain.component.ARXTextField;
import laevatain.composite.ARXSettingsPane;
import laevatain.preference.Preferences.Preference;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.setting.NushellSettings;
import tuatha.de.danaan.terminal.TerminalPalette;
import tuatha.de.danaan.util.Translations;

/** Theme swatches and an HSV picker for one Nushell color preference. */
final class NushellColorPicker {

    static ARXSettingsPane.Row row(Preference<String> preference) {
        return ARXSettingsPane.row(ARXSettingsPane.Text.of(preference.label()), ARXSettingsPane.Text.of(preference.description()), colorButton(preference))
                .keywords(preference.keywords().toArray(String[]::new));
    }

    private static JButton colorButton(Preference<String> preference) {
        JButton button = new JButton("", swatch(() -> resolve(preference.get()), 16));
        button.getAccessibleContext().setAccessibleName(Translations.text(preference.label()));
        button.setToolTipText(Translations.text(preference.label()));
        button.setPreferredSize(new Dimension(Theme.scale(170), Theme.scale(30)));
        button.addActionListener(event -> new NushellColorPicker(button, preference).show());
        ARXTextBinding.onChange(preference, value -> {
            var preset = NushellSettings.Color.preset(value);
            button.setText(preset == null ? value : Translations.text(preset.label()));
            button.repaint();
        });
        return button;
    }

    private final Component owner;
    private final Preference<String> preference;
    private final NushellSettings.ColorPreview consolePreview;
    private final JPanel content = new JPanel(new MigLayout("insets 4, wrap 1, fillx, gapy 10", "[grow, fill]", "[]"));
    private final ARXTextField hex = new ARXTextField();
    private final PickerCanvas canvas = new PickerCanvas();
    private final JLabel preview = new JLabel();
    private final JLabel error = new JLabel();
    private final Map<NushellSettings.Color, ARXButton> chips = new EnumMap<>(NushellSettings.Color.class);
    private String selected;
    private float hue;
    private float saturation;
    private float brightness;
    private String presetHex;
    private boolean updatingHex;

    private NushellColorPicker(Component owner, Preference<String> preference) {
        this.owner = owner;
        this.preference = preference;
        consolePreview = NushellSettings.get().previewColor(preference);
        content.setOpaque(false);
        content.addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !content.isShowing()) {
                consolePreview.close();
            }
        });
        JPanel swatches = new JPanel(new MigLayout("insets 0, gap 5", "", ""));
        swatches.setOpaque(false);
        for (var preset : NushellSettings.Color.values()) {
            String label = Translations.text(preset.label());
            var chip = new ARXButton("", swatch(() -> resolve(preset.name()), 14),
                    ARXButton.Variant.SECONDARY, () -> choose(preset.name()));
            chip.setToolTipText(label);
            chip.getAccessibleContext().setAccessibleName(label);
            chip.setPreferredSize(new Dimension(Theme.scale(28), Theme.scale(28)));
            chip.setFocusable(true);
            chips.put(preset, chip);
            swatches.add(chip);
        }
        content.add(new JLabel(Translations.text("Theme colors")));
        content.add(swatches);
        content.add(canvas, "growx");
        JPanel fields = new JPanel(new MigLayout("insets 0, fillx", "[][grow,fill][]", ""));
        fields.setOpaque(false);
        JLabel hexLabel = new JLabel("HEX");
        hexLabel.setLabelFor(hex);
        hex.setFont(Theme.font(Font.PLAIN, 13));
        fields.add(hexLabel);
        fields.add(hex);
        preview.setIcon(swatch(() -> Color.getHSBColor(hue, saturation, brightness), 24));
        fields.add(preview);
        content.add(fields);
        error.setForeground(Theme.DANGER);
        content.add(error, "hidemode 0");
        hex.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                hexChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                hexChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                hexChanged();
            }
        });
        choose(preference.get());
    }

    private void show() {
        new ARXDialog(owner, content).title(Translations.text(preference.label()))
                .dismissOnOutsideClick(true)
                .confirmIf(Translations.text("Apply"), null, this::apply).show();
    }

    private void choose(String value) {
        selected = value;
        Color color = resolve(value);
        presetHex = NushellSettings.Color.preset(value) == null ? null : rgbHex(color);
        setHex(rgbHex(color));
        showColor(color);
        tooltip();
        previewInConsole(value);
    }

    private void showColor(Color color) {
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
        error.setText(" ");
        canvas.repaint();
        preview.repaint();
    }

    private void setHex(String value) {
        updatingHex = true;
        try {
            hex.setText(value);
        } finally {
            updatingHex = false;
        }
    }

    private void hexChanged() {
        if (!updatingHex) {
            String value = NushellSettings.Color.hex(hex.getText());
            if (value != null) {
                showColor(Color.decode(value));
                previewInConsole(pickedColor(value));
            }
        }
    }

    private void tooltip() {
        var preset = NushellSettings.Color.preset(selected);
        chips.forEach((color, button) -> button.setSelected(color == preset));
        hex.setToolTipText(preset == null ? null : Translations.text(preset.label()));
    }

    private boolean apply() {
        String value = NushellSettings.Color.hex(hex.getText());
        if (value == null) {
            error.setText(Translations.text("Enter a six-digit HEX color."));
            hex.requestFocusInWindow();
            return false;
        }
        preference.set(pickedColor(value));
        consolePreview.close();
        return true;
    }

    private String pickedColor(String hex) {
        return hex.equals(presetHex) ? selected : hex;
    }

    private void previewInConsole(String value) {
        if (content.isShowing()) {
            consolePreview.show(value);
        }
    }

    private static Color resolve(String value) {
        var preset = NushellSettings.Color.preset(value);
        return preset == null ? Color.decode(value) : TerminalPalette.previewColor(preset.paletteIndex());
    }

    private static String rgbHex(Color color) {
        return String.format(Locale.ROOT, "#%06X", color.getRGB() & 0xFFFFFF);
    }

    private static Icon swatch(Supplier<Color> color, int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    antialias(g);
                    int width = getIconWidth();
                    int arc = Theme.scale(4);
                    g.setColor(color.get());
                    g.fillRoundRect(x, y, width, width, arc, arc);
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return Theme.scale(size);
            }

            @Override
            public int getIconHeight() {
                return getIconWidth();
            }
        };
    }

    private static void antialias(Graphics2D graphics) {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }

    private final class PickerCanvas extends JComponent {
        private final Color[] spectrum = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED};
        private final float[] stops = {0f, 1 / 6f, 2 / 6f, .5f, 4 / 6f, 5 / 6f, 1f};
        private boolean draggingHue;

        PickerCanvas() {
            setPreferredSize(new Dimension(Theme.scale(292), Theme.scale(156)));
            MouseAdapter edit = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    draggingHue = event.getY() > planeHeight();
                    pick(event);
                }

                @Override
                public void mouseDragged(MouseEvent event) {
                    pick(event);
                }
            };
            addMouseListener(edit);
            addMouseMotionListener(edit);
        }

        private int planeHeight() {
            return Math.max(1, getHeight() - Theme.scale(30));
        }

        private void pick(MouseEvent event) {
            float x = Math.clamp(event.getX() / (float) Math.max(1, getWidth() - 1), 0, 1);
            if (draggingHue) {
                hue = x;
            } else {
                saturation = x;
                brightness = 1 - Math.clamp(event.getY() / (float) planeHeight(), 0, 1);
            }
            presetHex = null;
            selected = rgbHex(Color.getHSBColor(hue, saturation, brightness));
            setHex(selected);
            error.setText(" ");
            tooltip();
            repaint();
            preview.repaint();
            previewInConsole(selected);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                antialias(g);
                int width = Math.max(1, getWidth() - 1);
                int height = planeHeight();
                int arc = Theme.scale(10);
                var plane = new RoundRectangle2D.Float(0, 0, width, height, arc, arc);
                g.setPaint(new GradientPaint(0, 0, Color.WHITE, width, 0, Color.getHSBColor(hue, 1, 1)));
                g.fill(plane);
                g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 0), 0, height, Color.BLACK));
                g.fill(plane);
                int hueY = height + Theme.scale(12);
                int hueHeight = Theme.scale(14);
                g.setPaint(new LinearGradientPaint(0, 0, width, 0, stops, spectrum));
                g.fillRoundRect(0, hueY, width, hueHeight, arc, arc);
                ring(g, Math.round(saturation * width), Math.round((1 - brightness) * height));
                ring(g, Math.round(hue * width), hueY + hueHeight / 2);
            } finally {
                g.dispose();
            }
        }

        private void ring(Graphics2D g, int x, int y) {
            int radius = Theme.scale(5);
            x = Math.clamp(x, radius, Math.max(radius, getWidth() - radius - 1));
            y = Math.max(radius, y);
            g.setStroke(new BasicStroke(3f));
            g.setColor(new Color(0, 0, 0, 150));
            g.drawOval(x - radius, y - radius, 2 * radius, 2 * radius);
            g.setStroke(new BasicStroke(1.5f));
            g.setColor(Color.WHITE);
            g.drawOval(x - radius, y - radius, 2 * radius, 2 * radius);
        }
    }
}
