/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.task.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskGroup;
import laevatain.task.TaskRegistry;
import laevatain.task.TaskState;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.util.Translations;

/** A live list of every submitted task, opened from the activity bar. */
public final class TasksPanel extends JPanel {

    /** The cards never stretch beyond this width, even on a wide window. */
    private static final int MAX_WIDTH = 680;

    private final Map<Task<?>, TaskRow> rows = new HashMap<>();

    private final JPanel list = new ARXPanel(new MigLayout("insets 12 14, gap 0 10, wrap 1", "[grow,fill]"));

    private final ARXLabel counts = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final ARXButton cancelAll = new ARXButton(I.translate("Cancel all"), null, ARXButton.Variant.SECONDARY,
            TaskRegistry.global()::cancelAll).focusable(true).arc(8);

    private final JPanel empty = emptyState();

    private final BoundedPane listPane = new BoundedPane(list);

    private List<Task<?>> displayed;

    private Task.Subscription registrySubscription;

    /** Builds the progress view and binds it to the shared task registry. */
    public TasksPanel() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);

        ARXPanel heading = new ARXPanel(new MigLayout("insets 11 14, gap 0 2, wrap 1", "[grow,fill]")).opaque(false);
        heading.add(new ARXLabel(I.translate("Tasks")).font(Theme.font(Font.BOLD, 16)).color(Theme.TEXT));
        heading.add(counts);
        ARXPanel header = new ARXPanel(new MigLayout("insets 0 0 0 14, fillx", "[grow,fill][]")).opaque(false);
        header.add(heading, "growx");
        header.add(cancelAll);
        BoundedPane toolbar = new BoundedPane(header);
        toolbar.setOpaque(true);
        toolbar.setBackground(Theme.SIDEBAR);
        toolbar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        add(toolbar, BorderLayout.NORTH);

        list.setOpaque(false);
        ARXScrollPane scroll = new ARXScrollPane(listPane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(Theme.BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);

        if (SwingUtilities.isEventDispatchThread()) {
            apply(TaskRegistry.global().tasks());
        }
        InspectorSupport.register(this);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (registrySubscription == null) {
            registrySubscription = TaskRegistry.global().onChanged(this::apply);
        }
    }

    @Override
    public void removeNotify() {
        if (registrySubscription != null) {
            registrySubscription.dispose();
            registrySubscription = null;
        }
        if (!rows.isEmpty()) {
            rows.values().forEach(TaskRow::dispose);
            rows.clear();
            displayed = null;
        }
        super.removeNotify();
    }

    private void apply(List<Task<?>> tasks) {
        Set<Task<?>> present = new HashSet<>(tasks);
        List<Task<?>> roots = tasks.stream().filter(task -> !present.contains(task.parent())).toList();
        List<Task<?>> ordered = new ArrayList<>(roots);
        // Registry order changes with task state. Keep siblings in phase order as they advance.
        tasks.stream().filter(task -> present.contains(task.parent()))
                .sorted(Comparator.comparingLong(Task::sequence)).forEach(ordered::add);
        if (!ordered.equals(displayed)) {
            displayed = ordered;
            rows.values().forEach(TaskRow::dispose);
            rows.clear();
            list.removeAll();
            listPane.fullWidth = roots.isEmpty();
            if (roots.isEmpty()) {
                list.add(empty, "grow");
            } else {
                for (Task<?> task : ordered) {
                    rowOf(task, present);
                }
                for (Task<?> root : roots) {
                    list.add(rows.get(root), "growx");
                }
            }
            list.revalidate();
            list.repaint();
        }
        int active = TaskRegistry.global().activeCount();
        int finished = TaskRegistry.global().finishedCount();
        counts.setText(Translations.text("{0} active · {1} finished", active, finished));
        cancelAll.setEnabled(active > 0);
    }

    /** Creates the row of a task, creating its parent card first when needed. */
    private TaskRow rowOf(Task<?> task, Set<Task<?>> present) {
        TaskRow row = rows.get(task);
        if (row != null) {
            return row;
        }
        Task<?> parent = task.parent();
        boolean nested = parent != null && present.contains(parent);
        row = new TaskRow(task, nested);
        rows.put(task, row);
        if (nested) {
            rowOf(parent, present).addChild(row);
        }
        return row;
    }

    private static JPanel emptyState() {
        // Each row fills the panel width and centres its own content, so the icon and both captions
        // share the same centre line regardless of how wide the viewport is.
        ARXPanel panel = new ARXPanel(new MigLayout("insets 32 20, gap 6 0, wrap 1", "[grow,fill]"));
        panel.setOpaque(false);
        panel.add(centered(new ARXLabel(Icons.of("mdi:clock", 28, Theme.FAINT))));
        panel.add(centered(
                new ARXLabel(I.translate("No tasks yet")).font(Theme.font(Font.BOLD, 14)).color(Theme.TEXT)));
        panel.add(centered(new ARXLabel(I.translate("Background work will appear here.")).font(Theme.font(Font.PLAIN, 12))
                .color(Theme.MUTED)));
        return panel;
    }

    private static ARXLabel centered(ARXLabel label) {
        label.setHorizontalAlignment(SwingConstants.CENTER);
        return label;
    }

    /** Left-aligns the card list and caps its width while still filling a narrow viewport. */
    private static final class BoundedPane extends JPanel implements Scrollable {

        private final JComponent content;

        private boolean fullWidth;

        BoundedPane(JComponent content) {
            setLayout(null);
            setOpaque(false);
            this.content = content;
            add(content);
        }

        @Override
        public void doLayout() {
            int height = getHeight() - getInsets().bottom;
            int width = fullWidth ? getWidth() : Math.min(getWidth(), UIScale.scale(MAX_WIDTH));
            content.setBounds(0, 0, width, Math.max(0, height));
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = content.getPreferredSize();
            return new Dimension(Math.min(size.width, UIScale.scale(MAX_WIDTH)), size.height + getInsets().bottom);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, content.getMinimumSize().height);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(24, visible.height);
        }
    }

    /** A standalone card or a compact step inside another task. */
    private static final class TaskRow extends JPanel {

        private final Task<?> task;

        private final boolean card;

        private final ARXLabel title = new ARXLabel();

        private final ARXLabel detail = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        private final ARXLabel status = new ARXLabel().font(Theme.font(Font.BOLD, 11));

        private final ARXLabel percent = new ARXLabel().font(Theme.font(Font.BOLD, 12));

        private final ARXLabel elapsed = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        private final ARXButton cancel;

        private final JProgressBar bar;

        private JPanel children;

        private final Task.Subscription stateSubscription;

        private final Task.Subscription progressSubscription;

        private TaskState displayedState;

        TaskRow(Task<?> owner, boolean nested) {
            this.task = owner;
            this.card = !nested;
            setLayout(new MigLayout(card ? "insets 9 12, gap 0 5, wrap 1, hidemode 3"
                    : "insets 3 0 3 0, gap 0 3, wrap 1, hidemode 3",
                    "[grow,fill]"));
            setOpaque(false);
            this.bar = card ? bar() : null;
            this.cancel = new ARXButton((String) null, Icons.foreground("mdi:close", card ? 14 : 12),
                    ARXButton.Variant.SECONDARY, () -> task.cancel(), true).focusable(true);
            String cancelLabel = Translations.text("Cancel");
            cancel.setToolTipText(cancelLabel);
            cancel.getAccessibleContext().setAccessibleName(cancelLabel);
            title.putClientProperty("html.disable", Boolean.TRUE);
            detail.putClientProperty("html.disable", Boolean.TRUE);
            title.setFont(Theme.font(card || task instanceof TaskGroup ? Font.BOLD : Font.PLAIN, card ? 13 : 12));

            ARXFlexPanel line = new ARXFlexPanel().horizontal().gap(card ? 8 : 6);
            if (card) {
                line.add(title, "growx, pushx, wmin 0");
            } else {
                line.add(title, "split 3, wmin 0, shrinkprio 50");
                line.add(detail, "wmin 0, shrinkprio 200");
                line.add(Box.createHorizontalGlue(), "growx, pushx");
            }
            line.add(status, "shrinkx 0");
            percent.setHorizontalAlignment(SwingConstants.RIGHT);
            elapsed.setHorizontalAlignment(SwingConstants.RIGHT);
            line.add(percent, "wmin 32, shrinkx 0");
            line.add(elapsed, "wmin 26, shrinkx 0");
            line.add(cancel, "shrinkx 0");
            add(line, "growx");
            if (card) {
                add(detail, "growx, wmin 0");
                add(bar, "growx");
            }

            stateSubscription = owner.onState(state -> updateState());
            progressSubscription = owner.onProgress(progress -> updateProgress());
            updateState();
            updateProgress();
        }

        /** Groups child lines below the parent summary, without creating more cards. */
        void addChild(TaskRow child) {
            if (children == null) {
                children = new ARXPanel(new MigLayout("insets 0, gap 0 0, wrap 1", "[grow,fill]")).opaque(false);
                add(children, "growx, gapleft 8");
                detail.setVisible(false);
            }
            children.add(child, "growx");
        }

        void dispose() {
            stateSubscription.dispose();
            progressSubscription.dispose();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (!card) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int arc = UIScale.scale(7);
                Color background = UIManager.getColor("Button.background");
                g.setColor(background == null ? Theme.SURFACE : background);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            } finally {
                g.dispose();
            }
        }

        private void updateProgress() {
            String name = task instanceof TaskGroup ? task.initialTitle() : task.title();
            if (!name.equals(title.getText())) {
                title.setText(name);
                title.setToolTipText(name);
            }
            String message = task.detail().isBlank() ? task.progress().status() : task.detail();
            String secondary = task.progress().currentSecondary();
            if (!secondary.isEmpty()) {
                message = message.isBlank() ? secondary : message + "    " + secondary;
            }
            String item = task.progress().currentItem();
            if (!item.isEmpty()) {
                message = message.isBlank() ? item : message + "  ·  " + item;
            }
            boolean hasDetail = children == null && !message.isBlank() && !message.equals(name);
            if (!message.equals(detail.getText())) {
                detail.setText(message);
            }
            String tooltip = hasDetail ? message : null;
            if (!java.util.Objects.equals(tooltip, detail.getToolTipText())) {
                detail.setToolTipText(tooltip);
            }
            if (detail.isVisible() != hasDetail) {
                detail.setVisible(hasDetail);
            }
            TaskState state = task.state();
            int value = state == TaskState.SUCCEEDED ? 100 : task.progress().percent();
            String percentText = value < 0 ? "" : value + "%";
            if (!percentText.equals(percent.getText())) {
                percent.setText(percentText);
            }
            String elapsedText = state == TaskState.PENDING ? "" : format(task.elapsed());
            if (!elapsedText.equals(elapsed.getText())) {
                elapsed.setText(elapsedText);
            }
            if (bar != null) {
                boolean indeterminate = state.isActive() && value < 0;
                if (bar.isIndeterminate() != indeterminate) {
                    bar.setIndeterminate(indeterminate);
                }
                int progressValue = Math.max(0, value);
                if (bar.getValue() != progressValue) {
                    bar.setValue(progressValue);
                }
            }
        }

        private void updateState() {
            TaskState state = task.state();
            // Progress updates notify state listeners too; only rebuild the status when it changes.
            if (state == displayedState) {
                return;
            }
            displayedState = state;
            status.setText(Translations.text(switch (state) {
            case PENDING -> "Waiting";
            case RUNNING -> "Running";
            case CANCELLING -> "Cancelling";
            case SUCCEEDED -> "Finished";
            case FAILED -> "Failed";
            case CANCELLED -> "Cancelled";
            }));
            status.setForeground(switch (state) {
            case FAILED -> Theme.DANGER;
            case RUNNING -> Theme.ACCENT_DARK;
            default -> Theme.MUTED;
            });
            percent.setForeground(state == TaskState.FAILED ? Theme.DANGER : Theme.TEXT);
            if (bar != null) {
                bar.setForeground(state == TaskState.FAILED ? Theme.DANGER : Theme.ACCENT);
            }
            cancel.setVisible(state.isActive());
            cancel.setEnabled(state.isActive() && !task.isCancelled());
        }

        private static JProgressBar bar() {
            JProgressBar progress = new JProgressBar(0, 100);
            progress.setStringPainted(false);
            progress.setBorderPainted(false);
            progress.setBackground(Theme.HOVER);
            progress.setForeground(Theme.ACCENT);
            progress.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
            progress.setPreferredSize(new Dimension(0, UIScale.scale(5)));
            return progress;
        }

        private static String format(Duration duration) {
            long seconds = duration.toSeconds();
            if (seconds < 60) {
                return seconds + "s";
            }
            if (seconds < 3600) {
                return (seconds / 60) + "m " + (seconds % 60 < 10 ? "0" : "") + (seconds % 60) + "s";
            }
            return (seconds / 3600) + "h " + (seconds % 3600 / 60) + "m";
        }
    }
}
