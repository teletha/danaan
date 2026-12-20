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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRootPane;
import javax.swing.JWindow;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Icons;
import laevatain.preference.Labeled;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskProgress;
import laevatain.task.TaskState;
import laevatain.util.Language;
import laevatain.util.OpaquePainting;
import laevatain.util.ThemedColor;
import net.miginfocom.swing.MigLayout;

/**
 * A transient notice or task progress indicator anchored to a corner of the owner's window.
 * <p>
 * Toasts never grab focus or block input. A plain notice disappears after its timeout; a toast
 * bound to a {@link Task} or {@link SwingWorker} follows its progress and state and offers a cancel
 * button.
 * Several toasts in the same corner stack downwards or upwards depending on the anchor.
 * </p>
 */
public final class ARXToast {

    /** The window corner a toast is pinned to. */
    public enum Corner implements Labeled {
        TOP_LEFT("Top left"), TOP_RIGHT("Top right"), BOTTOM_LEFT("Bottom left"), BOTTOM_RIGHT("Bottom right");

        private final String label;

        Corner(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Where a notice is shown: inside the app window, or on one of the display edges. */
    public enum Display implements Labeled {
        /** Inside the owner window. */
        WINDOW("App window"),
        /** Screen edge of the display containing the owner window. */
        DISPLAY("App display"),
        /** Screen edge of the primary display. */
        PRIMARY("Main display");

        private final String label;

        Display(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** The kind of notice; chooses its icon, accent colour and default title. */
    public enum Severity implements Labeled {
        INFO("Information", "mdi:information", Theme.ACCENT),
        SUCCESS("Success", "mdi:check", Theme.ACCENT),
        WARNING("Warning", "mdi:alert", Theme.GOLD),
        ERROR("Error", "mdi:alert-circle", Theme.DANGER);

        private final String label;

        private final String iconName;

        private final Color color;

        Severity(String label, String icon, Color color) {
            this.label = label;
            this.iconName = icon;
            this.color = color;
        }

        @Override
        public String label() {
            return label;
        }

        /** The severity icon at its default toast size. */
        public Icon icon() {
            return icon(16);
        }

        /** The severity icon at the given size, tinted with the severity colour. */
        public Icon icon(int size) {
            return icon(size, color);
        }

        /** The severity icon at the given size, tinted to suit the card it sits on. */
        public Icon icon(int size, Color tint) {
            return Icons.of(iconName, size, tint);
        }

        private Color color() {
            return color;
        }
    }

    private static int defaultTimeout = 5000;

    private static int maxToasts = 5;

    private static Corner defaultCorner = Corner.BOTTOM_RIGHT;

    private static Display defaultDisplay = Display.WINDOW;

    private static final int DEFAULT_MARGIN = 20;

    /** Smallest notice width, so short messages still read as a card. */
    private static final int MIN_WIDTH = 300;

    private static final int MAX_WIDTH = 420;

    /** Vertical gap between stacked notices, in pixels. */
    private static int defaultGap = 10;

    private static final Color BACKGROUND = ThemedColor.of("ToolTip.background", new Color(40, 44, 52));

    private static final Color FOREGROUND = ThemedColor.of("ToolTip.foreground", Color.WHITE);

    /** Duration of the stack reflow, in milliseconds. */
    private static final int REFLOW_DURATION = 500;

    /** Toasts currently visible, used to stack them per window and corner. */
    private static final List<ARXToast> VISIBLE = new ArrayList<>();

    private final Component owner;

    private final Corner corner;

    private Display display = defaultDisplay;

    /** True when the caller explicitly asked for a screen-edge notice. */
    private boolean screenExplicit;

    private ARXLayer layer;

    /** The panel itself, reused between notices. */
    private final JPanel panel;

    /** When true the toast lives in a borderless always-on-top window at the screen edge. */
    private boolean screen = defaultDisplay != Display.WINDOW;

    private JWindow screenWindow;

    private int exitDuration = 500;

    private int timeout = defaultTimeout;

    private int margin = DEFAULT_MARGIN;

    /** Card colour; overridable for notices shown on top of dark media. */
    private Color surface = BACKGROUND;

    /** Text colour used by every row of the card. */
    private Color ink = FOREGROUND;

    /** Accent for headings when the card does not follow the active light theme. */
    private Color heading = Theme.ACCENT;

    private boolean dark;

    /** Uses a solid near-black card with light text, for notices over video. */
    public ARXToast dark() {
        dark = true;
        surface = new Color(22, 24, 28, 245);
        ink = Color.WHITE;
        heading = new Color(150, 200, 255);
        // The layer was built with the light theme's surface, so the card colour has to follow.
        if (layer != null) {
            layer.background(surface);
        }
        return this;
    }

    /** Animated distance from the window/screen corner, used by the stacking reflow. */
    private int stackOffset;

    private Timer slideTimer;

    private Timer dismissTimer;

    /** Removes this toast from the stack when its close animation has finished. */
    private Timer deregisterTimer;

    private PropertyChangeListener workerListener;

    private SwingWorker<?, ?> worker;

    private List<Task.Subscription> taskSubscriptions = List.of();

    private boolean counted;

    private JProgressBar manualProgressBar;

    /** The rows a 詳細 toggle expands into, and the state of that toggle. */
    private Supplier<List<Detail>> detailProvider;

    private JPanel detailPanel;

    private ARXButton detailToggle;

    private boolean detailsShown;

    /** Progress can arrive more often than the expanded rows need to be redrawn. */
    private final Timer detailsRefresh = new Timer(200, event -> refreshDetails());

    private SwingWorker<DetailRows, Void> detailWorker;

    private DetailRows displayedDetails;

    /** How many expanded rows fit before the rest are counted instead of listed. */
    private static final int DETAIL_ROWS = 6;

    private record DetailRows(List<Detail> visible, int remaining) {
    }

    private ToastText manualStatus;

    private JLabel manualItem;

    private JLabel manualElapsed;

    private JLabel manualTitle;

    private JLabel taskTitle;

    private JLabel manualPercent;

    /** Runs when the notice is left-clicked, then the notice closes. */
    private Runnable onClick;

    private boolean activated;

    private final MouseAdapter clickListener = new MouseAdapter() {
        @Override
        public void mouseClicked(MouseEvent event) {
            if (onClick == null || activated || !SwingUtilities.isLeftMouseButton(event)) {
                return;
            }
            activated = true;
            Runnable action = onClick;
            close();
            action.run();
        }
    };

    /**
     * @param owner the component whose window hosts the toast
     */
    public ARXToast(Component owner) {
        this(owner, defaultCorner);
    }

    /**
     * @param owner the component whose window hosts the toast
     * @param corner the corner of that window to pin the toast to
     */
    public ARXToast(Component owner, Corner corner) {
        if (owner == null) {
            throw new IllegalArgumentException("owner is required");
        }
        this.owner = owner;
        this.corner = corner == null ? defaultCorner : corner;
        detailsRefresh.setRepeats(false);

        panel = new ToastPanel();
        panel.setOpaque(false);
        panel.addMouseListener(clickListener);
        panel.addComponentListener(new ComponentAdapter() {
            private int height;

            @Override
            public void componentResized(ComponentEvent event) {
                if (height != panel.getHeight()) {
                    height = panel.getHeight();
                    reflow();
                }
            }
        });
        layer = buildLayer(owner);
    }

    /** Pins the toast to a screen corner instead of the owner's window corner. */
    public ARXToast screen() {
        screenExplicit = true;
        screen = true;
        return this;
    }

    /** Runs an action when the notice is left-clicked; the notice closes first. */
    public ARXToast onClick(Runnable action) {
        onClick = action;
        panel.setCursor(action == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return this;
    }

    /** Builds a layer for the given host component (either the owner or the screen window's dummy). */
    private ARXLayer buildLayer(Component host) {
        ARXLayer created = new ARXLayer(host, panel)
                .layer(JLayeredPane.DRAG_LAYER)
                .bounds(this::bounds)
                .background(surface)
                .round(10)
                .shadow(ARXLayer.Shadow.NONE)
                .backdrop(null)
                .blocking(false)
                .focusOnShow(false)
                .dismissOnOutsideClick(false)
                .closeOnEscape(false)
                .duration(220, exitDuration)
                .easing(ARXLayer.Easing.EASE_OUT_QUART, ARXLayer.Easing.EASE_IN_QUART);
        applySlide(created);
        return created;
    }

    /** Default time a plain notice stays visible; 0 disables automatic dismissal. */
    public static void setDefaultTimeout(int milliseconds) {
        defaultTimeout = Math.max(0, milliseconds);
    }

    /** Maximum number of toasts visible at once; the oldest ones are closed first. */
    public static void setMaxToasts(int count) {
        maxToasts = Math.max(1, count);
    }

    /** Sets the vertical gap between stacked notices. */
    public static void setDefaultGap(int pixels) {
        defaultGap = Math.max(0, pixels);
    }

    /** Default corner for toasts created without an explicit one. */
    public static void setDefaultCorner(Corner corner) {
        defaultCorner = corner == null ? Corner.BOTTOM_RIGHT : corner;
    }

    /** Default display for screen-edge toasts. */
    public static void setDefaultDisplay(Display value) {
        defaultDisplay = value == null ? Display.WINDOW : value;
    }

    /** Chooses where the notice is shown; a display other than {@link Display#WINDOW} uses a screen window. */
    public ARXToast display(Display value) {
        Display next = value == null ? Display.WINDOW : value;
        boolean wasScreen = screen;
        display = next;
        screen = screenExplicit || next != Display.WINDOW;
        if (wasScreen != screen) {
            if (!screen && screenWindow != null) {
                screenWindow.dispose();
                screenWindow = null;
                layer = buildLayer(owner);
            } else if (screen && screenWindow == null) {
                installScreenWindow();
            }
        }
        return this;
    }

    /** Sets how long this notice stays visible; 0 disables the automatic dismissal. */
    public ARXToast timeout(int milliseconds) {
        timeout = Math.max(0, milliseconds);
        return this;
    }

    /** Sets the distance between the toast and the window or screen edge. */
    public ARXToast margin(int pixels) {
        margin = Math.max(0, pixels);
        return this;
    }

    /** Shows a plain notice. */
    public void show(String message) {
        show((String) null, message, (Icon) null);
    }

    /** Shows a notice with a title. */
    public void show(String title, String message) {
        show(title, message, null);
    }

    /** Shows a notice with a title and an optional icon. */
    public void show(String title, String message, Icon icon) {
        clearContent();
        JPanel panel = content();
        if (title != null && !title.isBlank()) {
            panel.add(caption(title), "wmin 0, wrap");
        }
        if (icon != null) {
            panel.add(new JLabel(icon), "split 2, aligny center, shrinkx 0");
        }
        panel.add(detail(message == null ? "" : message),
                icon == null ? "wrap" : "growx, aligny center, wrap");
        open(timeout);
    }

    /** Shows a notice of the given severity, using that severity's default title. */
    public void show(Severity severity, String message) {
        show(severity, Language.translate(severity.label()).get(), message);
    }

    /** Shows a notice of the given severity with an explicit title. */
    public void show(Severity severity, String title, String message) {
        if (severity == null) {
            show(title, message);
            return;
        }
        clearContent();
        JPanel panel = content();
        if (title != null && !title.isBlank()) {
            panel.add(caption(title, dark ? heading : severity.color()), "wmin 0, wrap");
        }
        panel.add(new JLabel(dark ? severity.icon(16, heading) : severity.icon()),
                "split 2, aligny center, shrinkx 0");
        panel.add(detail(message == null ? "" : message), "growx, aligny center, wrap");
        open(timeout);
    }

    /** Shows a persistent progress toast updated by explicit callbacks. */
    public void showProgress(String title) {
        showProgress(title, null);
    }

    /** Shows a progress toast with a button that cancels the running task. */
    public void showProgress(String title, Runnable onCancel) {
        showProgress(title, onCancel, false);
    }

    /** Shows progress with a single item line and space beside the status for elapsed time. */
    public void showProgressWithItem(String title) {
        showProgress(title, null, true);
    }

    private void showProgress(String title, Runnable onCancel, boolean withItem) {
        clearContent();
        JPanel panel = content();
        manualPercent = percentLabel();
        manualStatus = detail("準備中…");
        manualTitle = caption(title == null ? "処理中" : title);
        if (onCancel == null) {
            panel.add(manualTitle, "split 2, growx, wmin 0");
            panel.add(manualPercent, "right, aligny center, shrinkx 0, wrap");
        } else {
            panel.add(manualTitle, "split 3, growx, wmin 0");
            panel.add(manualPercent, "right, aligny center, shrinkx 0");
            ARXButton cancel = cancelButton(() -> {
                manualStatus.setText("キャンセル中…");
                reposition();
                onCancel.run();
            });
            panel.add(cancel, "right, aligny top, shrinkx 0, wrap");
        }
        manualProgressBar = progressBar();
        manualProgressBar.setIndeterminate(true);
        panel.add(manualProgressBar, "growx, wrap");
        if (withItem) {
            manualItem = itemLabel();
            manualItem.setText(" ");
            manualItem.setVisible(true);
            // The item can take the available width but must not set the width of the toast.
            panel.add(manualItem, "w 0:0:, growx, wrap");
            manualElapsed = trailingLabel();
            panel.add(manualStatus, "split 2, growx, wmin 0, aligny center");
            panel.add(manualElapsed, "right, aligny center, shrinkx 0, wrap");
        } else {
            panel.add(manualStatus, "wrap");
        }
        open(0);
    }

    /** Changes the title of a progress toast as the task moves through its phases. */
    public void updateProgressTitle(String title) {
        JLabel label = manualTitle != null ? manualTitle : taskTitle;
        if (label != null) {
            label.setText(titleText(title));
            reposition();
        }
    }

    /** Updates a manually controlled progress toast; a negative percentage is indeterminate. */
    public void updateProgress(int percent, String status) {
        updateProgress(percent, status, null);
    }

    /** Updates the progress, status and optional current item line. */
    public void updateProgress(int percent, String status, String item) {
        updateProgress(percent, status, item, null);
    }

    /** Updates the progress, status, current item and elapsed time. */
    public void updateProgress(int percent, String status, String item, String elapsed) {
        if (manualProgressBar == null || manualStatus == null) {
            return;
        }
        manualProgressBar.setIndeterminate(percent < 0);
        if (percent >= 0) {
            int value = Math.max(0, Math.min(100, percent));
            manualProgressBar.setValue(value);
            manualPercent.setText(value + "%");
        } else {
            manualPercent.setText("");
        }
        updateProgressLabels(status, item, elapsed);
        reposition();
    }

    /** Completes a manually controlled progress toast with a custom final message. */
    public void completeProgress(String status, boolean success) {
        completeProgress(status, success, null);
    }

    /** Completes the toast and replaces the current item with an optional result detail. */
    public void completeProgress(String status, boolean success, String item) {
        completeProgress(status, success, item, null);
    }

    /** Completes the toast with a status, optional result detail and elapsed time. */
    public void completeProgress(String status, boolean success, String item, String elapsed) {
        if (manualProgressBar == null || manualStatus == null) {
            return;
        }
        manualProgressBar.setIndeterminate(false);
        if (success) {
            manualProgressBar.setValue(100);
            manualPercent.setText("100%");
        } else {
            manualPercent.setText("");
        }
        updateProgressLabels(status, item, elapsed);
        closeSoon(success ? 2400 : 4000);
        reposition();
        manualProgressBar = null;
        manualStatus = null;
        manualItem = null;
        manualElapsed = null;
        manualPercent = null;
        manualTitle = null;
    }

    private void updateProgressLabels(String status, String item, String elapsed) {
        manualStatus.setText(status == null ? "" : status);
        if (manualItem != null) {
            String text = titleText(item);
            manualItem.setText(text.isBlank() ? " " : text);
            manualItem.setToolTipText(text.isBlank() ? null : text);
            showTrailing(manualElapsed, elapsed);
        }
    }

    /** Completes a manually controlled progress toast and dismisses it after existing notice timeouts. */
    public void completeProgress(Exception error) {
        if (error == null) {
            completeProgress("完了しました", true);
        } else {
            completeProgress("失敗: " + (error.getMessage() == null ? "操作に失敗しました" : error.getMessage()), false);
        }
    }

    /** A slim notice progress bar; its percentage is shown in a separate readable label. */
    private JProgressBar progressBar() {
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(false);
        bar.setBorderPainted(false);
        bar.setForeground(dark ? heading : Theme.ACCENT);
        bar.setBackground(dark ? new Color(60, 64, 70) : Theme.HOVER);
        bar.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
        bar.setPreferredSize(new Dimension(0, UIScale.scale(6)));
        return bar;
    }

    /** A right-aligned percentage which does not change the card width as it grows. */
    private JLabel percentLabel() {
        JLabel label = new JLabel("");
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(ink);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        FontMetrics metrics = label.getFontMetrics(label.getFont());
        label.setPreferredSize(new Dimension(metrics.stringWidth("100%") + UIScale.scale(3),
                metrics.getHeight()));
        return label;
    }

    private static ARXButton cancelButton(Runnable action) {
        ARXButton button = new ARXButton((String) null, Icons.foreground("mdi:close", 16), ARXButton.Variant.DANGER, action)
                .focusable(true).opaque(false).tooltip("処理をキャンセル");
        button.getAccessibleContext().setAccessibleName(Language.translate("Cancel").get());
        button.addActionListener(event -> button.setEnabled(false));
        button.addPropertyChangeListener("enabled", event -> button.setCursor(button.isEnabled()
                ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor()));
        return button;
    }

    /** Shows progress for a worker, with a cancel button and automatic completion feedback. */
    public void show(SwingWorker<?, ?> worker, String title) {
        if (worker == null) {
            throw new IllegalArgumentException("worker is required");
        }
        this.worker = worker;
        clearContent();
        JPanel panel = content();
        ToastText status = detail("準備中…");
        JLabel percent = percentLabel();
        panel.add(caption(title == null ? "処理中" : title), "split 3, growx, wmin 0");
        panel.add(percent, "right, aligny center, shrinkx 0");

        ARXButton cancel = cancelButton(() -> {
            worker.cancel(true);
            percent.setText("");
            status.setText("キャンセルしました");
            reposition();
            closeSoon(700);
        });
        panel.add(cancel, "right, aligny top, shrinkx 0, wrap");

        JProgressBar bar = progressBar();
        bar.setIndeterminate(true);
        panel.add(bar, "growx, wrap");
        panel.add(status, "wrap");

        workerListener = new PropertyChangeListener() {
            @Override
            public void propertyChange(PropertyChangeEvent event) {
                if (!SwingUtilities.isEventDispatchThread()) {
                    SwingUtilities.invokeLater(() -> update(event));
                } else {
                    update(event);
                }
            }

            private void update(PropertyChangeEvent event) {
                if (!isShowing()) {
                    return;
                }
                switch (event.getPropertyName()) {
                case "progress" -> {
                    int value = (Integer) event.getNewValue();
                    bar.setIndeterminate(value < 0);
                    if (value >= 0) {
                        bar.setValue(value);
                        percent.setText(value + "%");
                    } else {
                        percent.setText("");
                    }
                }
                case "state" -> {
                    if (worker.isDone()) {
                        if (worker.isCancelled()) {
                            percent.setText("");
                            status.setText("キャンセルされました");
                        } else {
                            try {
                                if (worker.get() instanceof Exception error) {
                                    percent.setText("");
                                    status.setText("失敗: " + error.getMessage());
                                    cancel.setEnabled(false);
                                    reposition();
                                    closeSoon(2000);
                                    return;
                                }
                            } catch (Exception ignored) {
                                percent.setText("");
                                status.setText("失敗しました");
                                cancel.setEnabled(false);
                                reposition();
                                closeSoon(2000);
                                return;
                            }
                            bar.setIndeterminate(false);
                            bar.setValue(100);
                            percent.setText("100%");
                            status.setText("完了しました");
                        }
                        cancel.setEnabled(false);
                        reposition();
                        closeSoon(1400);
                    }
                }
                default -> {
                }
                }
            }
        };
        worker.addPropertyChangeListener(workerListener);
        open(0);
    }

    /** Shows progress for a {@link Task}, with a cancel button and automatic completion feedback. */
    public void show(Task<?> task) {
        show(task, null);
    }

    /** Shows progress for a task under the given title. */
    public void show(Task<?> task, String title) {
        show(task, title, null);
    }

    /**
     * <p>
     * Shows progress for a task, offering a 詳細 toggle which expands the notice into one line per item
     * while it runs. The lines are read from {@code details} on a background worker while expanded.
     * </p>
     *
     * @param task    The task to follow.
     * @param title   A title, or {@code null} for the task's own.
     * @param details A source of per-item lines, or {@code null} to show no toggle.
     */
    public void show(Task<?> task, String title, Supplier<List<Detail>> details) {
        if (task == null) {
            throw new IllegalArgumentException("task is required");
        }
        clearContent();
        detailProvider = details;
        detailsShown = false;
        JPanel panel = content();
        ToastText status = detail(taskStatus(task, "準備中…"));
        JLabel counts = trailingLabel();
        counts.setHorizontalAlignment(SwingConstants.RIGHT);
        JLabel secondary = trailingLabel();
        JLabel elapsed = trailingLabel();
        JLabel remaining = trailingLabel();
        JLabel item = itemLabel();
        JLabel percent = percentLabel();
        ARXButton cancel = cancelButton(task::cancel);
        taskTitle = caption(title == null || title.isBlank() ? task.title() : title);
        panel.add(taskTitle, details == null ? "split 3, growx, wmin 0" : "split 4, growx, wmin 0");
        if (details != null) {
            panel.add(detailToggle(), "right, aligny center, shrinkx 0");
        }
        panel.add(percent, "right, aligny center, shrinkx 0");
        panel.add(cancel, "right, aligny top, shrinkx 0, wrap");

        JProgressBar bar = progressBar();
        panel.add(bar, "growx, wrap");
        panel.add(item, "split 2, growx, pushx, wmin 0, aligny top");
        panel.add(counts, "right, aligny top, shrinkx 0, wrap");
        panel.add(secondary, "split 3, growx, wmin 0");
        panel.add(elapsed, "right, aligny center, shrinkx 0");
        panel.add(remaining, "right, aligny center, shrinkx 0, wrap");
        if (details != null) {
            detailPanel = detailPanel();
            panel.add(detailPanel, "growx, wrap");
        }

        open(0);
        // Opening can close a previous toast. Attach the new listeners only after that cleanup,
        // and use completion for the final UI even when the task has already finished.
        taskSubscriptions = List.of(
                task.onProgress(ignored -> applyTaskProgress(task, bar, percent, counts, item, elapsed, remaining,
                        secondary, cancel)),
                task.onDone(done -> applyTaskResult(done, bar, percent, status, counts, item, elapsed, remaining,
                        secondary, cancel)));
        applyTaskProgress(task, bar, percent, counts, item, elapsed, remaining, secondary, cancel);
    }

    /** One line of the expanded view: the item, how far it got, and where it stands. */
    public record Detail(String name, String value, int percent, State state) {

        /** Where one item of a running task stands. */
        public enum State {
            WAITING, MOVING, DONE, SKIPPED, FAILED
        }

        /** An item whose outcome the caller does not distinguish. */
        public static Detail of(String name, String value, int percent) {
            return new Detail(name, value, percent, percent >= 100 ? State.DONE : percent > 0 ? State.MOVING
                    : State.WAITING);
        }
    }

    private ARXButton detailToggle() {
        // The house neutral button: a notice is about its progress, and a toggle which kept the
        // accent look after being clicked competed with it.
        ARXButton button = new ARXButton("詳細", null, ARXButton.Variant.SECONDARY, () -> {
            detailsShown = !detailsShown;
            if (detailPanel != null) {
                detailPanel.setVisible(detailsShown);
                if (detailsShown) {
                    refreshDetails();
                } else {
                    detailsRefresh.stop();
                }
            }
            detailToggle.setText(detailsShown ? "閉じる" : "詳細");
            reposition();
        }).focusable(true).opaque(false).padding(7);
        button.setFont(Theme.font(Font.PLAIN, 10));
        detailToggle = button;
        return button;
    }

    private JPanel detailPanel() {
        JPanel panel = new JPanel(new MigLayout("wrap 3, insets 0, gapx 6, ax left", "[grow 100, fill][][shrink 0]", ""));
        panel.setOpaque(false);
        panel.setVisible(false);
        return panel;
    }

    /** Reads and sorts one snapshot at a time without blocking the EDT. */
    private void refreshDetails() {
        Supplier<List<Detail>> source = detailProvider;
        if (!detailsShown || !isShowing() || source == null) {
            return;
        }
        if (detailWorker != null) {
            detailsRefresh.start();
            return;
        }
        detailWorker = new SwingWorker<>() {
            @Override
            protected DetailRows doInBackground() {
                List<Detail> details = source.get();
                List<Detail> visible = details.stream().sorted(Comparator.comparingInt(detail -> switch (detail.state()) {
                case MOVING, FAILED, SKIPPED -> 0;
                case WAITING -> 1;
                case DONE -> 2;
                })).limit(DETAIL_ROWS).toList();
                return new DetailRows(visible, details.size() - visible.size());
            }

            @Override
            protected void done() {
                if (detailWorker != this) {
                    return;
                }
                detailWorker = null;
                if (detailsShown && isShowing()) {
                    try {
                        displayDetails(get());
                    } catch (ExecutionException ignored) {
                        // Keep the previous rows if a snapshot could not be collected.
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        };
        detailWorker.execute();
    }

    private void displayDetails(DetailRows rows) {
        if (rows.equals(displayedDetails)) {
            return;
        }
        displayedDetails = rows;
        detailPanel.removeAll();
        for (Detail detail : rows.visible()) {
            detailPanel.add(detailName(detail.name()), "growx, wmin 0");
            detailPanel.add(detailBar(detail.percent(), detail.state()), "shrinkx 0");
            detailPanel.add(detailValue(detail.value()), "shrinkx 0, wrap");
        }
        if (rows.remaining() > 0) {
            detailPanel.add(detailValue("… ほか " + rows.remaining() + " 件"), "span 3, wrap");
        }
        detailPanel.revalidate();
        detailPanel.repaint();
        reposition();
    }

    private JLabel detailName(String name) {
        JLabel label = new JLabel(shorten(name == null ? "" : name, 34));
        label.setFont(Theme.font(Font.PLAIN, 10));
        label.setForeground(ink);
        label.setToolTipText(name);
        label.putClientProperty("html.disable", Boolean.TRUE);
        return label;
    }

    private JLabel detailValue(String value) {
        JLabel label = new JLabel(value == null ? "" : value);
        label.setFont(Theme.font(Font.PLAIN, 10));
        label.setForeground(dark ? new Color(200, 200, 200, 170) : Theme.MUTED);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        label.putClientProperty("html.disable", Boolean.TRUE);
        return label;
    }

    /** A slim bar for one item, greyed out when it is finished and reddened when it failed. */
    private JProgressBar detailBar(int percent, Detail.State state) {
        JProgressBar bar = progressBar();
        bar.setPreferredSize(new Dimension(UIScale.scale(56), UIScale.scale(5)));
        Color accent = dark ? heading : Theme.ACCENT;
        bar.setForeground(switch (state) {
        case FAILED -> Theme.DANGER;
        case DONE -> new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 110);
        case SKIPPED -> dark ? new Color(120, 124, 132) : Theme.HOVER;
        default -> accent;
        });
        bar.setValue(Math.max(0, Math.min(100, percent)));
        return bar;
    }

    private void applyTaskProgress(Task<?> task, JProgressBar bar, JLabel percent, JLabel counts, JLabel item,
            JLabel elapsed, JLabel remaining, JLabel secondary, ARXButton cancel) {
        TaskState state = task.state();
        if (state.isTerminal()) {
            return;
        }
        TaskProgress progress = task.progress();
        bar.setIndeterminate(progress.indeterminate());
        if (!progress.indeterminate()) {
            bar.setValue(progress.percent());
        }
        percent.setText(progress.indeterminate() ? "" : progress.percent() + "%");
        showTrailing(counts, switch (state) {
        case PENDING -> taskStatus(task, "準備中…");
        case CANCELLING -> "キャンセル中…";
        default -> taskStatus(task, "処理中…");
        });
        cancel.setEnabled(state != TaskState.CANCELLING);
        showTrailing(elapsed, progress.currentElapsed());
        showTrailing(remaining, progress.currentRemaining());
        showTrailing(secondary, progress.currentSecondary());
        showItem(item, progress.currentItem());
        if (detailsShown) {
            detailsRefresh.start();
        }
        reposition();
    }

    /** Shows the trailing figure at the right edge of the status row. */
    private static void showTrailing(JLabel label, String value) {
        boolean visible = value != null && !value.isBlank();
        label.setText(visible ? value : "");
        label.setVisible(visible);
    }

    private JLabel trailingLabel() {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(Theme.font(Font.PLAIN, 11));
        label.setForeground(dark ? new Color(200, 200, 200, 170) : Theme.MUTED);
        label.setVisible(false);
        return label;
    }

    /** Shows the entry being processed on its own quiet line, shortened to fit one row. */
    private static void showItem(JLabel item, String current) {
        boolean visible = current != null && !current.isBlank();
        if (visible) {
            item.setText(shorten(current, 52));
            item.setToolTipText(current);
        } else {
            item.setText("");
            item.setToolTipText(null);
        }
        item.setVisible(visible);
    }

    private JLabel itemLabel() {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(Theme.font(Font.PLAIN, 11));
        label.setForeground(dark ? new Color(200, 200, 200, 170) : Theme.MUTED);
        label.setVisible(false);
        return label;
    }

    /** Keeps the start and the file name when a long entry cannot fit one line. */
    private static String shorten(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int head = Math.max(8, max / 3);
        return text.substring(0, head) + "…" + text.substring(text.length() - (max - head - 1));
    }

    /** @return the status message alone; the current entry is rendered separately */
    private static String taskStatus(Task<?> task, String fallback) {
        String detail = task.detail().isBlank() ? task.progress().status() : task.detail();
        return detail.isBlank() ? fallback : detail;
    }

    private void applyTaskResult(Task<?> task, JProgressBar bar, JLabel percent, ToastText status, JLabel counts,
            JLabel item, JLabel elapsed, JLabel remaining, JLabel secondary, ARXButton cancel) {
        if (!isShowing()) {
            return;
        }
        String detail = task.detail();
        bar.setIndeterminate(false);
        counts.setVisible(false);
        elapsed.setVisible(false);
        remaining.setVisible(false);
        cancel.setEnabled(false);
        // In the result view the status message gets its own full-width row, with the file info
        // (item + trailing figure) on the row below it for a cancellation.
        JPanel panel = content();
        panel.remove(status);
        panel.remove(item);
        panel.remove(secondary);
        panel.add(status, "growx, wrap");
        panel.add(item, "split 2, growx, wmin 0");
        panel.add(secondary, "right, aligny center, shrinkx 0, wrap");
        switch (task.state()) {
        case SUCCEEDED -> {
            item.setVisible(false);
            secondary.setVisible(false);
            bar.setValue(100);
            percent.setText("100%");
            status.setText(detail.isBlank() ? "完了しました" : "完了: " + detail);
            closeSoon(1600);
        }
        case FAILED -> {
            item.setVisible(false);
            secondary.setVisible(false);
            percent.setText("");
            status.setText("失敗: " + (detail.isBlank() ? "操作に失敗しました" : detail));
            closeSoon(2200);
        }
        case CANCELLED -> {
            bar.setValue(0);
            percent.setText("");
            status.setText("キャンセルされました");
            showItem(item, task.progress().currentItem());
            showTrailing(secondary, task.progress().currentSecondary());
            closeSoon(900);
        }
        default -> {
        }
        }
        // The last picture is the interesting one when something failed, so a caller who opened the
        // details keeps seeing them as they ended, and one who did not can still open them now.
        if (detailsShown) {
            refreshDetails();
        }
        reposition();
    }

    /** Releases the listeners of a bound task so the toast can be reused. */
    private void releaseTask() {
        taskSubscriptions.forEach(Task.Subscription::dispose);
        taskSubscriptions = List.of();
        detailsRefresh.stop();
        if (detailWorker != null) {
            SwingWorker<DetailRows, Void> worker = detailWorker;
            detailWorker = null;
            worker.cancel(true);
        }
    }

    /** Closes the toast with its close animation. */
    public void close() {
        if (dismissTimer != null) {
            dismissTimer.stop();
            dismissTimer = null;
        }
        if (workerListener != null && worker != null) {
            worker.removePropertyChangeListener(workerListener);
            workerListener = null;
        }
        releaseTask();
        layer.close();
        // Keep this toast in the stack until it has actually faded out, so the remaining notices
        // start sliding at the same moment it disappears instead of while it is still visible.
        deregisterTimer = new Timer(exitDuration, event -> {
            deregisterTimer = null;
            deregister();
        });
        deregisterTimer.setRepeats(false);
        deregisterTimer.start();
        if (screenWindow != null) {
            JWindow window = screenWindow;
            screenWindow = null;
            Timer disposal = new Timer(exitDuration + 80, event -> {
                window.dispose();
            });
            disposal.setRepeats(false);
            disposal.start();
        }
    }

    /** Closes the toast at once without waiting for its exit animation or stack reflow. */
    public void closeImmediately() {
        if (dismissTimer != null) {
            dismissTimer.stop();
            dismissTimer = null;
        }
        if (workerListener != null && worker != null) {
            worker.removePropertyChangeListener(workerListener);
            workerListener = null;
        }
        if (slideTimer != null) {
            slideTimer.stop();
            slideTimer = null;
        }
        releaseTask();
        layer.closeImmediately();
        removeNow();
        if (screenWindow != null) {
            JWindow window = screenWindow;
            screenWindow = null;
            window.dispose();
        }
    }

    /** @return true while the toast is showing */
    public boolean isShowing() {
        return layer.isShowing();
    }

    /** Removes the widgets of a previous notice so the panel can be reused. */
    private void clearContent() {
        if (dismissTimer != null) {
            dismissTimer.stop();
            dismissTimer = null;
        }
        releaseTask();
        manualProgressBar = null;
        manualStatus = null;
        manualItem = null;
        manualElapsed = null;
        manualTitle = null;
        taskTitle = null;
        detailProvider = null;
        detailPanel = null;
        detailToggle = null;
        displayedDetails = null;
        detailsShown = false;
        activated = false;
        content().removeAll();
    }

    private JPanel content() {
        return (JPanel) layer.content();
    }

    private JLabel caption(String text) {
        return caption(text, ink);
    }

    private JLabel caption(String text, Color color) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(titleText(text));
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(color);
        return label;
    }

    private static String titleText(String text) {
        return text == null ? "" : text.replaceAll("\\R", " ");
    }

    private ToastText detail(String text) {
        return new ToastText(text, Theme.font(Font.PLAIN, 13), ink);
    }

    private final class ToastPanel extends JPanel {

        ToastPanel() {
            super(new MigLayout("insets 12 14, gap 10, fillx, hideMode 3", "[grow,fill]"));
        }

        @Override
        protected boolean isPaintingOrigin() {
            return screen;
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            // Back only the inset content with opaque RGB pixels so Swing keeps LCD sub-pixel text
            // antialiasing. The area stops short of the rounded corners, which stay transparent.
            // This applies to in-window notices too: their panel is non-opaque as well.
            Rectangle area = new Rectangle(0, 0, -1, -1);
            for (Component child : getComponents()) {
                Rectangle bounds = child.getBounds();
                if (child.isVisible() && !bounds.isEmpty()) {
                    area.add(bounds);
                }
            }
            if (!OpaquePainting.paint(graphics, area, surface, super::paintChildren)) {
                super.paintChildren(graphics);
            }
        }
    }

    /** Wraps plain text and retains the Swing label renderer for callers that supply HTML. */
    private static final class ToastText extends JPanel {

        private JComponent label;

        private int htmlWidth;

        ToastText(String text, Font font, Color color) {
            super(new BorderLayout());
            setOpaque(false);
            setFont(font);
            setForeground(color);
            setText(text);
        }

        void setText(String text) {
            if (BasicHTML.isHTMLString(text)) {
                if (!(label instanceof JLabel)) {
                    replaceLabel(new JLabel());
                }
                ((JLabel) label).setText(text);
                htmlWidth = label.getPreferredSize().width;
            } else {
                if (!(label instanceof ARXWrapLabel)) {
                    replaceLabel(new ARXWrapLabel());
                }
                ((ARXWrapLabel) label).setText(text);
            }
        }

        private void replaceLabel(JComponent next) {
            removeAll();
            label = next;
            label.setFont(getFont());
            label.setForeground(getForeground());
            add(label);
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            size.width = label instanceof ARXWrapLabel plain ? plain.unwrappedWidth() : htmlWidth;
            return size;
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, getPreferredSize().height);
        }

        @Override
        public boolean contains(int x, int y) {
            return false;
        }

        @Override
        public void doLayout() {
            super.doLayout();
            if (label.getClientProperty(BasicHTML.propertyKey) instanceof View html) {
                html.setSize(label.getWidth(), label.getHeight());
            }
        }
    }

    private void open(int autoClose) {
        // A toast is rebuilt for each notice so its content always matches the message.
        if (isShowing()) {
            close();
        }
        if (onClick != null) {
            for (Component child : panel.getComponents()) {
                installClick(child);
            }
        }
        if (screen && screenWindow == null) {
            installScreenWindow();
        }
        register();
        if (screen && screenWindow != null) {
            // installScreenWindow() ran before register(), so its placement used the default offset.
            screenWindow.setBounds(screenRectangle());
        }
        layer.show();
        if (screen && screenWindow != null) {
            screenWindow.setVisible(true);
        }
        // A reused toast keeps its open session, whose layout is not rerun when the panel's content
        // was replaced, so the fresh rows would stay at zero size and never appear.
        reposition();
        if (autoClose > 0) {
            dismissTimer = new Timer(autoClose, event -> close());
            dismissTimer.setRepeats(false);
            dismissTimer.start();
        }
    }

    /** Makes the whole notice clickable while leaving its own buttons alone. */
    private void installClick(Component component) {
        if (component instanceof AbstractButton) {
            return;
        }
        component.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        component.addMouseListener(clickListener);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                installClick(child);
            }
        }
    }

    private void closeSoon(int millis) {
        if (dismissTimer != null) {
            dismissTimer.stop();
        }
        dismissTimer = new Timer(millis, event -> close());
        dismissTimer.setRepeats(false);
        dismissTimer.start();
    }

    private void register() {
        if (deregisterTimer != null) {
            deregisterTimer.stop();
            deregisterTimer = null;
            // The same toast is being reopened before its old stack entry was removed.
            deregister();
        }
        if (counted) {
            return;
        }
        while (VISIBLE.size() >= maxToasts) {
            ARXToast oldest = VISIBLE.get(0);
            oldest.close();
            // close() now only schedules the removal at the end of the fade; the limit still has
            // to be enforced immediately, so drop the oldest entry here instead of spinning.
            oldest.removeNow();
        }
        stackOffset = stackingOffset();
        VISIBLE.add(this);
        counted = true;
    }

    /** Removes this toast from the stack now, cancelling a pending fade-out removal. */
    private void removeNow() {
        if (deregisterTimer != null) {
            deregisterTimer.stop();
            deregisterTimer = null;
        }
        deregister();
    }

    private void deregister() {
        if (counted) {
            VISIBLE.remove(this);
            counted = false;
            reflow();
        }
    }

    /** Slides every remaining toast to its new place after one was removed. */
    private static void reflow() {
        for (ARXToast toast : VISIBLE) {
            toast.slideTo(toast.stackingOffset());
        }
    }

    private void slideTo(int target) {
        if (stackOffset == target) {
            return;
        }
        if (slideTimer != null) {
            slideTimer.stop();
        }
        int from = stackOffset;
        int delta = target - from;
        long started = System.nanoTime();
        slideTimer = new Timer(16, event -> {
            float elapsed = Math.min(1f, (System.nanoTime() - started) / (REFLOW_DURATION * 1_000_000f));
            float eased = 1f - (1f - elapsed) * (1f - elapsed) * (1f - elapsed);
            stackOffset = from + Math.round(delta * eased);
            reposition();
            if (elapsed >= 1f) {
                ((Timer) event.getSource()).stop();
                slideTimer = null;
            }
        });
        slideTimer.start();
    }

    private void reposition() {
        if (screen && screenWindow != null) {
            screenWindow.setBounds(screenRectangle());
        }
        layer.relayout();
        layoutContent();
    }

    /** Assigns each row its available width before measuring the wrapped text height. */
    private Dimension contentSize(int availableWidth) {
        int limit = Math.clamp(availableWidth, 1, UIScale.scale(MAX_WIDTH));
        int width = Math.min(limit, Math.max(panel.getPreferredSize().width, UIScale.scale(MIN_WIDTH)));
        panel.setSize(width, panel.getHeight());
        layoutContent();
        panel.invalidate();
        return new Dimension(width, panel.getPreferredSize().height);
    }

    private void layoutContent() {
        panel.doLayout();
        for (Component child : panel.getComponents()) {
            if (child instanceof ToastText text) {
                text.doLayout();
            }
        }
    }

    /** Computes the panel rectangle from the chosen corner and the toasts already stacked there. */
    private Rectangle bounds() {
        if (screen) {
            // The surrounding window has already been sized for the wrapped content.
            Dimension size = screenWindow == null ? panel.getSize() : screenWindow.getSize();
            return new Rectangle(0, 0, size.width, size.height);
        }
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return null;
        }
        JLayeredPane pane = root.getLayeredPane();
        int horizontalMargin = horizontalMargin(pane.getWidth());
        Dimension preferred = contentSize(pane.getWidth() - 2 * horizontalMargin);
        int width = preferred.width;
        int height = preferred.height;
        int offset = stackOffset;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
                ? horizontalMargin : pane.getWidth() - width - horizontalMargin;
        int y = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
                ? margin + offset : pane.getHeight() - height - margin - offset;
        return new Rectangle(x, Math.max(0, y), width, height);
    }

    /** Sum of the heights of toasts already visible in the same corner. */
    private int stackingOffset() {
        Object key = stackKey();
        int offset = 0;
        for (ARXToast other : VISIBLE) {
            if (other == this) {
                break;
            }
            if (other.corner == corner && key.equals(other.stackKey())) {
                // Stack by the visible panel's height rather than the window's.
                offset += other.content().getHeight() + defaultGap;
            }
        }
        return offset;
    }

    private Object stackKey() {
        return screen ? graphicsConfiguration() : SwingUtilities.getRootPane(owner);
    }

    /** Creates the borderless always-on-top window and rebuilds the layer around a dummy host. */
    private void installScreenWindow() {
        Window parent = SwingUtilities.getWindowAncestor(owner);
        screenWindow = new JWindow(parent);
        screenWindow.setAlwaysOnTop(true);
        screenWindow.setFocusableWindowState(false);
        // Leave the window transparent outside the layer's rounded card.
        screenWindow.setBackground(new Color(0, 0, 0, 0));
        JRootPane root = screenWindow.getRootPane();
        root.setOpaque(false);
        root.getLayeredPane().setOpaque(false);
        root.getGlassPane().setVisible(false);
        JPanel host = new JPanel();
        host.setOpaque(false);
        screenWindow.setContentPane(host);
        Rectangle place = screenRectangle();
        screenWindow.setBounds(place);
        layer = buildLayer(host);
    }

    /** Screen-corner rectangle, honouring the taskbar/work-area insets and the toast margin. */
    private Rectangle screenRectangle() {
        GraphicsConfiguration configuration = graphicsConfiguration();
        Rectangle screen = configuration.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        int availableWidth = screen.width - insets.left - insets.right;
        int horizontalMargin = horizontalMargin(availableWidth);
        Dimension preferred = contentSize(availableWidth - 2 * horizontalMargin);
        int width = preferred.width;
        int height = preferred.height;
        int offset = stackOffset;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
                ? screen.x + insets.left + horizontalMargin : screen.x + screen.width - insets.right - width - horizontalMargin;
        int y = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
                ? screen.y + insets.top + margin + offset
                : screen.y + screen.height - insets.bottom - height - margin - offset;
        return new Rectangle(Math.max(screen.x, x), Math.max(screen.y, y), width, height);
    }

    private int horizontalMargin(int availableWidth) {
        return Math.min(margin, Math.max(0, availableWidth / 4));
    }

    private GraphicsConfiguration graphicsConfiguration() {
        if (display == Display.DISPLAY) {
            Window window = SwingUtilities.getWindowAncestor(owner);
            if (window != null && window.getGraphicsConfiguration() != null) {
                return window.getGraphicsConfiguration();
            }
        }
        return GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration();
    }

    /** Slides in and out horizontally from the nearest window edge. */
    private void applySlide(ARXLayer target) {
        int travel = 24;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT ? -travel : travel;
        target.enterFrom(x, 0).exitTo(x, 0);
    }
}
