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

import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** Persisted console tabs, fonts and the background picture. */
public class ConsoleSettings extends Preferences {

    /** How the background picture is fitted to the terminal canvas. */
    public enum Fit implements Labeled {
        COVER("Cover"), CONTAIN("Contain");

        private final String label;

        Fit(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Where the overflow is anchored when the picture is covered. */
    public enum Position implements Labeled {
        TOP_LEFT("Top left", 0, 0),
        TOP("Top", .5f, 0),
        TOP_RIGHT("Top right", 1, 0),
        LEFT("Left", 0, .5f),
        CENTER("Center", .5f, .5f),
        RIGHT("Right", 1, .5f),
        BOTTOM_LEFT("Bottom left", 0, 1),
        BOTTOM("Bottom", .5f, 1),
        BOTTOM_RIGHT("Bottom right", 1, 1);

        private final String label;

        private final float x;

        private final float y;

        Position(String label, float x, float y) {
            this.label = label;
            this.x = x;
            this.y = y;
        }

        @Override
        public String label() {
            return label;
        }

        /** 0 at the left edge, 0.5 in the centre and 1 at the right edge. */
        public float x() {
            return x;
        }

        /** 0 at the top edge, 0.5 in the centre and 1 at the bottom edge. */
        public float y() {
            return y;
        }
    }

    /** One absolute working directory per line. */
    public final Preference<String> tabs = initialize("");

    public final IntPreference selected = initialize(0);

    /** Empty means the automatic monospace family. */
    public final Preference<String> fontFamily = initialize("");

    public final IntPreference fontSize = initialize(14).requireBetween(6, 48)
            .label("Console font size")
            .description("Size of the terminal text, independent of the application font.")
            .keywords("console", "terminal", "font", "size");

    /** A classpath resource or file path for the terminal background in light themes; empty hides it. */
    public final Preference<String> backgroundImageLight = initialize("images/console-background.jpg")
            .label("Console background (light)")
            .description("Picture behind the terminal text in light themes, or empty for a plain background.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "picture", "light");

    /** A classpath resource or file path for the terminal background in dark themes; empty hides it. */
    public final Preference<String> backgroundImageDark = initialize("images/console-background.jpg")
            .label("Console background (dark)")
            .description("Picture behind the terminal text in dark themes, or empty for a plain background.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "picture", "dark");

    /**
     * How opaque the picture behind the terminal text is in light themes, in percent. The cell
     * backgrounds cover the remaining share, so 0 hides the picture and 100 leaves the text over
     * the bare image.
     */
    public final IntPreference backgroundOpacityLight = initialize(32).requireBetween(0, 100)
            .label("Console background opacity (light)")
            .description("How strongly the picture shows behind the terminal text.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "opacity", "transparency", "percent", "light");

    /**
     * How opaque the picture behind the terminal text is in dark themes, in percent. The cell
     * backgrounds cover the remaining share, so 0 hides the picture and 100 leaves the text over
     * the bare image.
     */
    public final IntPreference backgroundOpacityDark = initialize(32).requireBetween(0, 100)
            .label("Console background opacity (dark)")
            .description("How strongly the picture shows behind the terminal text.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "opacity", "transparency", "percent", "dark");

    /** How the terminal picture is fitted in light themes; cover is the historical behaviour. */
    public final Preference<Fit> backgroundFitLight = initialize(Fit.COVER)
            .label("Console background fit (light)")
            .description("Cover fills the canvas and crops the overflow; contain keeps the whole picture.")
            .keywords("console", "terminal", "background", "image", "fit", "cover", "contain", "crop", "light");

    /** How the terminal picture is fitted in dark themes; cover is the historical behaviour. */
    public final Preference<Fit> backgroundFitDark = initialize(Fit.COVER)
            .label("Console background fit (dark)")
            .description("Cover fills the canvas and crops the overflow; contain keeps the whole picture.")
            .keywords("console", "terminal", "background", "image", "fit", "cover", "contain", "crop", "dark");

    /** Where the covered picture is anchored in light themes. */
    public final Preference<Position> backgroundPositionLight = initialize(Position.CENTER)
            .label("Console background position (light)")
            .description("Where cover anchors the overflowing picture.")
            .keywords("console", "terminal", "background", "image", "position", "anchor", "top", "bottom", "left", "right", "center", "light");

    /** Where the covered picture is anchored in dark themes. */
    public final Preference<Position> backgroundPositionDark = initialize(Position.CENTER)
            .label("Console background position (dark)")
            .description("Where cover anchors the overflowing picture.")
            .keywords("console", "terminal", "background", "image", "position", "anchor", "top", "bottom", "left", "right", "center", "dark");

    /** False only before the first console, so a fresh install still opens one tab. */
    public final Preference<Boolean> initialized = initialize(false);

    /**
     * The opacity of the terminal picture for one colour scheme.
     *
     * @param dark true for dark themes, false for light themes
     * @return the opacity in percent
     */
    public int backgroundOpacity(boolean dark) {
        return dark ? backgroundOpacityDark.get() : backgroundOpacityLight.get();
    }

    /**
     * The fitting of the terminal picture for one colour scheme.
     *
     * @param dark true for dark themes, false for light themes
     * @return how the picture is fitted
     */
    public Fit backgroundFit(boolean dark) {
        return dark ? backgroundFitDark.get() : backgroundFitLight.get();
    }

    /**
     * The cover anchor of the terminal picture for one colour scheme.
     *
     * @param dark true for dark themes, false for light themes
     * @return the anchor of the overflow
     */
    public Position backgroundPosition(boolean dark) {
        return dark ? backgroundPositionDark.get() : backgroundPositionLight.get();
    }

    public static ConsoleSettings get() {
        return Preferences.of(ConsoleSettings.class);
    }
}
