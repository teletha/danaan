/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

class ARXWrapLabelTest {

    @Test
    void countsLinesAtTheWidthItWasActuallyGiven() {
        FontMetrics metrics = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()
                .getFontMetrics(new Font(Font.SANS_SERIF, Font.PLAIN, 14));

        assertEquals(1, ARXWrapLabel.lineCount("一時停止", metrics, 200));
        assertEquals(2, ARXWrapLabel.lineCount("一時停止", metrics, 40));
        assertEquals(2, ARXWrapLabel.lineCount("音量 80%", metrics, 40));
        assertEquals(2, ARXWrapLabel.lineCount("一行目\n二行目", metrics, 500));
        assertEquals(3, ARXWrapLabel.lineCount("一行目\n停止", metrics, 40));
        assertEquals(1, ARXWrapLabel.lineCount("", metrics, 100));
        assertEquals(1, ARXWrapLabel.lineCount(null, metrics, 100));
    }
}
