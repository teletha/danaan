/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan;

import java.awt.Image;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.swing.Icon;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import tuatha.de.danaan.setting.AppIconSettings;

/** The bundled ToyBox application icons, rendered from SVG at each native window icon size. */
public enum AppIcon {
    PINWHEEL("pinwheel", "Pinwheel"),
    APERTURE("aperture", "Aperture"),
    TILES("tiles", "Tiles"),
    FILM("film", "Film"),
    SQUARE("square", "Flower");

    /** Native variants supplied to the window manager, smallest first. */
    private static final int[] SIZES = {16, 20, 32, 48, 128};

    private final String id;
    private final String label;
    private final Map<Integer, FlatSVGIcon> icons = new ConcurrentHashMap<>();

    AppIcon(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** Native-sized application images, smallest first. */
    public static List<Image> applicationImages() {
        return current().images();
    }

    public static AppIcon current() {
        String stored = AppIconSettings.get().icon.get();
        for (AppIcon design : values()) {
            if (design.id.equals(stored)) {
                return design;
            }
        }
        return SQUARE;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public Icon thumbnail(int size) {
        return svg(size);
    }

    private List<Image> images() {
        List<Image> images = new ArrayList<>(SIZES.length);
        for (int size : SIZES) {
            images.add(svg(size).getImage());
        }
        return images;
    }

    private FlatSVGIcon svg(int size) {
        return icons.computeIfAbsent(size, value -> new FlatSVGIcon("icons/app/" + id + ".svg", value, value));
    }
}
