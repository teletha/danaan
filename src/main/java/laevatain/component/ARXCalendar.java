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

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DecimalStyle;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.UIManager;

import kiss.Disposable;
import kiss.I;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import laevatain.util.Language;

/**
 * A month calendar with single-date selection. Browsing months and moving focus with the arrow
 * keys do not change the selection. Page Up and Page Down move between months, and Enter or Space
 * selects the focused date.
 */
public final class ARXCalendar extends JPanel implements ComponentHelper<ARXCalendar> {

    private static final int DAYS_IN_WEEK = 7;

    private static final YearMonth FIRST_MONTH = YearMonth.from(LocalDate.MIN);

    private static final YearMonth LAST_MONTH = YearMonth.from(LocalDate.MAX);

    private final ARXLabel monthLabel = new ARXLabel().horizontalAlignment(SwingConstants.CENTER);

    private final ARXLabel[] weekdays = new ARXLabel[DAYS_IN_WEEK];

    private final ARXButton[] days = new ARXButton[6 * DAYS_IN_WEEK];

    private final ARXButton previous = monthButton(-1, "Previous month");

    private final ARXButton next = monthButton(1, "Next month");

    private final ARXButton today = new ARXButton("Today", null, ARXButton.Variant.SECONDARY,
            () -> setSelectedDate(LocalDate.now())).focusable(true);

    private LocalDate selectedDate;

    /** The grid's tab stop also identifies the displayed month. */
    private LocalDate focusedDate;

    private int firstCell;

    private Locale locale;

    private Disposable translations;

    /** Displays the current month without selecting a date. */
    public ARXCalendar() {
        this(null);
    }

    /** Displays the month of the initially selected date, or the current month when null. */
    public ARXCalendar(LocalDate selectedDate) {
        super(new BorderLayout(0, 6));
        background(Theme.SURFACE);

        JPanel heading = new JPanel(new BorderLayout(8, 0));
        heading.setOpaque(false);
        monthLabel.setFont(monthLabel.getFont().deriveFont(Font.BOLD));
        heading.add(previous, BorderLayout.LINE_START);
        heading.add(monthLabel, BorderLayout.CENTER);
        heading.add(next, BorderLayout.LINE_END);
        add(heading, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(7, DAYS_IN_WEEK, 2, 2));
        grid.setOpaque(false);
        for (int index = 0; index < weekdays.length; index++) {
            ARXLabel weekday = new ARXLabel().color(Theme.MUTED).horizontalAlignment(SwingConstants.CENTER);
            weekdays[index] = weekday;
            grid.add(weekday);
        }
        for (int index = 0; index < days.length; index++) {
            int cell = index;
            ARXButton day = new ARXButton((String) null, null, ARXButton.Variant.SECONDARY, () -> selectCell(cell), true);
            day.setDefaultCapable(false);
            day.onKeyStroke(KeyStroke.getKeyStroke(VK_LEFT, 0), () -> moveDays(-1))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_RIGHT, 0), () -> moveDays(1))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_UP, 0), () -> moveDays(-DAYS_IN_WEEK))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_DOWN, 0), () -> moveDays(DAYS_IN_WEEK))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_PAGE_UP, 0), () -> moveMonth(-1))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_PAGE_DOWN, 0), () -> moveMonth(1))
                    .onKeyStroke(KeyStroke.getKeyStroke(VK_ENTER, 0), day::doClick);
            days[index] = day;
            grid.add(day);
        }
        add(grid, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        footer.setOpaque(false);
        footer.add(today);
        add(footer, BorderLayout.SOUTH);

        this.selectedDate = selectedDate;
        focusedDate = selectedDate == null ? LocalDate.now() : selectedDate;
        updateLocale(I.Lang.get());
        InspectorSupport.register(this);
    }

    /** Returns the selected date, or null when no date is selected. */
    public LocalDate getSelectedDate() {
        return selectedDate;
    }

    /** Selects a date and displays its month. Null clears the selection and keeps the current month. */
    public void setSelectedDate(LocalDate date) {
        LocalDate previous = selectedDate;
        selectedDate = date;
        focusDate(date == null ? focusedDate : date);
        if (!Objects.equals(previous, date)) {
            firePropertyChange("selectedDate", previous, date);
        }
    }

    /** Fluent equivalent of {@link #setSelectedDate(LocalDate)}. */
    public ARXCalendar selectedDate(LocalDate date) {
        setSelectedDate(date);
        return this;
    }

    /** Listens to selection changes from either user actions or setters, including clearing to null. */
    public ARXCalendar onSelected(Consumer<? super LocalDate> listener) {
        if (listener != null) {
            addPropertyChangeListener("selectedDate", event -> listener.accept((LocalDate) event.getNewValue()));
        }
        return this;
    }

    public YearMonth getDisplayedMonth() {
        return YearMonth.from(focusedDate);
    }

    /** Displays a month without changing the selected date. */
    public void setDisplayedMonth(YearMonth month) {
        if (!getDisplayedMonth().equals(Objects.requireNonNull(month))) {
            LocalDate date = selectedDate != null && month.equals(YearMonth.from(selectedDate)) ? selectedDate
                    : month.atDay(Math.min(focusedDate.getDayOfMonth(), month.lengthOfMonth()));
            focusDate(date);
        }
    }

    /** Displays a month without changing the selected date. */
    public ARXCalendar displayedMonth(YearMonth month) {
        setDisplayedMonth(month);
        return this;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (focusedDate != null) {
            refresh();
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        translations = Disposable.empty();
        translations.add(ARXTextBinding.onEDT(I.Lang, this::updateLocale));
        bindCaption(previous, "Previous month");
        bindCaption(next, "Next month");
        translations.add(ARXTextBinding.onEDT(Language.translate(translations, "Today"), today::setText));
    }

    @Override
    public void removeNotify() {
        if (translations != null) {
            translations.dispose();
            translations = null;
        }
        super.removeNotify();
    }

    private ARXButton monthButton(int step, String caption) {
        ARXButton button = new ARXButton((String) null, Icons.chevron(14, Theme.MUTED, step < 0),
                ARXButton.Variant.SECONDARY, () -> moveMonth(step)).focusable(true);
        labelButton(button, caption);
        return button;
    }

    private void bindCaption(ARXButton button, String caption) {
        translations.add(ARXTextBinding.onEDT(Language.translate(translations, caption), text -> labelButton(button, text)));
    }

    private static void labelButton(ARXButton button, String caption) {
        button.setToolTipText(caption);
        button.getAccessibleContext().setAccessibleName(caption);
    }

    private void updateLocale(String code) {
        locale = Locale.forLanguageTag(code);
        if (locale.getLanguage().isEmpty()) {
            locale = Locale.getDefault(Locale.Category.FORMAT);
        }
        refresh();
    }

    private void focusDate(LocalDate date) {
        focusedDate = date;
        refresh();
    }

    private void moveMonth(int step) {
        YearMonth month = getDisplayedMonth();
        if (isEnabled() && !(step < 0 ? month.equals(FIRST_MONTH) : month.equals(LAST_MONTH))) {
            focusDate(focusedDate.plusMonths(step));
        }
    }

    private void moveDays(int step) {
        if (isEnabled()) {
            long target = Math.clamp(focusedDate.toEpochDay() + step, LocalDate.MIN.toEpochDay(), LocalDate.MAX.toEpochDay());
            focusDate(LocalDate.ofEpochDay(target));
        }
    }

    private void selectCell(int index) {
        setSelectedDate(getDisplayedMonth().atDay(index - firstCell + 1));
        focusedButton().requestFocusInWindow();
    }

    private ARXButton focusedButton() {
        return days[firstCell + focusedDate.getDayOfMonth() - 1];
    }

    private void refresh() {
        boolean keepFocus = Arrays.stream(days).anyMatch(Component::isFocusOwner);
        YearMonth month = getDisplayedMonth();
        LocalDate first = month.atDay(1);
        LocalDate current = LocalDate.now();
        DayOfWeek weekStart = WeekFields.of(locale).getFirstDayOfWeek();
        firstCell = Math.floorMod(first.getDayOfWeek().getValue() - weekStart.getValue(), DAYS_IN_WEEK);

        String monthPattern = month.getYear() <= 0 ? "GyMMMM" : "yMMMM";
        monthLabel.setText(DateTimeFormatter.ofLocalizedPattern(monthPattern).withLocale(locale).format(first));
        for (int index = 0; index < weekdays.length; index++) {
            DayOfWeek weekday = weekStart.plus(index);
            weekdays[index].setText(weekday.getDisplayName(TextStyle.SHORT_STANDALONE, locale));
        }

        DateTimeFormatter dayNumber = DateTimeFormatter.ofPattern("d", locale).withDecimalStyle(DecimalStyle.of(locale));
        DateTimeFormatter fullDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        Font font = getFont();
        if (font == null) {
            font = UIManager.getFont("Label.font");
        }
        Font todayFont = font.deriveFont(font.getStyle() | Font.BOLD);
        for (int index = 0; index < days.length; index++) {
            ARXButton cell = days[index];
            int day = index - firstCell + 1;
            boolean inMonth = day >= 1 && day <= month.lengthOfMonth();
            cell.setVisible(inMonth);
            cell.setEnabled(isEnabled() && inMonth);
            cell.setFocusable(cell.isEnabled() && cell == focusedButton());
            if (inMonth) {
                LocalDate date = month.atDay(day);
                cell.setText(dayNumber.format(date));
                cell.setFont(date.equals(current) ? todayFont : font);
                cell.setSelected(date.equals(selectedDate));
                labelButton(cell, fullDate.format(date));
            }
        }
        previous.setEnabled(isEnabled() && !month.equals(FIRST_MONTH));
        next.setEnabled(isEnabled() && !month.equals(LAST_MONTH));
        today.setEnabled(isEnabled());
        if (keepFocus && isEnabled()) {
            focusedButton().requestFocusInWindow();
        }
    }
}
