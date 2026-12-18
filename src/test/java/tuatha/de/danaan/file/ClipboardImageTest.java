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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Image;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClipboardImageTest {

    @Test
    void readsTheNativeImageFlavor() {
        BufferedImage source = new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB);
        Image image = source;
        Transferable contents = transferable(new DataFlavor[] {DataFlavor.imageFlavor}, DataFlavor.imageFlavor, image);

        BufferedImage read = ClipboardImage.read(contents);

        assertNotNull(read);
        assertEquals(4, read.getWidth());
        assertEquals(3, read.getHeight());
    }

    @Test
    void readsAnImagePngStreamFlavor() throws Exception {
        BufferedImage source = new BufferedImage(5, 2, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(source, "png", bytes);
        DataFlavor png = new DataFlavor("image/png; class=java.io.InputStream");
        Transferable contents = transferable(new DataFlavor[] {png}, png,
                new ByteArrayInputStream(bytes.toByteArray()));

        BufferedImage read = ClipboardImage.read(contents);

        assertNotNull(read);
        assertEquals(5, read.getWidth());
        assertEquals(2, read.getHeight());
    }

    @Test
    void ignoresClipboardContentWithoutAPicture() {
        Transferable contents = transferable(new DataFlavor[] {DataFlavor.stringFlavor}, DataFlavor.stringFlavor,
                "plain text");

        assertNull(ClipboardImage.read(contents));
        assertNull(ClipboardImage.read(null));
    }

    @Test
    void savesUniquePngFilesAndKeepsTransparency(@TempDir Path folder) throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 1, 0xFFFF0000);

        Path first = ClipboardImage.save(image, folder);
        Path second = ClipboardImage.save(image, folder);

        Path normalized = folder.toAbsolutePath().normalize();
        assertEquals(normalized.resolve("image.png"), first);
        assertEquals(normalized.resolve("image (2).png"), second);
        BufferedImage reloaded = ImageIO.read(first.toFile());
        assertEquals(8, reloaded.getWidth());
        assertEquals(0, reloaded.getRGB(0, 0) >>> 24, "transparent pixels stay transparent");
        assertEquals(255, reloaded.getRGB(1, 1) >>> 24);
    }

    private static Transferable transferable(DataFlavor[] flavors, DataFlavor supported, Object data) {
        return new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return flavors;
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return supported.equals(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws IOException, UnsupportedFlavorException {
                if (!supported.equals(flavor)) {
                    throw new UnsupportedFlavorException(flavor);
                }
                return data;
            }
        };
    }
}
