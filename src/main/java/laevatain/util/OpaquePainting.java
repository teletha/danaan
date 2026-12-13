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

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

/** Preserves LCD text rendering in opaque regions of a translucent surface. */
public final class OpaquePainting {

    private OpaquePainting() {
    }

    /**
     * Paints an opaque region through an RGB image in device pixels. Returns false when the caller
     * needs to fall back to direct painting.
     */
    public static boolean paint(Graphics graphics, Rectangle area, Color background, Consumer<Graphics> painter) {
        if (!(graphics instanceof Graphics2D target) || !AlphaComposite.SrcOver.equals(target.getComposite())
                || background.getAlpha() != 255) {
            return false;
        }
        Rectangle clip = target.getClipBounds();
        if (clip != null) {
            area = area.intersection(clip);
        }
        if (area.isEmpty()) {
            return true;
        }

        AffineTransform toDevice = target.getTransform();
        AffineTransform toUser;
        try {
            toUser = toDevice.createInverse();
        } catch (NoninvertibleTransformException e) {
            return false;
        }
        Rectangle pixels = toDevice.createTransformedShape(area).getBounds();
        toUser.translate(pixels.x, pixels.y);

        BufferedImage backing = new BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D content = backing.createGraphics();
        try {
            content.setColor(background);
            content.fillRect(0, 0, pixels.width, pixels.height);
            content.setRenderingHints(target.getRenderingHints());
            content.translate(-pixels.x, -pixels.y);
            content.transform(toDevice);
            content.clip(area);
            painter.accept(content);
        } finally {
            content.dispose();
        }

        Graphics2D output = (Graphics2D) target.create();
        try {
            // Copy device pixels without resampling or covering the transparent edges.
            output.clip(area);
            output.drawImage(backing, toUser, null);
        } finally {
            output.dispose();
        }
        return true;
    }
}
