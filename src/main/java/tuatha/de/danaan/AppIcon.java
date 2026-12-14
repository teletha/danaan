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

import com.formdev.flatlaf.extras.FlatSVGIcon;

/**
 * The application icon: a small four-blade pinwheel held inside a rounded square. It is the
 * fallback window icon while no activity is docked, and the icon a window starts with before its
 * activity glyph is applied. The vector source stays crisp at every native size.
 */
public final class AppIcon {

    private static final String ICON_PATH = "icons/app/square.svg";

    /** Native variants supplied to the window manager, smallest first. */
    private static final int[] SIZES = {16, 20, 32, 48, 128};

    private static final Map<Integer, FlatSVGIcon> icons = new ConcurrentHashMap<>();

    private AppIcon() {
    }

    /** Native-sized application images, smallest first. */
    public static List<Image> applicationImages() {
        List<Image> images = new ArrayList<>(SIZES.length);
        for (int size : SIZES) {
            images.add(svg(size).getImage());
        }
        return images;
    }

    private static FlatSVGIcon svg(int size) {
        return icons.computeIfAbsent(size, value -> new FlatSVGIcon(ICON_PATH, value, value));
    }
}
