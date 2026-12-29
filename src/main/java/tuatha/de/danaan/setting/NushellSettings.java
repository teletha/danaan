/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import kiss.Signal;
import kiss.Variable;
import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** Optional styling for Nushell sessions started by ToyBox. */
public final class NushellSettings extends Preferences {

    private record Preview(ColorPreview owner, String color) {
    }

    private final Variable<Optional<Preview>> colorPreview = Variable.of(Optional.empty());

    public enum Color implements Labeled {
        DEFAULT("Terminal text color", -1),
        GREEN("Green", 2),
        BLUE("Blue", 4),
        CYAN("Cyan", 6),
        MAGENTA("Magenta", 5),
        YELLOW("Yellow", 3),
        RED("Red", 1),
        BLACK("Black", 0),
        GRAY("Gray", 7);

        private static final Pattern HEX = Pattern.compile("#?[0-9A-Fa-f]{6}");

        private final String label;
        private final int paletteIndex;

        Color(String label, int paletteIndex) {
            this.label = label;
            this.paletteIndex = paletteIndex;
        }

        @Override
        public String label() {
            return label;
        }

        public int paletteIndex() {
            return paletteIndex;
        }

        public static Color preset(String value) {
            for (Color color : values()) {
                if (color.name().equalsIgnoreCase(value)) {
                    return color;
                }
            }
            return null;
        }

        public static String hex(String value) {
            String digits = value == null ? "" : value.strip();
            if (!HEX.matcher(digits).matches()) {
                return null;
            }
            return (digits.startsWith("#") ? digits : "#" + digits).toUpperCase(Locale.ROOT);
        }

    }

    public final Preference<Boolean> customize = initialize(false)
            .label("Customize Nushell colors")
            .description("Use ToyBox colors in new console tabs. Turn this off to use your Nushell configuration.")
            .keywords("nushell", "console", "theme", "color");

    public final Preference<String> promptColor = color(Color.GREEN)
            .label("Nushell prompt color")
            .description("Color of the working directory and prompt indicator.")
            .keywords("nushell", "console", "prompt", "color");

    public final Preference<Boolean> promptBold = initialize(true)
            .label("Bold Nushell prompt")
            .description("Use bold text for the prompt.")
            .keywords("nushell", "console", "prompt", "bold");

    public final Preference<String> inputColor = color(Color.DEFAULT)
            .label("Nushell input color")
            .description("Use one color for the command line. The terminal text color follows the light or dark theme.")
            .keywords("nushell", "console", "input", "color");

    public final Preference<String> tableHeaderColor = color(Color.BLUE)
            .label("Nushell table header color")
            .description("Color of column headings in Nushell output.")
            .keywords("nushell", "console", "table", "color");

    public static NushellSettings get() {
        return Preferences.of(NushellSettings.class);
    }

    /** Changes the displayed color without updating the persisted preference. */
    public ColorPreview previewColor(Preference<String> preference) {
        return new ColorPreview(preference);
    }

    public String displayedColor(Preference<String> preference) {
        return colorPreview.get().filter(preview -> preview.owner.preference == preference)
                .map(Preview::color).orElseGet(preference::get);
    }

    public Signal<Object> observeColors() {
        return observe().merge(colorPreview.observe().map(value -> (Object) value));
    }

    /** One color picker owns its preview until it is dismissed. */
    public final class ColorPreview implements AutoCloseable {
        private final Preference<String> preference;

        private ColorPreview(Preference<String> preference) {
            this.preference = preference;
        }

        public void show(String value) {
            Optional<Preview> next = Optional.of(new Preview(this, value));
            if (!next.equals(colorPreview.get())) {
                colorPreview.set(next);
            }
        }

        @Override
        public void close() {
            if (colorPreview.get().filter(preview -> preview.owner == this).isPresent()) {
                colorPreview.set(Optional.empty());
            }
        }
    }

    private Preference<String> color(Color fallback) {
        // Preset IDs retain their original enum spelling in older preference files.
        return initialize(fallback.name()).require(value -> {
            Color preset = Color.preset(value);
            if (preset != null) {
                return preset.name();
            }
            String hex = Color.hex(value);
            return hex == null ? fallback.name() : hex;
        });
    }
}
