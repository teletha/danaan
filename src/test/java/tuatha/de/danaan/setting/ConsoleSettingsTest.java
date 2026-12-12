/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.ConsoleSettings.Fit;
import tuatha.de.danaan.setting.ConsoleSettings.Position;

class ConsoleSettingsTest {

    @Test
    void backgroundOpacityIsStoredPerTheme() {
        ConsoleSettings settings = ConsoleSettings.get();
        int light = settings.backgroundOpacityLight.get();
        int dark = settings.backgroundOpacityDark.get();
        try {
            settings.backgroundOpacityLight.set(20);
            settings.backgroundOpacityDark.set(80);

            assertEquals(20, settings.backgroundOpacityLight.get());
            assertEquals(80, settings.backgroundOpacityDark.get());
            assertEquals(20, settings.backgroundOpacity(false));
            assertEquals(80, settings.backgroundOpacity(true));
        } finally {
            settings.backgroundOpacityLight.set(light);
            settings.backgroundOpacityDark.set(dark);
        }
    }

    @Test
    void backgroundFitIsStoredPerTheme() {
        ConsoleSettings settings = ConsoleSettings.get();
        Fit light = settings.backgroundFitLight.get();
        Fit dark = settings.backgroundFitDark.get();
        try {
            settings.backgroundFitLight.set(Fit.CONTAIN);
            settings.backgroundFitDark.set(Fit.COVER);

            assertEquals(Fit.CONTAIN, settings.backgroundFit(false));
            assertEquals(Fit.COVER, settings.backgroundFit(true));
        } finally {
            settings.backgroundFitLight.set(light);
            settings.backgroundFitDark.set(dark);
        }
    }

    @Test
    void backgroundFitDefaultsToCover() {
        ConsoleSettings settings = ConsoleSettings.get();
        assertEquals(Fit.COVER, settings.backgroundFitLight.defaultValue());
        assertEquals(Fit.COVER, settings.backgroundFitDark.defaultValue());
    }

    @Test
    void backgroundPositionIsStoredPerTheme() {
        ConsoleSettings settings = ConsoleSettings.get();
        Position light = settings.backgroundPositionLight.get();
        Position dark = settings.backgroundPositionDark.get();
        try {
            settings.backgroundPositionLight.set(Position.TOP_LEFT);
            settings.backgroundPositionDark.set(Position.BOTTOM_RIGHT);

            assertEquals(Position.TOP_LEFT, settings.backgroundPosition(false));
            assertEquals(Position.BOTTOM_RIGHT, settings.backgroundPosition(true));
        } finally {
            settings.backgroundPositionLight.set(light);
            settings.backgroundPositionDark.set(dark);
        }
    }

    @Test
    void backgroundPositionDefaultsToCenter() {
        ConsoleSettings settings = ConsoleSettings.get();
        assertEquals(Position.CENTER, settings.backgroundPositionLight.defaultValue());
        assertEquals(Position.CENTER, settings.backgroundPositionDark.defaultValue());
    }

    @Test
    void backgroundOpacityDefaultsAndClampsInBothThemes() {
        ConsoleSettings settings = ConsoleSettings.get();
        int light = settings.backgroundOpacityLight.get();
        int dark = settings.backgroundOpacityDark.get();
        try {
            assertEquals(32, settings.backgroundOpacityLight.defaultValue());
            assertEquals(32, settings.backgroundOpacityDark.defaultValue());

            settings.backgroundOpacityLight.set(140);
            settings.backgroundOpacityDark.set(-10);
            assertEquals(100, settings.backgroundOpacityLight.get());
            assertEquals(0, settings.backgroundOpacityDark.get());
        } finally {
            settings.backgroundOpacityLight.set(light);
            settings.backgroundOpacityDark.set(dark);
        }
    }
}
