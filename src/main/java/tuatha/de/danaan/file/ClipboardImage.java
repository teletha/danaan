/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

/**
 * Reads image data copied to the OS clipboard and saves it as a PNG file in a folder.
 */
public final class ClipboardImage {

    private ClipboardImage() {
    }

    /**
     * Reads an image from the clipboard contents, or returns null when they carry no picture.
     * <p>
     * The native image flavor is tried first. Some applications only publish the picture as an
     * {@code image/png} stream, so the remaining image flavors are decoded as a fallback.
     * </p>
     *
     * @param contents the clipboard transferable, possibly null
     * @return the picture as a writable image, or null
     */
    public static BufferedImage read(Transferable contents) {
        if (contents == null) {
            return null;
        }
        BufferedImage image = attempt(contents, DataFlavor.imageFlavor);
        if (image != null) {
            return image;
        }
        for (DataFlavor flavor : contents.getTransferDataFlavors()) {
            if (flavor == null || !flavor.getMimeType().toLowerCase(Locale.ROOT).startsWith("image/")) {
                continue;
            }
            if (DataFlavor.imageFlavor.equals(flavor)) {
                continue;
            }
            try {
                BufferedImage decoded = toImage(contents.getTransferData(flavor));
                if (decoded != null) {
                    return decoded;
                }
            } catch (Exception ignored) {
                // Try the next image flavor; a publisher may offer one it cannot actually serve.
            }
        }
        return null;
    }

    private static BufferedImage attempt(Transferable contents, DataFlavor flavor) {
        if (!contents.isDataFlavorSupported(flavor)) {
            return null;
        }
        try {
            return toImage(contents.getTransferData(flavor));
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage toImage(Object data) {
        if (data instanceof BufferedImage buffered) {
            return writable(buffered);
        }
        if (data instanceof Image image) {
            return toBuffered(image);
        }
        try {
            if (data instanceof InputStream stream) {
                try (InputStream input = stream) {
                    return writableOrNull(ImageIO.read(input));
                }
            }
            if (data instanceof byte[] bytes) {
                return writableOrNull(ImageIO.read(new ByteArrayInputStream(bytes)));
            }
            if (data instanceof ByteBuffer buffer) {
                ByteBuffer copy = buffer.asReadOnlyBuffer();
                byte[] bytes = new byte[copy.remaining()];
                copy.get(bytes);
                return writableOrNull(ImageIO.read(new ByteArrayInputStream(bytes)));
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    private static BufferedImage writableOrNull(BufferedImage image) {
        return image == null ? null : writable(image);
    }

    private static BufferedImage toBuffered(Image image) {
        int width = image.getWidth(null);
        int height = image.getHeight(null);
        if (width <= 0 || height <= 0) {
            // Wait for asynchronously produced images before copying them.
            ImageIcon loaded = new ImageIcon(image);
            width = loaded.getIconWidth();
            height = loaded.getIconHeight();
            if (width <= 0 || height <= 0) {
                return null;
            }
            image = loaded.getImage();
        }
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    /** Turns unusual color models into a standard layout the PNG writer accepts directly. */
    private static BufferedImage writable(BufferedImage image) {
        int type = image.getType();
        if (type == BufferedImage.TYPE_INT_RGB || type == BufferedImage.TYPE_INT_ARGB
                || type == BufferedImage.TYPE_3BYTE_BGR || type == BufferedImage.TYPE_BYTE_GRAY
                || type == BufferedImage.TYPE_USHORT_GRAY) {
            return image;
        }
        int targetType = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), targetType);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    /**
     * Saves the picture as a new PNG file in the folder, choosing a unique name when pasting more
     * than once.
     *
     * @param image the picture to save
     * @param folder the destination folder
     * @return the created file
     * @throws IOException when the picture could not be written
     */
    public static Path save(BufferedImage image, Path folder) throws IOException {
        Path destination = folder.toAbsolutePath().normalize();
        Files.createDirectories(destination);
        Path file = uniqueFile(destination);
        try {
            if (!ImageIO.write(writable(image), "png", file.toFile())) {
                throw new IOException("No PNG image writer is available");
            }
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(file);
            throw e;
        }
        return file;
    }

    private static Path uniqueFile(Path folder) {
        Path candidate = folder.resolve("image.png");
        for (int suffix = 2; Files.exists(candidate); suffix++) {
            candidate = folder.resolve("image (" + suffix + ").png");
        }
        return candidate;
    }
}
