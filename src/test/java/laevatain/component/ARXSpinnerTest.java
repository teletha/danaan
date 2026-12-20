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

import static org.junit.jupiter.api.Assertions.*;

import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class ARXSpinnerTest {

    @Test
    void integralRangeStopsAtBothBoundsEvenWithMixedNumberTypes() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSpinner spinner = new ARXSpinner(2).range(0L, 4d, 2L);
            assertEquals(0, spinner.getPreviousValue());
            assertEquals(4, spinner.getNextValue());
            spinner.value((Number) spinner.getNextValue());
            assertNull(spinner.getNextValue());
            spinner.value(0L);
            assertNull(spinner.getPreviousValue());
            assertEquals(2, spinner.getNextValue());
        });
    }

    @Test
    void longRangesKeepPrecisionAboveTheExactIntegerRangeOfDouble() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            long start = 9_007_199_254_740_992L;
            ARXSpinner spinner = new ARXSpinner(start + 1).range(start, start + 3, 1);
            assertEquals(start, spinner.getPreviousValue());
            assertEquals(start + 2, spinner.getNextValue());
            spinner.value(start + 3);
            assertEquals(start + 3, spinner.longValue());
            assertNull(spinner.getNextValue());
        });
    }

    @Test
    void aFractionalStepStaysFractionalAndOnlyValueChangesNotify() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSpinner spinner = new ARXSpinner(0.5f).range(0, 1, 0.25f);
            assertEquals(0.25d, spinner.getPreviousValue());
            assertEquals(0.75d, spinner.getNextValue());
            List<Double> values = new ArrayList<>();
            spinner.onChange(event -> values.add(spinner.doubleValue()));

            spinner.value(0.75f).value(0.75d).value(1);
            assertEquals(List.of(0.75, 1.0), values);
            assertNull(spinner.getNextValue());
        });
    }

    @Test
    void anUnfocusedEditorsWheelEventIsForwardedWithoutChangingTheValue() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSpinner spinner = new ARXSpinner(3).range(0, 10);
            JScrollPane scroll = new JScrollPane(spinner);
            scroll.setWheelScrollingEnabled(false);
            List<Integer> rotations = new ArrayList<>();
            scroll.addMouseWheelListener(event -> rotations.add(event.getWheelRotation()));
            var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            assertFalse(field.isFocusOwner());
            var wheel = new MouseWheelEvent(field, MouseEvent.MOUSE_WHEEL, 0, 0, 5, 5, 0, false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 2);

            field.dispatchEvent(wheel);

            assertEquals(List.of(2), rotations);
            assertTrue(wheel.isConsumed());
            assertEquals(3, spinner.intValue());
        });
    }
}
