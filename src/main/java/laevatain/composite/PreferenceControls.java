/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.ListCellRenderer;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXLabel;
import laevatain.component.ARXSpinner;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggle;
import laevatain.preference.Icons;
import laevatain.preference.Labeled;
import laevatain.preference.Preferences;
import laevatain.preference.Theme;
import laevatain.preference.Preferences.Preference;
import laevatain.util.Language;

/**
 * Builds settings rows straight from annotated {@link Preference} fields. Each row gets a control
 * matching the value type and a right-click menu which shows the default and resets that value. The
 * whole page can be reset from the icon beside the section heading.
 */
public final class PreferenceControls {

    private PreferenceControls() {
    }

    /** Creates a section from the preferences' own title and description, then fills it. */
    public static ARXSettingsPane.Section addTo(ARXSettingsPane pane, String id, Icon icon, Preferences preferences, ARXSettingsPane.Row... extra) {
        String description = preferences.description();
        ARXSettingsPane.Section section = pane.addSection(id, ARXSettingsPane.Text.of(preferences.title()),
                description.isEmpty() ? null : ARXSettingsPane.Text.of(description), icon);
        addTo(section, preferences, extra);
        return section;
    }

    /** Appends generated rows for all fields of the given settings objects to a new card. */
    public static void addRows(ARXSettingsPane.Section section, Preferences... sources) {
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        for (Preferences source : sources) {
            rows.addAll(rows(source, null));
        }
        section.addCard(rows);
    }

    /** Appends generated rows for only the named fields, across the given settings objects. */
    public static void addRowsFiltered(ARXSettingsPane.Section section, Set<String> fields, Preferences... sources) {
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        for (Preferences source : sources) {
            rows.addAll(rows(source, fields));
        }
        section.addCard(rows);
    }

    /** Appends all generated rows to one card, so they share borders and hairlines like other pages. */
    public static void addTo(ARXSettingsPane.Section section, Preferences preferences) {
        addTo(section, preferences, new ARXSettingsPane.Row[0]);
    }

    /** Same as {@link #addTo(ARXSettingsPane.Section, Preferences)}, with extra rows in the same card. */
    public static void addTo(ARXSettingsPane.Section section, Preferences preferences, ARXSettingsPane.Row... extra) {
        ARXButton resetAll = new ARXButton((String) null, Icons.refresh(), ARXButton.Variant.SECONDARY, preferences::reset);
        resetAll.setToolTipText(Language.translate("Reset all defaults"));
        resetAll.setPreferredSize(new Dimension(30, 30));
        section.accessory(resetAll);
        List<ARXSettingsPane.Row> all = rows(preferences);
        all.addAll(List.of(extra));
        section.addCard(all);
    }

    /** Creates the rows for all preferences of the given object. */
    public static List<ARXSettingsPane.Row> rows(Preferences preferences) {
        return rows(preferences, null);
    }

    /** Creates rows for the given fields, or every field when {@code fields} is null. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<ARXSettingsPane.Row> rows(Preferences preferences, Set<String> fields) {
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        for (Map.Entry<String, Preference<?>> entry : preferences.fields()) {
            if (fields != null && !fields.contains(entry.getKey())) {
                continue;
            }
            Preference<?> preference = entry.getValue();
            JComponent control = control(preference);
            if (control == null) {
                continue;
            }
            String caption = preference.label() == null ? entry.getKey() : preference.label();
            String hint = preference.description() == null ? "" : preference.description();
            ARXSettingsPane.Row row = ARXSettingsPane.row(ARXSettingsPane.Text.of(caption), ARXSettingsPane.Text
                    .of(hint), control);
            List<String> words = new ArrayList<>(preference.keywords());
            words.add(caption);
            words.add(entry.getKey());
            words.add("reset");
            row.keywords(words.toArray(String[]::new));
            installMenu(row, preference);
            rows.add(row);
        }
        return rows;
    }

    /** Installs a right-click menu on the row and every control inside it. */
    private static void installMenu(Component component, Preference<?> preference) {
        JPopupMenu menu = ARXContextMenu.of(m -> {
            m.menu(defaultText(preference.defaultValue())).disableWhen(true);
            m.separator();
            m.menu(Language.translate("Reset to default"), Icons.refresh())
                    .disableWhen(() -> Objects.equals(preference.get(), preference.defaultValue()))
                    .action(preference::reset);
        });

        MouseAdapter listener = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    menu.show(event.getComponent(), event.getX(), event.getY());
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    menu.show(event.getComponent(), event.getX(), event.getY());
                }
            }
        };
        component.addMouseListener(listener);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                installMenu(child, preference);
            }
        }
    }

    /** Builds the live "Default: value" caption, translating enum captions through {@link Labeled}. */
    private static Variable<String> defaultText(Object value) {
        if (value instanceof Labeled labeled) {
            return Language.translate("Default").flatMap(prefix -> Language.translate(labeled.label()).map(label -> prefix + ": " + label));
        }
        return Language.translate("Default").map(prefix -> prefix + ": " + value);
    }

    /** The translated wording of an enum constant, falling back to its string form. */
    private static String display(Object value) {
        return value instanceof Labeled labeled ? Language.translate(labeled.label()).get() : String.valueOf(value);
    }

    /**
     * Creates just the input matching a preference's runtime type, for a host which lays the
     * control out itself instead of using a generated {@link ARXSettingsPane.Row}.
     *
     * @param preference the preference to bind
     * @return the bound control
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static JComponent input(Preference<?> preference) {
        return control((Preference) preference);
    }

    /** Creates the input matching the preference's runtime type. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JComponent control(Preference preference) {
        Object value = preference.get();
        if (value instanceof Boolean) {
            ARXToggle toggle = new ARXToggle(Boolean.TRUE.equals(value));
            toggle.addActionListener(event -> preference.set(toggle.isSelected()));
            ARXTextBinding.onChange(preference, next -> {
                boolean selected = Boolean.TRUE.equals(next);
                if (toggle.isSelected() != selected) {
                    toggle.setSelected(selected);
                }
            });
            return toggle;
        }
        if (value instanceof Enum<?>) {
            Object[] constants = value.getClass().getEnumConstants();
            ARXComboBox<Object> combo = new ARXComboBox<>(constants);
            combo.setFont(Theme.font(Font.PLAIN, 13));
            combo.setRenderer(new EnumRenderer());
            combo.setSelectedItem(value);
            combo.addActionListener(event -> preference.set(combo.getSelectedItem()));
            ARXTextBinding.onChange(preference, next -> {
                if (combo.getSelectedItem() != next) {
                    combo.setSelectedItem(next);
                }
            });
            return combo;
        }
        if (preference instanceof Preferences.IntPreference integer) {
            int min = integer.min() == Integer.MIN_VALUE ? 0 : integer.min();
            int max = integer.max() == Integer.MAX_VALUE ? 100 : integer.max();
            ARXSpinner spinner = new ARXSpinner(integer.getAsInt()).range(min, max).step(1);
            style(spinner);
            spinner.addChangeListener(event -> integer.set(spinner.intValue()));
            ARXTextBinding.onChange(integer, next -> {
                if (spinner.intValue() != next.intValue()) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (preference instanceof Preferences.LongPreference number) {
            long min = number.min() == Long.MIN_VALUE ? 0 : number.min();
            long max = number.max() == Long.MAX_VALUE ? 100 : number.max();
            ARXSpinner spinner = new ARXSpinner(number.getAsLong()).range(min, max).step(1L);
            style(spinner);
            spinner.addChangeListener(event -> number.set(spinner.longValue()));
            ARXTextBinding.onChange(number, next -> {
                if (spinner.longValue() != next.longValue()) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (preference instanceof Preferences.DoublePreference number) {
            double min = Double.isInfinite(number.min()) ? 0d : number.min();
            double max = Double.isInfinite(number.max()) ? 100d : number.max();
            ARXSpinner spinner = new ARXSpinner(number.getAsDouble()).range(min, max).step(0.1d);
            style(spinner);
            spinner.addChangeListener(event -> number.set(spinner.doubleValue()));
            ARXTextBinding.onChange(number, next -> {
                if (spinner.doubleValue() != next.doubleValue()) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (value instanceof String && preference.options() != null && !preference.options().isEmpty()) {
            return optionCombo(preference);
        }
        if (value instanceof String) {
            ARXTextField field = new ARXTextField((String) value);
            field.setFont(Theme.font(Font.PLAIN, 13));
            field.setPreferredSize(new Dimension(200, 30));
            field.addActionListener(event -> preference.set(field.getText()));
            ARXTextBinding.onChange(preference, next -> {
                String text = next == null ? "" : next.toString();
                if (!field.getText().equals(text)) {
                    field.setText(text);
                }
            });
            return field;
        }
        return ARXSettingsPane.value(value == null ? "" : value.toString());
    }

    /** Builds a combo for a preference with a declared set of values. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JComponent optionCombo(Preference preference) {
        Map<Object, String> options = (Map) preference.options();
        ARXComboBox<Object> combo = new ARXComboBox<>(options.keySet().toArray());
        combo.setFont(Theme.font(Font.PLAIN, 13));
        combo.setPreferredSize(new Dimension(200, 30));
        combo.setRenderer(new OptionRenderer(options, preference.hasLiteralOptionLabels()));
        combo.setSelectedItem(preference.get());
        combo.addActionListener(event -> preference.set(combo.getSelectedItem()));
        ARXTextBinding.onChange(preference, next -> {
            if (combo.getSelectedItem() != next) {
                combo.setSelectedItem(next);
            }
        });
        return combo;
    }

    private static void style(Component component) {
        component.setFont(Theme.font(Font.PLAIN, 13));
        component.setPreferredSize(new Dimension(110, 30));
    }

    /** Shows a {@link Labeled} enum's translated caption instead of its constant name. */
    private static final class EnumRenderer extends ARXLabel implements ListCellRenderer<Object> {

        @Override
        public Component getListCellRendererComponent(JList<? extends Object> list, Object value, int index, boolean selected, boolean focused) {
            setOpaque(true);
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            setText(value == null ? Variable.of("") : value instanceof Labeled ? Language.translate(((Labeled) value).label()) : Variable
                    .of(display(value)));
            return this;
        }
    }

    /** Shows a declared option's caption instead of the stored value. */
    private static final class OptionRenderer extends ARXLabel implements ListCellRenderer<Object> {

        private final Map<Object, String> options;

        private final boolean literalLabels;

        OptionRenderer(Map<Object, String> options, boolean literalLabels) {
            this.options = options;
            this.literalLabels = literalLabels;
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Object> list, Object value, int index, boolean selected, boolean focused) {
            setOpaque(true);
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            String source = options.get(value);
            if (source == null) {
                setText(Variable.of(value == null ? "" : value.toString()));
            } else {
                // Non-ASCII captions such as native language names are already display text.
                boolean translate = !literalLabels && source.chars().allMatch(c -> c < 128);
                setText(translate ? Language.translate(source) : Variable.of(source));
            }
            return this;
        }
    }
}
