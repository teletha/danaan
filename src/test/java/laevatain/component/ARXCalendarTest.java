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

import static java.awt.event.KeyEvent.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;

import org.junit.jupiter.api.Test;

import kiss.I;
import laevatain.preference.Theme;

class ARXCalendarTest {

    @Test
    void changingMonthsDoesNotSelectAndRepeatedSelectionsAreSilent() throws Exception {
        onEdt("en", () -> {
            LocalDate leapDay = LocalDate.of(2024, 2, 29);
            List<LocalDate> changes = new ArrayList<>();
            ARXCalendar calendar = new ARXCalendar(leapDay).onSelected(changes::add);

            JPanel heading = region(calendar, BorderLayout.NORTH);
            var next = (ARXButton) ((BorderLayout) heading.getLayout()).getLayoutComponent(BorderLayout.LINE_END);
            next.doClick(0);
            assertEquals(YearMonth.of(2024, 3), calendar.getDisplayedMonth());
            assertEquals(leapDay, calendar.getSelectedDate());
            assertTrue(changes.isEmpty());

            assertSame(calendar, calendar.displayedMonth(YearMonth.of(2024, 4)));
            assertEquals(YearMonth.of(2024, 4), calendar.getDisplayedMonth());
            assertEquals(leapDay, calendar.getSelectedDate());

            calendar.setSelectedDate(leapDay);
            assertEquals(YearMonth.of(2024, 2), calendar.getDisplayedMonth());
            assertTrue(changes.isEmpty());

            ARXButton first = days(calendar).stream().filter(cell -> cell.getText().equals("1")).findFirst().orElseThrow();
            first.doClick(0);
            first.doClick(0);
            calendar.setSelectedDate(null);
            calendar.setSelectedDate(null);
            assertEquals(Arrays.asList(LocalDate.of(2024, 2, 1), null), changes);
            assertNull(calendar.getSelectedDate());
        });
    }

    @Test
    void leapMonthUsesTheLocaleWeekOrder() throws Exception {
        onEdt("en-GB", () -> {
            ARXCalendar calendar = new ARXCalendar(LocalDate.of(2024, 2, 29));
            JPanel grid = region(calendar, BorderLayout.CENTER);
            assertEquals("Mon", ((ARXLabel) grid.getComponent(0)).getText());
            assertEquals("Thu", ((ARXLabel) grid.getComponent(3)).getText());
            assertFalse(grid.getComponent(7).isVisible());
            assertEquals("1", ((ARXButton) grid.getComponent(10)).getText());
            assertEquals(29, days(calendar).size());
            assertEquals("29", focusedDay(calendar).getText());
        });
    }

    @Test
    void arrowKeysCrossMonthBoundariesWithoutSelectingUntilEnter() throws Exception {
        onEdt("en", () -> {
            LocalDate leapDay = LocalDate.of(2024, 2, 29);
            ARXCalendar calendar = new ARXCalendar(leapDay);
            activate(focusedDay(calendar), VK_RIGHT);
            assertEquals(YearMonth.of(2024, 3), calendar.getDisplayedMonth());
            assertEquals(leapDay, calendar.getSelectedDate());
            assertEquals("1", focusedDay(calendar).getText());

            activate(focusedDay(calendar), VK_ENTER);
            assertEquals(LocalDate.of(2024, 3, 1), calendar.getSelectedDate());

            calendar.disabled(true);
            assertTrue(days(calendar).stream().noneMatch(ARXButton::isEnabled));
            days(calendar).getLast().doClick(0);
            assertEquals(LocalDate.of(2024, 3, 1), calendar.getSelectedDate());
            calendar.disabled(false);
            assertEquals("1", focusedDay(calendar).getText());
        });
    }

    @Test
    void changingTheInterfaceLanguageUpdatesTheDisplayedMonthAndControls() throws Exception {
        onEdt("en", () -> {
            ARXCalendar calendar = new ARXCalendar(LocalDate.of(2024, 2, 29));
            JPanel host = new JPanel();
            host.add(calendar);
            host.addNotify();
            try {
                JPanel heading = region(calendar, BorderLayout.NORTH);
                BorderLayout layout = (BorderLayout) heading.getLayout();
                var title = (ARXLabel) layout.getLayoutComponent(BorderLayout.CENTER);
                var next = (ARXButton) layout.getLayoutComponent(BorderLayout.LINE_END);
                assertEquals("February 2024", title.getText());
                assertEquals("Next month", next.getToolTipText());

                I.Lang.set("ja");
                assertEquals("2024年2月", title.getText());
                assertEquals("次の月", next.getAccessibleContext().getAccessibleName());
                assertEquals(LocalDate.of(2024, 2, 29), calendar.getSelectedDate());
            } finally {
                host.removeNotify();
            }
        });
    }

    @Test
    void pagingAcrossShorterMonthsClampsFocusWithoutChangingSelection() throws Exception {
        onEdt("en", () -> {
            LocalDate january = LocalDate.of(2024, 1, 31);
            ARXCalendar calendar = new ARXCalendar(january);
            List<LocalDate> changes = new ArrayList<>();
            calendar.onSelected(changes::add);

            activate(focusedDay(calendar), VK_PAGE_DOWN);
            assertEquals(YearMonth.of(2024, 2), calendar.getDisplayedMonth());
            assertEquals("29", focusedDay(calendar).getText());
            assertEquals(january, calendar.getSelectedDate());
            assertTrue(changes.isEmpty());

            activate(focusedDay(calendar), VK_PAGE_UP);
            assertEquals(YearMonth.of(2024, 1), calendar.getDisplayedMonth());
            assertEquals("29", focusedDay(calendar).getText());
            assertEquals("31", days(calendar).stream().filter(ARXButton::isSelected)
                    .map(ARXButton::getText).findFirst().orElseThrow());
        });
    }

    @Test
    void tabStopAndNavigationStayWithinTheSupportedDateRange() throws Exception {
        onEdt("en", () -> {
            ARXCalendar calendar = new ARXCalendar(LocalDate.MIN);
            JPanel heading = region(calendar, BorderLayout.NORTH);
            BorderLayout layout = (BorderLayout) heading.getLayout();
            var previous = (ARXButton) layout.getLayoutComponent(BorderLayout.LINE_START);
            var next = (ARXButton) layout.getLayoutComponent(BorderLayout.LINE_END);
            assertFalse(previous.isEnabled());
            assertTrue(next.isEnabled());
            activate(focusedDay(calendar), VK_LEFT);
            activate(focusedDay(calendar), VK_PAGE_UP);
            assertEquals(YearMonth.from(LocalDate.MIN), calendar.getDisplayedMonth());
            assertEquals("1", focusedDay(calendar).getText());

            calendar.selectedDate(LocalDate.MAX);
            assertTrue(previous.isEnabled());
            assertFalse(next.isEnabled());
            activate(focusedDay(calendar), VK_RIGHT);
            activate(focusedDay(calendar), VK_PAGE_DOWN);
            assertEquals(YearMonth.from(LocalDate.MAX), calendar.getDisplayedMonth());
            assertEquals("31", focusedDay(calendar).getText());
            assertEquals(1, days(calendar).stream().filter(ARXButton::isFocusable).count());
        });
    }

    @Test
    void todayMovesTheSelectionAndNotifiesAfterTheMonthIsUpdated() throws Exception {
        onEdt("en", () -> {
            ARXCalendar calendar = new ARXCalendar(LocalDate.of(2000, 1, 1));
            List<LocalDate> notifiedDates = new ArrayList<>();
            List<YearMonth> notifiedMonths = new ArrayList<>();
            calendar.onSelected(date -> {
                assertEquals(date, calendar.getSelectedDate());
                notifiedDates.add(date);
                notifiedMonths.add(calendar.getDisplayedMonth());
            });

            LocalDate before = LocalDate.now();
            var today = (ARXButton) region(calendar, BorderLayout.SOUTH).getComponent(0);
            today.doClick(0);
            LocalDate after = LocalDate.now();

            LocalDate selected = calendar.getSelectedDate();
            assertTrue(selected.equals(before) || selected.equals(after));
            assertEquals(List.of(selected), notifiedDates);
            assertEquals(List.of(YearMonth.from(selected)), notifiedMonths);
        });
    }

    @Test
    void reattachingTheCalendarResumesLanguageUpdatesWithoutLosingSelection() throws Exception {
        onEdt("en", () -> {
            LocalDate selected = LocalDate.of(2024, 2, 29);
            ARXCalendar calendar = new ARXCalendar(selected);
            JPanel host = new JPanel();
            host.add(calendar);
            JPanel heading = region(calendar, BorderLayout.NORTH);
            var title = (ARXLabel) ((BorderLayout) heading.getLayout()).getLayoutComponent(BorderLayout.CENTER);

            host.addNotify();
            try {
                assertEquals("February 2024", title.getText());
            } finally {
                host.removeNotify();
            }
            I.Lang.set("ja");
            assertEquals("February 2024", title.getText());

            host.addNotify();
            try {
                assertEquals("2024年2月", title.getText());
                assertEquals(selected, calendar.getSelectedDate());
                I.Lang.set("en");
                assertEquals("February 2024", title.getText());
            } finally {
                host.removeNotify();
            }
        });
    }

    private static void onEdt(String language, Runnable test) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String previous = I.Lang.get();
            var lookAndFeel = UIManager.getLookAndFeel();
            Object padding = UIManager.get(Theme.Key.BUTTON_PADDING);
            try {
                I.Lang.set(language);
                FlatLightLaf.setup();
                UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6));
                test.run();
            } finally {
                I.Lang.set(previous);
                UIManager.put(Theme.Key.BUTTON_PADDING, padding);
                try {
                    UIManager.setLookAndFeel(lookAndFeel);
                } catch (javax.swing.UnsupportedLookAndFeelException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
    }

    private static JPanel region(JPanel panel, String side) {
        return (JPanel) ((BorderLayout) panel.getLayout()).getLayoutComponent(side);
    }

    private static List<ARXButton> days(ARXCalendar calendar) {
        return Arrays.stream(region(calendar, BorderLayout.CENTER).getComponents()).filter(ARXButton.class::isInstance)
                .map(ARXButton.class::cast).filter(ARXButton::isVisible).toList();
    }

    private static ARXButton focusedDay(ARXCalendar calendar) {
        return days(calendar).stream().filter(ARXButton::isFocusable).findFirst().orElseThrow();
    }

    private static void activate(ARXButton day, int key) {
        Object action = day.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key, 0));
        day.getActionMap().get(action).actionPerformed(new ActionEvent(day, ActionEvent.ACTION_PERFORMED, "key"));
    }
}
