/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import java.awt.Color;

import javax.swing.UIManager;

/**
 * A colour which resolves a Swing UI-default key every time it is painted.
 * <p>
 * Unlike a plain {@code UIManager.getColor()} result this is safe to keep on a component: a runtime
 * theme change is picked up on the next repaint without recreating the component. An optional alpha
 * is applied on top of the themed colour.
 * </p>
 */
public final class ThemedColor extends Color {

    private final String key;

    private final Color fallback;

    private final float alpha;

    private ThemedColor(String key, Color fallback, float alpha) {
        super(0, 0, 0, 0);
        this.key = key;
        this.fallback = fallback;
        this.alpha = alpha;
    }

    /** @return a colour following {@code key}, or {@code fallback} when the key is not a colour */
    public static Color of(String key, Color fallback) {
        return new ThemedColor(key, fallback, 1f);
    }

    /** @return a colour following {@code key} with the given opacity applied */
    public static Color of(String key, Color fallback, float alpha) {
        return new ThemedColor(key, fallback, Math.max(0f, Math.min(1f, alpha)));
    }

    private Color resolved() {
        Color value = UIManager.getColor(key);
        if (value == null) {
            value = fallback;
        }
        if (alpha >= 1f) {
            return value;
        }
        return new Color(value.getRed(), value.getGreen(), value.getBlue(),
                (int) Math.round(alpha * 255));
    }

    @Override
    public int getRGB() {
        return resolved().getRGB();
    }

    @Override
    public int getRed() {
        return resolved().getRed();
    }

    @Override
    public int getGreen() {
        return resolved().getGreen();
    }

    @Override
    public int getBlue() {
        return resolved().getBlue();
    }

    @Override
    public int getAlpha() {
        return resolved().getAlpha();
    }

    @Override
    public Color brighter() {
        return resolved().brighter();
    }

    @Override
    public Color darker() {
        return resolved().darker();
    }
}
