/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.component.ARXWrapLabel;
import laevatain.preference.Theme;
import tuatha.de.danaan.media.Photo;

class PhotoInspectorTest {

    @Test
    void aLongFileNameWrapsInsideTheInspector() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(new FlatLightLaf());
                Theme.install();
            } catch (javax.swing.UnsupportedLookAndFeelException e) {
                throw new AssertionError(e);
            }

            PhotoInspector inspector = new PhotoInspector();
            inspector.setSize(280, 600);
            inspector.doLayout();
            JScrollPane scroll = (JScrollPane) inspector.getComponent(0);
            scroll.doLayout();
            scroll.getViewport().doLayout();

            String name = "IMG_" + "0123456789".repeat(20) + ".jpg";
            inspector.show(photo(name));
            inspector.doLayout();
            scroll.doLayout();
            scroll.getViewport().doLayout();
            JComponent body = (JComponent) scroll.getViewport().getView();
            body.doLayout();

            ARXWrapLabel fileName = field(inspector, "fileName");
            assertTrue(fileName.getWidth() > 0, "The file name must receive the body width");
            assertTrue(fileName.getX() + fileName.getWidth() <= body.getWidth(),
                    "A long file name must stay inside the inspector");
            assertTrue(fileName.getHeight() > fileName.getFontMetrics(fileName.getFont()).getHeight(),
                    "A long file name must wrap onto more than one line");
        });
    }

    private static Photo photo(String fileName) {
        return new Photo(1, 1, "C:\\Pictures", Path.of("C:\\Pictures", fileName), fileName, "jpg", 4096, 0, 0, 0, 0,
                null, null, null, null, null, null, null, 0, false, 0, null, 0, null, null, null, 0);
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object target, String name) {
        try {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
